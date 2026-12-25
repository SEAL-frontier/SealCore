package sealmc.swe3tie.sealcore.modules.auction;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Central inventory and player lifecycle listener for all {@code auction} GUIs, staged items,
 * and offline seller notifications.
 */
public final class AuctionPlayerListener implements Listener {

    private final AuctionModule module;

    public AuctionPlayerListener(@NotNull AuctionModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!isAuctionHolder(holder)) return;

        int rawSlot = event.getRawSlot();
        int topSize = top.getSize();

        if (holder instanceof AuctionSellHopperGui.Holder hopperHolder) {
            this.handleSellHopperClick(event, player, hopperHolder, rawSlot, topSize);
            return;
        }

        event.setCancelled(true);
        if (!this.module.isActive()) return;
        if (rawSlot < 0 || rawSlot >= topSize) return;

        if (holder instanceof AuctionMainGui.Holder mainHolder) {
            AuctionMainGui.handleClick(mainHolder, rawSlot, event.isRightClick(), this.module);
        } else if (holder instanceof AuctionConfirmBuyGui.Holder confirmHolder) {
            AuctionConfirmBuyGui.handleClick(confirmHolder, rawSlot, this.module);
        } else if (holder instanceof AuctionConfirmSellGui.Holder confirmSellHolder) {
            AuctionConfirmSellGui.handleClick(confirmSellHolder, rawSlot, this.module);
        } else if (holder instanceof AuctionYourItemsGui.Holder yourHolder) {
            AuctionYourItemsGui.handleClick(yourHolder, rawSlot, this.module);
        } else if (holder instanceof AuctionHistoryGui.Holder historyHolder) {
            AuctionHistoryGui.handleClick(historyHolder, rawSlot, this.module);
        }
    }

    private void handleSellHopperClick(
        @NotNull InventoryClickEvent event,
        @NotNull Player player,
        @NotNull AuctionSellHopperGui.Holder hopperHolder,
        int rawSlot,
        int topSize
    ) {
        if (!this.module.isActive()) {
            event.setCancelled(true);
            return;
        }

        // Block collect-to-cursor and handle Shift+Click staging cleanly
        InventoryAction action = event.getAction();
        if (action == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }
        if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
            event.setCancelled(true);
            if (rawSlot >= topSize) {
                ItemStack clicked = event.getCurrentItem();
                if (!AuctionItemHelper.isEmpty(clicked)) {
                    ItemStack toStage = clicked.clone();
                    event.setCurrentItem(null);
                    this.module.sellSessions().stage(player, toStage, this.module);
                    AuctionSellHopperGui.refreshDisplay(hopperHolder.getInventory(), player, hopperHolder.config(), this.module);
                }
            }
            return;
        }

        if (rawSlot >= 0 && rawSlot < topSize) {
            event.setCancelled(true);
            AuctionSellHopperGui.handleTopClick(hopperHolder, rawSlot, player, event, this.module);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!isAuctionHolder(holder)) return;

        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= 0 && rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(@NotNull InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!isAuctionHolder(holder)) return;

        if (holder instanceof AuctionSellHopperGui.Holder hopperHolder) {
            if (!hopperHolder.isTransitioningToPriceInput()) {
                this.module.sellSessions().returnStagedIfPresent(player, this.module);
            }
            if (!hopperHolder.shouldReturnOnClose() || !this.module.isActive()) return;
            this.module.core().scheduler().entityLater(player, () -> {
                if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                    AuctionYourItemsGui.open(player, this.module);
                }
            }, null, 1L);
            return;
        }

        if (holder instanceof AuctionConfirmBuyGui.Holder confirmHolder) {
            if (!confirmHolder.shouldReturnOnClose() || !this.module.isActive()) return;
            this.module.core().scheduler().entityLater(player, () -> {
                if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                    AuctionMainGui.open(player, this.module);
                }
            }, null, 1L);
            return;
        }

        if (holder instanceof AuctionConfirmSellGui.Holder sellHolder) {
            if (!sellHolder.shouldReturnOnClose()) return;
            this.module.sellSessions().returnStagedIfPresent(player, this.module);
            if (sellHolder.returnTarget() != AuctionConfirmSellGui.ReturnTarget.YOUR_ITEMS || !this.module.isActive()) return;
            this.module.core().scheduler().entityLater(player, () -> {
                if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                    AuctionYourItemsGui.open(player, this.module);
                }
            }, null, 1L);
            return;
        }

        if (holder instanceof AuctionYourItemsGui.Holder yourHolder) {
            if (!yourHolder.shouldReturnOnClose() || !this.module.isActive()) return;
            this.module.core().scheduler().entityLater(player, () -> {
                if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                    AuctionMainGui.open(player, this.module);
                }
            }, null, 1L);
            return;
        }

        if (holder instanceof AuctionHistoryGui.Holder historyHolder) {
            if (!historyHolder.shouldReturnOnClose() || !this.module.isActive()) return;
            this.module.core().scheduler().entityLater(player, () -> {
                if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                    AuctionYourItemsGui.open(player, this.module);
                }
            }, null, 1L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        if (!this.module.isActive()) return;
        this.module.service().deliverOfflineNotifications(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        this.module.inputs().clearPlayer(playerId);
        this.module.sellSessions().returnStagedIfPresent(player, null);
        this.module.service().evictViewState(playerId);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(@NotNull PlayerDeathEvent event) {
        Player player = event.getPlayer();
        this.module.inputs().clearPlayer(player.getUniqueId());
        ItemStack staged = this.module.sellSessions().consumeStaged(player.getUniqueId());
        if (!AuctionItemHelper.isEmpty(staged)) {
            // MONITOR so the staged item is appended after every other plugin has shaped the drop list.
            if (event.getKeepInventory()) {
                event.getItemsToKeep().add(staged);
            } else {
                event.getDrops().add(staged);
            }
        }
    }

    private static boolean isAuctionHolder(InventoryHolder holder) {
        return holder instanceof AuctionMainGui.Holder
            || holder instanceof AuctionConfirmBuyGui.Holder
            || holder instanceof AuctionConfirmSellGui.Holder
            || holder instanceof AuctionYourItemsGui.Holder
            || holder instanceof AuctionSellHopperGui.Holder
            || holder instanceof AuctionHistoryGui.Holder;
    }
}
