package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.permission.PermissionLimitResolver;
import sealmc.swe3tie.sealcore.core.permission.RankPerks;
import sealmc.swe3tie.sealcore.core.ui.Pagination;
import sealmc.swe3tie.sealcore.core.util.InventoryUtil;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderData.OrderDraft;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Facade for {@code order}: slot limits, per-player view state, filtering/sorting/parsing helpers,
 * and delegation to {@link OrderTransactionService} and {@link OrderLifecycleService}.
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
    private final OrderTransactionService transactions;
    private final OrderLifecycleService lifecycle;
    private final Set<String> inFlightOrderIds = ConcurrentHashMap.newKeySet();
    private final Set<UUID> inFlightCreateOrder = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, ViewState> viewStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, PickItemState> pickItemStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, OrderDraft> drafts = new ConcurrentHashMap<>();

    public OrderService(@NotNull OrderModule module) {
        this.module = module;
        this.core = module.core();
        this.transactions = new OrderTransactionService(module, this);
        this.lifecycle = new OrderLifecycleService(module, this);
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

    boolean beginOrderOperation(@NotNull String orderId) {
        return this.inFlightOrderIds.add(orderId);
    }

    void endOrderOperation(@NotNull String orderId) {
        this.inFlightOrderIds.remove(orderId);
    }

    boolean beginCreateOperation(@NotNull UUID ownerUuid) {
        return this.inFlightCreateOrder.add(ownerUuid);
    }

    void endCreateOperation(@NotNull UUID ownerUuid) {
        this.inFlightCreateOrder.remove(ownerUuid);
    }

    public int resolveLimit(@NotNull Player player) {
        OrderConfig cfg = this.module.orderConfig();
        return PermissionLimitResolver.resolve(
            RankPerks.resolve(player::hasPermission).orderLimit(cfg.defaultLimit()),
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
        this.transactions.createOrder(owner, draft, onFinished);
    }

    public void cancelOrder(@NotNull Player owner, @NotNull String orderId, @NotNull Consumer<Boolean> onFinished) {
        this.transactions.cancelOrder(owner, orderId, onFinished);
    }

    public void processDelivery(@NotNull Player deliverer, @NotNull String orderId, @NotNull Inventory deliverInv) {
        this.lifecycle.processDelivery(deliverer, orderId, deliverInv);
    }

    public void processDelivery(
        @NotNull Player deliverer,
        @NotNull String orderId,
        @NotNull Inventory deliverInv,
        @Nullable Consumer<List<ItemStack>> returnOverride
    ) {
        this.lifecycle.processDelivery(deliverer, orderId, deliverInv, returnOverride);
    }

    @Nullable
    public ItemStack claimToInventory(@NotNull Player owner, @NotNull String orderId, @NotNull String deliveryId) {
        return this.lifecycle.claimToInventory(owner, orderId, deliveryId);
    }

    @Nullable
    public ItemStack dropOne(@NotNull Player owner, @NotNull String orderId, @NotNull String deliveryId) {
        return this.lifecycle.dropOne(owner, orderId, deliveryId);
    }

    public boolean dropStack(@NotNull Player owner, @NotNull String orderId, @NotNull String deliveryId) {
        return this.lifecycle.dropStack(owner, orderId, deliveryId);
    }

    public int dropPage(@NotNull Player owner, @NotNull String orderId, @NotNull List<String> deliveryIds) {
        return this.lifecycle.dropPage(owner, orderId, deliveryIds);
    }

    public void deliverOfflineNotifications(@NotNull Player player) {
        this.lifecycle.deliverOfflineNotifications(player);
    }

    public static boolean returnAll(@NotNull Player player, @NotNull List<ItemStack> items) {
        return InventoryUtil.giveOrDropAll(player, items);
    }

    public void sendError(@NotNull Player player, @NotNull String key, @NotNull TagResolver... resolvers) {
        this.core.lang().send(player, key, resolvers);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
    }
}
