package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Immutable GUI configuration parsed from {@code modules/order/gui/order-gui.yml}.
 */
public record OrderGuiConfig(
    @NotNull MainConfig main,
    @NotNull DeliverConfig deliver,
    @NotNull YourOrdersConfig yourOrders,
    @NotNull NewOrderConfig newOrder,
    @NotNull PickItemConfig pickItem,
    @NotNull PickEnchantConfig pickEnchant,
    @NotNull EditOrderConfig editOrder,
    @NotNull CancelConfirmConfig cancelConfirm,
    @NotNull ClaimOrderConfig claimOrder
) {

    public record ButtonTemplate(int slot, @NotNull Material material, @NotNull String name, @NotNull List<String> lore) {
        public ButtonTemplate {
            lore = List.copyOf(lore);
        }

        public int zeroBasedSlot() {
            return Math.max(0, this.slot - 1);
        }

        @NotNull
        public ItemStack createItem(@NotNull Player viewer, @NotNull LangService lang, @NotNull TagResolver... resolvers) {
            return buildDisplayItem(viewer, lang, this.material, this.name, this.lore, resolvers);
        }
    }

    public record CycleButtonConfig<E extends Enum<E>>(
        int slot,
        @NotNull Material material,
        @NotNull String name,
        @NotNull String activePrefix,
        @NotNull String inactivePrefix,
        @NotNull Map<E, String> labels
    ) {
        public CycleButtonConfig {
            labels = Map.copyOf(labels);
        }

        public int zeroBasedSlot() {
            return Math.max(0, this.slot - 1);
        }

        @NotNull
        public ItemStack createItem(
            @NotNull Player viewer,
            @NotNull LangService lang,
            @NotNull E[] order,
            @NotNull E selected,
            @NotNull Function<E, String> defaultLabel
        ) {
            List<String> lines = new ArrayList<>(order.length);
            for (E option : order) {
                String label = this.labels.getOrDefault(option, defaultLabel.apply(option));
                String prefix = option == selected ? this.activePrefix : this.inactivePrefix;
                lines.add(prefix + label);
            }
            return buildDisplayItem(viewer, lang, this.material, this.name, lines);
        }
    }

    public record SearchButtonConfig(
        int slot,
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> lore,
        @NotNull List<String> loreActive
    ) {
        public SearchButtonConfig {
            lore = List.copyOf(lore);
            loreActive = List.copyOf(loreActive);
        }

        public int zeroBasedSlot() {
            return Math.max(0, this.slot - 1);
        }
    }

    public record MainConfig(
        int rows,
        @NotNull String title,
        int orderSlots,
        @NotNull String itemName,
        @NotNull List<String> itemLore,
        @NotNull ButtonTemplate previousPage,
        @NotNull CycleButtonConfig<OrderSort> sort,
        @NotNull CycleButtonConfig<OrderCategory> filter,
        @NotNull ButtonTemplate refresh,
        @NotNull SearchButtonConfig search,
        @NotNull ButtonTemplate yourOrders,
        @NotNull ButtonTemplate nextPage
    ) {
        public MainConfig {
            itemLore = List.copyOf(itemLore);
        }

        public int size() {
            return this.rows * 9;
        }
    }

    public record DeliverConfig(int rows, @NotNull String title) {
        public int size() {
            return this.rows * 9;
        }
    }

    public record YourOrdersConfig(
        int rows,
        @NotNull String title,
        int orderSlots,
        @NotNull String itemName,
        @NotNull List<String> itemLore,
        @NotNull String timeLeftActive,
        @NotNull String timeLeftExpired,
        @NotNull ButtonTemplate newOrder
    ) {
        public YourOrdersConfig {
            itemLore = List.copyOf(itemLore);
        }

        public int size() {
            return this.rows * 9;
        }
    }

    public record PickItemButtonConfig(
        int slot,
        @NotNull Material defaultMaterial,
        @NotNull String name,
        @NotNull List<String> lore,
        @NotNull String enchantLine
    ) {
        public PickItemButtonConfig {
            lore = List.copyOf(lore);
        }

        public int zeroBasedSlot() {
            return Math.max(0, this.slot - 1);
        }
    }

    public record NewOrderConfig(
        int rows,
        @NotNull String title,
        @NotNull ButtonTemplate cancel,
        @NotNull PickItemButtonConfig pickItem,
        @NotNull ButtonTemplate amount,
        @NotNull ButtonTemplate price,
        @NotNull ButtonTemplate confirm
    ) {
        public int size() {
            return this.rows * 9;
        }
    }

    public record PickItemConfig(
        int rows,
        @NotNull String title,
        int itemSlots,
        @NotNull List<String> itemLore,
        @NotNull ButtonTemplate previousPage,
        @NotNull CycleButtonConfig<OrderCategory> filter,
        @NotNull CycleButtonConfig<OrderItemSort> sort,
        @NotNull SearchButtonConfig search,
        @NotNull ButtonTemplate nextPage
    ) {
        public PickItemConfig {
            itemLore = List.copyOf(itemLore);
        }

        public int size() {
            return this.rows * 9;
        }
    }

    public record PickEnchantConfig(
        int rows,
        @NotNull String title,
        int previewSlot,
        @NotNull Material borderMaterial,
        @NotNull List<Integer> borderSlots,
        @NotNull List<Integer> enchantSlots,
        @NotNull String enchantName,
        @NotNull String enchantNameUnselected,
        @NotNull String loreMaxLevel,
        @NotNull String loreUnselected,
        @NotNull String loreSelected,
        @NotNull String loreIncrease,
        @NotNull String loreUnselect,
        @NotNull String loreIncompatible,
        @NotNull ButtonTemplate previousPage,
        @NotNull ButtonTemplate cancel,
        int confirmSlot,
        @NotNull Material confirmMaterial,
        @NotNull String confirmName,
        @NotNull String confirmLoreHeader,
        @NotNull String confirmLoreEntry,
        @NotNull String confirmLoreEmpty,
        @NotNull ButtonTemplate nextPage
    ) {
        public PickEnchantConfig {
            borderSlots = List.copyOf(borderSlots);
            enchantSlots = List.copyOf(enchantSlots);
        }

        public int size() {
            return this.rows * 9;
        }

        public int zeroBasedPreviewSlot() {
            return Math.max(0, this.previewSlot - 1);
        }

        public int zeroBasedConfirmSlot() {
            return Math.max(0, this.confirmSlot - 1);
        }
    }

    public record EditOrderConfig(
        int rows,
        @NotNull String title,
        @NotNull Material borderMaterial,
        @NotNull List<Integer> borderSlots,
        int previewSlot,
        @NotNull String itemName,
        @NotNull List<String> itemLore,
        @NotNull ButtonTemplate cancelOrder,
        @NotNull ButtonTemplate claimOrder
    ) {
        public EditOrderConfig {
            borderSlots = List.copyOf(borderSlots);
            itemLore = List.copyOf(itemLore);
        }

        public int size() {
            return this.rows * 9;
        }

        public int zeroBasedPreviewSlot() {
            return Math.max(0, this.previewSlot - 1);
        }
    }

    public record CancelConfirmConfig(
        int rows,
        @NotNull String title,
        @NotNull ButtonTemplate cancel,
        int previewSlot,
        @NotNull String itemName,
        @NotNull List<String> itemLore,
        @NotNull ButtonTemplate confirm
    ) {
        public CancelConfirmConfig {
            itemLore = List.copyOf(itemLore);
        }

        public int size() {
            return this.rows * 9;
        }

        public int zeroBasedPreviewSlot() {
            return Math.max(0, this.previewSlot - 1);
        }
    }

    public record ClaimOrderConfig(
        int rows,
        @NotNull String title,
        int itemSlots,
        @NotNull String itemName,
        int orderSlot,
        @NotNull String orderItemName,
        @NotNull List<String> orderItemLore,
        @NotNull ButtonTemplate previousPage,
        @NotNull ButtonTemplate dropAll,
        @NotNull ButtonTemplate nextPage
    ) {
        public ClaimOrderConfig {
            orderItemLore = List.copyOf(orderItemLore);
        }

        public int size() {
            return this.rows * 9;
        }

        public int zeroBasedOrderSlot() {
            return Math.max(0, this.orderSlot - 1);
        }
    }

    @NotNull
    public static OrderGuiConfig load(@Nullable ConfigurationSection root) {
        return new OrderGuiConfig(
            loadMain(root != null ? root.getConfigurationSection("main") : null),
            loadDeliver(root != null ? root.getConfigurationSection("deliver") : null),
            loadYourOrders(root != null ? root.getConfigurationSection("your-orders") : null),
            loadNewOrder(root != null ? root.getConfigurationSection("new-order") : null),
            loadPickItem(root != null ? root.getConfigurationSection("pick-item") : null),
            loadPickEnchant(root != null ? root.getConfigurationSection("pick-enchant") : null),
            loadEditOrder(root != null ? root.getConfigurationSection("edit-order") : null),
            loadCancelConfirm(root != null ? root.getConfigurationSection("cancel-confirm") : null),
            loadClaimOrder(root != null ? root.getConfigurationSection("claim-order") : null)
        );
    }

    @NotNull
    private static MainConfig loadMain(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 6) : 6, 6);
        int maxSlot = rows * 9;
        ConfigurationSection items = sec != null ? sec.getConfigurationSection("items") : null;
        return new MainConfig(
            rows,
            string(sec, "title", "<dark_gray>đơɴ ʜàɴɢ — {PAGE}/{MAX_PAGE}"),
            sec != null ? Math.clamp(sec.getInt("order-slots", 45), 1, 45) : 45,
            string(sec, "item-name", "<white>Đơn hàng của <#9CC0D9>{PLAYER}"),
            list(sec, "item-lore", List.of(
                "<white>Số lượng: <#9CC0D9>{AMOUNT} <white>{ITEM}",
                "<white>Giá mỗi item: <green>${MONEY_FORMATTED}",
                "<#bfbfbf>Đã giao: <#7590a3>{DELIVERED}<#bfbfbf>/<#7590a3>{AMOUNT}",
                "<#bfbfbf>Đã trả: <#7590a3>{PAID_FORMATTED}<#bfbfbf>/<#7590a3>{ORDERED_MONEY}",
                "<gray>Nhấp để giao hàng cho <#9CC0D9>{PLAYER}"
            )),
            readButton(items, "previous-page", 46, maxSlot, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ",
                List.of("<white>Nhấp để quay về trang trước")),
            readOrderSortButton(items != null ? items.getConfigurationSection("sort") : null, 48, maxSlot),
            readCategoryButton(items != null ? items.getConfigurationSection("filter") : null, 49, maxSlot),
            readButton(items, "refresh", 50, maxSlot, Material.MAP, "<#9CC0D9>đơɴ ʜàɴɢ",
                List.of("<white>Nhấp để làm mới")),
            readSearchButton(items != null ? items.getConfigurationSection("search") : null, 51, maxSlot),
            readButton(items, "your-orders", 52, maxSlot, Material.CHEST, "<#9CC0D9>đơɴ ʜàɴɢ ᴄủᴀ ʙạɴ",
                List.of("<white>Nhấp để xem đơn hàng của bạn")),
            readButton(items, "next-page", 54, maxSlot, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ",
                List.of("<white>Nhấp để sang trang sau"))
        );
    }

    @NotNull
    private static DeliverConfig loadDeliver(@Nullable ConfigurationSection sec) {
        return new DeliverConfig(
            clampRows(sec != null ? sec.getInt("rows", 4) : 4, 4),
            string(sec, "title", "<dark_gray>ᴄʜᴏ ᴠậᴛ ᴘʜẩᴍ ᴠàᴏ đâʏ để ɢɪᴀᴏ")
        );
    }

    @NotNull
    private static YourOrdersConfig loadYourOrders(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 3) : 3, 3);
        int maxSlot = rows * 9;
        return new YourOrdersConfig(
            rows,
            string(sec, "title", "<dark_gray>đơɴ ʜàɴɢ ᴄủᴀ ʙạɴ"),
            sec != null ? Math.clamp(sec.getInt("order-slots", 27), 1, 27) : 27,
            string(sec, "item-name", "<white>Đơn hàng của <#9CC0D9>{PLAYER}"),
            list(sec, "item-lore", List.of(
                "<white>Số lượng: <#9CC0D9>{AMOUNT} <white>{ITEM}",
                "<white>Giá mỗi item: <green>${MONEY_FORMATTED}",
                "<#bfbfbf>Đã giao: <#7590a3>{DELIVERED}<#bfbfbf>/<#7590a3>{AMOUNT}",
                "<#bfbfbf>Đã trả: <#7590a3>{PAID_FORMATTED}<#bfbfbf>/<#7590a3>{ORDERED_MONEY}",
                "<gray>Hết hạn trong: {TIME_LEFT}"
            )),
            string(sec, "time-left-active", "<#9CC0D9>{TIME}"),
            string(sec, "time-left-expired", "<red>Đã hết hạn"),
            readButton(sec, "new-order", 27, maxSlot, Material.MAP, "<#9CC0D9>ᴛạᴏ đơɴ ᴍớɪ",
                List.of("<white>Nhấp để tạo đơn hàng mới"))
        );
    }

    @NotNull
    private static NewOrderConfig loadNewOrder(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 3) : 3, 3);
        int maxSlot = rows * 9;
        ConfigurationSection pickSec = sec != null ? sec.getConfigurationSection("pick-item") : null;
        return new NewOrderConfig(
            rows,
            string(sec, "title", "<dark_gray>ᴛạᴏ đơɴ ʜàɴɢ ᴍớɪ"),
            readButton(sec, "cancel", 11, maxSlot, Material.RED_STAINED_GLASS_PANE, "<red>ʜᴜỷ ʙỏ",
                List.of("<white>Nhấp để huỷ bỏ")),
            new PickItemButtonConfig(
                clampSlot(pickSec != null ? pickSec.getInt("slot", 13) : 13, maxSlot),
                material(pickSec, "default-material", Material.STONE),
                string(pickSec, "name", "<#9CC0D9>ᴄʜọɴ ᴠậᴛ ᴘʜẩᴍ"),
                list(pickSec, "lore", List.of(
                    "<white>Hiện tại: <#9CC0D9>{ITEM}",
                    "<gray>Nhấp để thay đổi vật phẩm"
                )),
                string(pickSec, "enchant-line", "<gray>▪ {ENCHANT}")
            ),
            readButton(sec, "amount", 14, maxSlot, Material.CHEST, "<#9CC0D9>ѕố ʟượɴɢ",
                List.of(
                    "<white>Hiện tại: <#9CC0D9>{AMOUNT}",
                    "<gray>Nhấp để thay đổi số lượng"
                )),
            readButton(sec, "price", 15, maxSlot, Material.EMERALD, "<#9CC0D9>ɢɪá ᴍỗɪ ɪᴛᴇᴍ",
                List.of(
                    "<white>Hiện tại: <green>${MONEY_FORMATTED}",
                    "<gray>Nhấp để thay đổi giá mỗi item"
                )),
            readButton(sec, "confirm", 17, maxSlot, Material.LIME_STAINED_GLASS_PANE, "<green>хáᴄ ɴʜậɴ",
                List.of(
                    "<white>Nhấp để xác nhận tạo đơn hàng này",
                    "<gray>Tổng chi phí: <green>${TOTAL_FORMATTED}"
                ))
        );
    }

    @NotNull
    private static PickItemConfig loadPickItem(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 6) : 6, 6);
        int maxSlot = rows * 9;
        ConfigurationSection items = sec != null ? sec.getConfigurationSection("items") : null;
        return new PickItemConfig(
            rows,
            string(sec, "title", "<dark_gray>ᴄʜọɴ ᴠậᴛ ᴘʜẩᴍ — {PAGE}/{MAX_PAGE}"),
            sec != null ? Math.clamp(sec.getInt("item-slots", 45), 1, 45) : 45,
            list(sec, "item-lore", List.of("<white>Nhấp để chọn vật phẩm này")),
            readButton(items, "previous-page", 46, maxSlot, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ",
                List.of("<white>Nhấp để quay về trang trước")),
            readCategoryButton(items != null ? items.getConfigurationSection("filter") : null, 49, maxSlot),
            readItemSortButton(items != null ? items.getConfigurationSection("sort") : null, 50, maxSlot),
            readSearchButton(items != null ? items.getConfigurationSection("search") : null, 51, maxSlot),
            readButton(items, "next-page", 54, maxSlot, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ",
                List.of("<white>Nhấp để sang trang sau"))
        );
    }

    @NotNull
    private static PickEnchantConfig loadPickEnchant(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 6) : 6, 6);
        int maxSlot = rows * 9;
        List<Integer> defaultEnchantSlots = new ArrayList<>();
        for (int s = 3; s <= 9; s++) defaultEnchantSlots.add(s);
        for (int s = 12; s <= 45; s++) defaultEnchantSlots.add(s);
        ConfigurationSection confirmSec = sec != null ? sec.getConfigurationSection("confirm") : null;
        return new PickEnchantConfig(
            rows,
            string(sec, "title", "<dark_gray>ᴄʜọɴ ᴘʜù ᴘʜéᴘ — {PAGE}/{MAX_PAGE}"),
            clampSlot(sec != null ? sec.getInt("preview-slot", 1) : 1, maxSlot),
            material(sec, "border-material", Material.GRAY_STAINED_GLASS_PANE),
            intList(sec, "border-slots", List.of(2, 10, 11)),
            intList(sec, "enchant-slots", defaultEnchantSlots),
            string(sec, "enchant-name", "<#9CC0D9>{ENCHANTMENT_NAME} {LEVEL}"),
            string(sec, "enchant-name-unselected", "<white>{ENCHANTMENT_NAME}"),
            string(sec, "lore-max-level", "<white>Cấp tối đa: <#9CC0D9>{MAX_LEVEL}"),
            string(sec, "lore-unselected", "<white>Nhấp để chọn phù phép này"),
            string(sec, "lore-selected", "<green>Đã chọn phù phép này với cấp độ {LEVEL}"),
            string(sec, "lore-increase", "<gray>Nhấp để tăng cấp độ"),
            string(sec, "lore-unselect", "<gray>Nhấp để bỏ chọn"),
            string(sec, "lore-incompatible", "<red>Không thể ghép với <#9CC0D9>{INCOMPATIBLE_ENCHANTMENT}"),
            readButton(sec, "previous-page", 46, maxSlot, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ",
                List.of("<white>Nhấp để quay về trang trước")),
            readButton(sec, "cancel", 47, maxSlot, Material.RED_STAINED_GLASS_PANE, "<red>ʜᴜỷ ʙỏ",
                List.of("<white>Nhấp để huỷ bỏ")),
            clampSlot(confirmSec != null ? confirmSec.getInt("slot", 53) : 53, maxSlot),
            material(confirmSec, "material", Material.LIME_STAINED_GLASS_PANE),
            string(confirmSec, "name", "<green>хáᴄ ɴʜậɴ"),
            string(confirmSec, "lore-header", "<white>Nhấp để chọn các enchant này:"),
            string(confirmSec, "lore-entry", "  <gray>{ENCHANT}"),
            string(confirmSec, "lore-empty", "  <gray>Không có"),
            readButton(sec, "next-page", 54, maxSlot, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ",
                List.of("<white>Nhấp để sang trang sau"))
        );
    }

    @NotNull
    private static EditOrderConfig loadEditOrder(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 3) : 3, 3);
        int maxSlot = rows * 9;
        return new EditOrderConfig(
            rows,
            string(sec, "title", "<dark_gray>ᴄʜỉɴʜ ѕửᴀ đơɴ ʜàɴɢ"),
            material(sec, "border-material", Material.GRAY_STAINED_GLASS_PANE),
            intList(sec, "border-slots", List.of(1, 2, 3, 10, 12, 19, 20, 21)),
            clampSlot(sec != null ? sec.getInt("preview-slot", 11) : 11, maxSlot),
            string(sec, "item-name", "<white>Đơn hàng của <#9CC0D9>{PLAYER}"),
            list(sec, "item-lore", List.of(
                "<white>Số lượng: <#9CC0D9>{AMOUNT} <white>{ITEM}",
                "<white>Giá mỗi item: <green>${MONEY_FORMATTED}",
                "<#bfbfbf>Đã giao: <#7590a3>{DELIVERED}<#bfbfbf>/<#7590a3>{AMOUNT}",
                "<#bfbfbf>Đã trả: <#7590a3>{PAID_FORMATTED}<#bfbfbf>/<#7590a3>{ORDERED_MONEY}",
                "<gray>Hết hạn trong: {TIME_LEFT}",
                "<gray>Chưa nhận: <#9CC0D9>{UNCLAIMED}"
            )),
            readButton(sec, "cancel-order", 15, maxSlot, Material.RED_STAINED_GLASS_PANE, "<red>ʜᴜỷ đơɴ",
                List.of("<white>Nhấp để huỷ đơn hàng này")),
            readButton(sec, "claim-order", 16, maxSlot, Material.DISPENSER, "<#9CC0D9>ʟấʏ ᴠậᴛ ᴘʜẩᴍ",
                List.of("<white>Nhấp để lấy vật phẩm đã giao"))
        );
    }

    @NotNull
    private static CancelConfirmConfig loadCancelConfirm(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 3) : 3, 3);
        int maxSlot = rows * 9;
        return new CancelConfirmConfig(
            rows,
            string(sec, "title", "<dark_gray>хáᴄ ɴʜậɴ ʜᴜỷ đơɴ"),
            readButton(sec, "cancel", 12, maxSlot, Material.RED_STAINED_GLASS_PANE, "<red>ʜᴜỷ ʙỏ",
                List.of("<white>Nhấp để quay lại")),
            clampSlot(sec != null ? sec.getInt("preview-slot", 14) : 14, maxSlot),
            string(sec, "item-name", "<white>Đơn hàng của <#9CC0D9>{PLAYER}"),
            list(sec, "item-lore", List.of(
                "<white>Số lượng: <#9CC0D9>{AMOUNT} <white>{ITEM}",
                "<white>Giá mỗi item: <green>${MONEY_FORMATTED}",
                "<#bfbfbf>Đã giao: <#7590a3>{DELIVERED}<#bfbfbf>/<#7590a3>{AMOUNT}",
                "<#bfbfbf>Đã trả: <#7590a3>{PAID_FORMATTED}<#bfbfbf>/<#7590a3>{ORDERED_MONEY}",
                "<gray>Hết hạn trong: {TIME_LEFT}",
                "<white>Bạn đang huỷ đơn hàng này"
            )),
            readButton(sec, "confirm", 16, maxSlot, Material.LIME_STAINED_GLASS_PANE, "<green>хáᴄ ɴʜậɴ",
                List.of("<white>Nhấp để huỷ đơn và hoàn lại <green>${REFUND_FORMATTED}"))
        );
    }

    @NotNull
    private static ClaimOrderConfig loadClaimOrder(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 6) : 6, 6);
        int maxSlot = rows * 9;
        return new ClaimOrderConfig(
            rows,
            string(sec, "title", "<dark_gray>ʟấʏ ᴠậᴛ ᴘʜẩᴍ — {PAGE}/{MAX_PAGE}"),
            sec != null ? Math.clamp(sec.getInt("item-slots", 45), 1, 45) : 45,
            string(sec, "item-name", "<white>{ITEM_NAME}"),
            clampSlot(sec != null ? sec.getInt("order-slot", 50) : 50, maxSlot),
            string(sec, "order-item-name", "<white>Đơn hàng của <#9CC0D9>{PLAYER}"),
            list(sec, "order-item-lore", List.of(
                "<white>Số lượng: <#9CC0D9>{AMOUNT} <white>{ITEM}",
                "<white>Giá mỗi item: <green>${MONEY_FORMATTED}",
                "<#bfbfbf>Đã giao: <#7590a3>{DELIVERED}<#bfbfbf>/<#7590a3>{AMOUNT}",
                "<#bfbfbf>Đã trả: <#7590a3>{PAID_FORMATTED}<#bfbfbf>/<#7590a3>{ORDERED_MONEY}",
                "<gray>Hết hạn trong: {TIME_LEFT}"
            )),
            readButton(sec, "previous-page", 46, maxSlot, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ",
                List.of("<white>Nhấp để quay về trang trước")),
            readButton(sec, "drop-all", 53, maxSlot, Material.DISPENSER, "<#9CC0D9>ᴛʜả ᴠậᴛ ᴘʜẩᴍ",
                List.of("<white>Nhấp để thả tất cả vật phẩm trong trang này")),
            readButton(sec, "next-page", 54, maxSlot, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ",
                List.of("<white>Nhấp để sang trang sau"))
        );
    }

    @NotNull
    private static CycleButtonConfig<OrderSort> readOrderSortButton(@Nullable ConfigurationSection sec, int defaultSlot, int maxSlot) {
        EnumMap<OrderSort, String> labels = new EnumMap<>(OrderSort.class);
        ConfigurationSection labelSec = sec != null ? sec.getConfigurationSection("labels") : null;
        for (OrderSort sort : OrderSort.values()) {
            labels.put(sort, string(labelSec, sort.id(), sort.defaultLabel()));
        }
        return new CycleButtonConfig<>(
            clampSlot(sec != null ? sec.getInt("slot", defaultSlot) : defaultSlot, maxSlot),
            material(sec, "material", Material.CAULDRON),
            string(sec, "name", "<#9CC0D9>ѕắᴘ хếᴘ"),
            string(sec, "active-prefix", "<#9CC0D9>▪ "),
            string(sec, "inactive-prefix", "<white>▪ "),
            labels
        );
    }

    @NotNull
    private static CycleButtonConfig<OrderItemSort> readItemSortButton(@Nullable ConfigurationSection sec, int defaultSlot, int maxSlot) {
        EnumMap<OrderItemSort, String> labels = new EnumMap<>(OrderItemSort.class);
        ConfigurationSection labelSec = sec != null ? sec.getConfigurationSection("labels") : null;
        for (OrderItemSort sort : OrderItemSort.values()) {
            labels.put(sort, string(labelSec, sort.id(), sort.defaultLabel()));
        }
        return new CycleButtonConfig<>(
            clampSlot(sec != null ? sec.getInt("slot", defaultSlot) : defaultSlot, maxSlot),
            material(sec, "material", Material.CAULDRON),
            string(sec, "name", "<#9CC0D9>ѕắᴘ хếᴘ"),
            string(sec, "active-prefix", "<#9CC0D9>▪ "),
            string(sec, "inactive-prefix", "<white>▪ "),
            labels
        );
    }

    @NotNull
    private static CycleButtonConfig<OrderCategory> readCategoryButton(@Nullable ConfigurationSection sec, int defaultSlot, int maxSlot) {
        EnumMap<OrderCategory, String> labels = new EnumMap<>(OrderCategory.class);
        ConfigurationSection labelSec = sec != null ? sec.getConfigurationSection("labels") : null;
        for (OrderCategory cat : OrderCategory.values()) {
            labels.put(cat, string(labelSec, cat.id(), cat.defaultLabel()));
        }
        return new CycleButtonConfig<>(
            clampSlot(sec != null ? sec.getInt("slot", defaultSlot) : defaultSlot, maxSlot),
            material(sec, "material", Material.HOPPER),
            string(sec, "name", "<#9CC0D9>ʟọᴄ"),
            string(sec, "active-prefix", "<#9CC0D9>▪ "),
            string(sec, "inactive-prefix", "<white>▪ "),
            labels
        );
    }

    @NotNull
    private static SearchButtonConfig readSearchButton(@Nullable ConfigurationSection sec, int defaultSlot, int maxSlot) {
        return new SearchButtonConfig(
            clampSlot(sec != null ? sec.getInt("slot", defaultSlot) : defaultSlot, maxSlot),
            material(sec, "material", Material.OAK_SIGN),
            string(sec, "name", "<#9CC0D9>ᴛìᴍ ᴋɪếᴍ"),
            list(sec, "lore", List.of("<white>Nhấp để tìm kiếm")),
            list(sec, "lore-active", List.of(
                "<white>Đang lọc: <#9CC0D9>{QUERY}",
                "<white>Chuột trái để tìm mới",
                "<gray>Chuột phải để xoá lọc"
            ))
        );
    }

    @NotNull
    private static ButtonTemplate readButton(
        @Nullable ConfigurationSection parent,
        @NotNull String key,
        int defaultSlot,
        int maxSlot,
        @NotNull Material defaultMaterial,
        @NotNull String defaultName,
        @NotNull List<String> defaultLore
    ) {
        ConfigurationSection sec = parent != null ? parent.getConfigurationSection(key) : null;
        return new ButtonTemplate(
            clampSlot(sec != null ? sec.getInt("slot", defaultSlot) : defaultSlot, maxSlot),
            material(sec, "material", defaultMaterial),
            string(sec, "name", defaultName),
            list(sec, "lore", defaultLore)
        );
    }

    @NotNull
    public static ItemStack buildDisplayItem(
        @NotNull Player viewer,
        @NotNull LangService lang,
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> loreLines,
        @NotNull TagResolver... resolvers
    ) {
        Material safeMat = material.isAir() || !material.isItem() ? Material.STONE : material;
        ItemStack stack = new ItemStack(safeMat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(lang.parse(name, viewer, resolvers).decoration(TextDecoration.ITALIC, false));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(lang.parse(line, viewer, resolvers).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static int clampRows(int value, int fallback) {
        return value >= 1 && value <= 6 ? value : fallback;
    }

    private static int clampSlot(int value, int maxSlot) {
        return Math.max(1, Math.min(maxSlot, value));
    }

    @NotNull
    private static String string(@Nullable ConfigurationSection sec, @NotNull String path, @NotNull String fallback) {
        if (sec == null) return fallback;
        String value = sec.getString(path);
        return value != null ? value : fallback;
    }

    @NotNull
    private static List<String> list(@Nullable ConfigurationSection sec, @NotNull String path, @NotNull List<String> fallback) {
        if (sec == null || !sec.isList(path)) return fallback;
        return sec.getStringList(path);
    }

    @NotNull
    private static List<Integer> intList(@Nullable ConfigurationSection sec, @NotNull String path, @NotNull List<Integer> fallback) {
        if (sec == null || !sec.isList(path)) return fallback;
        List<Integer> list = sec.getIntegerList(path);
        return list.isEmpty() ? fallback : list;
    }

    @NotNull
    private static Material material(@Nullable ConfigurationSection sec, @NotNull String path, @NotNull Material fallback) {
        if (sec == null) return fallback;
        String raw = sec.getString(path);
        if (raw == null || raw.isBlank()) return fallback;
        Material parsed = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
        return parsed != null ? parsed : fallback;
    }
}
