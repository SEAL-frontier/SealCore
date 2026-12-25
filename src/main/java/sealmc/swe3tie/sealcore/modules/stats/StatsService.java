package sealmc.swe3tie.sealcore.modules.stats;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.core.ui.Pagination;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.PlayerStats;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.RankedEntry;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.RawLeaderboardEntry;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.StatsSnapshot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Core business logic for {@code stats}: vanilla statistic syncing, snapshot assembly,
 * leaderboard ranking/filtering/sorting, and per-viewer state.
 */
public final class StatsService {

    public static final class ViewState {
        private StatsSection section = StatsSection.MONEY;
        private int page = 1;
        private StatsSort sort = StatsSort.DESC;
        private String searchQuery = "";

        @NotNull
        public StatsSection section() {
            return this.section;
        }

        public void setSection(@NotNull StatsSection section) {
            if (this.section != section) {
                this.section = section;
                this.page = 1;
                this.sort = StatsSort.DESC;
                this.searchQuery = "";
            }
        }

        public int page() {
            return this.page;
        }

        public void setPage(int page) {
            this.page = Math.max(1, page);
        }

        @NotNull
        public StatsSort sort() {
            return this.sort;
        }

        public void setSort(@NotNull StatsSort sort) {
            this.sort = sort;
        }

        @NotNull
        public String searchQuery() {
            return this.searchQuery;
        }

        public void setSearchQuery(@Nullable String searchQuery) {
            this.searchQuery = searchQuery == null ? "" : searchQuery.trim();
        }
    }

    private static final long RANKED_CACHE_TTL_MS = 10_000L;

    private record CachedBoard(@NotNull List<RankedEntry> entries, long expiresAtMs) {
    }

    private final StatsModule module;
    private final SealCore core;
    private final ConcurrentHashMap<UUID, ViewState> viewStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<StatsSection, CachedBoard> rankedCache = new ConcurrentHashMap<>();

    public StatsService(@NotNull StatsModule module) {
        this.module = module;
        this.core = module.core();
    }

    @NotNull
    public ViewState viewState(@NotNull UUID playerId) {
        return this.viewStates.computeIfAbsent(playerId, ignored -> new ViewState());
    }

    public void evictViewState(@NotNull UUID playerId) {
        this.viewStates.remove(playerId);
    }

    public void clearAllRuntimeState() {
        this.viewStates.clear();
        this.rankedCache.clear();
    }

    /** Reads vanilla kills, deaths, and playtime ticks from an online player (must run on owning region thread). */
    public void syncPlayer(@NotNull Player player) {
        long kills = safeStat(player, Statistic.PLAYER_KILLS);
        long deaths = safeStat(player, Statistic.DEATHS);
        long playtimeTicks = safeStat(player, Statistic.PLAY_ONE_MINUTE);
        this.module.store().syncVanillaStats(player.getUniqueId(), player.getName(), kills, deaths, playtimeTicks);
    }

    private static long safeStat(@NotNull Player player, @NotNull Statistic stat) {
        try {
            return Math.max(0L, player.getStatistic(stat));
        } catch (IllegalArgumentException | IllegalStateException ignored) {
            return 0L;
        }
    }

