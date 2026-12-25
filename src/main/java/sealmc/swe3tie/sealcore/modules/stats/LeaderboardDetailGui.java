package sealmc.swe3tie.sealcore.modules.stats;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.ui.GuiItems;
import sealmc.swe3tie.sealcore.core.ui.GuiStyle;
import sealmc.swe3tie.sealcore.core.ui.GuiSupport;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.RankedEntry;
import sealmc.swe3tie.sealcore.modules.stats.StatsGuiConfig.LeaderboardDetailConfig;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 6-row {@code /leaderboard [section]} detail GUI with pagination, player search, self preview,
 * and sort toggling. Pressing ESC returns to {@link LeaderboardMainGui}.
 */
public final class LeaderboardDetailGui {

    private LeaderboardDetailGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final StatsSection section;
        private final LeaderboardDetailConfig config;
        private final Map<Integer, RankedEntry> slotEntries = new ConcurrentHashMap<>();
        private int currentPage = 1;
        private int maxPage = 1;
        private boolean suppressReturn;
        private Inventory inventory;

        public Holder(@NotNull Player viewer, @NotNull StatsSection section, @NotNull LeaderboardDetailConfig config) {
            this.viewer = viewer;
            this.section = section;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public StatsSection section() {
            return this.section;
        }

        @NotNull
        public LeaderboardDetailConfig config() {
            return this.config;
        }

        @Nullable
        public RankedEntry entryAt(int zeroBasedSlot) {
            return this.slotEntries.get(zeroBasedSlot);
        }

        public int currentPage() {
            return this.currentPage;
        }

        public int maxPage() {
            return this.maxPage;
        }

        public void suppressReturnOnClose() {
            this.suppressReturn = true;
        }

        public boolean shouldReturnOnClose() {
            return !this.suppressReturn;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("LeaderboardDetailGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player viewer, @NotNull StatsSection section, @NotNull StatsModule module) {
        if (!module.isActive() || !viewer.isOnline()) return;

        module.service().syncPlayer(viewer);

        LeaderboardDetailConfig cfg = module.guiConfig().detail();
        LangService lang = module.core().lang();
        StatsService.ViewState view = module.service().viewState(viewer.getUniqueId());
        view.setSection(section);

        List<RankedEntry> allRanked = module.service().rankedEntries(section);
        List<RankedEntry> visible = StatsService.filterAndSortRanked(allRanked, view.sort(), view.searchQuery());

        int maxPage = StatsService.totalPages(visible.size(), cfg.entrySlots());
        int page = Math.clamp(view.page(), 1, maxPage);
        view.setPage(page);

        String sectionLabel = GuiStyle.replaceAccent(cfg.labelFor(section));
        Component title = lang.parse(
            GuiStyle.replaceAccent(cfg.title()),
            viewer,
            Placeholder.parsed("section", sectionLabel),
            Placeholder.unparsed("page", Integer.toString(page)),
            Placeholder.unparsed("max_page", Integer.toString(maxPage))
        );

        Holder holder = new Holder(viewer, section, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        populate(inv, holder, viewer, allRanked, visible, page, maxPage, view, module);
        viewer.openInventory(inv);
    }

    private static void populate(
        @NotNull Inventory inv,
        @NotNull Holder holder,
        @NotNull Player viewer,
        @NotNull List<RankedEntry> allRanked,
        @NotNull List<RankedEntry> visible,
        int page,
        int maxPage,
        @NotNull StatsService.ViewState view,
        @NotNull StatsModule module
    ) {
        inv.clear();
        holder.slotEntries.clear();
        holder.currentPage = page;
        holder.maxPage = maxPage;

        LeaderboardDetailConfig cfg = holder.config();
        LangService lang = module.core().lang();
        StatsSection section = holder.section();

        List<RankedEntry> slice = StatsService.pageSlice(visible, page, cfg.entrySlots());
        for (int i = 0; i < slice.size(); i++) {
            RankedEntry entry = slice.get(i);
            String topText = entry.rank() > 0 ? Integer.toString(entry.rank()) : "-";
            String coloredValue = cfg.formatValue(section, entry.value());
            String rawValue = section.formatRaw(entry.value());

            TagResolver[] resolvers = {
                Placeholder.unparsed("top", topText),
                Placeholder.unparsed("player", entry.name()),
                Placeholder.parsed("value", coloredValue),
                Placeholder.unparsed("value_raw", rawValue)
            };

            ItemStack head = GuiItems.build(viewer, lang, Material.PLAYER_HEAD, cfg.entryName(), cfg.entryLore(), resolvers);
            if (head.getItemMeta() instanceof SkullMeta skull) {
                try {
                    String profileName = entry.name().isBlank() ? null : entry.name();
                    if (entry.uuid() != null) {
                        skull.setPlayerProfile(Bukkit.createProfile(entry.uuid(), profileName));
                    } else if (profileName != null) {
                        skull.setPlayerProfile(Bukkit.createProfile(null, profileName));
                    }
                    head.setItemMeta(skull);
                } catch (IllegalArgumentException ignored) {
                    // Leave default head texture when name/profile is invalid
                }
            }
            inv.setItem(i, head);
            holder.slotEntries.put(i, entry);
        }

        // Previous page (Slot 46 / zero-based 45) — only shown when page > 1
        if (page > 1) {
            inv.setItem(cfg.previousPage().zeroBasedSlot(), cfg.previousPage().createItem(viewer, lang));
        }

        // Search player (Slot 49 / zero-based 48)
        String query = view.searchQuery();
        List<String> searchLore = query.isEmpty() ? cfg.search().lore() : cfg.search().loreActive();
        inv.setItem(cfg.search().zeroBasedSlot(), GuiItems.build(
            viewer,
            lang,
            cfg.search().material(),
            cfg.search().name(),
            searchLore,
            Placeholder.unparsed("query", query)
        ));

        // Self entry (Slot 50 / zero-based 49)
        double fallbackSelfVal = module.service().viewerFallbackValue(viewer, section);
        RankedEntry selfEntry = StatsService.findSelfEntry(allRanked, viewer.getUniqueId(), viewer.getName(), fallbackSelfVal);
        String selfTop = selfEntry.rank() > 0 ? Integer.toString(selfEntry.rank()) : "-";
        String selfColoredValue = cfg.formatValue(section, selfEntry.value());
        String selfRawValue = section.formatRaw(selfEntry.value());
        inv.setItem(cfg.self().zeroBasedSlot(), GuiItems.build(
            viewer,
            lang,
            cfg.materialFor(section),
            cfg.self().name(),
            cfg.self().lore(),
            Placeholder.unparsed("top", selfTop),
            Placeholder.unparsed("player", viewer.getName()),
            Placeholder.parsed("value", selfColoredValue),
            Placeholder.unparsed("value_raw", selfRawValue)
        ));

        // Sort button (Slot 51 / zero-based 50)
        inv.setItem(cfg.sort().zeroBasedSlot(), cfg.sort().createItem(
            viewer, lang, StatsSort.values(), view.sort(), StatsSort::defaultLabel
        ));

        // Next page (Slot 54 / zero-based 53) — only shown when page < maxPage
        if (page < maxPage) {
            inv.setItem(cfg.nextPage().zeroBasedSlot(), cfg.nextPage().createItem(viewer, lang));
        }
    }

    public static void handleClick(
        @NotNull Holder holder,
        int rawSlot,
        boolean rightClick,
        @NotNull StatsModule module
    ) {
        Player viewer = holder.viewer();
        LeaderboardDetailConfig cfg = holder.config();
        StatsSection section = holder.section();

        if (rawSlot < cfg.entrySlots()) {
            RankedEntry entry = holder.entryAt(rawSlot);
            if (entry == null) return;
            UUID targetUuid = entry.uuid();
            if (targetUuid == null) {
                var offline = Bukkit.getOfflinePlayerIfCached(entry.name());
                if (offline != null) {
                    targetUuid = offline.getUniqueId();
                }
            }
            if (targetUuid == null) {
                module.service().sendError(viewer, "core.player-not-found", Placeholder.unparsed("player", entry.name()));
                return;
            }
            holder.suppressReturnOnClose();
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
            UUID finalTargetUuid = targetUuid;
            String finalTargetName = entry.name();
            module.service().loadSnapshot(finalTargetUuid, finalTargetName).whenComplete((snapshot, err) -> {
                module.core().scheduler().entity(viewer, () -> {
                    if (!module.isActive() || !viewer.isOnline() || viewer.isDead()) return;
                    if (err != null || snapshot == null) {
                        module.service().sendError(viewer, "stats.load-failed");
                        open(viewer, section, module);
                        return;
                    }
                    StatsGui.open(viewer, snapshot, section, module);
                });
            });
            return;
        }

        StatsService.ViewState view = module.service().viewState(viewer.getUniqueId());
        if (rawSlot == cfg.previousPage().zeroBasedSlot() && holder.currentPage() > 1) {
            holder.suppressReturnOnClose();
            view.setPage(holder.currentPage() - 1);
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(viewer, section, module);
            return;
        }
        if (rawSlot == cfg.nextPage().zeroBasedSlot() && holder.currentPage() < holder.maxPage()) {
            holder.suppressReturnOnClose();
            view.setPage(holder.currentPage() + 1);
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(viewer, section, module);
            return;
        }
        if (rawSlot == cfg.search().zeroBasedSlot()) {
            holder.suppressReturnOnClose();
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            if (rightClick && !view.searchQuery().isEmpty()) {
                view.setSearchQuery("");
                view.setPage(1);
                module.core().lang().send(viewer, "stats.search-cleared");
                open(viewer, section, module);
            } else {
                module.inputs().startSearch(viewer, section);
            }
            return;
        }
        if (rawSlot == cfg.self().zeroBasedSlot()) {
            holder.suppressReturnOnClose();
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            open(viewer, section, module);
            return;
        }
        if (rawSlot == cfg.sort().zeroBasedSlot()) {
            holder.suppressReturnOnClose();
            view.setSort(rightClick ? view.sort().previous() : view.sort().next());
            view.setPage(1);
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.15f);
            open(viewer, section, module);
        }
    }

    public static void closeAll(@NotNull StatsModule module) {
        GuiSupport.closeAll(module.core(), Holder.class, Holder::suppressReturnOnClose);
    }
}
