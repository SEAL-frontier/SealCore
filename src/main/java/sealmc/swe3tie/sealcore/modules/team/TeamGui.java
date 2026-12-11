package sealmc.swe3tie.sealcore.modules.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamMember;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.MainConfig;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.SortMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 6-row {@code /team} management GUI displaying paginated members, virtual-sign/chat search,
 * 4-mode sort cycling, Team Home banner, and Team PvP toggle.
 */
public final class TeamGui implements Listener {

    public static final class ViewState {
        private int page = 1;
        private SortMode sortMode = SortMode.JOINED_AT;
        private String searchQuery = "";

        public int page() {
            return this.page;
        }

        public void setPage(int page) {
            this.page = Math.max(1, page);
        }

        @NotNull
        public SortMode sortMode() {
            return this.sortMode;
        }

        public void setSortMode(@NotNull SortMode sortMode) {
            this.sortMode = sortMode;
        }

        @NotNull
        public String searchQuery() {
            return this.searchQuery;
        }

        public void setSearchQuery(@Nullable String searchQuery) {
            this.searchQuery = searchQuery == null ? "" : searchQuery.trim();
        }
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final String teamId;
        private final MainConfig config;
        private final Map<Integer, UUID> slotMembers = new ConcurrentHashMap<>();
        private int currentPage = 1;
        private int maxPage = 1;
        private Inventory inventory;

