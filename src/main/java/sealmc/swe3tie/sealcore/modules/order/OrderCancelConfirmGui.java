package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderGuiConfig.CancelConfirmConfig;

/**
 * 3-row confirmation GUI before cancelling a buy order and refunding unspent escrow.
 */
public final class OrderCancelConfirmGui {

    private OrderCancelConfirmGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final String orderId;
        private final CancelConfirmConfig config;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(@NotNull Player viewer, @NotNull String orderId, @NotNull CancelConfirmConfig config) {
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
        public CancelConfirmConfig config() {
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
                throw new IllegalStateException("OrderCancelConfirmGui inventory not initialized");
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

        CancelConfirmConfig cfg = module.guiConfig().cancelConfirm();
        LangService lang = module.core().lang();
        Component title = lang.parse(cfg.title(), player);

        Holder holder = new Holder(player, orderId, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        long now = System.currentTimeMillis();
        inv.setItem(cfg.cancel().zeroBasedSlot(), cfg.cancel().createItem(player, lang));
        inv.setItem(cfg.zeroBasedPreviewSlot(), OrderItemDisplay.buildOrderItem(order, player, cfg.itemName(), cfg.itemLore(), now, module));
        inv.setItem(cfg.confirm().zeroBasedSlot(), cfg.confirm().createItem(
            player,
            lang,
            Placeholder.unparsed("refund_formatted", MoneyFormat.formatCompact(order.unspentMoney()))
        ));

        player.openInventory(inv);
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull OrderModule module) {
        Player player = holder.viewer();
        CancelConfirmConfig cfg = holder.config();

        if (rawSlot == cfg.cancel().zeroBasedSlot() || rawSlot == cfg.zeroBasedPreviewSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
            OrderEditGui.open(player, holder.orderId(), module);
            return;
        }
        if (rawSlot == cfg.confirm().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.closeInventory();
            module.service().cancelOrder(player, holder.orderId(), success -> {
                if (!module.isActive() || !player.isOnline()) return;
                if (success) {
                    OrderYourOrdersGui.open(player, module);
                } else {
                    OrderEditGui.open(player, holder.orderId(), module);
                }
            });
        }
    }

    public static void closeAll(@NotNull SealCore core) {
        OrderItemDisplay.closeMatching(core, Holder.class);
    }
}
