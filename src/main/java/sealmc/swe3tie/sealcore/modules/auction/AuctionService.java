package sealmc.swe3tie.sealcore.modules.auction;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionListing;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.OfflineSaleNotification;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Core business logic for {@code auction}: listing limits, concurrency-safe purchases/reclaims,
 * filtering/sorting, and per-viewer browse state.
 */
public final class AuctionService {

    public static final class ViewState {
        private int page = 1;
        private AuctionSort sort = AuctionSort.NEWEST;
        private AuctionCategory filter = AuctionCategory.ALL;
        private String searchQuery = "";

        public int page() {
            return this.page;
        }

        public void setPage(int page) {
            this.page = Math.max(1, page);
        }

        @NotNull
        public AuctionSort sort() {
            return this.sort;
        }

        public void setSort(@NotNull AuctionSort sort) {
            this.sort = sort;
        }

        @NotNull
        public AuctionCategory filter() {
            return this.filter;
        }

        public void setFilter(@NotNull AuctionCategory filter) {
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

    private final AuctionModule module;
    private final SealCore core;
    private final Set<String> inFlightListingIds = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, ViewState> viewStates = new ConcurrentHashMap<>();

    public AuctionService(@NotNull AuctionModule module) {
        this.module = module;
        this.core = module.core();
    }

    @NotNull
    public ViewState viewState(@NotNull UUID playerId) {
        return this.viewStates.computeIfAbsent(playerId, ignored -> new ViewState());
    }

    public void evictViewState(@NotNull UUID playerId) {
        this.viewStates.remove(playerId);
    }

    public void clearAllRuntimeState() {
        this.inFlightListingIds.clear();
        this.viewStates.clear();
    }

    public int resolveLimit(@NotNull Player player) {
        AuctionConfig cfg = this.module.auctionConfig();
        int maxCap = cfg.maxLimit();
        if (player.hasPermission("sealcore.auction.limit.*") || player.hasPermission("sealcore.admin")) {
            return maxCap;
        }
        for (int limit = maxCap; limit >= 1; limit--) {
            if (player.hasPermission(AuctionConfig.LIMIT_PERMISSION_PREFIX + limit)) {
                return limit;
            }
        }
        return cfg.defaultLimit();
    }

    @NotNull
    public List<AuctionListing> activePublicListings(@NotNull AuctionCategory filter,
                                                     @NotNull AuctionSort sort,
                                                     @Nullable String searchQuery,
                                                     long nowMillis) {
        return filterAndSort(this.module.store().allListings(), filter, sort, searchQuery, nowMillis);
    }

    @NotNull
    public static List<AuctionListing> filterAndSort(@NotNull List<AuctionListing> all,
                                                     @NotNull AuctionCategory filter,
                                                     @NotNull AuctionSort sort,
                                                     @Nullable String searchQuery,
                                                     long nowMillis) {
        String normalizedQuery = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        return all.stream()
            .filter(listing -> !listing.isExpired(nowMillis))
            .filter(listing -> filter.matches(listing.categoryId()))
            .filter(listing -> normalizedQuery.isEmpty() || listing.searchText().contains(normalizedQuery))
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

    @Nullable
    public Double validatePrice(@NotNull Player player, @Nullable Double price) {
        AuctionConfig cfg = this.module.auctionConfig();
        if (price == null || !Double.isFinite(price) || price <= 0D) {
            this.sendError(player, "auction.price-invalid");
            return null;
        }
        if (price < cfg.minPrice() || price > cfg.maxPrice()) {
            this.sendError(player, "auction.price-out-of-range",
                Placeholder.unparsed("min", MoneyFormat.formatCompact(cfg.minPrice())),
                Placeholder.unparsed("max", MoneyFormat.formatCompact(cfg.maxPrice())));
            return null;
        }
        return price;
    }

    public boolean listItem(@NotNull Player seller, @NotNull ItemStack item, double price) {
        if (!this.module.isActive() || AuctionItemHelper.isEmpty(item)) return false;

        String sellPerm = this.module.auctionConfig().command().sellPermission();
        if (!sellPerm.isBlank() && !seller.hasPermission(sellPerm)) {
            this.sendError(seller, "core.no-permission");
            return false;
        }
        CurrencyService currency = this.core.hooks().currency();
        String currencyKey = this.module.auctionConfig().currency();
        if (currency == null || !currency.exists(currencyKey)) {
            this.sendError(seller, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
            return false;
        }

        int limit = this.resolveLimit(seller);
        int current = this.module.store().countListingsBySeller(seller.getUniqueId());
        if (current >= limit) {
            this.sendError(seller, "auction.limit-reached",
                Placeholder.unparsed("limit", Integer.toString(limit)));
            return false;
        }

        AuctionCategory category = this.module.resolveCategory(item);
        String plainName = AuctionItemHelper.plainDisplayName(item);
        String label = AuctionItemHelper.formatLabel(plainName, item.getAmount());
        long now = System.currentTimeMillis();
        long expireAt = now + this.module.auctionConfig().expireMillis();

        AuctionListing listing = new AuctionListing(
            UUID.randomUUID().toString(),
            seller.getUniqueId(),
            seller.getName(),
            AuctionItemHelper.serialize(item),
            plainName,
            AuctionItemHelper.buildSearchText(item, seller.getName()),
            category.id(),
            item.getAmount(),
            price,
            now,
            expireAt
        );
        this.module.store().addListing(listing);

        this.core.lang().send(seller, "auction.listed",
            Placeholder.unparsed("item", label),
            Placeholder.unparsed("price_formatted", MoneyFormat.formatCompact(price)),
            Placeholder.unparsed("price", MoneyFormat.formatStandard(price)));
        seller.playSound(seller.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        return true;
    }

    public boolean reclaimListing(@NotNull Player seller, @NotNull String listingId) {
        if (!this.module.isActive()) return false;
        if (!this.inFlightListingIds.add(listingId)) {
            this.sendError(seller, "auction.already-sold");
            return false;
        }

        try {
            AuctionListing listing = this.module.store().findById(listingId);
            if (listing == null || !listing.sellerUuid().equals(seller.getUniqueId())) {
                this.sendError(seller, "auction.already-sold");
                return false;
            }
            if (seller.getInventory().firstEmpty() == -1) {
                this.sendError(seller, "auction.inventory-full");
                return false;
            }

            AuctionListing removed = this.module.store().removeFromMemory(listingId);
            if (removed == null) {
                this.sendError(seller, "auction.already-sold");
                return false;
            }
            this.module.store().deleteListingSqlAsync(listingId);

            ItemStack restored = AuctionItemHelper.deserialize(removed.itemBytes());
            boolean overflowed = AuctionItemHelper.giveOrDrop(seller, restored);
            String label = AuctionItemHelper.formatLabel(removed.itemDisplayName(), removed.amount());

            this.core.lang().send(seller, "auction.reclaimed", Placeholder.unparsed("item", label));
            if (overflowed) {
                this.core.lang().send(seller, "auction.inventory-full-dropped");
            }
            seller.playSound(seller.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.1f);
            return true;
        } finally {
            this.inFlightListingIds.remove(listingId);
        }
    }

    public void purchaseListing(@NotNull Player buyer, @NotNull String listingId, @NotNull Consumer<Boolean> onFinished) {
        if (!this.module.isActive()) {
            onFinished.accept(false);
            return;
        }
        if (!this.inFlightListingIds.add(listingId)) {
            this.sendError(buyer, "auction.already-sold");
            onFinished.accept(false);
            return;
        }

        AuctionListing listing = this.module.store().findById(listingId);
        if (listing == null) {
            this.inFlightListingIds.remove(listingId);
            this.sendError(buyer, "auction.already-sold");
            onFinished.accept(false);
            return;
        }
        if (listing.sellerUuid().equals(buyer.getUniqueId())) {
            this.inFlightListingIds.remove(listingId);
            this.sendError(buyer, "auction.buy-self");
            onFinished.accept(false);
            return;
        }
        if (listing.isExpired(System.currentTimeMillis())) {
            this.inFlightListingIds.remove(listingId);
            this.sendError(buyer, "auction.listing-expired");
            onFinished.accept(false);
            return;
        }
        if (buyer.getInventory().firstEmpty() == -1) {
            this.inFlightListingIds.remove(listingId);
            this.sendError(buyer, "auction.inventory-full");
            onFinished.accept(false);
            return;
        }

        CurrencyService currency = this.core.hooks().currency();
        String currencyKey = this.module.auctionConfig().currency();
        if (currency == null || !currency.exists(currencyKey)) {
            this.inFlightListingIds.remove(listingId);
            this.sendError(buyer, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
            onFinished.accept(false);
            return;
        }

        double price = listing.price();
        String priceFormatted = MoneyFormat.formatCompact(price);

        currency.balance(buyer.getUniqueId(), currencyKey).thenCompose(balance -> {
            if (balance < price) {
                this.inFlightListingIds.remove(listingId);
                this.core.scheduler().entity(buyer, () -> {
                    if (buyer.isOnline()) {
                        this.sendError(buyer, "auction.not-enough-money",
                            Placeholder.unparsed("price_formatted", priceFormatted),
                            Placeholder.unparsed("price", MoneyFormat.formatStandard(price)));
                    }
                    onFinished.accept(false);
                });
                return java.util.concurrent.CompletableFuture.completedFuture(null);
            }

            return currency.withdraw(buyer.getUniqueId(), currencyKey, price, "auction:buy:" + listing.id())
                .thenAccept(withdrawn -> {
                    if (!Boolean.TRUE.equals(withdrawn)) {
                        this.inFlightListingIds.remove(listingId);
                        this.core.scheduler().entity(buyer, () -> {
                            if (buyer.isOnline()) {
                                this.sendError(buyer, "auction.transaction-failed");
                            }
                            onFinished.accept(false);
                        });
                        return;
                    }

                    long soldAt = System.currentTimeMillis();
                    String label = AuctionItemHelper.formatLabel(listing.itemDisplayName(), listing.amount());
                    Player sellerOnline = Bukkit.getPlayer(listing.sellerUuid());
                    String offlineNotifyLabel = sellerOnline != null && sellerOnline.isOnline() ? null : label;

                    this.module.store().completeSale(listing, buyer.getUniqueId(), buyer.getName(), soldAt, offlineNotifyLabel)
                        .whenComplete((ignored, sqlErr) -> {
                            if (sqlErr != null) {
                                // Restore listing and refund buyer if SQL failed
                                this.module.store().restoreInMemory(listing);
                                this.inFlightListingIds.remove(listingId);
                                currency.deposit(buyer.getUniqueId(), currencyKey, price, "auction:refund:" + listing.id())
                                    .whenComplete((ok, refErr) -> {
                                        if (refErr != null || !Boolean.TRUE.equals(ok)) {
                                            this.core.getLogger().log(java.util.logging.Level.SEVERE,
                                                "CRITICAL: Failed to refund buyer " + buyer.getUniqueId() + " (" + price
                                                    + " " + currencyKey + ") for auction " + listing.id(), refErr);
                                        }
                                    });
                                this.core.scheduler().entity(buyer, () -> {
                                    if (buyer.isOnline()) {
                                        this.sendError(buyer, "auction.transaction-failed");
                                    }
                                    onFinished.accept(false);
                                });
                                return;
                            }
                            this.inFlightListingIds.remove(listingId);

                            // Deposit 100% of price to seller (0% tax) and log loudly if it fails.
                            currency.deposit(listing.sellerUuid(), currencyKey, price, "auction:sell:" + listing.id())
                                .whenComplete((ok, depErr) -> {
                                    if (depErr != null || !Boolean.TRUE.equals(ok)) {
                                        this.core.getLogger().log(java.util.logging.Level.SEVERE,
                                            "CRITICAL: Failed to pay seller " + listing.sellerUuid() + " (" + price
                                                + " " + currencyKey + ") for sold auction " + listing.id(), depErr);
                                    }
                                });

                            if (sellerOnline != null && sellerOnline.isOnline()) {
                                this.core.scheduler().entity(sellerOnline, () -> {
                                    if (!sellerOnline.isOnline()) return;
                                    this.core.lang().send(sellerOnline, "auction.sold-online",
                                        Placeholder.unparsed("buyer", buyer.getName()),
                                        Placeholder.unparsed("item", label),
                                        Placeholder.unparsed("price_formatted", priceFormatted),
                                        Placeholder.unparsed("price", MoneyFormat.formatStandard(price)));
                                    sellerOnline.playSound(sellerOnline.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                                });
                            }

                            this.core.scheduler().entity(buyer, () -> {
                                ItemStack item = AuctionItemHelper.deserialize(listing.itemBytes());
                                boolean overflowed = AuctionItemHelper.giveOrDrop(buyer, item);
                                if (buyer.isOnline()) {
                                    this.core.lang().send(buyer, "auction.bought",
                                        Placeholder.unparsed("item", label),
                                        Placeholder.unparsed("seller", listing.sellerName()),
                                        Placeholder.unparsed("price_formatted", priceFormatted),
                                        Placeholder.unparsed("price", MoneyFormat.formatStandard(price)));
                                    if (overflowed) {
                                        this.core.lang().send(buyer, "auction.inventory-full-dropped");
                                    }
                                    buyer.playSound(buyer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
                                }
                                onFinished.accept(true);
                            }, () -> {
                                // Buyer retired/disconnected after paying & deleting listing: refund so item is never lost.
                                this.core.getLogger().warning("Buyer " + buyer.getUniqueId() + " disconnected before receiving auction "
                                    + listing.id() + "; refunding " + price + " " + currencyKey + " and restoring listing.");
                                this.module.store().addListing(listing);
                                currency.deposit(buyer.getUniqueId(), currencyKey, price, "auction:retired-refund:" + listing.id());
                            });
                        });
                });
        }).exceptionally(err -> {
            this.inFlightListingIds.remove(listingId);
            this.core.scheduler().entity(buyer, () -> {
                if (buyer.isOnline()) {
                    this.sendError(buyer, "auction.transaction-failed");
                }
                onFinished.accept(false);
            });
            return null;
        });
    }

    public void deliverOfflineNotifications(@NotNull Player player) {
        UUID playerId = player.getUniqueId();
        this.module.store().loadOfflineNotifications(playerId).thenAccept(list -> {
            if (list.isEmpty()) return;
            long maxId = list.getLast().id();
            this.core.scheduler().entityLater(player, () -> {
                if (!this.module.isActive() || !player.isOnline()) return;
                this.module.store().deleteNotificationsUpTo(playerId, maxId);
                for (OfflineSaleNotification n : list) {
                    this.core.lang().send(player, "auction.sold-offline",
                        Placeholder.unparsed("buyer", n.buyerName()),
                        Placeholder.unparsed("item", n.itemLabel()),
                        Placeholder.unparsed("price_formatted", MoneyFormat.formatCompact(n.price())),
                        Placeholder.unparsed("price", MoneyFormat.formatStandard(n.price())));
                }
            }, null, 20L);
        });
    }

    public void sendError(@NotNull Player player, @NotNull String key, @NotNull net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... resolvers) {
        this.core.lang().send(player, key, resolvers);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
    }
}