        public Holder(@NotNull Player viewer, @NotNull String teamId, @NotNull MainConfig config) {
            this.viewer = viewer;
            this.teamId = teamId;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public String teamId() {
            return this.teamId;
        }

        @NotNull
        public MainConfig config() {
            return this.config;
        }

        public int currentPage() {
            return this.currentPage;
        }

        public int maxPage() {
            return this.maxPage;
        }

        @Nullable
        public UUID memberAt(int slot) {
            return this.slotMembers.get(slot);
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("TeamGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    private static final ConcurrentMap<UUID, ViewState> VIEW_STATES = new ConcurrentHashMap<>();

    private final TeamModule module;

    public TeamGui(@NotNull TeamModule module) {
        this.module = module;
    }

    @NotNull
    public static ViewState viewState(@NotNull UUID playerId) {
        return VIEW_STATES.computeIfAbsent(playerId, ignored -> new ViewState());
    }

    public static void clearViewState(@NotNull UUID playerId) {
        VIEW_STATES.remove(playerId);
    }

    public static void clearAllViewStates() {
        VIEW_STATES.clear();
    }

    public static void open(@NotNull Player player, @NotNull TeamModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        TeamRecord team = module.service().requireTeam(player);
        if (team == null) return;

        ViewState view = viewState(player.getUniqueId());
        MainConfig cfg = module.guiConfig().main();
        List<TeamMember> filtered = TeamService.filterAndSortMembers(
            team.members().values(),
            view.sortMode(),
            view.searchQuery(),
            module.service()::isOnline
        );
        int maxPage = TeamService.totalPages(filtered.size(), cfg.memberSlots());
        int page = Math.clamp(view.page(), 1, maxPage);
        view.setPage(page);

        Component title = module.core().lang().parse(
            TeamGuiConfig.replaceAccent(cfg.title()),
            player,
            Placeholder.unparsed("page", String.valueOf(page)),
            Placeholder.unparsed("max_page", String.valueOf(maxPage)),
            Placeholder.unparsed("team", team.name())
        );

        Holder holder = new Holder(player, team.id(), cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        populate(inv, holder, player, team, filtered, module);

        player.openInventory(inv);
    }

    private static void populate(
        @NotNull Inventory inv,
        @NotNull Holder holder,
        @NotNull Player viewer,
        @NotNull TeamRecord team,
        @NotNull List<TeamMember> filtered,
        @NotNull TeamModule module
    ) {
        inv.clear();
        holder.slotMembers.clear();

        MainConfig cfg = holder.config();
        LangService lang = module.core().lang();
        ViewState view = viewState(viewer.getUniqueId());

        int maxPage = TeamService.totalPages(filtered.size(), cfg.memberSlots());
        int page = Math.clamp(view.page(), 1, maxPage);
        view.setPage(page);
        holder.currentPage = page;
        holder.maxPage = maxPage;

        List<TeamMember> pageMembers = TeamService.pageSlice(filtered, page, cfg.memberSlots());
        boolean viewerCanOpenEdit = team.isOwner(viewer.getUniqueId())
            || team.hasPermission(viewer.getUniqueId(), TeamPermission.MANAGE_PERMS)
            || team.hasPermission(viewer.getUniqueId(), TeamPermission.KICK);

        for (int i = 0; i < pageMembers.size(); i++) {
            TeamMember member = pageMembers.get(i);
            boolean online = module.service().isOnline(member.playerId());
            boolean isTargetOwner = team.isOwner(member.playerId());
            boolean editable = viewerCanOpenEdit && !isTargetOwner && !member.playerId().equals(viewer.getUniqueId());

            String indicatorRaw = online ? cfg.memberItem().onlineIndicator() : cfg.memberItem().offlineIndicator();
            Component indicatorComp = lang.parse(TeamGuiConfig.replaceAccent(indicatorRaw), viewer);
            List<String> lore = isTargetOwner
                ? cfg.memberItem().loreOwner()
                : (editable ? cfg.memberItem().loreEditable() : cfg.memberItem().loreReadonly());

            inv.setItem(i, TeamGuiConfig.createPlayerHead(
                viewer,
                member.playerId(),
                member.lastKnownName(),
                lang,
                cfg.memberItem().name(),
                lore,
                Placeholder.component("online_indicator", indicatorComp),
                Placeholder.unparsed("player", member.lastKnownName())
            ));
            holder.slotMembers.put(i, member.playerId());
        }

        // Slot 46 (45): Search
        String query = view.searchQuery();
        List<String> searchLore = query.isEmpty() ? cfg.search().lore() : cfg.search().loreActive();
        inv.setItem(cfg.search().slot(), TeamGuiConfig.createItemWithLore(
            viewer,
            lang,
            cfg.search().material(),
            cfg.search().name(),
            searchLore,
            Placeholder.unparsed("query", query)
        ));

        // Slot 47 (46): Sort
        List<String> sortLore = new ArrayList<>(SortMode.values().length);
        for (SortMode mode : SortMode.values()) {
            String prefix = mode == view.sortMode() ? cfg.sort().activePrefix() : cfg.sort().inactivePrefix();
            sortLore.add(prefix + cfg.sort().labelFor(mode));
        }
        inv.setItem(cfg.sort().slot(), TeamGuiConfig.createItemWithLore(
            viewer,
            lang,
            cfg.sort().material(),
            cfg.sort().name(),
            sortLore
        ));

        // Slot 49 (48): Previous page (conditional)
        if (page > 1) {
            inv.setItem(cfg.previousPage().slot(), cfg.previousPage().createItem(viewer, lang));
        }

        // Slot 50 (49): Refresh
        inv.setItem(cfg.refresh().slot(), cfg.refresh().createItem(
            viewer,
            lang,
            Placeholder.unparsed("team", team.name())
        ));

        // Slot 51 (50): Next page (conditional)
        if (page < maxPage) {
            inv.setItem(cfg.nextPage().slot(), cfg.nextPage().createItem(viewer, lang));
        }

        // Slot 53 (52): Team Home
        inv.setItem(cfg.teamHome().slot(), module.createTeamHomeBanner(viewer, team, true));

        // Slot 54 (53): PvP Toggle
        Component pvpStatus = lang.parse(TeamGuiConfig.replaceAccent(team.pvpEnabled() ? cfg.pvp().statusOn() : cfg.pvp().statusOff()), viewer);
        inv.setItem(cfg.pvp().slot(), TeamGuiConfig.createItemWithLore(
            viewer,
            lang,
            cfg.pvp().material(),
            cfg.pvp().name(),
            cfg.pvp().lore(),
            Placeholder.component("status", pvpStatus)
        ));
    }

    public static void closeAll(@NotNull SealCore core) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Runnable close = () -> {
                if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                    player.closeInventory();
                }
            };
            if (core.scheduler().owns(player)) {
                close.run();
            } else {
                core.scheduler().entity(player, close);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder holder)) return;

        event.setCancelled(true);
        if (!this.module.isActive()) {
            event.getWhoClicked().closeInventory();
            return;
        }
        if (event.getClickedInventory() != top) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        TeamRecord team = this.module.store().teamById(holder.teamId());
        if (team == null || team.member(player.getUniqueId()) == null) {
            player.closeInventory();
            this.module.core().lang().send(player, "team.not-in-team");
            return;
        }

        int rawSlot = event.getRawSlot();
        MainConfig cfg = holder.config();

        if (rawSlot >= 0 && rawSlot < cfg.memberSlots()) {
            UUID targetId = holder.memberAt(rawSlot);
            if (targetId == null) return;
            if (team.isOwner(targetId) || targetId.equals(player.getUniqueId())) return;
            boolean canOpen = team.isOwner(player.getUniqueId())
                || team.hasPermission(player.getUniqueId(), TeamPermission.MANAGE_PERMS)
                || team.hasPermission(player.getUniqueId(), TeamPermission.KICK);
            if (!canOpen) {
                this.module.service().sendError(player, "team.no-permission");
                return;
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            TeamEditMemberGui.open(player, team.id(), targetId, this.module);
            return;
        }

        if (rawSlot == cfg.search().slot()) {
            ViewState view = viewState(player.getUniqueId());
            if (event.isRightClick() && !view.searchQuery().isEmpty()) {
                view.setSearchQuery("");
                view.setPage(1);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
                open(player, this.module);
                return;
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            this.module.searchService().startSearch(player);
            return;
        }

        if (rawSlot == cfg.sort().slot()) {
            ViewState view = viewState(player.getUniqueId());
            view.setSortMode(view.sortMode().next());
            view.setPage(1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.15f);
            open(player, this.module);
            return;
        }

        if (rawSlot == cfg.previousPage().slot() && holder.currentPage() > 1) {
            ViewState view = viewState(player.getUniqueId());
            view.setPage(holder.currentPage() - 1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            open(player, this.module);
            return;
        }

        if (rawSlot == cfg.nextPage().slot() && holder.currentPage() < holder.maxPage()) {
            ViewState view = viewState(player.getUniqueId());
            view.setPage(holder.currentPage() + 1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            open(player, this.module);
            return;
        }

        if (rawSlot == cfg.refresh().slot()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.1f);
            open(player, this.module);
            return;
        }

        if (rawSlot == cfg.teamHome().slot()) {
            this.module.handleTeamHomeBannerClick(player, event.isRightClick(), true, () -> open(player, this.module));
            return;
        }

        if (rawSlot == cfg.pvp().slot()) {
            if (this.module.service().togglePvp(player)) {
                open(player, this.module);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }
}
