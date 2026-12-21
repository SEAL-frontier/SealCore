package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderData.DeliveredStack;
import sealmc.swe3tie.sealcore.modules.order.OrderGuiConfig.ClaimOrderConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * 6-row Claim Order GUI for retrieving delivered items.
 * <p>
 * Actions (Left/Shift-click to take, {@code Q} to drop 1, {@code Ctrl+Q} to drop stack, and Slot 53
 * to drop all remaining items on the current page) mutate slots in-place without auto-refreshing.
 * After using Slot 53, clicking Next Page resets to page 1.
 */
public final class OrderClaimGui {

    private OrderClaimGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final String orderId;
        private final ClaimOrderConfig config;
        private final String[] slotDeliveryIds;
        private final int currentPage;
        private final int maxPage;
        private boolean resetToPageOneOnNext;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(
            @NotNull Player viewer,
            @NotNull String orderId,
            @NotNull ClaimOrderConfig config,
            int currentPage,
            int maxPage
        ) {
            this.viewer = viewer;
            this.orderId = orderId;
            this.config = config;
            this.slotDeliveryIds = new String[config.itemSlots()];
            this.currentPage = currentPage;
            this.maxPage = maxPage;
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
        public ClaimOrderConfig config() {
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
                throw new IllegalStateException("OrderClaimGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull String orderId, int requestedPage, @NotNull OrderModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        BuyOrder order = module.store().findById(orderId);
        if (order == null || !order.ownerUuid().equals(player.getUniqueId())) {
            module.service().sendError(player, "order.order-not-found");
            OrderYourOrdersGui.open(player, module);
            return;
        }

        ClaimOrderConfig cfg = module.guiConfig().claimOrder();
        LangService lang = module.core().lang();
        List<DeliveredStack> all = module.store().deliveries(orderId);
        int maxPage = OrderService.totalPages(all.size(), cfg.itemSlots());
        int page = Math.clamp(requestedPage, 1, maxPage);

        Component title = lang.parse(cfg.title(), player,
            Placeholder.unparsed("page", Integer.toString(page)),
            Placeholder.unparsed("max_page", Integer.toString(maxPage)));

        Holder holder = new Holder(player, orderId, cfg, page, maxPage);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        List<DeliveredStack> slice = OrderService.pageSlice(all, page, cfg.itemSlots());
        for (int i = 0; i < slice.size(); i++) {
            DeliveredStack stack = slice.get(i);
            inv.setItem(i, buildDeliveredDisplay(stack, player, cfg.itemName(), lang));
            holder.slotDeliveryIds[i] = stack.id();
        }

        if (page > 1) {
            inv.setItem(cfg.previousPage().zeroBasedSlot(), cfg.previousPage().createItem(player, lang));
        }
        long now = System.currentTimeMillis();
        inv.setItem(cfg.zeroBasedOrderSlot(), OrderItemDisplay.buildOrderItem(
            order, player, cfg.orderItemName(), cfg.orderItemLore(), now, module
        ));
        inv.setItem(cfg.dropAll().zeroBasedSlot(), cfg.dropAll().createItem(player, lang));
        if (page < maxPage) {
            inv.setItem(cfg.nextPage().zeroBasedSlot(), cfg.nextPage().createItem(player, lang));
        }

        player.openInventory(inv);
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull ClickType clickType, @NotNull OrderModule module) {
        Player player = holder.viewer();
        ClaimOrderConfig cfg = holder.config();

        if (rawSlot == cfg.previousPage().zeroBasedSlot() && holder.currentPage > 1) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(player, holder.orderId, holder.currentPage - 1, module);
            return;
        }
        if (rawSlot == cfg.nextPage().zeroBasedSlot() && (holder.currentPage < holder.maxPage || holder.resetToPageOneOnNext)) {
            holder.suppressCloseReturn();
            int nextPage = holder.resetToPageOneOnNext ? 1 : holder.currentPage + 1;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            open(player, holder.orderId, nextPage, module);
            return;
        }
        if (rawSlot == cfg.zeroBasedOrderSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            OrderEditGui.open(player, holder.orderId, module);
            return;
        }
        if (rawSlot == cfg.dropAll().zeroBasedSlot()) {
            List<String> ids = new ArrayList<>();
            for (String id : holder.slotDeliveryIds) {
                if (id != null) ids.add(id);
            }
            if (ids.isEmpty()) return;

            module.service().dropPage(player, holder.orderId, ids);
            for (int i = 0; i < holder.slotDeliveryIds.length; i++) {
                if (holder.slotDeliveryIds[i] != null) {
                    holder.slotDeliveryIds[i] = null;
                    holder.getInventory().setItem(i, null);
                }
            }
            if (module.store().countUnclaimedStacks(holder.orderId) > 0) {
                holder.resetToPageOneOnNext = true;
                holder.getInventory().setItem(cfg.nextPage().zeroBasedSlot(), cfg.nextPage().createItem(player, module.core().lang()));
            }
            return;
        }

        if (rawSlot < 0 || rawSlot >= holder.slotDeliveryIds.length) return;
        String deliveryId = holder.slotDeliveryIds[rawSlot];
        if (deliveryId == null) return;

        if (clickType == ClickType.DROP) {
            ItemStack remaining = module.service().dropOne(player, holder.orderId, deliveryId);
            updateSlotDisplay(holder, rawSlot, remaining, module.core().lang());
            return;
        }
        if (clickType == ClickType.CONTROL_DROP) {
            if (module.service().dropStack(player, holder.orderId, deliveryId)) {
                updateSlotDisplay(holder, rawSlot, null, module.core().lang());
            }
            return;
        }
        if (clickType == ClickType.LEFT || clickType == ClickType.SHIFT_LEFT) {
            ItemStack remaining = module.service().claimToInventory(player, holder.orderId, deliveryId);
            updateSlotDisplay(holder, rawSlot, remaining, module.core().lang());
        }
    }

    private static void updateSlotDisplay(
        @NotNull Holder holder,
        int slot,
        @Nullable ItemStack remaining,
        @NotNull LangService lang
    ) {
        if (remaining == null) {
            holder.slotDeliveryIds[slot] = null;
            holder.getInventory().setItem(slot, null);
            return;
        }
        applyDisplayName(remaining, holder.viewer(), holder.config().itemName(), lang);
        holder.getInventory().setItem(slot, remaining);
    }

    @NotNull
    private static ItemStack buildDeliveredDisplay(
        @NotNull DeliveredStack stack,
        @NotNull Player viewer,
        @NotNull String nameTemplate,
        @NotNull LangService lang
    ) {
        ItemStack item = ItemStack.deserializeBytes(stack.itemBytes());
        applyDisplayName(item, viewer, nameTemplate, lang);
        return item;
    }

    private static void applyDisplayName(
        @NotNull ItemStack item,
        @NotNull Player viewer,
        @NotNull String nameTemplate,
        @NotNull LangService lang
    ) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && !meta.hasDisplayName()) {
            String baseName = OrderCatalog.plainDisplayName(item);
            meta.displayName(lang.parse(nameTemplate, viewer, Placeholder.unparsed("item_name", baseName))
                .decoration(TextDecoration.ITALIC, false));
            item.setItemMeta(meta);
        }
    }

    public static void closeAll(@NotNull SealCore core) {
        OrderItemDisplay.closeMatching(core, Holder.class);
    }
}
