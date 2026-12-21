package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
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
import sealmc.swe3tie.sealcore.core.permission.PermissionLimitResolver;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;
import sealmc.swe3tie.sealcore.core.ui.Pagination;
import sealmc.swe3tie.sealcore.core.util.InventoryUtil;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderData.DeliveredStack;
import sealmc.swe3tie.sealcore.modules.order.OrderData.OfflineDeliveryNotification;
import sealmc.swe3tie.sealcore.modules.order.OrderData.OrderDraft;
import sealmc.swe3tie.sealcore.modules.order.OrderItemMatcher.DeliveryExtraction;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Core business logic for {@code order}: slot limits, escrow creation, concurrency-safe deliveries
 * and cancellations, claiming/dropping delivered stacks, filtering/sorting, and per-player view state.
 */
public final class OrderService {

    public static final class ViewState {
        private int page = 1;
        private OrderSort sort = OrderSort.NEWEST;
        private OrderCategory filter = OrderCategory.ALL;
        private String searchQuery = "";

        public int page() {
            return this.page;
        }

        public void setPage(int page) {
            this.page = Math.max(1, page);
        }

        @NotNull
        public OrderSort sort() {
            return this.sort;
        }

        public void setSort(@NotNull OrderSort sort) {
            this.sort = sort;
        }

        @NotNull
        public OrderCategory filter() {
            return this.filter;
        }

        public void setFilter(@NotNull OrderCategory filter) {
            this.filter = filter;
        }

        @NotNull
        public String searchQuery() {
            return this.searchQuery;
        }

        public void setSearchQuery(@Nullable String searchQuery) {
            this.searchQuery = searchQuery == null ? "" : searchQuery.trim();
        }
    }

    public static final class PickItemState {
        private int page = 1;
        private OrderItemSort sort = OrderItemSort.DEFAULT;
        private OrderCategory filter = OrderCategory.ALL;
        private String searchQuery = "";

        public int page() {
            return this.page;
        }

        public void setPage(int page) {
            this.page = Math.max(1, page);
        }

        @NotNull
        public OrderItemSort sort() {
            return this.sort;
        }

        public void setSort(@NotNull OrderItemSort sort) {
            this.sort = sort;
        }

        @NotNull
        public OrderCategory filter() {
            return this.filter;
        }

        public void setFilter(@NotNull OrderCategory filter) {
            this.filter = filter;
        }

        @NotNull
        public String searchQuery() {
            return this.searchQuery;
        }

        public void setSearchQuery(@Nullable String searchQuery) {
            this.searchQuery = searchQuery == null ? "" : searchQuery.trim();
        }
    }

    private final OrderModule module;
    private final SealCore core;
    private final Set<String> inFlightOrderIds = ConcurrentHashMap.newKeySet();
    private final Set<UUID> inFlightCreateOrder = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, ViewState> viewStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, PickItemState> pickItemStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, OrderDraft> drafts = new ConcurrentHashMap<>();

    public OrderService(@NotNull OrderModule module) {
        this.module = module;
        this.core = module.core();
    }

    @NotNull
    public ViewState viewState(@NotNull UUID playerId) {
        return this.viewStates.computeIfAbsent(playerId, ignored -> new ViewState());
    }

    @NotNull
    public PickItemState pickItemState(@NotNull UUID playerId) {
        return this.pickItemStates.computeIfAbsent(playerId, ignored -> new PickItemState());
    }

    @NotNull
    public OrderDraft draft(@NotNull UUID playerId) {
        return this.drafts.computeIfAbsent(playerId, ignored -> {
            OrderDraft draft = new OrderDraft();
            draft.setPricePerItem(this.module.orderConfig().minPrice());
            return draft;
        });
    }

    public void evictPlayerState(@NotNull UUID playerId) {
        this.viewStates.remove(playerId);
        this.pickItemStates.remove(playerId);
        this.drafts.remove(playerId);
    }

    public void clearAllRuntimeState() {
        this.inFlightOrderIds.clear();
        this.inFlightCreateOrder.clear();
        this.viewStates.clear();
        this.pickItemStates.clear();
        this.drafts.clear();
    }

    public int resolveLimit(@NotNull Player player) {
        OrderConfig cfg = this.module.orderConfig();
        return PermissionLimitResolver.resolve(
            cfg.defaultLimit(),
            cfg.maxLimit(),
            player::hasPermission,
            OrderConfig.LIMIT_PERMISSION_PREFIX
        );
    }

