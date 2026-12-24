package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderData.DeliveredStack;
import sealmc.swe3tie.sealcore.modules.order.OrderData.OfflineDeliveryNotification;
import sealmc.swe3tie.sealcore.modules.order.OrderItemMatcher.DeliveryExtraction;
import sealmc.swe3tie.sealcore.modules.stats.StatsModule;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Delivery processing, payouts, claimed-stack movement, and offline delivery notifications.
 */
final class OrderLifecycleService {

    private final OrderModule module;
    private final SealCore core;
    private final OrderService service;

    OrderLifecycleService(@NotNull OrderModule module, @NotNull OrderService service) {
        this.module = module;
        this.core = module.core();
        this.service = service;
    }

    void processDelivery(@NotNull Player deliverer, @NotNull String orderId, @NotNull Inventory deliverInv) {
        this.processDelivery(deliverer, orderId, deliverInv, null);
    }

    void processDelivery(
        @NotNull Player deliverer,
        @NotNull String orderId,
        @NotNull Inventory deliverInv,
        @Nullable Consumer<List<ItemStack>> returnOverride
    ) {
        List<ItemStack> allContents = new ArrayList<>();
        for (int i = 0; i < deliverInv.getSize(); i++) {
            ItemStack stack = deliverInv.getItem(i);
            if (stack != null && stack.getType() != Material.AIR && stack.getAmount() > 0) {
                allContents.add(stack.clone());
            }
        }

        if (!this.module.isActive()) {
            deliverInv.clear();
            this.deliverReturns(deliverer, allContents, returnOverride);
            return;
        }

        if (!this.service.beginOrderOperation(orderId)) {
            deliverInv.clear();
            this.deliverReturns(deliverer, allContents, returnOverride);
            if (deliverer.isOnline()) {
                this.service.sendError(deliverer, "order.order-not-found");
            }
            return;
        }

        boolean asyncStarted = false;
        try {
            BuyOrder order = this.module.store().findById(orderId);
            long now = System.currentTimeMillis();
            if (order == null) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) this.service.sendError(deliverer, "order.order-not-found");
                return;
            }
            if (order.ownerUuid().equals(deliverer.getUniqueId())) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) this.service.sendError(deliverer, "order.deliver-self");
                return;
            }
            if (order.isFulfilled()) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) this.service.sendError(deliverer, "order.order-fulfilled");
                return;
            }
            if (order.isExpired(now)) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) this.service.sendError(deliverer, "order.order-expired");
                return;
            }

            CurrencyService currency = this.core.hooks().currency();
            String currencyKey = this.module.orderConfig().currency();
            if (currency == null || !currency.exists(currencyKey)) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) {
                    this.service.sendError(deliverer, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
                }
                return;
            }

            Material targetMaterial = OrderCatalog.parseMaterial(order.materialName());
            if (targetMaterial == null) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                this.core.getLogger().warning("Order " + order.id() + " references invalid material: " + order.materialName());
                if (deliverer.isOnline()) this.service.sendError(deliverer, "order.transaction-failed");
                return;
            }

            DeliveryExtraction extraction = OrderItemMatcher.extractFromInventory(
                deliverInv, targetMaterial, order.enchantments(), order.remainingAmount()
            );

            if (extraction.acceptedCount() <= 0) {
                deliverInv.clear();
                boolean overflowed = this.deliverReturns(deliverer, extraction.returnedItems(), returnOverride);
                if (deliverer.isOnline()) {
                    if (!extraction.returnedItems().isEmpty()) {
                        this.service.sendError(deliverer, "order.no-valid-items");
                    }
                    if (overflowed) {
                        this.core.lang().send(deliverer, "order.inventory-full-dropped");
                    }
                }
                return;
            }

            // Serialize accepted stacks BEFORE clearing the delivery inventory.
            List<DeliveredStack> newStacks = new ArrayList<>(extraction.acceptedStacks().size());
            try {
                for (ItemStack accepted : extraction.acceptedStacks()) {
                    newStacks.add(new DeliveredStack(
                        UUID.randomUUID().toString(),
                        order.id(),
                        accepted.serializeAsBytes(),
                        accepted.getAmount(),
                        now
                    ));
                }
            } catch (Exception e) {
                this.core.getLogger().log(Level.SEVERE, "Failed to serialize delivered items for order " + order.id(), e);
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) this.service.sendError(deliverer, "order.transaction-failed");
                return;
            }

            deliverInv.clear();
            boolean overflowed = this.deliverReturns(deliverer, extraction.returnedItems(), returnOverride);

            int deliveredCount = extraction.acceptedCount();
            double payout = Math.min(order.unspentMoney(), deliveredCount * order.pricePerItem());
            if (!Double.isFinite(payout) || payout < 0D) {
                payout = 0D;
            }
            BuyOrder updated = order.withDelivery(deliveredCount, payout);

            Player ownerOnline = Bukkit.getPlayer(order.ownerUuid());
            OfflineDeliveryNotification offlineNotify = (ownerOnline != null && ownerOnline.isOnline())
                ? null
                : new OfflineDeliveryNotification(0L, order.ownerUuid(), deliverer.getName(), order.itemDisplayName(), deliveredCount, payout, now);

            final double finalPayout = payout;
            final boolean hadReturns = !extraction.returnedItems().isEmpty();
            final String paidFormatted = MoneyFormat.formatCompact(finalPayout);
            final String amountFormatted = MoneyFormat.formatStandard(deliveredCount);

            Location fallbackLocation = deliverer.getLocation().clone();
            asyncStarted = true;
            this.module.store().recordDelivery(order, updated, newStacks, offlineNotify)
                .whenComplete((ignored, err) -> {
                    if (err != null) {
                        this.service.endOrderOperation(orderId);
                        this.core.getLogger().log(Level.SEVERE, "Failed to persist delivery for order " + orderId, err);
                        if (returnOverride != null) {
                            returnOverride.accept(extraction.acceptedStacks());
                            this.core.scheduler().entity(deliverer, () -> {
                                if (deliverer.isOnline()) {
                                    this.service.sendError(deliverer, "order.transaction-failed");
                                }
                            });
                        } else {
                            Runnable dropAtFallback = () -> {
                                World world = fallbackLocation.getWorld();
                                if (world == null || Bukkit.getWorld(world.getUID()) == null) return;
                                Location dropLocation = fallbackLocation.clone();
                                this.core.scheduler().at(dropLocation, () -> {
                                    World dropWorld = dropLocation.getWorld();
                                    if (dropWorld == null) return;
                                    for (ItemStack item : extraction.acceptedStacks()) {
                                        if (item == null || item.getType().isAir() || item.getAmount() <= 0) continue;
                                        dropWorld.dropItemNaturally(dropLocation, item.clone());
                                    }
                                });
                            };
                            SealTask task = this.core.scheduler().entity(deliverer, () -> {
                                this.deliverReturns(deliverer, extraction.acceptedStacks(), null);
                                if (deliverer.isOnline()) {
                                    this.service.sendError(deliverer, "order.transaction-failed");
                                }
                            }, dropAtFallback);
                            if (task == SealTask.NONE) {
                                dropAtFallback.run();
                            }
                        }
                        return;
                    }

                    if (finalPayout > 0D) {
                        currency.deposit(deliverer.getUniqueId(), currencyKey, finalPayout, "order:deliver:" + order.id())
                            .whenComplete((deposited, payErr) -> {
                                if (payErr != null || !Boolean.TRUE.equals(deposited)) {
                                    this.core.getLogger().log(
                                        Level.SEVERE,
                                        "CRITICAL: Order delivery " + order.id() + " persisted but payout of " + finalPayout
                                            + " to " + deliverer.getUniqueId() + " failed!",
                                        payErr
                                    );
                                } else if ("money".equalsIgnoreCase(currencyKey)) {
                                    StatsModule.recordSold(this.core, deliverer.getUniqueId(), deliverer.getName(), finalPayout);
                                }
                            });
                    }

                    this.service.endOrderOperation(orderId);

                    this.core.scheduler().entity(deliverer, () -> {
                        if (!deliverer.isOnline()) return;
                        this.core.lang().send(deliverer, "order.delivered",
                            Placeholder.unparsed("amount", amountFormatted),
                            Placeholder.unparsed("item", order.itemDisplayName()),
                            Placeholder.unparsed("owner", order.ownerName()),
                            Placeholder.unparsed("paid_formatted", paidFormatted));
                        if (hadReturns) {
                            this.core.lang().send(deliverer, "order.excess-returned");
                        }
                        if (overflowed) {
                            this.core.lang().send(deliverer, "order.inventory-full-dropped");
                        }
                        deliverer.playSound(deliverer.getLocation(), Sound.ENTITY_MINECART_RIDING, 0.7f, 1.1f);
                    });

                    if (ownerOnline != null && ownerOnline.isOnline()) {
                        this.core.scheduler().entity(ownerOnline, () -> {
                            if (!ownerOnline.isOnline()) return;
                            this.core.lang().send(ownerOnline, "order.received-delivery",
                                Placeholder.unparsed("deliverer", deliverer.getName()),
                                Placeholder.unparsed("amount", amountFormatted),
                                Placeholder.unparsed("item", order.itemDisplayName()),
                                Placeholder.unparsed("paid_formatted", paidFormatted));
                            ownerOnline.playSound(ownerOnline.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                        });
                    }
                });
        } finally {
            if (!asyncStarted) {
                this.service.endOrderOperation(orderId);
            }
        }
    }

    private boolean deliverReturns(
        @NotNull Player player,
        @NotNull List<ItemStack> items,
        @Nullable Consumer<List<ItemStack>> returnOverride
    ) {
        if (items.isEmpty()) return false;
        if (returnOverride != null) {
            returnOverride.accept(items);
            return false;
        }
        return OrderService.returnAll(player, items);
    }

    /**
     * Moves a delivered stack into the player's inventory if space permits (leaving any remainder in the order).
     *
     * @return the updated {@link ItemStack} remaining in the slot, or {@code null} if the slot is now empty
     */
    @Nullable
    ItemStack claimToInventory(@NotNull Player owner, @NotNull String orderId, @NotNull String deliveryId) {
        if (!this.module.isActive()) return null;
        BuyOrder order = this.module.store().findById(orderId);
        if (order == null || !order.ownerUuid().equals(owner.getUniqueId())) return null;

        DeliveredStack stack = this.module.store().findDelivery(orderId, deliveryId);
        if (stack == null) return null;

        ItemStack item = ItemStack.deserializeBytes(stack.itemBytes());
        Map<Integer, ItemStack> overflow = owner.getInventory().addItem(item);
        if (overflow.isEmpty()) {
            this.module.store().removeDelivery(orderId, deliveryId);
            owner.playSound(owner.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.2f);
            this.autoDeleteIfFulfilledAndEmpty(owner, orderId);
            return null;
        }

        ItemStack leftover = overflow.values().iterator().next();
        if (leftover.getAmount() == stack.amount()) {
            this.service.sendError(owner, "order.inventory-full");
            return item;
        }

        DeliveredStack updated = new DeliveredStack(stack.id(), stack.orderId(), leftover.serializeAsBytes(), leftover.getAmount(), stack.deliveredAt());
        this.module.store().replaceDelivery(orderId, stack, updated);
        owner.playSound(owner.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.0f);
        return leftover;
    }

    /**
     * Drops 1 item from a delivered stack at the player's feet.
     *
     * @return the updated {@link ItemStack} remaining in the slot, or {@code null} if the slot is now empty
     */
    @Nullable
    ItemStack dropOne(@NotNull Player owner, @NotNull String orderId, @NotNull String deliveryId) {
        if (!this.module.isActive()) return null;
        BuyOrder order = this.module.store().findById(orderId);
        if (order == null || !order.ownerUuid().equals(owner.getUniqueId())) return null;

        DeliveredStack stack = this.module.store().findDelivery(orderId, deliveryId);
        if (stack == null) return null;

        ItemStack item = ItemStack.deserializeBytes(stack.itemBytes());
        ItemStack one = item.clone();
        one.setAmount(1);
        owner.getWorld().dropItemNaturally(owner.getLocation(), one);
        owner.playSound(owner.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.5f, 0.8f);

        int remaining = item.getAmount() - 1;
        if (remaining <= 0) {
            this.module.store().removeDelivery(orderId, deliveryId);
            this.autoDeleteIfFulfilledAndEmpty(owner, orderId);
            return null;
        }

        item.setAmount(remaining);
        DeliveredStack updated = new DeliveredStack(stack.id(), stack.orderId(), item.serializeAsBytes(), remaining, stack.deliveredAt());
        this.module.store().replaceDelivery(orderId, stack, updated);
        return item;
    }

    /**
     * Drops the full delivered stack at the player's feet.
     */
    boolean dropStack(@NotNull Player owner, @NotNull String orderId, @NotNull String deliveryId) {
        if (!this.module.isActive()) return false;
        BuyOrder order = this.module.store().findById(orderId);
        if (order == null || !order.ownerUuid().equals(owner.getUniqueId())) return false;

        DeliveredStack removed = this.module.store().removeDelivery(orderId, deliveryId);
        if (removed == null) return false;

        ItemStack item = ItemStack.deserializeBytes(removed.itemBytes());
        owner.getWorld().dropItemNaturally(owner.getLocation(), item);
        owner.playSound(owner.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 0.7f);
        this.autoDeleteIfFulfilledAndEmpty(owner, orderId);
        return true;
    }

    int dropPage(@NotNull Player owner, @NotNull String orderId, @NotNull List<String> deliveryIds) {
        if (!this.module.isActive() || deliveryIds.isEmpty()) return 0;
        BuyOrder order = this.module.store().findById(orderId);
        if (order == null || !order.ownerUuid().equals(owner.getUniqueId())) return 0;

        int dropped = 0;
        Location loc = owner.getLocation();
        for (String id : deliveryIds) {
            DeliveredStack removed = this.module.store().removeDelivery(orderId, id);
            if (removed == null) continue;
            owner.getWorld().dropItemNaturally(loc, ItemStack.deserializeBytes(removed.itemBytes()));
            dropped++;
        }
        if (dropped > 0) {
            owner.playSound(loc, Sound.ENTITY_ITEM_PICKUP, 0.7f, 0.7f);
            this.autoDeleteIfFulfilledAndEmpty(owner, orderId);
        }
        return dropped;
    }

    private void autoDeleteIfFulfilledAndEmpty(@NotNull Player owner, @NotNull String orderId) {
        BuyOrder order = this.module.store().findById(orderId);
        if (order == null || !order.isFulfilled()) return;
        if (this.module.store().countUnclaimedStacks(orderId) > 0) return;

        BuyOrder deleted = this.module.store().deleteOrder(orderId);
        if (deleted != null && owner.isOnline()) {
            this.core.lang().send(owner, "order.order-completed-deleted");
        }
    }

    void deliverOfflineNotifications(@NotNull Player player) {
        UUID playerId = player.getUniqueId();
        this.module.store().loadOfflineNotifications(playerId).thenAccept(list -> {
            if (list.isEmpty()) return;
            long maxId = list.getLast().id();
            this.core.scheduler().entityLater(player, () -> {
                if (!this.module.isActive() || !player.isOnline()) return;
                this.module.store().deleteNotificationsUpTo(playerId, maxId);
                for (OfflineDeliveryNotification n : list) {
                    this.core.lang().send(player, "order.offline-delivery",
                        Placeholder.unparsed("deliverer", n.delivererName()),
                        Placeholder.unparsed("amount", MoneyFormat.formatStandard(n.amount())),
                        Placeholder.unparsed("item", n.itemLabel()),
                        Placeholder.unparsed("paid_formatted", MoneyFormat.formatCompact(n.paid())));
                }
            }, null, 20L);
        });
    }
}
