package sealmc.swe3tie.sealcore.modules.misc;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/**
 * Handles clicks and blocks item dragging for both {@link RankGui} and {@link RankBuyConfirmGui}.
 */
public final class RankListener implements Listener {

    private final MiscModule module;

    public RankListener(@NotNull MiscModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        InventoryHolder topHolder = top.getHolder();
        if (!(topHolder instanceof RankGui.Holder) && !(topHolder instanceof RankBuyConfirmGui.Holder)) {
            return;
        }

        event.setCancelled(true);
        if (!this.module.isActive()) {
            event.getWhoClicked().closeInventory();
            return;
        }
        if (event.getClickedInventory() != top) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int rawSlot = event.getRawSlot();
        if (topHolder instanceof RankGui.Holder rankHolder) {
            this.handleRankMainClick(player, rawSlot, rankHolder);
        } else if (topHolder instanceof RankBuyConfirmGui.Holder confirmHolder) {
            this.handleRankConfirmClick(player, rawSlot, confirmHolder);
        }
    }

    private void handleRankMainClick(
        @NotNull Player player,
        int rawSlot,
        @NotNull RankGui.Holder holder
    ) {
        for (RankGuiConfig.RankItem item : holder.guiConfig().ranks().values()) {
            if (item.slot() != rawSlot) continue;

            MiscConfig.RankPackage pkg = holder.miscConfig().rank().findPackage(item.packageId());
            if (pkg == null) return;

            if (!pkg.purchasable()) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
                if (!pkg.clickCommand().isEmpty()) {
                    String cmd = pkg.clickCommand().startsWith("/")
                        ? pkg.clickCommand().substring(1).trim()
                        : pkg.clickCommand();
                    player.closeInventory();
                    this.module.core().scheduler().entity(player, () -> {
                        if (this.module.isActive() && player.isOnline()) {
                            player.performCommand(cmd);
                        }
                    });
                }
                return;
            }

            if (pkg.isOwnedOrHigher(player::hasPermission)) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                String key = pkg.higherPermissions().isEmpty()
                    ? "misc.rank.already-owned"
                    : "misc.rank.already-owned-or-higher";
                this.module.core().lang().send(player, key);
                return;
            }

            double price = item.priceOverride() != null ? item.priceOverride() : pkg.price();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            RankBuyConfirmGui.open(player, pkg, price, this.module);
            return;
        }
    }

    private void handleRankConfirmClick(
        @NotNull Player player,
        int rawSlot,
        @NotNull RankBuyConfirmGui.Holder holder
    ) {
        RankGuiConfig.ConfirmConfig cfg = holder.confirmConfig();
        if (rawSlot == cfg.cancel().slot()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            RankGui.open(player, this.module);
            return;
        }

        if (rawSlot == cfg.confirm().slot()) {
            this.module.rankService().purchase(player, holder.rankPackage(), holder.price());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof RankGui.Holder || holder instanceof RankBuyConfirmGui.Holder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        this.module.rankService().onPlayerQuit(event.getPlayer().getUniqueId());
    }
}