    /** Assembles a complete stats snapshot for an online or cached offline player. */
    @NotNull
    public CompletableFuture<StatsSnapshot> loadSnapshot(@NotNull UUID targetUuid, @NotNull String targetName) {
        StatsConfig cfg = this.module.statsConfig();
        CurrencyService currency = this.core.hooks().currency();
        Player online = Bukkit.getPlayer(targetUuid);
        if (online != null && online.isOnline() && this.core.scheduler().owns(online)) {
            this.syncPlayer(online);
        }
        PlayerStats stored = this.module.store().getOrEmpty(targetUuid, targetName);
        String resolvedName = online != null ? online.getName() : stored.name();
        if (resolvedName.isBlank()) {
            resolvedName = targetName;
        }

        if (currency == null) {
            return CompletableFuture.completedFuture(new StatsSnapshot(
                targetUuid, resolvedName, 0D, 0D,
                stored.kills(), stored.deaths(), stored.playtimeTicks(),
                stored.totalSpent(), stored.totalSold()
            ));
        }

        if (online != null && online.isOnline()) {
            double money = safeBalance(currency.balance(online, cfg.moneyCurrency()));
            double shards = safeBalance(currency.balance(online, cfg.shardsCurrency()));
            return CompletableFuture.completedFuture(new StatsSnapshot(
                targetUuid, resolvedName, money, shards,
                stored.kills(), stored.deaths(), stored.playtimeTicks(),
                stored.totalSpent(), stored.totalSold()
            ));
        }

        CompletableFuture<Double> moneyFuture = currency.exists(cfg.moneyCurrency())
            ? currency.balance(targetUuid, cfg.moneyCurrency()).exceptionally(ignored -> 0D)
            : CompletableFuture.completedFuture(0D);
        CompletableFuture<Double> shardsFuture = currency.exists(cfg.shardsCurrency())
            ? currency.balance(targetUuid, cfg.shardsCurrency()).exceptionally(ignored -> 0D)
            : CompletableFuture.completedFuture(0D);

        String finalName = resolvedName;
        return moneyFuture.thenCombine(shardsFuture, (money, shards) -> new StatsSnapshot(
            targetUuid,
            finalName,
            safeBalance(money),
            safeBalance(shards),
            stored.kills(),
            stored.deaths(),
            stored.playtimeTicks(),
            stored.totalSpent(),
            stored.totalSold()
        ));
    }

    /** Returns the full descending ranked list for the given section. */
    @NotNull
    public List<RankedEntry> rankedEntries(@NotNull StatsSection section) {
        List<RawLeaderboardEntry> raw = this.collectRawEntries(section);
        List<RankedEntry> computed = buildRankedEntries(raw, StatsSort.DESC, "");
        this.rankedCache.put(section, new CachedBoard(computed, System.currentTimeMillis() + RANKED_CACHE_TTL_MS));
        return computed;
    }

    /** Returns a short-TTL cached leaderboard list suitable for frequent PlaceholderAPI / hologram reads. */
    @NotNull
    public List<RankedEntry> rankedEntriesCached(@NotNull StatsSection section) {
        long now = System.currentTimeMillis();
        CachedBoard cached = this.rankedCache.get(section);
        if (cached != null && now < cached.expiresAtMs()) {
            return cached.entries();
        }
        return this.rankedEntries(section);
    }

    /**
     * Computes true descending ranks first (so {@code #1} is always the highest value even when sorted
     * ascending or filtered by search), then applies search filtering and sort order.
     */
    @NotNull
    public static List<RankedEntry> buildRankedEntries(
        @NotNull List<RawLeaderboardEntry> rawEntries,
        @NotNull StatsSort sort,
        @Nullable String searchQuery
    ) {
        if (rawEntries.isEmpty()) return List.of();

        List<RawLeaderboardEntry> ordered = new ArrayList<>(rawEntries);
        ordered.sort(Comparator.comparingDouble((RawLeaderboardEntry e) -> safeBalance(e.value()))
            .reversed()
            .thenComparing(e -> e.name().toLowerCase(Locale.ROOT)));

        List<RankedEntry> ranked = new ArrayList<>(ordered.size());
        for (int i = 0; i < ordered.size(); i++) {
            RawLeaderboardEntry entry = ordered.get(i);
            ranked.add(new RankedEntry(i + 1, entry.uuid(), entry.name(), safeBalance(entry.value())));
        }

        String normalizedQuery = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<RankedEntry> result;
        if (normalizedQuery.isEmpty()) {
            result = ranked;
        } else {
            result = new ArrayList<>();
            for (RankedEntry entry : ranked) {
                if (entry.name().toLowerCase(Locale.ROOT).contains(normalizedQuery)) {
                    result.add(entry);
                }
            }
        }

        if (sort == StatsSort.ASC) {
            List<RankedEntry> reversed = new ArrayList<>(result.size());
            for (int i = result.size() - 1; i >= 0; i--) {
                reversed.add(result.get(i));
            }
            return List.copyOf(reversed);
        }
        return List.copyOf(result);
    }

    /** Finds a viewer's ranked entry (matching by UUID first, then name), or returns rank {@code 0} with fallback value. */
    @NotNull
    public static RankedEntry findSelfEntry(
        @NotNull List<RankedEntry> rankedAllDesc,
        @NotNull UUID selfUuid,
        @NotNull String selfName,
        double fallbackValue
    ) {
        for (RankedEntry entry : rankedAllDesc) {
            if (entry.uuid() != null && entry.uuid().equals(selfUuid)) {
                return entry;
            }
        }
        for (RankedEntry entry : rankedAllDesc) {
            if (entry.name().equalsIgnoreCase(selfName)) {
                return entry;
            }
        }
        return new RankedEntry(0, selfUuid, selfName, safeBalance(fallbackValue));
    }

