package sealmc.swe3tie.sealcore.modules.stats;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.ui.GuiTemplates.ButtonTemplate;
import sealmc.swe3tie.sealcore.core.ui.GuiTemplates.CycleButtonConfig;
import sealmc.swe3tie.sealcore.core.ui.GuiTemplates.SearchButtonConfig;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable GUI configuration parsed from {@code modules/stats/gui/*.yml}.
 */
public record StatsGuiConfig(
    @NotNull StatsMenuConfig stats,
    @NotNull LeaderboardMenuConfig leaderboard,
    @NotNull LeaderboardDetailConfig detail
) {

    public record StatsMenuConfig(
        int rows,
        @NotNull String title,
        @NotNull Map<StatsSection, ButtonTemplate> items
    ) {
        public StatsMenuConfig {
            items = Map.copyOf(items);
        }

        public int size() {
            return this.rows * 9;
        }
    }

    public record LeaderboardMenuConfig(
        int rows,
        @NotNull String title,
        @NotNull Map<StatsSection, ButtonTemplate> items
    ) {
        public LeaderboardMenuConfig {
            items = Map.copyOf(items);
        }

        public int size() {
            return this.rows * 9;
        }
    }

    public record LeaderboardDetailConfig(
        int rows,
        @NotNull String title,
        int entrySlots,
        @NotNull String entryName,
        @NotNull List<String> entryLore,
        @NotNull Map<StatsSection, String> sectionLabels,
        @NotNull Map<StatsSection, Material> sectionMaterials,
        @NotNull Map<StatsSection, String> sectionValueFormats,
        @NotNull ButtonTemplate previousPage,
        @NotNull SearchButtonConfig search,
        @NotNull SelfButtonConfig self,
        @NotNull CycleButtonConfig<StatsSort> sort,
        @NotNull ButtonTemplate nextPage
    ) {
        public LeaderboardDetailConfig {
            entryLore = List.copyOf(entryLore);
            sectionLabels = Map.copyOf(sectionLabels);
            sectionMaterials = Map.copyOf(sectionMaterials);
            sectionValueFormats = Map.copyOf(sectionValueFormats);
        }

        public int size() {
            return this.rows * 9;
        }

        @NotNull
        public String labelFor(@NotNull StatsSection section) {
            return this.sectionLabels.getOrDefault(section, section.defaultName());
        }

        @NotNull
        public Material materialFor(@NotNull StatsSection section) {
            return this.sectionMaterials.getOrDefault(section, section.defaultMaterial());
        }

        @NotNull
        public String formatValue(@NotNull StatsSection section, double rawValue) {
            return section.formatColored(rawValue, this.sectionValueFormats.get(section));
        }
    }

    public record SelfButtonConfig(
        int slot,
        @NotNull String name,
        @NotNull List<String> lore
    ) {
        public SelfButtonConfig {
            lore = List.copyOf(lore);
        }

        public int zeroBasedSlot() {
            return Math.max(0, this.slot - 1);
        }
    }

    @NotNull
    public static StatsGuiConfig load(
        @Nullable ConfigurationSection statsSec,
        @Nullable ConfigurationSection leaderboardSec,
        @Nullable ConfigurationSection detailSec
    ) {
        StatsMenuConfig stats = loadStatsMenu(statsSec);
        LeaderboardMenuConfig leaderboard = loadLeaderboardMenu(leaderboardSec);
        LeaderboardDetailConfig detail = loadDetail(detailSec, stats, leaderboard);
        return new StatsGuiConfig(stats, leaderboard, detail);
    }

    private static StatsMenuConfig loadStatsMenu(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 3) : 3, 3);
        String title = str(sec, "title", "<dark_gray>ᴛʜốɴɢ ᴋê {PLAYER}");
        ConfigurationSection itemsSec = sec != null ? sec.getConfigurationSection("items") : null;

        Map<StatsSection, ButtonTemplate> items = new EnumMap<>(StatsSection.class);
        items.put(StatsSection.MONEY, loadButton(itemsSec, "money", 11, rows * 9,
            Material.EMERALD, StatsSection.MONEY.defaultName(),
            List.of("<green>${MONEY_FORMATTED}")));
        items.put(StatsSection.SHARDS, loadButton(itemsSec, "shards", 12, rows * 9,
            Material.AMETHYST_SHARD, StatsSection.SHARDS.defaultName(),
            List.of("<dark_purple>{SHARDS_FORMATTED}⭐")));
        items.put(StatsSection.KILLS, loadButton(itemsSec, "kills", 13, rows * 9,
            Material.DIAMOND_SWORD, StatsSection.KILLS.defaultName(),
            List.of("<gray>{KILLS}")));
        items.put(StatsSection.DEATHS, loadButton(itemsSec, "deaths", 14, rows * 9,
            Material.SKELETON_SKULL, StatsSection.DEATHS.defaultName(),
            List.of("<gray>{DEATHS}")));
        items.put(StatsSection.PLAYTIME, loadButton(itemsSec, "playtime", 15, rows * 9,
            Material.CLOCK, StatsSection.PLAYTIME.defaultName(),
            List.of("<gray>{PLAYTIME}")));
        items.put(StatsSection.SPENT, loadButton(itemsSec, "spent", 16, rows * 9,
            Material.GOLD_NUGGET, StatsSection.SPENT.defaultName(),
            List.of("<dark_gray>(trên /shop, /ah)", "<green>${TOTAL_SPENT_FORMATTED}")));
        items.put(StatsSection.SOLD, loadButton(itemsSec, "sold", 17, rows * 9,
            Material.IRON_NUGGET, StatsSection.SOLD.defaultName(),
            List.of("<dark_gray>(trên /sell, /order)", "<green>${TOTAL_SOLD_FORMATTED}")));

        return new StatsMenuConfig(rows, title, items);
    }

    private static LeaderboardMenuConfig loadLeaderboardMenu(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 3) : 3, 3);
        String title = str(sec, "title", "<dark_gray>ʙảɴɢ хếᴘ ʜạɴɢ");
        ConfigurationSection itemsSec = sec != null ? sec.getConfigurationSection("items") : null;

        Map<StatsSection, ButtonTemplate> items = new EnumMap<>(StatsSection.class);
        items.put(StatsSection.MONEY, loadButton(itemsSec, "money", 11, rows * 9,
            Material.EMERALD, StatsSection.MONEY.defaultName(),
            List.of("<white>Nhấp để xem bảng xếp hạng <#9CC0D9>ᴍᴏɴᴇʏ")));
        items.put(StatsSection.SHARDS, loadButton(itemsSec, "shards", 12, rows * 9,
            Material.AMETHYST_SHARD, StatsSection.SHARDS.defaultName(),
            List.of("<white>Nhấp để xem bảng xếp hạng <#9CC0D9>ѕʜᴀʀᴅѕ")));
        items.put(StatsSection.KILLS, loadButton(itemsSec, "kills", 13, rows * 9,
            Material.DIAMOND_SWORD, StatsSection.KILLS.defaultName(),
            List.of("<white>Nhấp để xem bảng xếp hạng <#9CC0D9>ɢɪếᴛ ɴɢườɪ ᴄʜơɪ")));
        items.put(StatsSection.DEATHS, loadButton(itemsSec, "deaths", 14, rows * 9,
            Material.SKELETON_SKULL, StatsSection.DEATHS.defaultName(),
            List.of("<white>Nhấp để xem bảng xếp hạng <#9CC0D9>ᴄʜếᴛ")));
        items.put(StatsSection.PLAYTIME, loadButton(itemsSec, "playtime", 15, rows * 9,
            Material.CLOCK, StatsSection.PLAYTIME.defaultName(),
            List.of("<white>Nhấp để xem bảng xếp hạng <#9CC0D9>ᴛʜờɪ ɢɪᴀɴ ᴄʜơɪ")));
        items.put(StatsSection.SPENT, loadButton(itemsSec, "spent", 16, rows * 9,
            Material.GOLD_NUGGET, StatsSection.SPENT.defaultName(),
            List.of("<white>Nhấp để xem bảng xếp hạng <#9CC0D9>ᴛổɴɢ ᴛɪềɴ ᴛɪêᴜ", "<dark_gray>(trên /shop, /ah)")));
        items.put(StatsSection.SOLD, loadButton(itemsSec, "sold", 17, rows * 9,
            Material.IRON_NUGGET, StatsSection.SOLD.defaultName(),
            List.of("<white>Nhấp để xem bảng xếp hạng <#9CC0D9>ᴛổɴɢ ᴛɪềɴ ʙáɴ", "<dark_gray>(trên /sell, /order)")));

        return new LeaderboardMenuConfig(rows, title, items);
    }

    private static LeaderboardDetailConfig loadDetail(
        @Nullable ConfigurationSection sec,
        @NotNull StatsMenuConfig stats,
        @NotNull LeaderboardMenuConfig leaderboard
    ) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 6) : 6, 6);
        int size = rows * 9;
        String title = str(sec, "title", "<dark_gray>ʙảɴɢ хếᴘ ʜạɴɢ {SECTION} — {PAGE}/{MAX_PAGE}");
        int entrySlots = Math.max(1, Math.min(45, sec != null ? sec.getInt("entry-slots", 45) : 45));
        String entryName = str(sec, "entry-name", "<#9CC0D9>#{TOP} <white>{PLAYER}");
        List<String> entryLore = strList(sec, "entry-lore", List.of("{VALUE}"));

        ConfigurationSection labelsSec = sec != null ? sec.getConfigurationSection("section-labels") : null;
        ConfigurationSection formatsSec = sec != null ? sec.getConfigurationSection("value-formats") : null;
        Map<StatsSection, String> sectionLabels = new EnumMap<>(StatsSection.class);
        Map<StatsSection, Material> sectionMaterials = new EnumMap<>(StatsSection.class);
        Map<StatsSection, String> sectionValueFormats = new EnumMap<>(StatsSection.class);
        for (StatsSection section : StatsSection.values()) {
            ButtonTemplate lbBtn = leaderboard.items().get(section);
            ButtonTemplate stBtn = stats.items().get(section);
            String defaultLabel = lbBtn != null ? lbBtn.name() : section.defaultName();
            Material defaultMat = lbBtn != null ? lbBtn.material()
                : (stBtn != null ? stBtn.material() : section.defaultMaterial());

            sectionLabels.put(section, str(labelsSec, section.id(), defaultLabel));
            sectionMaterials.put(section, defaultMat);
            sectionValueFormats.put(section, str(formatsSec, section.id(), section.defaultValueFormat()));
        }

        ConfigurationSection itemsSec = sec != null ? sec.getConfigurationSection("items") : null;
        ButtonTemplate prev = loadButton(itemsSec, "previous-page", 46, size,
            Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ", List.of("<white>Nhấp để quay về trang trước"));

        ConfigurationSection searchSec = itemsSec != null ? itemsSec.getConfigurationSection("search") : null;
        SearchButtonConfig search = new SearchButtonConfig(
            clampSlot(searchSec != null ? searchSec.getInt("slot", 49) : 49, size, 49),
            parseMaterial(str(searchSec, "material", "OAK_SIGN"), Material.OAK_SIGN),
            str(searchSec, "name", "<#9CC0D9>ᴛìᴍ ᴋɪếᴍ"),
            strList(searchSec, "lore", List.of("<white>Nhấp để tìm kiếm người chơi trên bảng xếp hạng")),
            strList(searchSec, "lore-active", List.of(
                "<white>Đang lọc: <#9CC0D9>{QUERY}",
                "<white>Chuột trái để tìm mới",
                "<gray>Chuột phải để xoá lọc"
            ))
        );

        ConfigurationSection selfSec = itemsSec != null ? itemsSec.getConfigurationSection("self") : null;
        SelfButtonConfig self = new SelfButtonConfig(
            clampSlot(selfSec != null ? selfSec.getInt("slot", 50) : 50, size, 50),
            str(selfSec, "name", "<#9CC0D9>#{TOP} <white>{PLAYER}"),
            strList(selfSec, "lore", List.of("{VALUE}"))
        );

        ConfigurationSection sortSec = itemsSec != null ? itemsSec.getConfigurationSection("sort") : null;
        ConfigurationSection sortLabelsSec = sortSec != null ? sortSec.getConfigurationSection("labels") : null;
        Map<StatsSort, String> sortLabels = new EnumMap<>(StatsSort.class);
        for (StatsSort option : StatsSort.values()) {
            sortLabels.put(option, str(sortLabelsSec, option.key(), option.defaultLabel()));
        }
        CycleButtonConfig<StatsSort> sort = new CycleButtonConfig<>(
            clampSlot(sortSec != null ? sortSec.getInt("slot", 51) : 51, size, 51),
            parseMaterial(str(sortSec, "material", "CAULDRON"), Material.CAULDRON),
            str(sortSec, "name", "<#9CC0D9>ѕắᴘ хếᴘ"),
            str(sortSec, "active-prefix", "<#9CC0D9>▪ "),
            str(sortSec, "inactive-prefix", "<white>▪ "),
            sortLabels
        );

        ButtonTemplate next = loadButton(itemsSec, "next-page", 54, size,
            Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ", List.of("<white>Nhấp để sang trang sau"));

        return new LeaderboardDetailConfig(
            rows,
            title,
            entrySlots,
            entryName,
            entryLore,
            sectionLabels,
            sectionMaterials,
            sectionValueFormats,
            prev,
            search,
            self,
            sort,
            next
        );
    }

    private static ButtonTemplate loadButton(
        @Nullable ConfigurationSection parent,
        @NotNull String key,
        int defaultSlot,
        int maxSlot,
        @NotNull Material defaultMaterial,
        @NotNull String defaultName,
        @NotNull List<String> defaultLore
    ) {
        ConfigurationSection sec = parent != null ? parent.getConfigurationSection(key) : null;
        int slot = clampSlot(sec != null ? sec.getInt("slot", defaultSlot) : defaultSlot, maxSlot, defaultSlot);
        Material material = parseMaterial(str(sec, "material", defaultMaterial.name()), defaultMaterial);
        String name = str(sec, "name", defaultName);
        List<String> lore = strList(sec, "lore", defaultLore);
        return new ButtonTemplate(slot, material, name, lore);
    }

    private static Material parseMaterial(@Nullable String raw, @NotNull Material fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        Material parsed = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
        return parsed != null ? parsed : fallback;
    }

    private static String str(@Nullable ConfigurationSection sec, @NotNull String path, @NotNull String def) {
        if (sec == null) return def;
        String value = sec.getString(path);
        return value == null ? def : value;
    }

    private static List<String> strList(@Nullable ConfigurationSection sec, @NotNull String path, @NotNull List<String> def) {
        if (sec == null || !sec.contains(path)) return def;
        return List.copyOf(sec.getStringList(path));
    }

    private static int clampRows(int rows, int fallback) {
        if (rows < 1 || rows > 6) return fallback;
        return rows;
    }

    private static int clampSlot(int slot, int maxSlot, int fallback) {
        if (slot < 1 || slot > maxSlot) return Math.min(fallback, maxSlot);
        return slot;
    }
}