    @NotNull
    public List<BuyOrder> activePublicOrders(
        @NotNull OrderCategory filter,
        @NotNull OrderSort sort,
        @Nullable String searchQuery,
        long nowMillis
    ) {
        return filterAndSort(this.module.store().allOrders(), filter, sort, searchQuery, nowMillis);
    }

    @NotNull
    public static List<BuyOrder> filterAndSort(
        @NotNull List<BuyOrder> all,
        @NotNull OrderCategory filter,
        @NotNull OrderSort sort,
        @Nullable String searchQuery,
        long nowMillis
    ) {
        String normalizedQuery = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        return all.stream()
            .filter(order -> order.isActivePublic(nowMillis))
            .filter(order -> filter.matches(order.categoryId()))
            .filter(order -> normalizedQuery.isEmpty() || order.searchText().contains(normalizedQuery))
            .sorted(sort.comparator())
            .toList();
    }

    public static int totalPages(int totalItems, int pageSize) {
        return Pagination.totalPages(totalItems, pageSize);
    }

    @NotNull
    public static <T> List<T> pageSlice(@NotNull List<T> items, int page, int pageSize) {
        return Pagination.pageSlice(items, page, pageSize);
    }

    /**
     * Parses a positive integer amount supporting {@code k} and {@code m} suffixes (via {@link MoneyFormat}).
     * Rejects fractional results, zero, negative numbers, and overflow beyond {@link Integer#MAX_VALUE}.
     */
    @Nullable
    public static Integer parsePositiveIntAmount(@Nullable String raw) {
        Double parsed = MoneyFormat.parsePositiveAmount(raw);
        if (parsed == null || !Double.isFinite(parsed) || parsed < 1D || parsed > Integer.MAX_VALUE) {
            return null;
        }
        double rounded = Math.rint(parsed);
        if (Math.abs(parsed - rounded) > 1e-6D) {
            return null;
        }
        return (int) rounded;
    }

    @Nullable
    public Integer validateAmount(@NotNull Player player, @Nullable Integer amount) {
        OrderConfig cfg = this.module.orderConfig();
        if (amount == null || amount < 1) {
            this.sendError(player, "order.amount-invalid");
            return null;
        }
        if (amount < cfg.minAmount() || amount > cfg.maxAmount()) {
            this.sendError(player, "order.amount-out-of-range",
                Placeholder.unparsed("min", MoneyFormat.formatStandard(cfg.minAmount())),
                Placeholder.unparsed("max", MoneyFormat.formatStandard(cfg.maxAmount())));
            return null;
        }
        return amount;
    }

    @Nullable
    public Double validatePrice(@NotNull Player player, @Nullable Double price) {
        OrderConfig cfg = this.module.orderConfig();
        if (price == null || !Double.isFinite(price) || price <= 0D) {
            this.sendError(player, "order.price-invalid");
            return null;
        }
        if (price < cfg.minPrice() || price > cfg.maxPrice()) {
            this.sendError(player, "order.price-out-of-range",
                Placeholder.unparsed("min", MoneyFormat.formatCompact(cfg.minPrice())),
                Placeholder.unparsed("max", MoneyFormat.formatCompact(cfg.maxPrice())));
            return null;
        }
        return price;
    }

