package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.modules.order.OrderGuiConfig.DeliverConfig;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 4-row free-placement delivery GUI. On close/ESC, all matching items (including inside Shulker Boxes)
 * are delivered to the order, invalid/excess items and Shulker Boxes are returned, and the viewer
 * returns to {@link OrderMainGui}.
 */
public final class OrderDeliverGui {

    private OrderDeliverGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final String orderId;
        private final AtomicBoolean processed = new AtomicBoolean();
        private Inventory inventory;

        public Holder(@NotNull Player viewer, @NotNull String orderId) {
            this.viewer = viewer;
            this.orderId = orderId;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public String orderId() {
            return this.orderId;
        }

        public boolean markProcessed() {
            return this.processed.compareAndSet(false, true);
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("OrderDeliverGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player viewer, @NotNull String orderId, @NotNull OrderModule module) {
        if (!module.isActive() || !viewer.isOnline()) return;

        DeliverConfig cfg = module.guiConfig().deliver();
        Component title = module.core().lang().parse(cfg.title(), viewer);
        Holder holder = new Holder(viewer, orderId);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        viewer.openInventory(inv);
    }

    public static void flushAndCloseAll(@NotNull OrderModule module) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            Inventory top = online.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof Holder holder) {
                if (holder.markProcessed()) {
                    module.service().processDelivery(online, holder.orderId(), top);
                }
                online.closeInventory();
            }
        }
    }
}
