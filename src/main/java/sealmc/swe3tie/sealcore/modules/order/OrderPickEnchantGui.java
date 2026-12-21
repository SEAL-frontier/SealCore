package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.economy.WorthItem;
import sealmc.swe3tie.sealcore.modules.order.OrderGuiConfig.PickEnchantConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 6-row Pick Enchantment GUI opened after choosing an enchantable item (or Enchanted Book).
 * Supports level cycling ({@code 0 -> 1 -> ... -> maxLevel -> 0}) and conflict blocking.
 */
public final class OrderPickEnchantGui {

    private OrderPickEnchantGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final Material material;
        private final PickEnchantConfig config;
        private final List<Enchantment> compatible;
        private final TreeMap<String, Integer> selected;
        private final Map<Integer, Enchantment> slotEnchantments = new ConcurrentHashMap<>();
        private int currentPage = 1;
        private int maxPage = 1;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(
            @NotNull Player viewer,
            @NotNull Material material,
            @NotNull PickEnchantConfig config,
            @NotNull List<Enchantment> compatible,
            @NotNull Map<String, Integer> initialSelected,
            int currentPage,
            int maxPage
        ) {
            this.viewer = viewer;
            this.material = material;
            this.config = config;
            this.compatible = List.copyOf(compatible);
            this.selected = new TreeMap<>(OrderEnchantmentCodec.normalize(initialSelected));
            this.currentPage = Math.max(1, currentPage);
            this.maxPage = Math.max(1, maxPage);
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public Material material() {
            return this.material;
        }

        @NotNull
        public PickEnchantConfig config() {
            return this.config;
        }

        @Nullable
        public Enchantment enchantmentAt(int zeroBasedSlot) {
            return this.slotEnchantments.get(zeroBasedSlot);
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
                throw new IllegalStateException("OrderPickEnchantGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(
        @NotNull Player player,
        @NotNull Material material,
        @NotNull Map<String, Integer> initialSelected,
        @NotNull List<Enchantment> compatible,
        @NotNull OrderModule module
    ) {
        open(player, material, initialSelected, compatible, 1, module);
    }

    public static void open(
        @NotNull Player player,
        @NotNull Material material,
        @NotNull Map<String, Integer> initialSelected,
        @NotNull List<Enchantment> compatible,
        int requestedPage,
        @NotNull OrderModule module
    ) {
        if (!module.isActive() || !player.isOnline()) return;

        PickEnchantConfig cfg = module.guiConfig().pickEnchant();
        int pageSize = Math.max(1, cfg.enchantSlots().size());
        int maxPage = OrderService.totalPages(compatible.size(), pageSize);
        int page = Math.clamp(requestedPage, 1, maxPage);

        Component title = module.core().lang().parse(cfg.title(), player,
            Placeholder.unparsed("page", Integer.toString(page)),
            Placeholder.unparsed("max_page", Integer.toString(maxPage)));
        Holder holder = new Holder(player, material, cfg, compatible, initialSelected, page, maxPage);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        populate(inv, holder, module);
        player.openInventory(inv);
    }

    private static void populate(@NotNull Inventory inv, @NotNull Holder holder, @NotNull OrderModule module) {
        inv.clear();
        holder.slotEnchantments.clear();

        Player player = holder.viewer();
        PickEnchantConfig cfg = holder.config();
        LangService lang = module.core().lang();

        // Border panes
        ItemStack border = OrderGuiConfig.buildDisplayItem(player, lang, cfg.borderMaterial(), " ", List.of());
        for (int oneBased : cfg.borderSlots()) {
            int slot = oneBased - 1;
            if (slot >= 0 && slot < inv.getSize()) {
                inv.setItem(slot, border.clone());
            }
        }

        // Item preview at slot 1
        ItemStack preview = new ItemStack(holder.material());
        OrderCatalog.applyEnchantments(preview, holder.selected);
        ItemMeta previewMeta = preview.getItemMeta();
        if (previewMeta != null) {
            previewMeta.displayName(lang.parse("<#9CC0D9>" + WorthItem.formatMaterialName(holder.material()), player)
                .decoration(TextDecoration.ITALIC, false));
            preview.setItemMeta(previewMeta);
        }
        inv.setItem(cfg.zeroBasedPreviewSlot(), preview);

        // Compatible enchantments across configured slots (paginated so all 43+ vanilla enchants are reachable)
        int pageSize = Math.max(1, cfg.enchantSlots().size());
        List<Enchantment> slice = OrderService.pageSlice(holder.compatible, holder.currentPage, pageSize);
        for (int i = 0; i < slice.size(); i++) {
            Enchantment ench = slice.get(i);
            int slot = cfg.enchantSlots().get(i) - 1;
            if (slot < 0 || slot >= inv.getSize()) continue;

            String key = ench.getKey().asString();
            String enchName = OrderCatalog.enchantmentDisplayName(ench);
            int chosenLevel = holder.selected.getOrDefault(key, 0);
            int maxLevel = ench.getMaxLevel();
            Enchantment conflict = chosenLevel == 0 ? OrderCatalog.findConflict(ench, holder.selected) : null;

            ItemStack icon = new ItemStack(chosenLevel > 0 ? Material.ENCHANTED_BOOK : Material.BOOK);
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                String nameTemplate = chosenLevel > 0 ? cfg.enchantName() : cfg.enchantNameUnselected();
                meta.displayName(lang.parse(nameTemplate, player,
                    Placeholder.unparsed("enchantment_name", enchName),
                    Placeholder.unparsed("level", OrderEnchantmentCodec.toRoman(Math.max(1, chosenLevel))))
                    .decoration(TextDecoration.ITALIC, false));

                List<Component> lore = new ArrayList<>();
                lore.add(lang.parse(cfg.loreMaxLevel(), player,
                    Placeholder.unparsed("max_level", Integer.toString(maxLevel)))
                    .decoration(TextDecoration.ITALIC, false));

                if (conflict != null) {
                    lore.add(lang.parse(cfg.loreIncompatible(), player,
                        Placeholder.unparsed("incompatible_enchantment", OrderCatalog.enchantmentDisplayName(conflict)))
                        .decoration(TextDecoration.ITALIC, false));
                } else if (chosenLevel == 0) {
                    lore.add(lang.parse(cfg.loreUnselected(), player).decoration(TextDecoration.ITALIC, false));
                } else {
                    lore.add(lang.parse(cfg.loreSelected(), player,
                        Placeholder.unparsed("level", Integer.toString(chosenLevel)))
                        .decoration(TextDecoration.ITALIC, false));
                    if (chosenLevel < maxLevel) {
                        lore.add(lang.parse(cfg.loreIncrease(), player).decoration(TextDecoration.ITALIC, false));
                    } else {
                        lore.add(lang.parse(cfg.loreUnselect(), player).decoration(TextDecoration.ITALIC, false));
                    }
                }

                meta.lore(lore);
                if (chosenLevel > 0) {
                    meta.setEnchantmentGlintOverride(true);
                    meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_STORED_ENCHANTS);
                }
                icon.setItemMeta(meta);
            }

            inv.setItem(slot, icon);
            holder.slotEnchantments.put(slot, ench);
        }

        // Previous / Next page buttons
        if (holder.currentPage > 1) {
            inv.setItem(cfg.previousPage().zeroBasedSlot(), cfg.previousPage().createItem(player, lang));
        }

        // Cancel button (slot 47)
        inv.setItem(cfg.cancel().zeroBasedSlot(), cfg.cancel().createItem(player, lang));

        // Confirm button (slot 53) listing chosen enchantments
        List<String> confirmLore = new ArrayList<>();
        confirmLore.add(cfg.confirmLoreHeader());
        List<String> chosenLines = OrderCatalog.formatEnchantmentLines(holder.selected);
        if (chosenLines.isEmpty()) {
            confirmLore.add(cfg.confirmLoreEmpty());
        } else {
            for (String entry : chosenLines) {
                confirmLore.add(cfg.confirmLoreEntry().replace("{ENCHANT}", entry));
            }
        }
        inv.setItem(cfg.zeroBasedConfirmSlot(), OrderGuiConfig.buildDisplayItem(
            player, lang, cfg.confirmMaterial(), cfg.confirmName(), confirmLore
        ));

        if (holder.currentPage < holder.maxPage) {
            inv.setItem(cfg.nextPage().zeroBasedSlot(), cfg.nextPage().createItem(player, lang));
        }
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull OrderModule module) {
        Player player = holder.viewer();
        PickEnchantConfig cfg = holder.config();

        if (rawSlot == cfg.previousPage().zeroBasedSlot() && holder.currentPage > 1) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(player, holder.material(), holder.selected, holder.compatible, holder.currentPage - 1, module);
            return;
        }
        if (rawSlot == cfg.nextPage().zeroBasedSlot() && holder.currentPage < holder.maxPage) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(player, holder.material(), holder.selected, holder.compatible, holder.currentPage + 1, module);
            return;
        }
        if (rawSlot == cfg.cancel().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
            OrderPickItemGui.open(player, module);
            return;
        }
        if (rawSlot == cfg.zeroBasedConfirmSlot()) {
            holder.suppressCloseReturn();
            OrderData.OrderDraft draft = module.service().draft(player.getUniqueId());
            draft.setMaterial(holder.material());
            draft.setEnchantments(holder.selected);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            OrderNewGui.open(player, module);
            return;
        }

        Enchantment clicked = holder.enchantmentAt(rawSlot);
        if (clicked == null) return;

        String key = clicked.getKey().asString();
        int current = holder.selected.getOrDefault(key, 0);
        if (current == 0) {
            Enchantment conflict = OrderCatalog.findConflict(clicked, holder.selected);
            if (conflict != null) {
                module.service().sendError(player, "order.enchant-incompatible",
                    Placeholder.unparsed("enchant", OrderCatalog.enchantmentDisplayName(conflict)));
                return;
            }
            holder.selected.put(key, 1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        } else if (current < clicked.getMaxLevel()) {
            holder.selected.put(key, current + 1);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
        } else {
            holder.selected.remove(key);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.8f);
        }
        populate(holder.getInventory(), holder, module);
    }

    public static void closeAll(@NotNull SealCore core) {
        OrderItemDisplay.closeMatching(core, Holder.class);
    }
}
