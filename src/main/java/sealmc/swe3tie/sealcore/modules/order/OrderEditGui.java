package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderGuiConfig.EditOrderConfig;

import java.util.List;

/**
 * 3-row Edit Order GUI allowing the owner to cancel the order or claim delivered items.
 */
public final class OrderEditGui {

    private OrderEditGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final String orderId;
        private final EditOrderConfig config;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(@NotNull Player viewer, @NotNull String orderId, @NotNull EditOrderConfig config) {
            this.viewer = viewer;
            this.orderId = orderId;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public String orderId() {
            return this.orderId;
        }

        @NotNull
        public EditOrderConfig config() {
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
                throw new IllegalStateException("OrderEditGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull String orderId, @NotNull OrderModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        BuyOrder order = module.store().findById(orderId);
        if (order == null || !order.ownerUuid().equals(player.getUniqueId())) {
            module.service().sendError(player, "order.order-not-found");
            OrderYourOrdersGui.open(player, module);
            return;
        }

        EditOrderConfig cfg = module.guiConfig().editOrder();
        LangService lang = module.core().lang();
        Component title = lang.parse(cfg.title(), player);

        Holder holder = new Holder(player, orderId, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        ItemStack border = OrderGuiConfig.buildDisplayItem(player, lang, cfg.borderMaterial(), " ", List.of());
        for (int oneBased : cfg.borderSlots()) {
            int slot = oneBased - 1;
            if (slot >= 0 && slot < inv.getSize()) {
                inv.setItem(slot, border.clone());
            }
        }

        long now = System.currentTimeMillis();
        inv.setItem(cfg.zeroBasedPreviewSlot(), OrderItemDisplay.buildOrderItem(order, player, cfg.itemName(), cfg.itemLore(), now, module));
        inv.setItem(cfg.cancelOrder().zeroBasedSlot(), cfg.cancelOrder().createItem(player, lang));
        inv.setItem(cfg.claimOrder().zeroBasedSlot(), cfg.claimOrder().createItem(player, lang));

        player.openInventory(inv);
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull OrderModule module) {
        Player player = holder.viewer();
        EditOrderConfig cfg = holder.config();

        if (rawSlot == cfg.cancelOrder().zeroBasedSlot()) {
            int unclaimed = module.store().countUnclaimedStacks(holder.orderId());
            if (unclaimed > 0) {
                module.service().sendError(player, "order.cancel-claim-first",
                    net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("count", Integer.toString(unclaimed)));
                return;
            }
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
            OrderCancelConfirmGui.open(player, holder.orderId(), module);
            return;
        }
        if (rawSlot == cfg.claimOrder().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
            OrderClaimGui.open(player, holder.orderId(), 1, module);
        }
    }

    public static void closeAll(@NotNull SealCore core) {
        OrderItemDisplay.closeMatching(core, Holder.class);
    }
}
