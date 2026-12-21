package sealmc.swe3tie.sealcore.modules.home;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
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
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.ui.GuiTemplates.ItemTemplate;
import sealmc.swe3tie.sealcore.modules.team.TeamModule;

import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * 6-row {@code /home} management GUI displaying 10 home beds and 10 delete/set dyes.
 */
public final class HomeGui implements Listener {

    public static final class Holder implements InventoryHolder {
        private final Player player;
        private final HomeGuiConfig.MainConfig config;
        private Inventory inventory;

        public Holder(@NotNull Player player, @NotNull HomeGuiConfig.MainConfig config) {
            this.player = player;
            this.config = config;
        }

        @NotNull
        public Player player() {
            return this.player;
        }

        @NotNull
        public HomeGuiConfig.MainConfig config() {
            return this.config;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("HomeGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    private final HomeModule module;

    public HomeGui(@NotNull HomeModule module) {
        this.module = module;
    }

    public static void open(@NotNull Player player, @NotNull HomeModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        HomeStore store = module.store();
        if (store.isLoaded(player.getUniqueId())) {
            openSync(player, module);
            return;
        }
        store.ensureLoaded(player.getUniqueId()).thenRun(() ->
            module.core().scheduler().entity(player, () -> {
                if (module.isActive() && player.isOnline()) {
                    openSync(player, module);
                }
            })
        ).exceptionally(err -> {
            module.core().getLogger().log(Level.WARNING, "Failed to open /home GUI for " + player.getName(), err);
            return null;
        });
    }

    private static void openSync(@NotNull Player player, @NotNull HomeModule module) {
        SealCore core = module.core();
        HomeGuiConfig.MainConfig cfg = module.guiConfig().main();
        Component title = core.lang().parse(HomeGuiConfig.replaceAccent(cfg.title()), player);

        Holder holder = new Holder(player, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        populate(inv, player, module);

        player.openInventory(inv);
    }

    public static void populate(@NotNull Inventory inv, @NotNull Player player, @NotNull HomeModule module) {
        HomeGuiConfig.MainConfig cfg = module.guiConfig().main();
        LangService lang = module.core().lang();
        int limit = module.service().resolveLimit(player);
        Map<Integer, HomeEntry> homes = module.store().cachedHomes(player.getUniqueId());

        List<Integer> homeSlots = cfg.homeSlots();
        List<Integer> deleteSlots = cfg.deleteSlots();
        for (int i = 0; i < HomeConfig.MAX_SLOTS_CAP; i++) {
            int homeNumber = i + 1;
            HomeEntry entry = homes.get(homeNumber);
            boolean locked = homeNumber > limit;

            int bedInvSlot = homeSlots.get(i);
            int dyeInvSlot = deleteSlots.get(i);

            if (locked) {
                inv.setItem(bedInvSlot, cfg.homeLocked().createItem(player, lang));
                inv.setItem(dyeInvSlot, cfg.deleteLocked().createItem(player, lang));
            } else if (entry == null) {
                inv.setItem(bedInvSlot, cfg.homeUnset().createItem(player, lang));
                inv.setItem(dyeInvSlot, cfg.deleteUnset().createItem(player, lang));
            } else {
                TagResolver nameTag = HomeGuiConfig.homeNameResolver(entry.displayName());
                inv.setItem(bedInvSlot, cfg.homeSet().createItem(player, lang, nameTag));
                inv.setItem(dyeInvSlot, cfg.deleteSet().createItem(player, lang, nameTag));
            }
        }

        if (module.core().modules().find("team") instanceof TeamModule teamMod && teamMod.isActive()) {
            ItemStack teamBanner = teamMod.createTeamHomeBanner(player, false);
            inv.setItem(
                cfg.teamHomeSlot(),
                teamBanner != null ? teamBanner : cfg.teamNoTeam().createItem(player, lang)
            );
            ItemTemplate deleteTemplate = switch (teamMod.teamHomeState(player)) {
                case NO_TEAM -> cfg.teamDeleteNoTeam();
                case UNSET_OWNER -> cfg.teamDeleteUnsetOwner();
                case UNSET_NO_PERMISSION -> cfg.teamDeleteUnsetNoPermission();
                case SET_OWNER -> cfg.teamDeleteSetOwner();
                case SET_NO_PERMISSION -> cfg.teamDeleteSetNoPermission();
            };
            inv.setItem(cfg.teamDeleteSlot(), deleteTemplate.createItem(player, lang));
        }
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

        int rawSlot = event.getRawSlot();
        HomeGuiConfig.MainConfig cfg = holder.config();

        int homeIdx = cfg.homeSlots().indexOf(rawSlot);
        if (homeIdx >= 0) {
            this.handleHomeClick(player, top, homeIdx + 1, event.isRightClick());
            return;
        }

        int deleteIdx = cfg.deleteSlots().indexOf(rawSlot);
        if (deleteIdx >= 0) {
            this.handleDeleteRowClick(player, top, deleteIdx + 1);
            return;
        }

        if (this.module.core().modules().find("team") instanceof TeamModule teamMod && teamMod.isActive()) {
            if (rawSlot == cfg.teamHomeSlot()) {
                teamMod.handleTeamHomeBannerClick(player, event.isRightClick(), false, () -> populate(top, player, this.module));
                return;
            }
            if (rawSlot == cfg.teamDeleteSlot()) {
                teamMod.handleTeamHomeDeleteClick(player, () -> populate(top, player, this.module));
            }
        }
    }

    private void handleHomeClick(@NotNull Player player, @NotNull Inventory inv, int homeNumber, boolean rightClick) {
        HomeEntry entry = this.module.store().getSlot(player.getUniqueId(), homeNumber);
        int limit = this.module.service().resolveLimit(player);
        if (homeNumber > limit) {
            this.module.core().lang().send(
                player,
                "home.slot-locked",
                net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("limit", String.valueOf(limit))
            );
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        if (entry == null) {
            if (this.module.service().setHomeSlot(player, homeNumber)) {
                populate(inv, player, this.module);
            }
            return;
        }

        if (rightClick) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            this.module.renameService().startRename(player, entry);
            return;
        }

        player.closeInventory();
        this.module.service().teleportToHome(player, entry);
    }

    private void handleDeleteRowClick(@NotNull Player player, @NotNull Inventory inv, int homeNumber) {
        int limit = this.module.service().resolveLimit(player);
        if (homeNumber > limit) {
            this.module.core().lang().send(
                player,
                "home.slot-locked",
                net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("limit", String.valueOf(limit))
            );
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        HomeEntry entry = this.module.store().getSlot(player.getUniqueId(), homeNumber);
        if (entry == null) {
            if (this.module.service().setHomeSlot(player, homeNumber)) {
                populate(inv, player, this.module);
            }
            return;
        }

        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
        HomeDeleteGui.open(player, entry, this.module);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }
}
