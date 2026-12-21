package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.order.OrderCatalog.CatalogEntry;
import sealmc.swe3tie.sealcore.modules.order.OrderGuiConfig.PickItemConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 6-row Pick Item GUI listing all legal Minecraft items with category filtering, sorting
 * ({@link OrderItemSort}), search, and pagination.
 */
public final class OrderPickItemGui {

    private OrderPickItemGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final PickItemConfig config;
        private final Map<Integer, Material> slotMaterials = new ConcurrentHashMap<>();
        private int currentPage = 1;
        private int maxPage = 1;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(@NotNull Player viewer, @NotNull PickItemConfig config) {
            this.viewer = viewer;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public PickItemConfig config() {
            return this.config;
        }

        @Nullable
        public Material materialAt(int zeroBasedSlot) {
            return this.slotMaterials.get(zeroBasedSlot);
        }

        public int currentPage() {
            return this.currentPage;
        }

        public int maxPage() {
            return this.maxPage;
        }

        public void suppressCloseReturn() {
            this.returnOnClose = false;
        }

        public boolean shouldReturnOnClose() {
            return this.returnOnClose;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("OrderPickItemGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull OrderModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        PickItemConfig cfg = module.guiConfig().pickItem();
        OrderService.PickItemState state = module.service().pickItemState(player.getUniqueId());
        List<CatalogEntry> entries = module.catalog().filterAndSort(state.filter(), state.sort(), state.searchQuery());

        int maxPage = OrderService.totalPages(entries.size(), cfg.itemSlots());
        int page = Math.clamp(state.page(), 1, maxPage);
        state.setPage(page);

        LangService lang = module.core().lang();
        Component title = lang.parse(cfg.title(), player,
            Placeholder.unparsed("page", Integer.toString(page)),
            Placeholder.unparsed("max_page", Integer.toString(maxPage)));

        Holder holder = new Holder(player, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        holder.currentPage = page;
        holder.maxPage = maxPage;

        List<CatalogEntry> slice = OrderService.pageSlice(entries, page, cfg.itemSlots());
        for (int i = 0; i < slice.size(); i++) {
            CatalogEntry entry = slice.get(i);
            ItemStack item = new ItemStack(entry.material());
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(lang.parse("<white>" + entry.displayName(), player)
                    .decoration(TextDecoration.ITALIC, false));
                List<Component> lore = new ArrayList<>(cfg.itemLore().size());
                for (String line : cfg.itemLore()) {
                    lore.add(lang.parse(line, player).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(i, item);
            holder.slotMaterials.put(i, entry.material());
        }

        if (page > 1) {
            inv.setItem(cfg.previousPage().zeroBasedSlot(), cfg.previousPage().createItem(player, lang));
        }
        inv.setItem(cfg.filter().zeroBasedSlot(), cfg.filter().createItem(player, lang, OrderCategory.values(), state.filter(), OrderCategory::defaultLabel));
        inv.setItem(cfg.sort().zeroBasedSlot(), cfg.sort().createItem(player, lang, OrderItemSort.values(), state.sort(), OrderItemSort::defaultLabel));

        List<String> searchLore = state.searchQuery().isEmpty() ? cfg.search().lore() : cfg.search().loreActive();
        inv.setItem(cfg.search().zeroBasedSlot(), OrderGuiConfig.buildDisplayItem(
            player,
            lang,
            cfg.search().material(),
            cfg.search().name(),
            searchLore,
            Placeholder.unparsed("query", state.searchQuery())
        ));
        if (page < maxPage) {
            inv.setItem(cfg.nextPage().zeroBasedSlot(), cfg.nextPage().createItem(player, lang));
        }

        player.openInventory(inv);
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, boolean rightClick, @NotNull OrderModule module) {
        Player player = holder.viewer();
        PickItemConfig cfg = holder.config();
        OrderService.PickItemState state = module.service().pickItemState(player.getUniqueId());

        if (rawSlot == cfg.previousPage().zeroBasedSlot() && holder.currentPage() > 1) {
            holder.suppressCloseReturn();
            state.setPage(holder.currentPage() - 1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.nextPage().zeroBasedSlot() && holder.currentPage() < holder.maxPage()) {
            holder.suppressCloseReturn();
            state.setPage(holder.currentPage() + 1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.filter().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            state.setFilter(rightClick ? state.filter().previous() : state.filter().next());
            state.setPage(1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.sort().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            state.setSort(rightClick ? state.sort().previous() : state.sort().next());
            state.setPage(1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
            open(player, module);
            return;
        }
        if (rawSlot == cfg.search().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            if (rightClick && !state.searchQuery().isEmpty()) {
                state.setSearchQuery("");
                state.setPage(1);
                module.core().lang().send(player, "order.pick-search-cleared");
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
                open(player, module);
                return;
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            module.inputs().startPickSearch(player);
            return;
        }

        Material picked = holder.materialAt(rawSlot);
        if (picked == null) return;
        holder.suppressCloseReturn();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);

        var compatible = OrderCatalog.compatibleEnchantments(picked);
        if (!compatible.isEmpty()) {
            OrderData.OrderDraft draft = module.service().draft(player.getUniqueId());
            Map<String, Integer> initial = picked == draft.material() ? draft.mutableEnchantmentsCopy() : Map.of();
            OrderPickEnchantGui.open(player, picked, initial, compatible, module);
            return;
        }

        OrderData.OrderDraft draft = module.service().draft(player.getUniqueId());
        draft.setMaterial(picked);
        draft.setEnchantments(Map.of());
        OrderNewGui.open(player, module);
    }

    public static void closeAll(@NotNull SealCore core) {
        OrderItemDisplay.closeMatching(core, Holder.class);
    }
}
