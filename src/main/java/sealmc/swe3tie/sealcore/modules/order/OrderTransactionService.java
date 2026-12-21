package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderData.OrderDraft;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Escrow funding for new orders and refund handling for cancelled orders.
 */
final class OrderTransactionService {

    private final OrderModule module;
    private final SealCore core;
    private final OrderService service;

    OrderTransactionService(@NotNull OrderModule module, @NotNull OrderService service) {
        this.module = module;
        this.core = module.core();
        this.service = service;
    }

    void createOrder(@NotNull Player owner, @NotNull OrderDraft draft, @NotNull Consumer<Boolean> onFinished) {
        if (!this.module.isActive()) {
            onFinished.accept(false);
            return;
        }

        UUID ownerUuid = owner.getUniqueId();
        if (!this.service.beginCreateOperation(ownerUuid)) {
            onFinished.accept(false);
            return;
        }

        boolean asyncStarted = false;
        try {
            OrderConfig cfg = this.module.orderConfig();
            if (!owner.hasPermission(cfg.command().createPermission())) {
                this.core.lang().send(owner, "core.no-permission");
                onFinished.accept(false);
                return;
            }

            int limit = this.service.resolveLimit(owner);
            int current = this.module.store().countOrdersByOwner(ownerUuid);
            if (current >= limit) {
                this.service.sendError(owner, "order.limit-reached",
                    Placeholder.unparsed("limit", Integer.toString(limit)));
                onFinished.accept(false);
                return;
            }

            Material material = draft.material();
            if (OrderCatalog.isDisallowed(material, cfg.illegalItems())) {
                this.service.sendError(owner, "order.transaction-failed");
                onFinished.accept(false);
                return;
            }

            int draftAmount = draft.amount();
            double draftPrice = draft.pricePerItem();
            Integer validAmount = this.service.validateAmount(owner, draftAmount);
            if (validAmount == null) {
                onFinished.accept(false);
                return;
            }
            Double validPrice = this.service.validatePrice(owner, draftPrice);
            if (validPrice == null) {
                onFinished.accept(false);
                return;
            }

            double totalCost = validAmount * validPrice;
            if (!Double.isFinite(totalCost) || totalCost <= 0D) {
                this.service.sendError(owner, "order.total-overflow");
                onFinished.accept(false);
                return;
            }

            CurrencyService currency = this.core.hooks().currency();
            String currencyKey = cfg.currency();
            if (currency == null || !currency.exists(currencyKey)) {
                this.service.sendError(owner, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
                onFinished.accept(false);
                return;
            }

            Map<String, Integer> enchants = OrderEnchantmentCodec.normalize(draft.enchantments());
            String orderId = UUID.randomUUID().toString();
            String ownerName = owner.getName();
            String totalFormatted = MoneyFormat.formatCompact(totalCost);
            String priceFormatted = MoneyFormat.formatCompact(validPrice);
            String itemSummary = OrderCatalog.formatItemSummary(material, enchants);
            ItemStack categorySample = new ItemStack(material);
            OrderCatalog.applyEnchantments(categorySample, enchants);
            OrderCategory category = this.module.resolveCategory(categorySample);
            String searchText = OrderCatalog.buildSearchText(material, enchants, ownerName);

            asyncStarted = true;
            currency.balance(ownerUuid, currencyKey).thenCompose(balance -> {
                if (balance < totalCost) {
                    this.core.scheduler().entity(owner, () -> {
                        this.service.endCreateOperation(ownerUuid);
                        if (owner.isOnline()) {
                            this.service.sendError(owner, "order.insufficient-funds",
                                Placeholder.unparsed("total_formatted", totalFormatted),
                                Placeholder.unparsed("total", MoneyFormat.formatStandard(totalCost)));
                        }
                        onFinished.accept(false);
                    }, () -> this.service.endCreateOperation(ownerUuid));
                    return CompletableFuture.completedFuture(null);
                }

                return currency.withdraw(ownerUuid, currencyKey, totalCost, "order:create:" + orderId)
                    .thenAccept(withdrawn -> {
                        if (!Boolean.TRUE.equals(withdrawn)) {
                            this.core.scheduler().entity(owner, () -> {
                                this.service.endCreateOperation(ownerUuid);
                                if (owner.isOnline()) {
                                    this.service.sendError(owner, "order.transaction-failed");
                                }
                                onFinished.accept(false);
                            }, () -> this.service.endCreateOperation(ownerUuid));
                            return;
                        }

                        Runnable refundAndRelease = () -> {
                            this.service.endCreateOperation(ownerUuid);
                            this.refundWithLogging(currency, ownerUuid, currencyKey, totalCost, "order:refund-create:" + orderId);
                        };

                        this.core.scheduler().entity(owner, () -> {
                            if (!this.module.isActive()) {
                                refundAndRelease.run();
                                if (owner.isOnline()) {
                                    this.service.sendError(owner, "order.transaction-failed");
                                }
                                onFinished.accept(false);
                                return;
                            }
                            if (this.module.store().countOrdersByOwner(ownerUuid) >= limit) {
                                refundAndRelease.run();
                                if (owner.isOnline()) {
                                    this.service.sendError(owner, "order.limit-reached",
                                        Placeholder.unparsed("limit", Integer.toString(limit)));
                                }
                                onFinished.accept(false);
                                return;
                            }

                            long now = System.currentTimeMillis();
                            BuyOrder order = new BuyOrder(
                                orderId,
                                ownerUuid,
                                ownerName,
                                material.name(),
                                enchants,
                                itemSummary,
                                searchText,
                                category.id(),
                                validAmount,
                                0,
                                validPrice,
                                0D,
                                now,
                                now + cfg.expireMillis()
                            );
                            this.module.store().addOrder(order);
                            this.service.endCreateOperation(ownerUuid);

                            if (draft.material() == material
                                && draft.amount() == draftAmount
                                && Double.compare(draft.pricePerItem(), draftPrice) == 0
                                && draft.enchantments().equals(enchants)) {
                                draft.reset(cfg.minPrice());
                            }

                            if (owner.isOnline()) {
                                this.core.lang().send(owner, "order.created",
                                    Placeholder.unparsed("amount", MoneyFormat.formatStandard(validAmount)),
                                    Placeholder.unparsed("item", itemSummary),
                                    Placeholder.unparsed("price_formatted", priceFormatted),
                                    Placeholder.unparsed("total_formatted", totalFormatted));
                                owner.playSound(owner.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                            }
                            onFinished.accept(true);
                        }, refundAndRelease);
                    });
            }).exceptionally(err -> {
                this.core.getLogger().log(Level.SEVERE, "Order creation failed for " + ownerUuid + " (" + orderId + ")", err);
                this.core.scheduler().entity(owner, () -> {
                    this.service.endCreateOperation(ownerUuid);
                    if (owner.isOnline()) {
                        this.service.sendError(owner, "order.transaction-failed");
                    }
                    onFinished.accept(false);
                }, () -> this.service.endCreateOperation(ownerUuid));
                return null;
            });
        } finally {
            if (!asyncStarted) {
                this.service.endCreateOperation(ownerUuid);
            }
        }
    }

    void cancelOrder(@NotNull Player owner, @NotNull String orderId, @NotNull Consumer<Boolean> onFinished) {
        if (!this.module.isActive()) {
            onFinished.accept(false);
            return;
        }
        if (!this.service.beginOrderOperation(orderId)) {
            this.service.sendError(owner, "order.order-not-found");
            onFinished.accept(false);
            return;
        }

        boolean asyncStarted = false;
        try {
            BuyOrder order = this.module.store().findById(orderId);
            if (order == null || !order.ownerUuid().equals(owner.getUniqueId())) {
                this.service.sendError(owner, "order.order-not-found");
                onFinished.accept(false);
                return;
            }
            int unclaimed = this.module.store().countUnclaimedStacks(orderId);
            if (unclaimed > 0) {
                this.service.sendError(owner, "order.cancel-claim-first",
                    Placeholder.unparsed("count", Integer.toString(unclaimed)));
                onFinished.accept(false);
                return;
            }

            CurrencyService currency = this.core.hooks().currency();
            String currencyKey = this.module.orderConfig().currency();
            double expectedRefund = order.unspentMoney();
            if (expectedRefund > 0D && (currency == null || !currency.exists(currencyKey))) {
                this.service.sendError(owner, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
                onFinished.accept(false);
                return;
            }

            UUID ownerUuid = owner.getUniqueId();
            asyncStarted = true;
            this.module.store().deleteOrderAsync(orderId).whenComplete((removed, err) -> {
                if (err != null) {
                    this.service.endOrderOperation(orderId);
                    this.core.getLogger().log(Level.SEVERE, "Failed to delete order " + orderId + " during cancel", err);
                    this.core.scheduler().entity(owner, () -> {
                        if (owner.isOnline()) this.service.sendError(owner, "order.transaction-failed");
                        onFinished.accept(false);
                    }, () -> onFinished.accept(false));
                    return;
                }
                if (removed == null) {
                    this.service.endOrderOperation(orderId);
                    this.core.scheduler().entity(owner, () -> {
                        if (owner.isOnline()) this.service.sendError(owner, "order.order-not-found");
                        onFinished.accept(false);
                    }, () -> onFinished.accept(false));
                    return;
                }

                double refund = removed.unspentMoney();
                if (refund > 0D && currency != null) {
                    this.refundWithLogging(currency, ownerUuid, currencyKey, refund, "order:cancel-refund:" + orderId);
                }

                this.service.endOrderOperation(orderId);
                this.core.scheduler().entity(owner, () -> {
                    if (owner.isOnline()) {
                        if (refund > 0D) {
                            this.core.lang().send(owner, "order.cancelled-refunded",
                                Placeholder.unparsed("item", removed.itemDisplayName()),
                                Placeholder.unparsed("refund_formatted", MoneyFormat.formatCompact(refund)));
                        } else {
                            this.core.lang().send(owner, "order.cancelled",
                                Placeholder.unparsed("item", removed.itemDisplayName()));
                        }
                        owner.playSound(owner.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.0f);
                    }
                    onFinished.accept(true);
                }, () -> onFinished.accept(true));
            });
        } finally {
            if (!asyncStarted) {
                this.service.endOrderOperation(orderId);
            }
        }
    }

    private void refundWithLogging(
        @NotNull CurrencyService currency,
        @NotNull UUID ownerUuid,
        @NotNull String currencyKey,
        double amount,
        @NotNull String reason
    ) {
        currency.deposit(ownerUuid, currencyKey, amount, reason).whenComplete((ok, err) -> {
            if (err != null || !Boolean.TRUE.equals(ok)) {
                this.core.getLogger().log(
                    Level.SEVERE,
                    "CRITICAL: Failed to deposit " + amount + " (" + currencyKey + ") to " + ownerUuid + " for " + reason,
                    err
                );
            }
        });
    }
}
