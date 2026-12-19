package sealmc.swe3tie.sealcore.modules.auction;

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

/**
 * Immutable GUI configuration parsed from {@code modules/auction/gui/auction-gui.yml}.
 */
public record AuctionGuiConfig(
    @NotNull MainConfig main,
    @NotNull ConfirmBuyConfig confirmBuy,
    @NotNull YourItemsConfig yourItems,
    @NotNull SellHopperConfig sellHopper,
    @NotNull HistoryConfig history
) {

    public record ItemTemplate(@NotNull Material material, @NotNull String name, @NotNull List<String> lore) {
        public ItemTemplate {
            lore = List.copyOf(lore);
        }

        @NotNull
        public ItemStack createItem(@NotNull Player viewer, @NotNull LangService lang, @NotNull TagResolver... resolvers) {
            return buildDisplayItem(viewer, lang, this.material, this.name, this.lore, resolvers);
        }
    }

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
            @NotNull java.util.function.Function<E, String> defaultLabel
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
        int listingSlots,
        @NotNull List<String> itemLore,
        @NotNull ButtonTemplate previousPage,
        @NotNull CycleButtonConfig<AuctionSort> sort,
        @NotNull CycleButtonConfig<AuctionCategory> filter,
        @NotNull ButtonTemplate refresh,
        @NotNull SearchButtonConfig search,
        @NotNull ButtonTemplate yourItems,
        @NotNull ButtonTemplate nextPage
    ) {
        public MainConfig {
            itemLore = List.copyOf(itemLore);
        }

        public int size() {
            return this.rows * 9;
        }
    }

    public record ConfirmBuyConfig(
        int rows,
        @NotNull String title,
        @NotNull ButtonTemplate cancel,
        int previewSlot,
        @NotNull List<String> previewExtraLore,
        @NotNull ButtonTemplate confirm
    ) {
        public ConfirmBuyConfig {
            previewExtraLore = List.copyOf(previewExtraLore);
        }

        public int size() {
            return this.rows * 9;
        }

        public int zeroBasedPreviewSlot() {
            return Math.max(0, this.previewSlot - 1);
        }
    }

    public record YourItemsConfig(
        int rows,
        @NotNull String title,
        int listingSlots,
        @NotNull List<String> activeLore,
        @NotNull List<String> expiredLore,
        @NotNull ItemTemplate sellItem,
        @NotNull ButtonTemplate historyButton
    ) {
        public YourItemsConfig {
            activeLore = List.copyOf(activeLore);
            expiredLore = List.copyOf(expiredLore);
        }

        public int size() {
            return this.rows * 9;
        }
    }

    public record SellHopperConfig(
        @NotNull String title,
        @NotNull ButtonTemplate cancel,
        int itemSlot,
        @NotNull ItemTemplate placeholder,
        @NotNull List<String> stagedLore,
        @NotNull ButtonTemplate confirm
    ) {
        public SellHopperConfig {
            stagedLore = List.copyOf(stagedLore);
        }

        public int zeroBasedItemSlot() {
            return Math.max(0, this.itemSlot - 1);
        }
    }

    public record HistoryConfig(
        int rows,
        @NotNull String title,
        int itemSlots,
        @NotNull List<String> boughtLore,
        @NotNull List<String> soldLore,
        @NotNull ButtonTemplate previousPage,
        @NotNull ButtonTemplate refresh,
        @NotNull ButtonTemplate nextPage
    ) {
        public HistoryConfig {
            boughtLore = List.copyOf(boughtLore);
            soldLore = List.copyOf(soldLore);
        }

        public int size() {
            return this.rows * 9;
        }
    }

    @NotNull
    public static AuctionGuiConfig load(@Nullable ConfigurationSection root) {
        MainConfig main = loadMain(root != null ? root.getConfigurationSection("main") : null);
        ConfirmBuyConfig confirmBuy = loadConfirmBuy(root != null ? root.getConfigurationSection("confirm-buy") : null);
        YourItemsConfig yourItems = loadYourItems(root != null ? root.getConfigurationSection("your-items") : null);
        SellHopperConfig sellHopper = loadSellHopper(root != null ? root.getConfigurationSection("sell-hopper") : null);
        HistoryConfig history = loadHistory(root != null ? root.getConfigurationSection("history") : null);
        return new AuctionGuiConfig(main, confirmBuy, yourItems, sellHopper, history);
    }

    private static MainConfig loadMain(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 6) : 6, 6);
        String title = str(sec, "title", "<dark_gray>ᴄʜợ ᴛʀờɪ — {PAGE}/{MAX_PAGE}");
        int listingSlots = Math.max(1, Math.min(45, sec != null ? sec.getInt("listing-slots", 45) : 45));
        List<String> itemLore = strList(sec, "item-lore", List.of(
            "<white>Giá: <green>${PRICE_FORMATTED}",
            "<white>Người bán: <#9CC0D9>{SELLER}",
            "<white>Hết hạn trong: <#9CC0D9>{EXPIRE_IN}"
        ));

        ConfigurationSection items = sec != null ? sec.getConfigurationSection("items") : null;
        ButtonTemplate prev = loadButton(items != null ? items.getConfigurationSection("previous-page") : null,
            46, rows * 9, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ", List.of("<white>Nhấp để quay về trang trước"));

        ConfigurationSection sortSec = items != null ? items.getConfigurationSection("sort") : null;
        Map<AuctionSort, String> sortLabels = new EnumMap<>(AuctionSort.class);
        ConfigurationSection sortLabelsSec = sortSec != null ? sortSec.getConfigurationSection("labels") : null;
        for (AuctionSort sort : AuctionSort.values()) {
            sortLabels.put(sort, str(sortLabelsSec, sort.key(), sort.defaultLabel()));
        }
        CycleButtonConfig<AuctionSort> sort = new CycleButtonConfig<>(
            clampSlot(sortSec != null ? sortSec.getInt("slot", 48) : 48, 54),
            parseMaterial(str(sortSec, "material", "CAULDRON"), Material.CAULDRON),
            str(sortSec, "name", "<#9CC0D9>ѕắᴘ хếᴘ"),
            str(sortSec, "active-prefix", "<#9CC0D9>▪ "),
            str(sortSec, "inactive-prefix", "<white>▪ "),
            sortLabels
        );

        ConfigurationSection filterSec = items != null ? items.getConfigurationSection("filter") : null;
        Map<AuctionCategory, String> filterLabels = new EnumMap<>(AuctionCategory.class);
        ConfigurationSection filterLabelsSec = filterSec != null ? filterSec.getConfigurationSection("labels") : null;
        for (AuctionCategory category : AuctionCategory.values()) {
            filterLabels.put(category, str(filterLabelsSec, category.id(), category.defaultLabel()));
        }
        CycleButtonConfig<AuctionCategory> filter = new CycleButtonConfig<>(
            clampSlot(filterSec != null ? filterSec.getInt("slot", 49) : 49, 54),
            parseMaterial(str(filterSec, "material", "HOPPER"), Material.HOPPER),
            str(filterSec, "name", "<#9CC0D9>ʟọᴄ"),
            str(filterSec, "active-prefix", "<#9CC0D9>▪ "),
            str(filterSec, "inactive-prefix", "<white>▪ "),
            filterLabels
        );

        ButtonTemplate refresh = loadButton(items != null ? items.getConfigurationSection("refresh") : null,
            50, rows * 9, Material.ANVIL, "<#9CC0D9>ᴄʜợ ᴛʀờɪ", List.of("<white>Nhấp để làm mới"));

        ConfigurationSection searchSec = items != null ? items.getConfigurationSection("search") : null;
        SearchButtonConfig search = new SearchButtonConfig(
            clampSlot(searchSec != null ? searchSec.getInt("slot", 51) : 51, rows * 9),
            parseMaterial(str(searchSec, "material", "OAK_SIGN"), Material.OAK_SIGN),
            str(searchSec, "name", "<#9CC0D9>ᴛìᴍ ᴋɪếᴍ"),
            strList(searchSec, "lore", List.of("<white>Nhấp để tìm kiếm")),
            strList(searchSec, "lore-active", List.of(
                "<white>Đang lọc: <#9CC0D9>{QUERY}",
                "<white>Chuột trái để tìm mới",
                "<gray>Chuột phải để xoá lọc"
            ))
        );

        ButtonTemplate yourItems = loadButton(items != null ? items.getConfigurationSection("your-items") : null,
            52, rows * 9, Material.CHEST, "<#9CC0D9>ᴋʜᴏ đồ", List.of("<white>Nhấp để xem vật phẩm đang bán của bạn"));

        ButtonTemplate next = loadButton(items != null ? items.getConfigurationSection("next-page") : null,
            54, rows * 9, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ", List.of("<white>Nhấp để sang trang sau"));

        return new MainConfig(rows, title, listingSlots, itemLore, prev, sort, filter, refresh, search, yourItems, next);
    }

    private static ConfirmBuyConfig loadConfirmBuy(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 3) : 3, 3);
        String title = str(sec, "title", "<dark_gray>хáᴄ ɴʜậɴ ᴍᴜᴀ");
        ButtonTemplate cancel = loadButton(sec != null ? sec.getConfigurationSection("cancel") : null,
            12, rows * 9, Material.RED_STAINED_GLASS_PANE, "<red>ʜᴜỷ ʙỏ", List.of("<white>Nhấp để huỷ"));

        ConfigurationSection previewSec = sec != null ? sec.getConfigurationSection("preview") : null;
        int previewSlot = clampSlot(previewSec != null ? previewSec.getInt("slot", 14) : 14, rows * 9);
        List<String> previewLore = strList(previewSec, "extra-lore", List.of(
            "<white>Bạn đang mua vật phẩm này",
            "<white>Giá: <green>${PRICE_FORMATTED}",
            "<white>Người bán: <#9CC0D9>{SELLER}"
        ));

        ButtonTemplate confirm = loadButton(sec != null ? sec.getConfigurationSection("confirm") : null,
            16, rows * 9, Material.LIME_STAINED_GLASS_PANE, "<green>хáᴄ ɴʜậɴ",
            List.of("<white>Nhấp để mua vật phẩm với giá <green>${PRICE_FORMATTED}"));

        return new ConfirmBuyConfig(rows, title, cancel, previewSlot, previewLore, confirm);
    }

    private static YourItemsConfig loadYourItems(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 3) : 3, 3);
        String title = str(sec, "title", "<dark_gray>ᴋʜᴏ đồ");
        int listingSlots = Math.max(1, Math.min(26, sec != null ? sec.getInt("listing-slots", 26) : 26));
        List<String> activeLore = strList(sec, "active-lore", List.of(
            "<white>Giá: <green>${PRICE_FORMATTED}",
            "<white>Hết hạn trong: <#9CC0D9>{EXPIRE_IN}",
            "",
            "<gray>Nhấp để thu hồi"
        ));
        List<String> expiredLore = strList(sec, "expired-lore", List.of(
            "<white>Giá: <green>${PRICE_FORMATTED}",
            "<red>Đã hết hạn",
            "",
            "<gray>Nhấp để thu hồi"
        ));
        ItemTemplate sellItem = loadItemTemplate(sec != null ? sec.getConfigurationSection("sell-item") : null,
            Material.MAP, "<#9CC0D9>đăɴɢ ʙáɴ ᴠậᴛ ᴘʜẩᴍ",
            List.of("<white>Nhấp để đăng bán vật phẩm mới", "<gray>Đang bán: <#9CC0D9>{COUNT}/{LIMIT}"));
        ButtonTemplate historyBtn = loadButton(sec != null ? sec.getConfigurationSection("history-button") : null,
            27, rows * 9, Material.WRITTEN_BOOK, "<#9CC0D9>ʟịᴄʜ ѕử ɢɪᴀᴏ ᴅịᴄʜ",
            List.of("<white>Nhấp để xem lịch sử mua và bán của bạn"));
        return new YourItemsConfig(rows, title, listingSlots, activeLore, expiredLore, sellItem, historyBtn);
    }

    private static SellHopperConfig loadSellHopper(@Nullable ConfigurationSection sec) {
        String title = str(sec, "title", "<dark_gray>ᴄʜᴏ ᴠậᴛ ᴘʜẩᴍ ᴠàᴏ đâʏ để ʙáɴ");
        ButtonTemplate cancel = loadButton(sec != null ? sec.getConfigurationSection("cancel") : null,
            1, 5, Material.RED_STAINED_GLASS_PANE, "<red>ʜᴜỷ ʙỏ", List.of("<white>Nhấp để huỷ bỏ"));
        int itemSlot = clampSlot(sec != null ? sec.getInt("item-slot", 3) : 3, 5);
        ItemTemplate placeholder = loadItemTemplate(sec != null ? sec.getConfigurationSection("placeholder") : null,
            Material.ITEM_FRAME, "<#9CC0D9>ᴄʜᴏ ᴠậᴛ ᴘʜẩᴍ ᴠàᴏ đâʏ để ʙáɴ",
            List.of("<white>Nhấp vật phẩm ở túi đồ để đặt vào đây"));
        List<String> stagedLore = strList(sec, "staged-lore", List.of(
            "<white>Bạn đang bán vật phẩm này",
            "<gray>Nhấp để lấy lại vật phẩm"
        ));
        ButtonTemplate confirm = loadButton(sec != null ? sec.getConfigurationSection("confirm") : null,
            5, 5, Material.LIME_STAINED_GLASS_PANE, "<green>хáᴄ ɴʜậɴ",
            List.of("<white>Nhấp để xác nhận bán vật phẩm này"));
        return new SellHopperConfig(title, cancel, itemSlot, placeholder, stagedLore, confirm);
    }

    private static HistoryConfig loadHistory(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 6) : 6, 6);
        String title = str(sec, "title", "<dark_gray>ʟịᴄʜ ѕử ɢɪᴀᴏ ᴅịᴄʜ — {PAGE}/{MAX_PAGE}");
        int itemSlots = Math.max(1, Math.min(45, sec != null ? sec.getInt("item-slots", 45) : 45));
        List<String> boughtLore = strList(sec, "bought-lore", List.of(
            "<white>Bạn đã mua <#9CC0D9>{AMOUNT} {ITEM_NAME} <white>của <#9CC0D9>{SELLER} <white>với giá <green>${PRICE_FORMATTED}"
        ));
        List<String> soldLore = strList(sec, "sold-lore", List.of(
            "<#9CC0D9>{BUYER} <white>đã mua <#9CC0D9>{AMOUNT} {ITEM_NAME} <white>của bạn với giá <green>${PRICE_FORMATTED}"
        ));
        ConfigurationSection items = sec != null ? sec.getConfigurationSection("items") : null;
        ButtonTemplate prev = loadButton(items != null ? items.getConfigurationSection("previous-page") : null,
            46, rows * 9, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ", List.of("<white>Nhấp để quay về trang trước"));
        ButtonTemplate refresh = loadButton(items != null ? items.getConfigurationSection("refresh") : null,
            50, rows * 9, Material.WRITTEN_BOOK, "<#9CC0D9>ʟịᴄʜ ѕử ɢɪᴀᴏ ᴅịᴄʜ",
            List.of("<white>Tổng chi: <green>${TOTAL_SPENT_FORMATTED}", "<white>Tổng thu: <green>${TOTAL_EARNED_FORMATTED}"));
        ButtonTemplate next = loadButton(items != null ? items.getConfigurationSection("next-page") : null,
            54, rows * 9, Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ", List.of("<white>Nhấp để sang trang sau"));
        return new HistoryConfig(rows, title, itemSlots, boughtLore, soldLore, prev, refresh, next);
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
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(lang.parse(line, viewer, resolvers).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static ButtonTemplate loadButton(
        @Nullable ConfigurationSection sec,
        int defaultSlot,
        int maxSlot,
        @NotNull Material defaultMat,
        @NotNull String defaultName,
        @NotNull List<String> defaultLore
    ) {
        int slot = clampSlot(sec != null ? sec.getInt("slot", defaultSlot) : defaultSlot, maxSlot);
        Material mat = parseMaterial(str(sec, "material", defaultMat.name()), defaultMat);
        String name = str(sec, "name", defaultName);
        List<String> lore = strList(sec, "lore", defaultLore);
        return new ButtonTemplate(slot, mat, name, lore);
    }

    private static ItemTemplate loadItemTemplate(
        @Nullable ConfigurationSection sec,
        @NotNull Material defaultMat,
        @NotNull String defaultName,
        @NotNull List<String> defaultLore
    ) {
        Material mat = parseMaterial(str(sec, "material", defaultMat.name()), defaultMat);
        String name = str(sec, "name", defaultName);
        List<String> lore = strList(sec, "lore", defaultLore);
        return new ItemTemplate(mat, name, lore);
    }

    private static Material parseMaterial(@NotNull String raw, @NotNull Material fallback) {
        Material parsed = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
        return parsed != null ? parsed : fallback;
    }

    private static int clampRows(int rows, int fallback) {
        return rows >= 1 && rows <= 6 ? rows : fallback;
    }

    private static int clampSlot(int slot, int max) {
        return Math.max(1, Math.min(max, slot));
    }

    @NotNull
    private static String str(@Nullable ConfigurationSection sec, @NotNull String key, @NotNull String fallback) {
        if (sec == null) return fallback;
        String value = sec.getString(key);
        return value != null ? value : fallback;
    }

    @NotNull
    private static List<String> strList(@Nullable ConfigurationSection sec, @NotNull String key, @NotNull List<String> fallback) {
        if (sec == null || !sec.isList(key)) return fallback;
        return sec.getStringList(key);
    }
}
