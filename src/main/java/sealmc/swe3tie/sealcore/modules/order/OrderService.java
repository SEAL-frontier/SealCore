package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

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
        this.viewStates.clear();
        this.pickItemStates.clear();
        this.drafts.clear();
    }

    public int resolveLimit(@NotNull Player player) {
        OrderConfig cfg = this.module.orderConfig();
        int maxCap = cfg.maxLimit();
        if (player.hasPermission("sealcore.order.limit.*") || player.hasPermission("sealcore.admin")) {
            return maxCap;
        }
        for (int limit = maxCap; limit >= 1; limit--) {
            if (player.hasPermission(OrderConfig.LIMIT_PERMISSION_PREFIX + limit)) {
                return limit;
            }
        }
        return cfg.defaultLimit();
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
        int safeSize = Math.max(1, pageSize);
        return Math.max(1, (totalItems + safeSize - 1) / safeSize);
    }

    @NotNull
    public static <T> List<T> pageSlice(@NotNull List<T> items, int page, int pageSize) {
        if (items.isEmpty()) return List.of();
        int safeSize = Math.max(1, pageSize);
        int maxPage = totalPages(items.size(), safeSize);
        int clampedPage = Math.clamp(page, 1, maxPage);
        int start = (clampedPage - 1) * safeSize;
        int end = Math.min(items.size(), start + safeSize);
        return items.subList(start, end);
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

        OrderConfig cfg = this.module.orderConfig();
        if (!owner.hasPermission(cfg.command().createPermission())) {
            this.core.lang().send(owner, "core.no-permission");
            onFinished.accept(false);
            return;
        }

        int limit = this.resolveLimit(owner);
        int current = this.module.store().countOrdersByOwner(owner.getUniqueId());
        if (current >= limit) {
            this.sendError(owner, "order.limit-reached",
                Placeholder.unparsed("limit", Integer.toString(limit)));
            onFinished.accept(false);
            return;
        }

        Integer validAmount = this.validateAmount(owner, draft.amount());
        if (validAmount == null) {
            onFinished.accept(false);
            return;
        }
        Double validPrice = this.validatePrice(owner, draft.pricePerItem());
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
        if (currency == null) {
            this.sendError(owner, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
            onFinished.accept(false);
            return;
        }

        Material material = draft.material();
        Map<String, Integer> enchants = OrderEnchantmentCodec.normalize(draft.enchantments());
        String currencyKey = cfg.currency();
        String orderId = UUID.randomUUID().toString();
        UUID ownerUuid = owner.getUniqueId();
        String ownerName = owner.getName();
        String totalFormatted = MoneyFormat.formatCompact(totalCost);
        String priceFormatted = MoneyFormat.formatCompact(validPrice);
        String itemSummary = OrderCatalog.formatItemSummary(material, enchants);
        OrderCategory category = this.module.resolveCategory(material);
        String searchText = OrderCatalog.buildSearchText(material, enchants, ownerName);

        currency.balance(ownerUuid, currencyKey).thenCompose(balance -> {
            if (balance < totalCost) {
                this.core.scheduler().entity(owner, () -> {
                    if (owner.isOnline()) {
                        this.sendError(owner, "order.insufficient-funds",
                            Placeholder.unparsed("total_formatted", totalFormatted),
                            Placeholder.unparsed("total", MoneyFormat.formatStandard(totalCost)));
                    }
                    onFinished.accept(false);
                });
                return java.util.concurrent.CompletableFuture.completedFuture(null);
            }

            return currency.withdraw(ownerUuid, currencyKey, totalCost, "order:create:" + orderId)
                .thenAccept(withdrawn -> {
                    if (!Boolean.TRUE.equals(withdrawn)) {
                        this.core.scheduler().entity(owner, () -> {
                            if (owner.isOnline()) {
                                this.sendError(owner, "order.transaction-failed");
                            }
                            onFinished.accept(false);
                        });
                        return;
                    }

                    this.core.scheduler().entity(owner, () -> {
                        if (!this.module.isActive() || this.module.store().countOrdersByOwner(ownerUuid) >= limit) {
                            currency.deposit(ownerUuid, currencyKey, totalCost, "order:refund-create:" + orderId);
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
                        draft.reset(cfg.minPrice());

                        if (owner.isOnline()) {
                            this.core.lang().send(owner, "order.created",
                                Placeholder.unparsed("amount", MoneyFormat.formatStandard(validAmount)),
                                Placeholder.unparsed("item", itemSummary),
                                Placeholder.unparsed("price_formatted", priceFormatted),
                                Placeholder.unparsed("total_formatted", totalFormatted));
                            owner.playSound(owner.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                        }
                        onFinished.accept(true);
                    });
                });
        }).exceptionally(err -> {
            this.core.scheduler().entity(owner, () -> {
                if (owner.isOnline()) {
                    this.sendError(owner, "order.transaction-failed");
                }
                onFinished.accept(false);
            });
            return null;
        });
    }

    public void processDelivery(@NotNull Player deliverer, @NotNull String orderId, @NotNull Inventory deliverInv) {
        List<ItemStack> allContents = new ArrayList<>();
        for (int i = 0; i < deliverInv.getSize(); i++) {
            ItemStack stack = deliverInv.getItem(i);
            if (stack != null && stack.getType() != Material.AIR && stack.getAmount() > 0) {
                allContents.add(stack.clone());
            }
        }

        if (!this.module.isActive()) {
            deliverInv.clear();
            returnAll(deliverer, allContents);
            return;
        }

        if (!this.inFlightOrderIds.add(orderId)) {
            deliverInv.clear();
            returnAll(deliverer, allContents);
            if (deliverer.isOnline()) {
                this.sendError(deliverer, "order.order-not-found");
            }
            return;
        }

        try {
            BuyOrder order = this.module.store().findById(orderId);
            long now = System.currentTimeMillis();
            if (order == null) {
                deliverInv.clear();
                returnAll(deliverer, allContents);
                if (deliverer.isOnline()) this.sendError(deliverer, "order.order-not-found");
                return;
            }
            if (order.ownerUuid().equals(deliverer.getUniqueId())) {
                deliverInv.clear();
                returnAll(deliverer, allContents);
                if (deliverer.isOnline()) this.sendError(deliverer, "order.deliver-self");
                return;
            }
            if (order.isFulfilled()) {
                deliverInv.clear();
                returnAll(deliverer, allContents);
                if (deliverer.isOnline()) this.sendError(deliverer, "order.order-fulfilled");
                return;
            }
            if (order.isExpired(now)) {
                deliverInv.clear();
                returnAll(deliverer, allContents);
                if (deliverer.isOnline()) this.sendError(deliverer, "order.order-expired");
                return;
            }

            Material targetMaterial = OrderCatalog.parseMaterialOrStone(order.materialName());
            DeliveryExtraction extraction = OrderItemMatcher.extractFromInventory(
                deliverInv, targetMaterial, order.enchantments(), order.remainingAmount()
            );
            deliverInv.clear();

            boolean overflowed = returnAll(deliverer, extraction.returnedItems());
            if (extraction.acceptedCount() <= 0) {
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

            int deliveredCount = extraction.acceptedCount();
            double payout = deliveredCount * order.pricePerItem();
            BuyOrder updated = order.withDelivery(deliveredCount, payout);

            List<DeliveredStack> newStacks = new ArrayList<>(extraction.acceptedStacks().size());
            for (ItemStack accepted : extraction.acceptedStacks()) {
                newStacks.add(new DeliveredStack(
                    UUID.randomUUID().toString(),
                    order.id(),
                    accepted.serializeAsBytes(),
                    accepted.getAmount(),
                    now
                ));
            }

            Player ownerOnline = Bukkit.getPlayer(order.ownerUuid());
            OfflineDeliveryNotification offlineNotify = (ownerOnline != null && ownerOnline.isOnline())
                ? null
                : new OfflineDeliveryNotification(0L, order.ownerUuid(), deliverer.getName(), order.itemDisplayName(), deliveredCount, payout, now);

            this.module.store().recordDelivery(updated, newStacks, offlineNotify);

            CurrencyService currency = this.core.hooks().currency();
            if (currency != null && payout > 0D) {
                currency.deposit(deliverer.getUniqueId(), this.module.orderConfig().currency(), payout, "order:deliver:" + order.id());
            }

            String paidFormatted = MoneyFormat.formatCompact(payout);
            String amountFormatted = MoneyFormat.formatStandard(deliveredCount);

            if (deliverer.isOnline()) {
                this.core.lang().send(deliverer, "order.delivered",
                    Placeholder.unparsed("amount", amountFormatted),
                    Placeholder.unparsed("item", order.itemDisplayName()),
                    Placeholder.unparsed("owner", order.ownerName()),
                    Placeholder.unparsed("paid_formatted", paidFormatted));
                if (!extraction.returnedItems().isEmpty()) {
                    this.core.lang().send(deliverer, "order.excess-returned");
                }
                if (overflowed) {
                    this.core.lang().send(deliverer, "order.inventory-full-dropped");
                }
                deliverer.playSound(deliverer.getLocation(), Sound.ENTITY_MINECART_RIDING, 0.7f, 1.1f);
            }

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
        } finally {
            this.inFlightOrderIds.remove(orderId);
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

            BuyOrder removed = this.module.store().deleteOrder(orderId);
            if (removed == null) {
                this.sendError(owner, "order.order-not-found");
                onFinished.accept(false);
                return;
            }

            double refund = removed.unspentMoney();
            if (refund > 0D) {
                CurrencyService currency = this.core.hooks().currency();
                if (currency != null) {
                    currency.deposit(owner.getUniqueId(), this.module.orderConfig().currency(), refund, "order:cancel-refund:" + orderId);
                }
                this.core.lang().send(owner, "order.cancelled-refunded",
                    Placeholder.unparsed("item", removed.itemDisplayName()),
                    Placeholder.unparsed("refund_formatted", MoneyFormat.formatCompact(refund)));
            } else {
                this.core.lang().send(owner, "order.cancelled",
                    Placeholder.unparsed("item", removed.itemDisplayName()));
            }
            owner.playSound(owner.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.0f);
            onFinished.accept(true);
        } finally {
            this.inFlightOrderIds.remove(orderId);
        }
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
        if (items.isEmpty()) return false;
        boolean overflowed = false;
        Location loc = player.getLocation();
        for (ItemStack item : items) {
            if (item == null || item.getType() == Material.AIR || item.getAmount() <= 0) continue;
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
            if (!overflow.isEmpty()) {
                overflowed = true;
                for (ItemStack extra : overflow.values()) {
                    if (extra != null && extra.getType() != Material.AIR && extra.getAmount() > 0) {
                        player.getWorld().dropItemNaturally(loc, extra);
                    }
                }
            }
        }
        return overflowed;
    }

    public void sendError(@NotNull Player player, @NotNull String key, @NotNull TagResolver... resolvers) {
        this.core.lang().send(player, key, resolvers);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
    }
}
