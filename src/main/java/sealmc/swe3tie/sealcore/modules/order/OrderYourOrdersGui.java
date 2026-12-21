package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderGuiConfig.YourOrdersConfig;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3-row "Your Orders" GUI showing up to 27 orders owned by the player. When below the player's
 * order limit and fewer than 27 orders are shown, slot 27 displays the "New Order" button.
 */
public final class OrderYourOrdersGui {

    private OrderYourOrdersGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final YourOrdersConfig config;
        private final Map<Integer, String> slotOrderIds = new ConcurrentHashMap<>();
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(@NotNull Player viewer, @NotNull YourOrdersConfig config) {
            this.viewer = viewer;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public YourOrdersConfig config() {
            return this.config;
        }

        @Nullable
        public String orderIdAt(int zeroBasedSlot) {
            return this.slotOrderIds.get(zeroBasedSlot);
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
                throw new IllegalStateException("OrderYourOrdersGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull OrderModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        YourOrdersConfig cfg = module.guiConfig().yourOrders();
        Component title = module.core().lang().parse(cfg.title(), player);
        Holder holder = new Holder(player, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        long now = System.currentTimeMillis();
        List<BuyOrder> own = module.store().ordersByOwner(player.getUniqueId());
        int shown = Math.min(cfg.orderSlots(), own.size());
        for (int i = 0; i < shown; i++) {
            BuyOrder order = own.get(i);
            inv.setItem(i, OrderItemDisplay.buildOrderItem(order, player, cfg.itemName(), cfg.itemLore(), now, module));
            holder.slotOrderIds.put(i, order.id());
        }

        int orderLimit = module.service().resolveLimit(player);
        int newOrderSlot = cfg.newOrder().zeroBasedSlot();
        if (own.size() < orderLimit && !holder.slotOrderIds.containsKey(newOrderSlot)) {
            inv.setItem(newOrderSlot, cfg.newOrder().createItem(player, module.core().lang()));
        }
        player.openInventory(inv);
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull OrderModule module) {
        Player player = holder.viewer();
        YourOrdersConfig cfg = holder.config();

        String orderId = holder.orderIdAt(rawSlot);
        if (orderId != null) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            OrderEditGui.open(player, orderId, module);
            return;
        }

        if (rawSlot == cfg.newOrder().zeroBasedSlot()) {
            if (!player.hasPermission(module.orderConfig().command().createPermission())) {
                module.core().lang().send(player, "core.no-permission");
                return;
            }
            int ownCount = module.store().countOrdersByOwner(player.getUniqueId());
            if (ownCount >= module.service().resolveLimit(player)) {
                return;
            }
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
            OrderNewGui.open(player, module);
        }
    }

    public static void closeAll(@NotNull SealCore core) {
        OrderItemDisplay.closeMatching(core, Holder.class);
    }
}
