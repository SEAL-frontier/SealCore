package sealmc.swe3tie.sealcore.modules.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable GUI configuration for {@code modules/team/gui/team-gui.yml}.
 */
public record TeamGuiConfig(
    @NotNull MainConfig main,
    @NotNull EditMemberConfig editMember,
    @NotNull ConfirmConfig confirm
) {

    public enum SortMode {
        JOINED_AT("joined", "Ngày tham gia"),
        ONLINE("online", "Trực tuyến"),
        NAME_ASC("a-z", "A-Z"),
        NAME_DESC("z-a", "Z-A");

        private final String key;
        private final String defaultLabel;

        SortMode(@NotNull String key, @NotNull String defaultLabel) {
            this.key = key;
            this.defaultLabel = defaultLabel;
        }

        @NotNull
        public String key() {
            return this.key;
        }

        @NotNull
        public String defaultLabel() {
            return this.defaultLabel;
        }

        @NotNull
        public SortMode next() {
            SortMode[] vals = values();
            return vals[(this.ordinal() + 1) % vals.length];
        }
    }

    public record ItemTemplate(@NotNull Material material, @NotNull String name, @NotNull List<String> lore) {
        public ItemTemplate {
            lore = List.copyOf(lore);
        }

        @NotNull
        public ItemStack createItem(@NotNull Player viewer, @NotNull LangService lang, @NotNull TagResolver... resolvers) {
            return createItemWithLore(viewer, lang, this.material, this.name, this.lore, resolvers);
        }

        @NotNull
        public ItemStack createItemWithExtraLore(
            @NotNull Player viewer,
            @NotNull LangService lang,
            @NotNull List<String> extraLore,
            @NotNull TagResolver... resolvers
        ) {
            if (extraLore.isEmpty()) return this.createItem(viewer, lang, resolvers);
            List<String> merged = new ArrayList<>(this.lore.size() + extraLore.size());
            merged.addAll(this.lore);
            merged.addAll(extraLore);
            return createItemWithLore(viewer, lang, this.material, this.name, merged, resolvers);
        }
    }

    public record ButtonTemplate(int slot, @NotNull Material material, @NotNull String name, @NotNull List<String> lore) {
        public ButtonTemplate {
            lore = List.copyOf(lore);
        }

        @NotNull
        public ItemStack createItem(@NotNull Player viewer, @NotNull LangService lang, @NotNull TagResolver... resolvers) {
            return createItemWithLore(viewer, lang, this.material, this.name, this.lore, resolvers);
        }
    }

    public record MemberItemConfig(
        @NotNull String onlineIndicator,
        @NotNull String offlineIndicator,
        @NotNull String name,
        @NotNull List<String> loreEditable,
        @NotNull List<String> loreOwner,
        @NotNull List<String> loreReadonly
    ) {
        public MemberItemConfig {
            loreEditable = List.copyOf(loreEditable);
            loreOwner = List.copyOf(loreOwner);
            loreReadonly = List.copyOf(loreReadonly);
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
    }

    public record SortButtonConfig(
        int slot,
        @NotNull Material material,
        @NotNull String name,
        @NotNull String activePrefix,
        @NotNull String inactivePrefix,
        @NotNull Map<SortMode, String> labels
    ) {
        public SortButtonConfig {
            labels = Map.copyOf(labels);
        }

        @NotNull
        public String labelFor(@NotNull SortMode mode) {
            return this.labels.getOrDefault(mode, mode.defaultLabel());
        }
    }

    public record TeamHomeConfig(
        int slot,
        @NotNull ItemTemplate unsetOwner,
        @NotNull ItemTemplate setPermitted,
        @NotNull List<String> ownerExtraLore,
        @NotNull ItemTemplate setNoPermission,
        @NotNull ItemTemplate unsetNoPermission
    ) {
        public TeamHomeConfig {
            ownerExtraLore = List.copyOf(ownerExtraLore);
        }
    }

    public record PvpButtonConfig(
        int slot,
        @NotNull Material material,
        @NotNull String name,
        @NotNull String statusOn,
        @NotNull String statusOff,
        @NotNull List<String> lore
    ) {
        public PvpButtonConfig {
            lore = List.copyOf(lore);
        }
    }

    public record MainConfig(
        int rows,
        @NotNull String title,
        int memberSlots,
        @NotNull MemberItemConfig memberItem,
        @NotNull SearchButtonConfig search,
        @NotNull SortButtonConfig sort,
        @NotNull ButtonTemplate previousPage,
        @NotNull ButtonTemplate refresh,
        @NotNull ButtonTemplate nextPage,
        @NotNull TeamHomeConfig teamHome,
        @NotNull PvpButtonConfig pvp
    ) {
        public int size() {
            return this.rows * 9;
        }
    }

    public record PermissionButtonConfig(
        @NotNull TeamPermission permission,
        int slot,
        @NotNull String name,
        @NotNull List<String> lore
    ) {
        public PermissionButtonConfig {
            lore = List.copyOf(lore);
        }
    }

    public record EditMemberConfig(
        int rows,
        @NotNull String title,
        @NotNull Material enabledMaterial,
        @NotNull Material disabledMaterial,
        @NotNull String statusEnabled,
        @NotNull String statusDisabled,
        @NotNull Map<TeamPermission, PermissionButtonConfig> permissions,
        @NotNull ButtonTemplate kickAction
    ) {
        public int size() {
            return this.rows * 9;
        }
    }

    public record ConfirmItemConfig(
        int slot,
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> leaveLore,
        @NotNull List<String> disbandLore,
        @NotNull List<String> kickLore,
        @NotNull List<String> deleteHomeLore
    ) {
        public ConfirmItemConfig {
            leaveLore = List.copyOf(leaveLore);
            disbandLore = List.copyOf(disbandLore);
            kickLore = List.copyOf(kickLore);
            deleteHomeLore = List.copyOf(deleteHomeLore);
        }
    }

    public record ConfirmConfig(
        int rows,
        @NotNull String leaveTitle,
        @NotNull String disbandTitle,
        @NotNull String kickTitle,
        @NotNull String deleteHomeTitle,
        @NotNull ButtonTemplate cancel,
        @NotNull ButtonTemplate leaveInfo,
        @NotNull ButtonTemplate disbandInfo,
        @NotNull ButtonTemplate kickInfo,
        @NotNull ButtonTemplate deleteHomeInfo,
        @NotNull ConfirmItemConfig confirm
    ) {
        public int size() {
            return this.rows * 9;
        }
    }

    @NotNull
    public static TeamGuiConfig load(@Nullable YamlConfiguration yaml) {
        MainConfig main = loadMain(yaml == null ? null : yaml.getConfigurationSection("main"));
        EditMemberConfig edit = loadEditMember(yaml == null ? null : yaml.getConfigurationSection("edit-member"));
        ConfirmConfig confirm = loadConfirm(yaml == null ? null : yaml.getConfigurationSection("confirm"));
        return new TeamGuiConfig(main, edit, confirm);
    }

    @NotNull
    private static MainConfig loadMain(@Nullable ConfigurationSection sec) {
        int rows = sec == null ? 6 : Math.clamp(sec.getInt("rows", 6), 2, 6);
        int size = rows * 9;
        String title = nonNullOr(sec == null ? null : sec.getString("title"), "<dark_gray>ᴛᴇᴀᴍ — {PAGE}/{MAX_PAGE}");
        int memberSlots = sec == null ? 45 : Math.clamp(sec.getInt("member-slots", 45), 9, Math.max(9, size - 9));

        ConfigurationSection items = sec == null ? null : sec.getConfigurationSection("items");

        ConfigurationSection memSec = items == null ? null : items.getConfigurationSection("member");
        MemberItemConfig memberItem = new MemberItemConfig(
            nonNullOr(memSec == null ? null : memSec.getString("online-indicator"), "<green>⏺"),
            nonNullOr(memSec == null ? null : memSec.getString("offline-indicator"), "<red>⏺"),
            nonNullOr(memSec == null ? null : memSec.getString("name"), "{ONLINE_INDICATOR} {PLAYER}"),
            listOr(memSec, "lore-editable", List.of("<white>Nhấp để chỉnh sửa")),
            listOr(memSec, "lore-owner", List.of("<#9CC0D9>ᴄʜủ ᴛᴇᴀᴍ")),
            listOr(memSec, "lore-readonly", List.of("<gray>ᴛʜàɴʜ ᴠɪêɴ"))
        );

        ConfigurationSection searchSec = items == null ? null : items.getConfigurationSection("search");
        SearchButtonConfig search = new SearchButtonConfig(
            slotFromSec(searchSec, 45, size),
            matFromSec(searchSec, Material.OAK_SIGN),
            nonNullOr(searchSec == null ? null : searchSec.getString("name"), "<#9CC0D9>ᴛìᴍ ᴋɪếᴍ"),
            listOr(searchSec, "lore", List.of("<white>Nhấp để tìm kiếm")),
            listOr(searchSec, "lore-active", List.of("<white>Đang lọc: <#9CC0D9>{QUERY}", "<white>Chuột trái để tìm mới", "<gray>Chuột phải để xoá lọc"))
        );

        ConfigurationSection sortSec = items == null ? null : items.getConfigurationSection("sort");
        Map<SortMode, String> sortLabels = new EnumMap<>(SortMode.class);
        ConfigurationSection sortLabelsSec = sortSec == null ? null : sortSec.getConfigurationSection("labels");
        for (SortMode mode : SortMode.values()) {
            String lbl = sortLabelsSec == null ? null : sortLabelsSec.getString(mode.key());
            sortLabels.put(mode, nonNullOr(lbl, mode.defaultLabel()));
        }
        SortButtonConfig sort = new SortButtonConfig(
            slotFromSec(sortSec, 46, size),
            matFromSec(sortSec, Material.CAULDRON),
            nonNullOr(sortSec == null ? null : sortSec.getString("name"), "<#9CC0D9>ѕắᴘ хếᴘ"),
            nonNullOr(sortSec == null ? null : sortSec.getString("active-prefix"), "<#9CC0D9>▪ "),
            nonNullOr(sortSec == null ? null : sortSec.getString("inactive-prefix"), "<white>▪ "),
            sortLabels
        );

        ButtonTemplate prev = loadButton(items == null ? null : items.getConfigurationSection("previous-page"), 48, size,
            Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ", List.of("<white>Nhấp để quay về trang trước"));
        ButtonTemplate refresh = loadButton(items == null ? null : items.getConfigurationSection("refresh"), 49, size,
            Material.IRON_HELMET, "<#9CC0D9>ᴛᴇᴀᴍ", List.of("<white>Nhấp để làm mới"));
        ButtonTemplate next = loadButton(items == null ? null : items.getConfigurationSection("next-page"), 50, size,
            Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ", List.of("<white>Nhấp để sang trang tiếp theo"));

        ConfigurationSection homeSec = items == null ? null : items.getConfigurationSection("team-home");
        int homeSlot = slotFromSec(homeSec, 52, size);
        ItemTemplate unsetOwner = loadItem(homeSec == null ? null : homeSec.getConfigurationSection("unset-owner"),
            Material.GRAY_BANNER, "<gray>ᴄʜưᴀ đặᴛ ᴛᴇᴀᴍ ʜᴏᴍᴇ", List.of("<white>Nhấp để đặt team home tại đây"));
        ConfigurationSection setPermSec = homeSec == null ? null : homeSec.getConfigurationSection("set-permitted");
        ItemTemplate setPermitted = loadItem(setPermSec,
            Material.BLUE_BANNER, "<#9CC0D9>ᴛᴇᴀᴍ ʜᴏᴍᴇ", List.of("<white>Nhấp để dịch chuyển đến team home"));
        List<String> ownerExtra = listOr(setPermSec, "owner-extra-lore", List.of("<gray>Chuột phải để xoá team home"));
        ItemTemplate setNoPerm = loadItem(homeSec == null ? null : homeSec.getConfigurationSection("set-no-permission"),
            Material.RED_BANNER, "<red>ᴛᴇᴀᴍ ʜᴏᴍᴇ", List.of("<white>Bạn không có quyền để về team home"));
        ItemTemplate unsetNoPerm = loadItem(homeSec == null ? null : homeSec.getConfigurationSection("unset-no-permission"),
            Material.GRAY_BANNER, "<gray>ᴄʜưᴀ đặᴛ ᴛᴇᴀᴍ ʜᴏᴍᴇ", List.of("<white>Bạn không có quyền để đặt team home"));
        TeamHomeConfig teamHome = new TeamHomeConfig(homeSlot, unsetOwner, setPermitted, ownerExtra, setNoPerm, unsetNoPerm);

        ConfigurationSection pvpSec = items == null ? null : items.getConfigurationSection("pvp");
        PvpButtonConfig pvp = new PvpButtonConfig(
            slotFromSec(pvpSec, 53, size),
            matFromSec(pvpSec, Material.IRON_SWORD),
            nonNullOr(pvpSec == null ? null : pvpSec.getString("name"), "<#9CC0D9>ᴘᴠᴘ"),
            nonNullOr(pvpSec == null ? null : pvpSec.getString("status-on"), "<green><b>ʙậᴛ</b></green>"),
            nonNullOr(pvpSec == null ? null : pvpSec.getString("status-off"), "<red><b>ᴛắᴛ</b></red>"),
            listOr(pvpSec, "lore", List.of("<white>Trạng thái: {STATUS}"))
        );

        return new MainConfig(rows, title, memberSlots, memberItem, search, sort, prev, refresh, next, teamHome, pvp);
    }

    @NotNull
    private static EditMemberConfig loadEditMember(@Nullable ConfigurationSection sec) {
        int rows = sec == null ? 3 : Math.clamp(sec.getInt("rows", 3), 2, 6);
        int size = rows * 9;
        String title = nonNullOr(sec == null ? null : sec.getString("title"), "<dark_gray>ᴄʜỉɴʜ ѕửᴀ {PLAYER_SMALL_CAPS}");
        Material enabledMat = parseNonAirMaterial(sec == null ? null : sec.getString("enabled-material"), Material.LIME_DYE);
        Material disabledMat = parseNonAirMaterial(sec == null ? null : sec.getString("disabled-material"), Material.GRAY_DYE);
        String statusEnabled = nonNullOr(sec == null ? null : sec.getString("status-enabled"), "<green>ʙậᴛ");
        String statusDisabled = nonNullOr(sec == null ? null : sec.getString("status-disabled"), "<red>ᴛắᴛ");

        Map<TeamPermission, PermissionButtonConfig> perms = new EnumMap<>(TeamPermission.class);
        ConfigurationSection permsSec = sec == null ? null : sec.getConfigurationSection("permissions");
        for (TeamPermission perm : TeamPermission.values()) {
            ConfigurationSection pSec = permsSec == null ? null : permsSec.getConfigurationSection(perm.configKey());
            int slot = slotFromSec(pSec, perm.defaultSlot(), size);
            String name = nonNullOr(pSec == null ? null : pSec.getString("name"), defaultPermName(perm));
            List<String> lore = listOr(pSec, "lore", defaultPermLore(perm));
            perms.put(perm, new PermissionButtonConfig(perm, slot, name, lore));
        }

        ButtonTemplate kick = loadButton(
            sec == null ? null : sec.getConfigurationSection("kick-action"),
            16,
            size,
            Material.BARRIER,
            "<red>đᴜổɪ ᴋʜỏɪ ᴛᴇᴀᴍ",
            List.of("<white>Nhấp để đuổi <#9CC0D9>{PLAYER}</#9CC0D9> khỏi team")
        );

        return new EditMemberConfig(rows, title, enabledMat, disabledMat, statusEnabled, statusDisabled, perms, kick);
    }

    @NotNull
    private static ConfirmConfig loadConfirm(@Nullable ConfigurationSection sec) {
        int rows = sec == null ? 3 : Math.clamp(sec.getInt("rows", 3), 2, 6);
        int size = rows * 9;
        String leaveTitle = nonNullOr(sec == null ? null : sec.getString("leave-title"), "<dark_gray>хáᴄ ɴʜậɴ ʀờɪ ᴛᴇᴀᴍ");
        String disbandTitle = nonNullOr(sec == null ? null : sec.getString("disband-title"), "<dark_gray>хáᴄ ɴʜậɴ ɢɪảɪ ᴛáɴ");
        String kickTitle = nonNullOr(sec == null ? null : sec.getString("kick-title"), "<dark_gray>хáᴄ ɴʜậɴ đᴜổɪ ᴛʜàɴʜ ᴠɪêɴ");
        String deleteHomeTitle = nonNullOr(sec == null ? null : sec.getString("delete-home-title"), "<dark_gray>хáᴄ ɴʜậɴ хᴏá ᴛᴇᴀᴍ ʜᴏᴍᴇ");

        ConfigurationSection items = sec == null ? null : sec.getConfigurationSection("items");
        ButtonTemplate cancel = loadButton(items == null ? null : items.getConfigurationSection("cancel"), 11, size,
            Material.RED_STAINED_GLASS_PANE, "<red>ʜᴜỷ ʙỏ", List.of("<white>Nhấp để huỷ"));
        ButtonTemplate leaveInfo = loadButton(items == null ? null : items.getConfigurationSection("leave-info"), 13, size,
            Material.IRON_HELMET, "<#9CC0D9>ʀờɪ ᴛᴇᴀᴍ {TEAM}", List.of("<white>Bạn đang xác nhận rời khỏi team này"));
        ButtonTemplate disbandInfo = loadButton(items == null ? null : items.getConfigurationSection("disband-info"), 13, size,
            Material.TNT, "<red>ɢɪảɪ ᴛáɴ ᴛᴇᴀᴍ {TEAM}", List.of("<white>Toàn bộ thành viên và team home sẽ bị xoá"));
        ButtonTemplate kickInfo = loadButton(items == null ? null : items.getConfigurationSection("kick-info"), 13, size,
            Material.PLAYER_HEAD, "<#9CC0D9>đᴜổɪ {PLAYER}", List.of("<white>Bạn đang đuổi người chơi này khỏi team"));
        ButtonTemplate deleteHomeInfo = loadButton(items == null ? null : items.getConfigurationSection("delete-home-info"), 13, size,
            Material.BLUE_BANNER, "<#9CC0D9>хᴏá ᴛᴇᴀᴍ ʜᴏᴍᴇ", List.of("<white>Bạn đang xoá team home của <#9CC0D9>{TEAM}"));

        ConfigurationSection confSec = items == null ? null : items.getConfigurationSection("confirm");
        ConfirmItemConfig confirm = new ConfirmItemConfig(
            slotFromSec(confSec, 15, size),
            matFromSec(confSec, Material.LIME_STAINED_GLASS_PANE),
            nonNullOr(confSec == null ? null : confSec.getString("name"), "<green>хáᴄ ɴʜậɴ"),
            listOr(confSec, "leave-lore", List.of("<white>Nhấp để rời team <#9CC0D9>{TEAM}")),
            listOr(confSec, "disband-lore", List.of("<white>Nhấp để giải tán team <#9CC0D9>{TEAM}")),
            listOr(confSec, "kick-lore", List.of("<white>Nhấp để đuổi <#9CC0D9>{PLAYER}")),
            listOr(confSec, "delete-home-lore", List.of("<white>Nhấp để xoá team home của <#9CC0D9>{TEAM}"))
        );

        return new ConfirmConfig(
            rows,
            leaveTitle,
            disbandTitle,
            kickTitle,
            deleteHomeTitle,
            cancel,
            leaveInfo,
            disbandInfo,
            kickInfo,
            deleteHomeInfo,
            confirm
        );
    }

    @NotNull
    public static ItemStack createItemWithLore(
        @NotNull Player viewer,
        @NotNull LangService lang,
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> lore,
        @NotNull TagResolver... resolvers
    ) {
        Material safeMat = material.isAir() || !material.isItem() ? Material.STONE : material;
        ItemStack item = new ItemStack(safeMat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        String cleanName = replaceAccent(name);
        if (!cleanName.isEmpty()) {
            meta.displayName(lang.parse(cleanName, viewer, resolvers).decoration(TextDecoration.ITALIC, false));
        }
        if (!lore.isEmpty()) {
            List<Component> loreList = new ArrayList<>(lore.size());
            for (String line : lore) {
                loreList.add(lang.parse(replaceAccent(line), viewer, resolvers).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(loreList);
        }
        item.setItemMeta(meta);
        return item;
    }

    @NotNull
    public static ItemStack createPlayerHead(
        @NotNull Player viewer,
        @NotNull UUID targetId,
        @NotNull String targetName,
        @NotNull LangService lang,
        @NotNull String name,
        @NotNull List<String> lore,
        @NotNull TagResolver... resolvers
    ) {
        ItemStack item = createItemWithLore(viewer, lang, Material.PLAYER_HEAD, name, lore, resolvers);
        if (item.getItemMeta() instanceof SkullMeta skull) {
            skull.setPlayerProfile(Bukkit.createProfile(targetId, targetName.isBlank() ? null : targetName));
            item.setItemMeta(skull);
        }
        return item;
    }

    @NotNull
    public static String replaceAccent(@NotNull String text) {
        return text
            .replace("<accent>", "<#9CC0D9>")
            .replace("</accent>", "</#9CC0D9>")
            .replace("<accent_color>", "<#9CC0D9>")
            .replace("</accent_color>", "</#9CC0D9>")
            .replace("<ACCENT_COLOR>", "<#9CC0D9>")
            .replace("</ACCENT_COLOR>", "</#9CC0D9>");
    }

    private static int slotFromSec(@Nullable ConfigurationSection sec, int defaultZeroBased, int size) {
        if (sec == null || !sec.contains("slot")) return defaultZeroBased;
        return Math.clamp(sec.getInt("slot") - 1, 0, Math.max(0, size - 1));
    }

    @NotNull
    private static Material matFromSec(@Nullable ConfigurationSection sec, @NotNull Material fallback) {
        return parseNonAirMaterial(sec == null ? null : sec.getString("material"), fallback);
    }

    @NotNull
    private static ItemTemplate loadItem(
        @Nullable ConfigurationSection sec,
        @NotNull Material defMat,
        @NotNull String defName,
        @NotNull List<String> defLore
    ) {
        if (sec == null) return new ItemTemplate(defMat, defName, defLore);
        return new ItemTemplate(
            matFromSec(sec, defMat),
            nonNullOr(sec.getString("name"), defName),
            listOr(sec, "lore", defLore)
        );
    }

    @NotNull
    private static ButtonTemplate loadButton(
        @Nullable ConfigurationSection sec,
        int defSlot,
        int size,
        @NotNull Material defMat,
        @NotNull String defName,
        @NotNull List<String> defLore
    ) {
        if (sec == null) return new ButtonTemplate(defSlot, defMat, defName, defLore);
        return new ButtonTemplate(
            slotFromSec(sec, defSlot, size),
            matFromSec(sec, defMat),
            nonNullOr(sec.getString("name"), defName),
            listOr(sec, "lore", defLore)
        );
    }

    @NotNull
    private static List<String> listOr(@Nullable ConfigurationSection sec, @NotNull String key, @NotNull List<String> fallback) {
        return sec != null && sec.contains(key) ? sec.getStringList(key) : fallback;
    }

    @NotNull
    private static String nonNullOr(@Nullable String val, @NotNull String fallback) {
        return val != null ? val : fallback;
    }

    @NotNull
    private static Material parseNonAirMaterial(@Nullable String raw, @NotNull Material fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String clean = raw.trim();
        if (clean.regionMatches(true, 0, "minecraft:", 0, 10)) {
            clean = clean.substring(10);
        }
        Material mat;
        try {
            mat = Material.valueOf(clean.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            mat = Material.matchMaterial(raw);
        }
        if (mat == null || mat == Material.AIR || mat == Material.CAVE_AIR || mat == Material.VOID_AIR) {
            return fallback;
        }
        return mat;
    }

    @NotNull
    private static String defaultPermName(@NotNull TeamPermission perm) {
        return switch (perm) {
            case INVITE -> "<#9CC0D9>ᴍờɪ ᴛʜàɴʜ ᴠɪêɴ";
            case KICK -> "<#9CC0D9>đᴜổɪ ᴛʜàɴʜ ᴠɪêɴ";
            case MANAGE_PERMS -> "<#9CC0D9>ǫᴜảɴ ʟý ǫᴜʏềɴ";
            case USE_HOME -> "<#9CC0D9>ᴠề ᴛᴇᴀᴍ ʜᴏᴍᴇ";
            case TOGGLE_PVP -> "<#9CC0D9>ʙậᴛ/ᴛắᴛ ᴘᴠᴘ";
            case TEAM_CHAT -> "<#9CC0D9>ᴛʀò ᴄʜᴜʏệɴ ᴛᴇᴀᴍ";
        };
    }

    @NotNull
    private static List<String> defaultPermLore(@NotNull TeamPermission perm) {
        String desc = switch (perm) {
            case INVITE -> "<gray>Cho phép dùng /team invite";
            case KICK -> "<gray>Cho phép đuổi thành viên khác";
            case MANAGE_PERMS -> "<gray>Cho phép chỉnh sửa quyền thành viên";
            case USE_HOME -> "<gray>Cho phép dịch chuyển đến team home";
            case TOGGLE_PVP -> "<gray>Cho phép bật/tắt PvP nội bộ team";
            case TEAM_CHAT -> "<gray>Cho phép dùng /team chat";
        };
        return List.of("<white>Trạng thái: {STATUS}", desc);
    }
}
