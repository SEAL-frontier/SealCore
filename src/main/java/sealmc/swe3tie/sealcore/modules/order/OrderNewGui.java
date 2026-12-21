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
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.economy.WorthItem;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.order.OrderData.OrderDraft;
import sealmc.swe3tie.sealcore.modules.order.OrderGuiConfig.NewOrderConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * 3-row New Order creation GUI allowing item picking, quantity entry, price-per-item entry, and confirmation.
 */
public final class OrderNewGui {

    private OrderNewGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final NewOrderConfig config;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(@NotNull Player viewer, @NotNull NewOrderConfig config) {
            this.viewer = viewer;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public NewOrderConfig config() {
            return this.config;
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
                throw new IllegalStateException("OrderNewGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull OrderModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        NewOrderConfig cfg = module.guiConfig().newOrder();
        LangService lang = module.core().lang();
        OrderDraft draft = module.service().draft(player.getUniqueId());
        if (draft.material() == Material.AIR || !draft.material().isItem()) {
            draft.setMaterial(cfg.pickItem().defaultMaterial());
        }

        Component title = lang.parse(cfg.title(), player);
        Holder holder = new Holder(player, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        inv.setItem(cfg.cancel().zeroBasedSlot(), cfg.cancel().createItem(player, lang));

        ItemStack pickIcon = new ItemStack(draft.material());
        OrderCatalog.applyEnchantments(pickIcon, draft.enchantments());
        ItemMeta pickMeta = pickIcon.getItemMeta();
        if (pickMeta != null) {
            String matName = WorthItem.formatMaterialName(draft.material());
            pickMeta.displayName(lang.parse(cfg.pickItem().name(), player).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            for (String line : cfg.pickItem().lore()) {
                lore.add(lang.parse(line, player, Placeholder.unparsed("item", matName))
                    .decoration(TextDecoration.ITALIC, false));
            }
            for (String enchLine : OrderCatalog.formatEnchantmentLines(draft.enchantments())) {
                lore.add(lang.parse(cfg.pickItem().enchantLine(), player, Placeholder.unparsed("enchant", enchLine))
                    .decoration(TextDecoration.ITALIC, false));
            }
            pickMeta.lore(lore);
            pickIcon.setItemMeta(pickMeta);
        }
        inv.setItem(cfg.pickItem().zeroBasedSlot(), pickIcon);

        inv.setItem(cfg.amount().zeroBasedSlot(), cfg.amount().createItem(
            player,
            lang,
            Placeholder.unparsed("amount", MoneyFormat.formatStandard(draft.amount()))
        ));

        inv.setItem(cfg.price().zeroBasedSlot(), cfg.price().createItem(
            player,
            lang,
            Placeholder.unparsed("money_formatted", MoneyFormat.formatCompact(draft.pricePerItem()))
        ));

        inv.setItem(cfg.confirm().zeroBasedSlot(), cfg.confirm().createItem(
            player,
            lang,
            Placeholder.unparsed("total_formatted", MoneyFormat.formatCompact(draft.totalCost()))
        ));

        player.openInventory(inv);
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull OrderModule module) {
        Player player = holder.viewer();
        NewOrderConfig cfg = holder.config();

        if (rawSlot == cfg.cancel().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
            OrderYourOrdersGui.open(player, module);
            return;
        }
        if (rawSlot == cfg.pickItem().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            OrderPickItemGui.open(player, module);
            return;
        }
        if (rawSlot == cfg.amount().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            module.inputs().startAmountInput(player);
            return;
        }
        if (rawSlot == cfg.price().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            module.inputs().startPriceInput(player);
            return;
        }
        if (rawSlot == cfg.confirm().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            OrderDraft draft = module.service().draft(player.getUniqueId());
            player.closeInventory();
            module.service().createOrder(player, draft, success -> {
                if (!module.isActive() || !player.isOnline()) return;
                if (success) {
                    OrderYourOrdersGui.open(player, module);
                } else {
                    open(player, module);
                }
            });
        }
    }

    public static void closeAll(@NotNull SealCore core) {
        OrderItemDisplay.closeMatching(core, Holder.class);
    }
}