    /** Filters and sorts an already-DESC-ranked list without altering true {@code #TOP} ranks. */
    @NotNull
    public static List<RankedEntry> filterAndSortRanked(
        @NotNull List<RankedEntry> rankedAllDesc,
        @NotNull StatsSort sort,
        @Nullable String searchQuery
    ) {
        if (rankedAllDesc.isEmpty()) return List.of();
        String normalizedQuery = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<RankedEntry> filtered = new ArrayList<>(rankedAllDesc.size());
        if (normalizedQuery.isEmpty()) {
            filtered.addAll(rankedAllDesc);
        } else {
            for (RankedEntry entry : rankedAllDesc) {
                if (entry.name().toLowerCase(Locale.ROOT).contains(normalizedQuery)) {
                    filtered.add(entry);
                }
            }
        }
        if (sort == StatsSort.ASC) {
            List<RankedEntry> reversed = new ArrayList<>(filtered.size());
            for (int i = filtered.size() - 1; i >= 0; i--) {
                reversed.add(filtered.get(i));
            }
            return List.copyOf(reversed);
        }
        return List.copyOf(filtered);
    }

    public double viewerFallbackValue(@NotNull Player viewer, @NotNull StatsSection section) {
        StatsConfig cfg = this.module.statsConfig();
        CurrencyService currency = this.core.hooks().currency();
        return switch (section) {
            case MONEY -> currency != null ? safeBalance(currency.balance(viewer, cfg.moneyCurrency())) : 0D;
            case SHARDS -> currency != null ? safeBalance(currency.balance(viewer, cfg.shardsCurrency())) : 0D;
            case KILLS, DEATHS, PLAYTIME, SPENT, SOLD -> {
                PlayerStats stored = this.module.store().get(viewer.getUniqueId());
                yield stored != null ? stored.valueFor(section) : 0D;
            }
        };
    }

    @NotNull
    private List<RawLeaderboardEntry> collectRawEntries(@NotNull StatsSection section) {
        StatsConfig cfg = this.module.statsConfig();
        if (section == StatsSection.MONEY || section == StatsSection.SHARDS) {
            String currencyKey = section == StatsSection.MONEY ? cfg.moneyCurrency() : cfg.shardsCurrency();
            CurrencyService currency = this.core.hooks().currency();
            if (currency != null) {
                Optional<List<CurrencyService.LeaderboardEntry>> board = currency.leaderboard(currencyKey);
                if (board.isPresent() && !board.get().isEmpty()) {
                    List<RawLeaderboardEntry> out = new ArrayList<>(board.get().size());
                    for (CurrencyService.LeaderboardEntry entry : board.get()) {
                        out.add(new RawLeaderboardEntry(entry.playerId(), entry.name(), safeBalance(entry.balance())));
                    }
                    return out;
                }
                List<RawLeaderboardEntry> fallback = new ArrayList<>();
                for (Player online : Bukkit.getOnlinePlayers()) {
                    fallback.add(new RawLeaderboardEntry(
                        online.getUniqueId(),
                        online.getName(),
                        safeBalance(currency.balance(online, currencyKey))
                    ));
                }
                return fallback;
            }
            return List.of();
        }

        List<PlayerStats> all = this.module.store().all();
        List<RawLeaderboardEntry> out = new ArrayList<>(all.size());
        for (PlayerStats stats : all) {
            out.add(new RawLeaderboardEntry(stats.uuid(), stats.name(), stats.valueFor(section)));
        }
        return out;
    }

    public static int totalPages(int totalItems, int pageSize) {
        return Pagination.totalPages(totalItems, pageSize);
    }

    @NotNull
    public static <T> List<T> pageSlice(@NotNull List<T> items, int page, int pageSize) {
        return Pagination.pageSlice(items, page, pageSize);
    }

    public static double safeBalance(@Nullable Double value) {
        if (value == null || !Double.isFinite(value) || value < 0D) return 0D;
        return value;
    }

    public void sendError(@NotNull Player player, @NotNull String key, @NotNull net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... resolvers) {
        this.core.lang().send(player, key, resolvers);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
    }
}
