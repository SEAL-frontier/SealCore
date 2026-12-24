package sealmc.swe3tie.sealcore.modules.stats;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.PlayerStats;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.RankedEntry;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/**
 * Player statistics ({@code /stats [player]}) and leaderboards ({@code /leaderboard}, {@code /lb},
 * {@code /bxh}, {@code /bangxephang} {@code [section]}).
 */
public final class StatsModule extends SealModule {

    private final YamlFile statsGuiFile = this.resolveFile("gui/stats.yml");
    private final YamlFile leaderboardGuiFile = this.resolveFile("gui/leaderboard.yml");
    private final YamlFile leaderboardDetailGuiFile = this.resolveFile("gui/leaderboard-detail.yml");
    private final StatsStore store = new StatsStore(this.core.storage(), this.core.getLogger());
    private final StatsInputService inputs = new StatsInputService(this);
    private final StatsService service = new StatsService(this);
    private final StatsCommand command = new StatsCommand(this);
    private volatile StatsConfig statsConfig = StatsConfig.load(null);
    private volatile StatsGuiConfig guiConfig = StatsGuiConfig.load(null, null, null);
    private SealTask syncTask;

    public StatsModule(@NotNull SealCore core) {
        super(core, "stats");
    }

    @Override
    protected void onRegisterCommands() {
        this.statsConfig = StatsConfig.load(this.config());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        try {
            StatsStore.migrate(this.core.storage());
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to migrate stats SQL tables", e);
        }
        this.store.loadAllSync();
        this.loadConfigs();

        this.listen(new StatsGuiListener(this));
        this.listen(this.inputs);
        this.registerPlaceholders(this::resolvePlaceholder);

        this.syncAllOnline();
        this.scheduleSyncTask();
    }

    @Override
    protected void onReload() throws ConfigException {
        this.loadConfigs();
        this.scheduleSyncTask();
    }

    @Override
    protected void onDisable() {
        this.syncAllOnline();
        StatsGui.closeAll(this);
        LeaderboardDetailGui.closeAll(this);
        LeaderboardMainGui.closeAll(this);
        this.inputs.clearAll();
        this.service.clearAllRuntimeState();
        this.syncTask = null;
        this.store.flushSync(5L);
        this.store.clearCache();
    }

    private void loadConfigs() throws ConfigException {
        this.statsConfig = StatsConfig.load(this.config());
        this.guiConfig = StatsGuiConfig.load(
            this.statsGuiFile.load(),
            this.leaderboardGuiFile.load(),
            this.leaderboardDetailGuiFile.load()
        );
    }

    private void scheduleSyncTask() {
        if (this.syncTask != null) {
            this.syncTask.cancel();
            this.untrack(this.syncTask);
            this.syncTask = null;
        }
        long periodTicks = Math.max(200L, this.statsConfig.syncIntervalSeconds() * 20L);
        SealTask task = this.core.scheduler().globalTimer(this::syncAllOnline, periodTicks, periodTicks);
        this.syncTask = task;
        this.track(task);
    }

    private void syncAllOnline() {
        if (!this.core.isEnabled()) return;
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (this.core.scheduler().owns(online)) {
                this.service.syncPlayer(online);
            } else {
                this.core.scheduler().entity(online, () -> {
                    if (online.isOnline()) {
                        this.service.syncPlayer(online);
                    }
                });
            }
        }
    }

    /** Records money spent on {@code /shop} or {@code /ah} if the stats module is enabled. */
    public static void recordSpent(@NotNull SealCore core, @NotNull UUID playerId, @NotNull String playerName, double amount) {
        if (!Double.isFinite(amount) || amount <= 0D) return;
        if (core.modules().find("stats") instanceof StatsModule stats && stats.isActive()) {
            stats.store().addSpent(playerId, playerName, amount);
        }
    }

    /** Records money earned from {@code /sell} or {@code /order} if the stats module is enabled. */
    public static void recordSold(@NotNull SealCore core, @NotNull UUID playerId, @NotNull String playerName, double amount) {
        if (!Double.isFinite(amount) || amount <= 0D) return;
        if (core.modules().find("stats") instanceof StatsModule stats && stats.isActive()) {
            stats.store().addSold(playerId, playerName, amount);
        }
    }

    @Nullable
    private String resolvePlaceholder(@Nullable OfflinePlayer player, @NotNull String params) {
        UUID playerId = player != null ? player.getUniqueId() : null;
        String playerName = player != null ? player.getName() : null;
        Player online = player != null ? player.getPlayer() : null;
        PlayerStats stored = playerId != null ? this.store.get(playerId) : null;
        CurrencyService currency = this.core.hooks().currency();
        StatsConfig cfg = this.statsConfig;

        return StatsPlaceholders.resolve(new StatsPlaceholders.Context() {
            @Override
            public @Nullable UUID playerId() {
                return playerId;
            }

            @Override
            public @Nullable String playerName() {
                return playerName;
            }

            @Override
            public @NotNull List<RankedEntry> ranked(@NotNull StatsSection section) {
                return service.rankedEntriesCached(section);
            }

            @Override
            public double playerValue(@NotNull StatsSection section) {
                if (playerId == null) return 0D;
                return switch (section) {
                    case MONEY -> {
                        if (online != null && currency != null) {
                            yield StatsService.safeBalance(currency.balance(online, cfg.moneyCurrency()));
                        }
                        yield StatsService.findSelfEntry(
                            service.rankedEntriesCached(StatsSection.MONEY), playerId,
                            playerName != null ? playerName : "", 0D
                        ).value();
                    }
                    case SHARDS -> {
                        if (online != null && currency != null) {
                            yield StatsService.safeBalance(currency.balance(online, cfg.shardsCurrency()));
                        }
                        yield StatsService.findSelfEntry(
                            service.rankedEntriesCached(StatsSection.SHARDS), playerId,
                            playerName != null ? playerName : "", 0D
                        ).value();
                    }
                    case KILLS, DEATHS, PLAYTIME, SPENT, SOLD -> stored != null ? stored.valueFor(section) : 0D;
                };
            }
        }, params);
    }

    @NotNull
    public StatsStore store() {
        return this.store;
    }

    @NotNull
    public StatsInputService inputs() {
        return this.inputs;
    }

    @NotNull
    public StatsService service() {
        return this.service;
    }

    @NotNull
    public StatsConfig statsConfig() {
        return this.statsConfig;
    }

    @NotNull
    public StatsGuiConfig guiConfig() {
        return this.guiConfig;
    }
}
