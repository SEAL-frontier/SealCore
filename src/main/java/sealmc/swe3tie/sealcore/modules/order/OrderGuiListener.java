package sealmc.swe3tie.sealcore.modules.order;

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

/**
 * Routes inventory click, drag, and close events across all 9 {@code order} GUIs.
 */
public final class OrderGuiListener implements Listener {

    private final OrderModule module;

    public OrderGuiListener(@NotNull OrderModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!isOrderHolder(holder)) return;

        // Free-placement delivery GUI
        if (holder instanceof OrderDeliverGui.Holder) {
            if (!this.module.isActive()) {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);
        if (!this.module.isActive()) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= top.getSize()) return;

        if (holder instanceof OrderMainGui.Holder mainHolder) {
            OrderMainGui.handleClick(mainHolder, rawSlot, event.isRightClick(), this.module);
        } else if (holder instanceof OrderYourOrdersGui.Holder yourHolder) {
            OrderYourOrdersGui.handleClick(yourHolder, rawSlot, this.module);
        } else if (holder instanceof OrderNewGui.Holder newHolder) {
            OrderNewGui.handleClick(newHolder, rawSlot, this.module);
        } else if (holder instanceof OrderPickItemGui.Holder pickItemHolder) {
            OrderPickItemGui.handleClick(pickItemHolder, rawSlot, event.isRightClick(), this.module);
        } else if (holder instanceof OrderPickEnchantGui.Holder pickEnchantHolder) {
            OrderPickEnchantGui.handleClick(pickEnchantHolder, rawSlot, this.module);
        } else if (holder instanceof OrderEditGui.Holder editHolder) {
            OrderEditGui.handleClick(editHolder, rawSlot, this.module);
        } else if (holder instanceof OrderCancelConfirmGui.Holder cancelHolder) {
            OrderCancelConfirmGui.handleClick(cancelHolder, rawSlot, this.module);
        } else if (holder instanceof OrderClaimGui.Holder claimHolder) {
            OrderClaimGui.handleClick(claimHolder, rawSlot, event.getClick(), this.module);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!isOrderHolder(holder)) return;

        if (holder instanceof OrderDeliverGui.Holder) {
            if (!this.module.isActive()) {
                event.setCancelled(true);
            }
            return;
        }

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
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!isOrderHolder(holder)) return;

        if (holder instanceof OrderDeliverGui.Holder deliverHolder) {
            if (deliverHolder.markProcessed()) {
                this.module.service().processDelivery(player, deliverHolder.orderId(), top);
            }
            this.reopenLater(player, () -> OrderMainGui.open(player, this.module));
            return;
        }

        if (holder instanceof OrderYourOrdersGui.Holder yourHolder) {
            if (yourHolder.shouldReturnOnClose()) {
                this.reopenLater(player, () -> OrderMainGui.open(player, this.module));
            }
            return;
        }
        if (holder instanceof OrderNewGui.Holder newHolder) {
            if (newHolder.shouldReturnOnClose()) {
                this.reopenLater(player, () -> OrderYourOrdersGui.open(player, this.module));
            }
            return;
        }
        if (holder instanceof OrderPickItemGui.Holder pickItemHolder) {
            if (pickItemHolder.shouldReturnOnClose()) {
                this.reopenLater(player, () -> OrderNewGui.open(player, this.module));
            }
            return;
        }
        if (holder instanceof OrderPickEnchantGui.Holder pickEnchantHolder) {
            if (pickEnchantHolder.shouldReturnOnClose()) {
                this.reopenLater(player, () -> OrderPickItemGui.open(player, this.module));
            }
            return;
        }
        if (holder instanceof OrderEditGui.Holder editHolder) {
            if (editHolder.shouldReturnOnClose()) {
                this.reopenLater(player, () -> OrderYourOrdersGui.open(player, this.module));
            }
            return;
        }
        if (holder instanceof OrderCancelConfirmGui.Holder cancelHolder) {
            if (cancelHolder.shouldReturnOnClose()) {
                this.reopenLater(player, () -> OrderEditGui.open(player, cancelHolder.orderId(), this.module));
            }
            return;
        }
        if (holder instanceof OrderClaimGui.Holder claimHolder) {
            if (claimHolder.shouldReturnOnClose()) {
                this.reopenLater(player, () -> {
                    if (this.module.store().findById(claimHolder.orderId()) != null) {
                        OrderEditGui.open(player, claimHolder.orderId(), this.module);
                    } else {
                        OrderYourOrdersGui.open(player, this.module);
                    }
                });
            }
        }
    }

    private void reopenLater(@NotNull Player player, @NotNull Runnable action) {
        if (!this.module.isActive()) return;
        this.module.core().scheduler().entityLater(player, () -> {
            if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                action.run();
            }
        }, null, 1L);
    }

    private static boolean isOrderHolder(InventoryHolder holder) {
        return holder instanceof OrderMainGui.Holder
            || holder instanceof OrderDeliverGui.Holder
            || holder instanceof OrderYourOrdersGui.Holder
            || holder instanceof OrderNewGui.Holder
            || holder instanceof OrderPickItemGui.Holder
            || holder instanceof OrderPickEnchantGui.Holder
            || holder instanceof OrderEditGui.Holder
            || holder instanceof OrderCancelConfirmGui.Holder
            || holder instanceof OrderClaimGui.Holder;
    }
}