    public void createOrder(@NotNull Player owner, @NotNull OrderDraft draft, @NotNull Consumer<Boolean> onFinished) {
        if (!this.module.isActive()) {
            onFinished.accept(false);
            return;
        }

        UUID ownerUuid = owner.getUniqueId();
        if (!this.inFlightCreateOrder.add(ownerUuid)) {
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

            int limit = this.resolveLimit(owner);
            int current = this.module.store().countOrdersByOwner(ownerUuid);
            if (current >= limit) {
                this.sendError(owner, "order.limit-reached",
                    Placeholder.unparsed("limit", Integer.toString(limit)));
                onFinished.accept(false);
                return;
            }

            Material material = draft.material();
            if (OrderCatalog.isDisallowed(material, cfg.illegalItems())) {
                this.sendError(owner, "order.transaction-failed");
                onFinished.accept(false);
                return;
            }

            int draftAmount = draft.amount();
            double draftPrice = draft.pricePerItem();
            Integer validAmount = this.validateAmount(owner, draftAmount);
            if (validAmount == null) {
                onFinished.accept(false);
                return;
            }
            Double validPrice = this.validatePrice(owner, draftPrice);
            if (validPrice == null) {
                onFinished.accept(false);
                return;
            }

            double totalCost = validAmount * validPrice;
            if (!Double.isFinite(totalCost) || totalCost <= 0D) {
                this.sendError(owner, "order.total-overflow");
                onFinished.accept(false);
                return;
            }

            CurrencyService currency = this.core.hooks().currency();
            String currencyKey = cfg.currency();
            if (currency == null || !currency.exists(currencyKey)) {
                this.sendError(owner, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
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
                        this.inFlightCreateOrder.remove(ownerUuid);
                        if (owner.isOnline()) {
                            this.sendError(owner, "order.insufficient-funds",
                                Placeholder.unparsed("total_formatted", totalFormatted),
                                Placeholder.unparsed("total", MoneyFormat.formatStandard(totalCost)));
                        }
                        onFinished.accept(false);
                    }, () -> this.inFlightCreateOrder.remove(ownerUuid));
                    return CompletableFuture.completedFuture(null);
                }

                return currency.withdraw(ownerUuid, currencyKey, totalCost, "order:create:" + orderId)
                    .thenAccept(withdrawn -> {
                        if (!Boolean.TRUE.equals(withdrawn)) {
                            this.core.scheduler().entity(owner, () -> {
                                this.inFlightCreateOrder.remove(ownerUuid);
                                if (owner.isOnline()) {
                                    this.sendError(owner, "order.transaction-failed");
                                }
                                onFinished.accept(false);
                            }, () -> this.inFlightCreateOrder.remove(ownerUuid));
                            return;
                        }

                        Runnable refundAndRelease = () -> {
                            this.inFlightCreateOrder.remove(ownerUuid);
                            this.refundWithLogging(currency, ownerUuid, currencyKey, totalCost, "order:refund-create:" + orderId);
                        };

                        this.core.scheduler().entity(owner, () -> {
                            if (!this.module.isActive()) {
                                refundAndRelease.run();
                                if (owner.isOnline()) {
                                    this.sendError(owner, "order.transaction-failed");
                                }
                                onFinished.accept(false);
                                return;
                            }
                            if (this.module.store().countOrdersByOwner(ownerUuid) >= limit) {
                                refundAndRelease.run();
                                if (owner.isOnline()) {
                                    this.sendError(owner, "order.limit-reached",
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
                            this.inFlightCreateOrder.remove(ownerUuid);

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
                    this.inFlightCreateOrder.remove(ownerUuid);
                    if (owner.isOnline()) {
                        this.sendError(owner, "order.transaction-failed");
                    }
                    onFinished.accept(false);
                }, () -> this.inFlightCreateOrder.remove(ownerUuid));
                return null;
            });
        } finally {
            if (!asyncStarted) {
                this.inFlightCreateOrder.remove(ownerUuid);
            }
        }
    }

    public void processDelivery(@NotNull Player deliverer, @NotNull String orderId, @NotNull Inventory deliverInv) {
        this.processDelivery(deliverer, orderId, deliverInv, null);
    }

    public void processDelivery(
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

        if (!this.inFlightOrderIds.add(orderId)) {
            deliverInv.clear();
            this.deliverReturns(deliverer, allContents, returnOverride);
            if (deliverer.isOnline()) {
                this.sendError(deliverer, "order.order-not-found");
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
                if (deliverer.isOnline()) this.sendError(deliverer, "order.order-not-found");
                return;
            }
            if (order.ownerUuid().equals(deliverer.getUniqueId())) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) this.sendError(deliverer, "order.deliver-self");
                return;
            }
            if (order.isFulfilled()) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) this.sendError(deliverer, "order.order-fulfilled");
                return;
            }
            if (order.isExpired(now)) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) this.sendError(deliverer, "order.order-expired");
                return;
            }

            CurrencyService currency = this.core.hooks().currency();
            String currencyKey = this.module.orderConfig().currency();
            if (currency == null || !currency.exists(currencyKey)) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                if (deliverer.isOnline()) {
                    this.sendError(deliverer, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
                }
                return;
            }

            Material targetMaterial = OrderCatalog.parseMaterial(order.materialName());
            if (targetMaterial == null) {
                deliverInv.clear();
                this.deliverReturns(deliverer, allContents, returnOverride);
                this.core.getLogger().warning("Order " + order.id() + " references invalid material: " + order.materialName());
                if (deliverer.isOnline()) this.sendError(deliverer, "order.transaction-failed");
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
                        this.sendError(deliverer, "order.no-valid-items");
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
                if (deliverer.isOnline()) this.sendError(deliverer, "order.transaction-failed");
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
                        this.inFlightOrderIds.remove(orderId);
                        this.core.getLogger().log(Level.SEVERE, "Failed to persist delivery for order " + orderId, err);
                        if (returnOverride != null) {
                            returnOverride.accept(extraction.acceptedStacks());
                            this.core.scheduler().entity(deliverer, () -> {
                                if (deliverer.isOnline()) {
                                    this.sendError(deliverer, "order.transaction-failed");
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
                                    this.sendError(deliverer, "order.transaction-failed");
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
                                }
                            });
                    }

                    this.inFlightOrderIds.remove(orderId);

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
                this.inFlightOrderIds.remove(orderId);
            }
        }
    }

    public void cancelOrder(@NotNull Player owner, @NotNull String orderId, @NotNull Consumer<Boolean> onFinished) {
        if (!this.module.isActive()) {
            onFinished.accept(false);
            return;
        }
        if (!this.inFlightOrderIds.add(orderId)) {
            this.sendError(owner, "order.order-not-found");
            onFinished.accept(false);
            return;
        }

        boolean asyncStarted = false;
        try {
            BuyOrder order = this.module.store().findById(orderId);
            if (order == null || !order.ownerUuid().equals(owner.getUniqueId())) {
                this.sendError(owner, "order.order-not-found");
                onFinished.accept(false);
                return;
            }
            int unclaimed = this.module.store().countUnclaimedStacks(orderId);
            if (unclaimed > 0) {
                this.sendError(owner, "order.cancel-claim-first",
                    Placeholder.unparsed("count", Integer.toString(unclaimed)));
                onFinished.accept(false);
                return;
            }

            CurrencyService currency = this.core.hooks().currency();
            String currencyKey = this.module.orderConfig().currency();
            double expectedRefund = order.unspentMoney();
            if (expectedRefund > 0D && (currency == null || !currency.exists(currencyKey))) {
                this.sendError(owner, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
                onFinished.accept(false);
                return;
            }

            UUID ownerUuid = owner.getUniqueId();
            asyncStarted = true;
            this.module.store().deleteOrderAsync(orderId).whenComplete((removed, err) -> {
                if (err != null) {
                    this.inFlightOrderIds.remove(orderId);
                    this.core.getLogger().log(Level.SEVERE, "Failed to delete order " + orderId + " during cancel", err);
                    this.core.scheduler().entity(owner, () -> {
                        if (owner.isOnline()) this.sendError(owner, "order.transaction-failed");
                        onFinished.accept(false);
                    }, () -> onFinished.accept(false));
                    return;
                }
                if (removed == null) {
                    this.inFlightOrderIds.remove(orderId);
                    this.core.scheduler().entity(owner, () -> {
                        if (owner.isOnline()) this.sendError(owner, "order.order-not-found");
                        onFinished.accept(false);
                    }, () -> onFinished.accept(false));
                    return;
                }

                double refund = removed.unspentMoney();
                if (refund > 0D && currency != null) {
                    this.refundWithLogging(currency, ownerUuid, currencyKey, refund, "order:cancel-refund:" + orderId);
                }

                this.inFlightOrderIds.remove(orderId);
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
                this.inFlightOrderIds.remove(orderId);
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
        return returnAll(player, items);
    }

    /**
     * Moves a delivered stack into the player's inventory if space permits (leaving any remainder in the order).
     *
     * @return the updated {@link ItemStack} remaining in the slot, or {@code null} if the slot is now empty
     */
    @Nullable
    public ItemStack claimToInventory(@NotNull Player owner, @NotNull String orderId, @NotNull String deliveryId) {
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
            this.sendError(owner, "order.inventory-full");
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
    public ItemStack dropOne(@NotNull Player owner, @NotNull String orderId, @NotNull String deliveryId) {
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
    public boolean dropStack(@NotNull Player owner, @NotNull String orderId, @NotNull String deliveryId) {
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

    public int dropPage(@NotNull Player owner, @NotNull String orderId, @NotNull List<String> deliveryIds) {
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

    public void deliverOfflineNotifications(@NotNull Player player) {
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

    public static boolean returnAll(@NotNull Player player, @NotNull List<ItemStack> items) {
        return InventoryUtil.giveOrDropAll(player, items);
    }

    public void sendError(@NotNull Player player, @NotNull String key, @NotNull TagResolver... resolvers) {
        this.core.lang().send(player, key, resolvers);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
    }
}
