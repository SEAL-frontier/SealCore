package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderGuiConfig.MainConfig;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 6-row {@code /order} / {@code /donhang} marketplace GUI.
 */
public final class OrderMainGui {

    private OrderMainGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final MainConfig config;
        private final Map<Integer, String> slotOrderIds = new ConcurrentHashMap<>();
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
        public String orderIdAt(int zeroBasedSlot) {
            return this.slotOrderIds.get(zeroBasedSlot);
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
                throw new IllegalStateException("OrderMainGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull OrderModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        MainConfig cfg = module.guiConfig().main();
        OrderService.ViewState view = module.service().viewState(player.getUniqueId());
        long now = System.currentTimeMillis();
        List<BuyOrder> filtered = module.service().activePublicOrders(
            view.filter(), view.sort(), view.searchQuery(), now
        );

        int maxPage = OrderService.totalPages(filtered.size(), cfg.orderSlots());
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
        holder.currentPage = page;
        holder.maxPage = maxPage;

        LangService lang = module.core().lang();
        List<BuyOrder> pageItems = OrderService.pageSlice(filtered, page, cfg.orderSlots());
        for (int i = 0; i < pageItems.size(); i++) {
            BuyOrder order = pageItems.get(i);
            inv.setItem(i, OrderItemDisplay.buildOrderItem(order, player, cfg.itemName(), cfg.itemLore(), now, module));
            holder.slotOrderIds.put(i, order.id());
        }

        if (page > 1) {
            inv.setItem(cfg.previousPage().zeroBasedSlot(), cfg.previousPage().createItem(player, lang));
        }
        inv.setItem(cfg.sort().zeroBasedSlot(), cfg.sort().createItem(player, lang, OrderSort.values(), view.sort(), OrderSort::defaultLabel));
        inv.setItem(cfg.filter().zeroBasedSlot(), cfg.filter().createItem(player, lang, OrderCategory.values(), view.filter(), OrderCategory::defaultLabel));
        inv.setItem(cfg.refresh().zeroBasedSlot(), cfg.refresh().createItem(player, lang));

        List<String> searchLore = view.searchQuery().isEmpty() ? cfg.search().lore() : cfg.search().loreActive();
        inv.setItem(cfg.search().zeroBasedSlot(), OrderGuiConfig.buildDisplayItem(
            player,
            lang,
            cfg.search().material(),
            cfg.search().name(),
            searchLore,
            Placeholder.unparsed("query", view.searchQuery())
        ));
        inv.setItem(cfg.yourOrders().zeroBasedSlot(), cfg.yourOrders().createItem(player, lang));
        if (page < maxPage) {
            inv.setItem(cfg.nextPage().zeroBasedSlot(), cfg.nextPage().createItem(player, lang));
        }

        player.openInventory(inv);
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, boolean rightClick, @NotNull OrderModule module) {
        Player player = holder.viewer();
        MainConfig cfg = holder.config();
        OrderService.ViewState view = module.service().viewState(player.getUniqueId());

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
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.filter().zeroBasedSlot()) {
            view.setFilter(rightClick ? view.filter().previous() : view.filter().next());
            view.setPage(1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.refresh().zeroBasedSlot()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.search().zeroBasedSlot()) {
            if (rightClick && !view.searchQuery().isEmpty()) {
                view.setSearchQuery("");
                view.setPage(1);
                module.core().lang().send(player, "order.search-cleared");
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
                open(player, module);
                return;
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            module.inputs().startSearch(player);
            return;
        }
        if (rawSlot == cfg.yourOrders().zeroBasedSlot()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            OrderYourOrdersGui.open(player, module);
            return;
        }

        String orderId = holder.orderIdAt(rawSlot);
        if (orderId == null) return;
        BuyOrder order = module.store().findById(orderId);
        if (order == null) {
            module.service().sendError(player, "order.order-not-found");
            open(player, module);
            return;
        }
        if (order.ownerUuid().equals(player.getUniqueId())) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            OrderEditGui.open(player, orderId, module);
            return;
        }
        if (order.isFulfilled()) {
            module.service().sendError(player, "order.order-fulfilled");
            open(player, module);
            return;
        }
        if (order.isExpired(System.currentTimeMillis())) {
            module.service().sendError(player, "order.order-expired");
            open(player, module);
            return;
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
        OrderDeliverGui.open(player, orderId, module);
    }

    public static void closeAll(@NotNull SealCore core) {
        OrderItemDisplay.closeMatching(core, Holder.class);
    }
}
