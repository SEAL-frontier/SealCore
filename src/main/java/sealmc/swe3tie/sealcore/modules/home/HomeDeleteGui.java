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
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;

/**
 * 3-row confirmation GUI before deleting a home.
 * <p>
 * Closing with ESC, Cancel, or Confirm all return the player to {@link HomeGui}.
 */
public final class HomeDeleteGui implements Listener {

    public enum ReturnTarget {
        NONE,
        HOME_MAIN
    }

    public static final class Holder implements InventoryHolder {
        private final Player player;
        private final int slot;
        private final HomeGuiConfig.DeleteConfirmConfig config;
        private final ReturnTarget returnTarget;
        private Inventory inventory;
        private boolean returnToMainOnClose = true;

        public Holder(
            @NotNull Player player,
            int slot,
            @NotNull HomeGuiConfig.DeleteConfirmConfig config,
            @NotNull ReturnTarget returnTarget
        ) {
            this.player = player;
            this.slot = slot;
            this.config = config;
            this.returnTarget = returnTarget;
        }

        @NotNull
        public Player player() {
            return this.player;
        }

        public int slot() {
            return this.slot;
        }

        @NotNull
        public HomeGuiConfig.DeleteConfirmConfig config() {
            return this.config;
        }

        @NotNull
        public ReturnTarget returnTarget() {
            return this.returnTarget;
        }

        public void suppressCloseReopen() {
            this.returnToMainOnClose = false;
        }

        public boolean shouldReturnToMainOnClose() {
            return this.returnToMainOnClose && this.returnTarget == ReturnTarget.HOME_MAIN;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("HomeDeleteGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    private final HomeModule module;

    public HomeDeleteGui(@NotNull HomeModule module) {
        this.module = module;
    }

    public static void open(@NotNull Player player, @NotNull HomeEntry entry, @NotNull HomeModule module) {
        open(player, entry, ReturnTarget.HOME_MAIN, module);
    }

    public static void open(
        @NotNull Player player,
        @NotNull HomeEntry entry,
        @NotNull ReturnTarget returnTarget,
        @NotNull HomeModule module
    ) {
        if (!module.isActive() || !player.isOnline()) return;

        SealCore core = module.core();
        LangService lang = core.lang();
        HomeGuiConfig.DeleteConfirmConfig cfg = module.guiConfig().deleteConfirm();
        TagResolver nameTag = HomeGuiConfig.homeNameResolver(entry.displayName());

        Component title = lang.parse(HomeGuiConfig.replaceAccent(cfg.title()), player, nameTag);
        Holder holder = new Holder(player, entry.slot(), cfg, returnTarget);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        inv.setItem(cfg.cancel().slot(), cfg.cancel().createItem(player, lang, nameTag));
        inv.setItem(cfg.info().slot(), cfg.info().createItem(player, lang, nameTag));
        inv.setItem(cfg.confirm().slot(), cfg.confirm().createItem(player, lang, nameTag));

        player.openInventory(inv);
    }

    public static void closeAll(@NotNull SealCore core) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Runnable close = () -> {
                if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder holder) {
                    holder.suppressCloseReopen();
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
            holder.suppressCloseReopen();
            event.getWhoClicked().closeInventory();
            return;
        }
        if (event.getClickedInventory() != top) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int rawSlot = event.getRawSlot();
        HomeGuiConfig.DeleteConfirmConfig cfg = holder.config();

        if (rawSlot == cfg.cancel().slot()) {
            holder.suppressCloseReopen();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            if (holder.returnTarget() == ReturnTarget.HOME_MAIN) {
                HomeGui.open(player, this.module);
            } else {
                player.closeInventory();
            }
            return;
        }

        if (rawSlot == cfg.confirm().slot()) {
            holder.suppressCloseReopen();
            HomeEntry current = this.module.store().getSlot(player.getUniqueId(), holder.slot());
            if (current != null) {
                this.module.service().deleteHome(player, current);
            }
            if (holder.returnTarget() == ReturnTarget.HOME_MAIN) {
                HomeGui.open(player, this.module);
            } else {
                player.closeInventory();
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(@NotNull InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder holder)) return;
        if (!holder.shouldReturnToMainOnClose()) return;
        if (!this.module.isActive()) return;

        InventoryCloseEvent.Reason reason = event.getReason();
        if (reason != InventoryCloseEvent.Reason.PLAYER && reason != InventoryCloseEvent.Reason.UNKNOWN) {
            return;
        }
        if (!(event.getPlayer() instanceof Player player) || !player.isOnline()) return;

        this.module.core().scheduler().entity(player, () -> {
            if (this.module.isActive() && player.isOnline()) {
                HomeGui.open(player, this.module);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }
}
