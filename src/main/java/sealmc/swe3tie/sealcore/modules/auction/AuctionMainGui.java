package sealmc.swe3tie.sealcore.modules.auction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionListing;
import sealmc.swe3tie.sealcore.modules.auction.AuctionGuiConfig.MainConfig;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 6-row {@code /ah} / {@code /auction} marketplace GUI.
 */
public final class AuctionMainGui {

    private AuctionMainGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final MainConfig config;
        private final Map<Integer, String> slotListingIds = new ConcurrentHashMap<>();
        private int currentPage = 1;
        private int maxPage = 1;
        private Inventory inventory;

        public Holder(@NotNull Player viewer, @NotNull MainConfig config) {
            this.viewer = viewer;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public MainConfig config() {
            return this.config;
        }

        @Nullable
        public String listingIdAt(int zeroBasedSlot) {
            return this.slotListingIds.get(zeroBasedSlot);
        }

        public int currentPage() {
            return this.currentPage;
        }

        public int maxPage() {
            return this.maxPage;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("AuctionMainGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull AuctionModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        MainConfig cfg = module.guiConfig().main();
        AuctionService.ViewState view = module.service().viewState(player.getUniqueId());
        long now = System.currentTimeMillis();
        List<AuctionListing> filtered = module.service().activePublicListings(
            view.filter(), view.sort(), view.searchQuery(), now
        );

        int maxPage = AuctionService.totalPages(filtered.size(), cfg.listingSlots());
        int page = Math.clamp(view.page(), 1, maxPage);
        view.setPage(page);

        Component title = module.core().lang().parse(
            cfg.title(),
            player,
            Placeholder.unparsed("page", Integer.toString(page)),
            Placeholder.unparsed("max_page", Integer.toString(maxPage))
        );

        Holder holder = new Holder(player, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        populate(inv, holder, player, filtered, now, module);
        player.openInventory(inv);
    }

    private static void populate(
        @NotNull Inventory inv,
        @NotNull Holder holder,
        @NotNull Player viewer,
        @NotNull List<AuctionListing> filtered,
        long now,
        @NotNull AuctionModule module
    ) {
        inv.clear();
        holder.slotListingIds.clear();

        MainConfig cfg = holder.config();
        LangService lang = module.core().lang();
        AuctionService.ViewState view = module.service().viewState(viewer.getUniqueId());

        int maxPage = AuctionService.totalPages(filtered.size(), cfg.listingSlots());
        int page = Math.clamp(view.page(), 1, maxPage);
        view.setPage(page);
        holder.currentPage = page;
        holder.maxPage = maxPage;

        List<AuctionListing> slice = AuctionService.pageSlice(filtered, page, cfg.listingSlots());
        AuctionConfig.TimeFormatConfig timeTemplates = module.auctionConfig().timeFormat();

        for (int i = 0; i < slice.size(); i++) {
            AuctionListing listing = slice.get(i);
            String priceFormatted = MoneyFormat.formatCompact(listing.price());
            String expireIn = AuctionTimeFormat.formatRemaining(listing.expireAt(), now, timeTemplates);

            inv.setItem(i, AuctionItemHelper.buildItemAppendLore(
                AuctionItemHelper.deserialize(listing.itemBytes()),
                viewer,
                lang,
                cfg.itemLore(),
                Placeholder.unparsed("price_formatted", priceFormatted),
                Placeholder.unparsed("price", MoneyFormat.formatStandard(listing.price())),
                Placeholder.unparsed("seller", listing.sellerName()),
                Placeholder.unparsed("expire_in", expireIn)
            ));
            holder.slotListingIds.put(i, listing.id());
        }

        // Previous page (Slot 46 / zero-based 45) — only shown when page > 1
        if (page > 1) {
            inv.setItem(cfg.previousPage().zeroBasedSlot(), cfg.previousPage().createItem(viewer, lang));
        }

        // Sort button (Slot 48 / zero-based 47)
        inv.setItem(cfg.sort().zeroBasedSlot(), cfg.sort().createItem(
            viewer, lang, AuctionSort.values(), view.sort(), AuctionSort::defaultLabel
        ));

        // Filter button (Slot 49 / zero-based 48)
        inv.setItem(cfg.filter().zeroBasedSlot(), cfg.filter().createItem(
            viewer, lang, AuctionCategory.values(), view.filter(), AuctionCategory::defaultLabel
        ));

        // Refresh button (Slot 50 / zero-based 49)
        inv.setItem(cfg.refresh().zeroBasedSlot(), cfg.refresh().createItem(viewer, lang));

        // Search button (Slot 51 / zero-based 50)
        String query = view.searchQuery();
        List<String> searchLore = query.isEmpty() ? cfg.search().lore() : cfg.search().loreActive();
        inv.setItem(cfg.search().zeroBasedSlot(), AuctionGuiConfig.buildDisplayItem(
            viewer,
            lang,
            cfg.search().material(),
            cfg.search().name(),
            searchLore,
            Placeholder.unparsed("query", query)
        ));

        // Your items button (Slot 52 / zero-based 51)
        inv.setItem(cfg.yourItems().zeroBasedSlot(), cfg.yourItems().createItem(viewer, lang));

        // Next page (Slot 54 / zero-based 53) — only shown when page < maxPage
        if (page < maxPage) {
            inv.setItem(cfg.nextPage().zeroBasedSlot(), cfg.nextPage().createItem(viewer, lang));
        }
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, boolean rightClick, @NotNull AuctionModule module) {
        Player player = holder.viewer();
        MainConfig cfg = holder.config();

        if (rawSlot < cfg.listingSlots()) {
            String listingId = holder.listingIdAt(rawSlot);
            if (listingId == null) return;

            AuctionListing listing = module.store().findById(listingId);
            if (listing == null) {
                module.service().sendError(player, "auction.already-sold");
                open(player, module);
                return;
            }
            if (listing.sellerUuid().equals(player.getUniqueId())) {
                module.service().sendError(player, "auction.buy-self");
                return;
            }
            if (listing.isExpired(System.currentTimeMillis())) {
                module.service().sendError(player, "auction.listing-expired");
                open(player, module);
                return;
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
            AuctionConfirmBuyGui.open(player, listing, module);
            return;
        }

        AuctionService.ViewState view = module.service().viewState(player.getUniqueId());
        if (rawSlot == cfg.previousPage().zeroBasedSlot() && holder.currentPage() > 1) {
            view.setPage(holder.currentPage() - 1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.nextPage().zeroBasedSlot() && holder.currentPage() < holder.maxPage()) {
            view.setPage(holder.currentPage() + 1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.sort().zeroBasedSlot()) {
            view.setSort(rightClick ? view.sort().previous() : view.sort().next());
            view.setPage(1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.15f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.filter().zeroBasedSlot()) {
            view.setFilter(rightClick ? view.filter().previous() : view.filter().next());
            view.setPage(1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.15f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.refresh().zeroBasedSlot()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.search().zeroBasedSlot()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            if (rightClick && !view.searchQuery().isEmpty()) {
                view.setSearchQuery("");
                view.setPage(1);
                module.core().lang().send(player, "auction.search-cleared");
                open(player, module);
            } else {
                module.inputs().startSearch(player);
            }
            return;
        }
        if (rawSlot == cfg.yourItems().zeroBasedSlot()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            AuctionYourItemsGui.open(player, module);
        }
    }

    public static void closeAll(@NotNull AuctionModule module) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                module.core().scheduler().entity(player, () -> {
                    if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                        player.closeInventory();
                    }
                });
            }
        }
    }
}
