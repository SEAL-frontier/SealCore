package sealmc.swe3tie.sealcore.modules.home;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Immutable GUI configuration for {@code modules/home/gui/home-gui.yml}.
 */
public record HomeGuiConfig(
    @NotNull MainConfig main,
    @NotNull DeleteConfirmConfig deleteConfirm
) {

    public static final int DEFAULT_MAIN_ROWS = 6;
    public static final int DEFAULT_DELETE_ROWS = 3;
    public static final String DEFAULT_MAIN_TITLE = "<dark_gray>ʜᴏᴍᴇ";
    public static final String DEFAULT_DELETE_TITLE = "<dark_gray>хáᴄ ɴʜậɴ хᴏá ʜᴏᴍᴇ";

    public static final List<Integer> DEFAULT_HOME_SLOTS = List.of(12, 13, 14, 15, 16, 30, 31, 32, 33, 34);
    public static final List<Integer> DEFAULT_DELETE_SLOTS = List.of(21, 22, 23, 24, 25, 39, 40, 41, 42, 43);

    public record ItemTemplate(
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> lore
    ) {
        public ItemTemplate {
            lore = List.copyOf(lore);
        }

        @NotNull
        public ItemStack createItem(@NotNull Player player, @NotNull LangService lang, @NotNull TagResolver... resolvers) {
            Material safeMat = this.material.isAir() || !this.material.isItem() ? Material.STONE : this.material;
            ItemStack item = new ItemStack(safeMat);
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return item;

            String renderedName = replaceAccent(this.name);
            if (!renderedName.isEmpty()) {
                meta.displayName(lang.parse(renderedName, player, resolvers).decoration(TextDecoration.ITALIC, false));
            }
            if (!this.lore.isEmpty()) {
                List<Component> loreComponents = new ArrayList<>(this.lore.size());
                for (String line : this.lore) {
                    loreComponents.add(lang.parse(replaceAccent(line), player, resolvers).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(loreComponents);
            }
            item.setItemMeta(meta);
            return item;
        }
    }

    public record ButtonTemplate(
        int slot,
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> lore
    ) {
        public ButtonTemplate {
            lore = List.copyOf(lore);
        }

        @NotNull
        public ItemStack createItem(@NotNull Player player, @NotNull LangService lang, @NotNull TagResolver... resolvers) {
            return new ItemTemplate(this.material, this.name, this.lore).createItem(player, lang, resolvers);
        }
    }

    public record MainConfig(
        int rows,
        @NotNull String title,
        @NotNull List<Integer> homeSlots,
        @NotNull List<Integer> deleteSlots,
        @NotNull ItemTemplate homeUnset,
        @NotNull ItemTemplate homeSet,
        @NotNull ItemTemplate homeLocked,
        @NotNull ItemTemplate deleteUnset,
        @NotNull ItemTemplate deleteSet,
        @NotNull ItemTemplate deleteLocked,
        int teamHomeSlot,
        @NotNull ItemTemplate teamNoTeam,
        int teamDeleteSlot,
        @NotNull ItemTemplate teamDeleteNoTeam,
        @NotNull ItemTemplate teamDeleteUnsetOwner,
        @NotNull ItemTemplate teamDeleteUnsetNoPermission,
        @NotNull ItemTemplate teamDeleteSetOwner,
        @NotNull ItemTemplate teamDeleteSetNoPermission
    ) {
        public MainConfig {
            homeSlots = List.copyOf(homeSlots);
            deleteSlots = List.copyOf(deleteSlots);
        }

        public int size() {
            return this.rows * 9;
        }
    }

    public record DeleteConfirmConfig(
        int rows,
        @NotNull String title,
        @NotNull ButtonTemplate cancel,
        @NotNull ButtonTemplate info,
        @NotNull ButtonTemplate confirm
    ) {
        public int size() {
            return this.rows * 9;
        }
    }

    @NotNull
    public static HomeGuiConfig load(@Nullable YamlConfiguration config) {
        ConfigurationSection mainSec = config == null ? null : config.getConfigurationSection("main");
        MainConfig main = loadMain(mainSec);

        ConfigurationSection delSec = config == null ? null : config.getConfigurationSection("delete-confirm");
        DeleteConfirmConfig deleteConfirm = loadDeleteConfirm(delSec);

        return new HomeGuiConfig(main, deleteConfirm);
    }

    @NotNull
    private static MainConfig loadMain(@Nullable ConfigurationSection sec) {
        int rows = sec == null ? DEFAULT_MAIN_ROWS : Math.clamp(sec.getInt("rows", DEFAULT_MAIN_ROWS), 1, 6);
        int size = rows * 9;
        String title = sec == null ? DEFAULT_MAIN_TITLE : nonNullOr(sec.getString("title"), DEFAULT_MAIN_TITLE);

        List<Integer> homeSlots = loadSlots(sec, "home-slots", DEFAULT_HOME_SLOTS, size);
        List<Integer> deleteSlots = loadSlots(sec, "delete-slots", DEFAULT_DELETE_SLOTS, size);

        ConfigurationSection itemsSec = sec == null ? null : sec.getConfigurationSection("items");
        ItemTemplate homeUnset = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("home-unset"),
            Material.GRAY_BED,
            "<gray>ᴄʜưᴀ đặᴛ ʜᴏᴍᴇ",
            List.of("<white>Nhấp để đặt home tại đây")
        );
        ItemTemplate homeSet = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("home-set"),
            Material.BLUE_BED,
            "<#9CC0D9>ʜᴏᴍᴇ {NAME}",
            List.of("<white>Nhấp để dịch chuyển đến home <#9CC0D9>{NAME}", "<gray>Chuột phải để đổi tên")
        );
        ItemTemplate homeLocked = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("home-locked"),
            Material.RED_BED,
            "<red>đã ᴋʜᴏá",
            List.of("<white>Nâng cấp rank để mở khoá thêm home")
        );
        ItemTemplate deleteUnset = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("delete-unset"),
            Material.GRAY_DYE,
            "<gray>ᴄʜưᴀ đặᴛ ʜᴏᴍᴇ",
            List.of("<white>Nhấp để đặt home tại đây")
        );
        ItemTemplate deleteSet = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("delete-set"),
            Material.BLUE_DYE,
            "<#9CC0D9>хᴏá ʜᴏᴍᴇ {NAME}",
            List.of("<white>Nhấp để xoá home <#9CC0D9>{NAME}")
        );
        ItemTemplate deleteLocked = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("delete-locked"),
            Material.RED_DYE,
            "<red>đã ᴋʜᴏá",
            List.of("<white>Nâng cấp rank để mở khoá thêm home")
        );
        ConfigurationSection teamNoTeamSec = itemsSec == null ? null : itemsSec.getConfigurationSection("team-no-team");
        int teamHomeSlot = teamNoTeamSec != null && teamNoTeamSec.contains("slot")
            ? Math.clamp(teamNoTeamSec.getInt("slot") - 1, 0, Math.max(0, size - 1))
            : 19;
        ItemTemplate teamNoTeam = loadItem(
            teamNoTeamSec,
            Material.GRAY_BANNER,
            "<gray>ᴛᴇᴀᴍ ʜᴏᴍᴇ",
            List.of("<white>Bạn hiện không thuộc team nào")
        );

        ConfigurationSection teamDelNoTeamSec = itemsSec == null ? null : itemsSec.getConfigurationSection("team-delete-no-team");
        int teamDeleteSlot = teamDelNoTeamSec != null && teamDelNoTeamSec.contains("slot")
            ? Math.clamp(teamDelNoTeamSec.getInt("slot") - 1, 0, Math.max(0, size - 1))
            : Math.min(teamHomeSlot + 9, Math.max(0, size - 1));
        ItemTemplate teamDeleteNoTeam = loadItem(
            teamDelNoTeamSec,
            Material.GRAY_DYE,
            "<gray>ᴛᴇᴀᴍ ʜᴏᴍᴇ",
            List.of("<white>Bạn hiện không thuộc team nào")
        );
        ItemTemplate teamDeleteUnsetOwner = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("team-delete-unset-owner"),
            Material.GRAY_DYE,
            "<gray>ᴄʜưᴀ đặᴛ ᴛᴇᴀᴍ ʜᴏᴍᴇ",
            List.of("<white>Nhấp để đặt team home tại đây")
        );
        ItemTemplate teamDeleteUnsetNoPerm = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("team-delete-unset-no-permission"),
            Material.GRAY_DYE,
            "<gray>ᴄʜưᴀ đặᴛ ᴛᴇᴀᴍ ʜᴏᴍᴇ",
            List.of("<white>Bạn không có quyền để đặt team home")
        );
        ItemTemplate teamDeleteSetOwner = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("team-delete-set-owner"),
            Material.BLUE_DYE,
            "<#9CC0D9>хᴏá ᴛᴇᴀᴍ ʜᴏᴍᴇ",
            List.of("<white>Nhấp để xoá team home")
        );
        ItemTemplate teamDeleteSetNoPerm = loadItem(
            itemsSec == null ? null : itemsSec.getConfigurationSection("team-delete-set-no-permission"),
            Material.RED_DYE,
            "<red>хᴏá ᴛᴇᴀᴍ ʜᴏᴍᴇ",
            List.of("<white>Chỉ chủ team mới có thể xoá team home")
        );

        return new MainConfig(
            rows,
            title,
            homeSlots,
            deleteSlots,
            homeUnset,
            homeSet,
            homeLocked,
            deleteUnset,
            deleteSet,
            deleteLocked,
            teamHomeSlot,
            teamNoTeam,
            teamDeleteSlot,
            teamDeleteNoTeam,
            teamDeleteUnsetOwner,
            teamDeleteUnsetNoPerm,
            teamDeleteSetOwner,
            teamDeleteSetNoPerm
        );
    }

    @NotNull
    private static DeleteConfirmConfig loadDeleteConfirm(@Nullable ConfigurationSection sec) {
        int rows = sec == null ? DEFAULT_DELETE_ROWS : Math.clamp(sec.getInt("rows", DEFAULT_DELETE_ROWS), 1, 6);
        int size = rows * 9;
        String title = sec == null ? DEFAULT_DELETE_TITLE : nonNullOr(sec.getString("title"), DEFAULT_DELETE_TITLE);

        ConfigurationSection itemsSec = sec == null ? null : sec.getConfigurationSection("items");
        ButtonTemplate cancel = loadButton(
            itemsSec == null ? null : itemsSec.getConfigurationSection("cancel"),
            11,
            size,
            Material.RED_STAINED_GLASS_PANE,
            "<red>ʜᴜỷ ʙỏ",
            List.of("<white>Nhấp để huỷ")
        );
        ButtonTemplate info = loadButton(
            itemsSec == null ? null : itemsSec.getConfigurationSection("info"),
            13,
            size,
            Material.BLUE_BED,
            "<#9CC0D9>хᴏá ʜᴏᴍᴇ {NAME}",
            List.of("<white>Bạn đang xoá home này")
        );
        ButtonTemplate confirm = loadButton(
            itemsSec == null ? null : itemsSec.getConfigurationSection("confirm"),
            15,
            size,
            Material.LIME_STAINED_GLASS_PANE,
            "<green>хáᴄ ɴʜậɴ",
            List.of("<white>Nhấp để xoá home <#9CC0D9>{NAME}")
        );

        return new DeleteConfirmConfig(rows, title, cancel, info, confirm);
    }

    @NotNull
    private static List<Integer> loadSlots(
        @Nullable ConfigurationSection sec,
        @NotNull String key,
        @NotNull List<Integer> defaultsZeroBased,
        int maxInventorySize
    ) {
        if (sec == null || !sec.contains(key)) {
            return defaultsZeroBased;
        }
        List<Integer> raw = sec.getIntegerList(key);
        if (raw.size() < HomeConfig.MAX_SLOTS_CAP) {
            return defaultsZeroBased;
        }
        List<Integer> converted = new ArrayList<>(HomeConfig.MAX_SLOTS_CAP);
        for (int i = 0; i < HomeConfig.MAX_SLOTS_CAP; i++) {
            int zeroBased = Math.clamp(raw.get(i) - 1, 0, Math.max(0, maxInventorySize - 1));
            converted.add(zeroBased);
        }
        return converted;
    }

    @NotNull
    private static ItemTemplate loadItem(
        @Nullable ConfigurationSection sec,
        @NotNull Material defaultMat,
        @NotNull String defaultName,
        @NotNull List<String> defaultLore
    ) {
        if (sec == null) {
            return new ItemTemplate(defaultMat, defaultName, defaultLore);
        }
        Material mat = parseMaterial(sec.getString("material"));
        if (mat == null || isAirMaterial(mat)) mat = defaultMat;
        String name = nonNullOr(sec.getString("name"), defaultName);
        List<String> lore = sec.contains("lore") ? sec.getStringList("lore") : defaultLore;
        return new ItemTemplate(mat, name, lore);
    }

    @NotNull
    private static ButtonTemplate loadButton(
        @Nullable ConfigurationSection sec,
        int defaultSlotZeroBased,
        int maxInventorySize,
        @NotNull Material defaultMat,
        @NotNull String defaultName,
        @NotNull List<String> defaultLore
    ) {
        if (sec == null) {
            return new ButtonTemplate(defaultSlotZeroBased, defaultMat, defaultName, defaultLore);
        }
        int slot = sec.contains("slot")
            ? Math.clamp(sec.getInt("slot") - 1, 0, Math.max(0, maxInventorySize - 1))
            : defaultSlotZeroBased;
        Material mat = parseMaterial(sec.getString("material"));
        if (mat == null || isAirMaterial(mat)) mat = defaultMat;
        String name = nonNullOr(sec.getString("name"), defaultName);
        List<String> lore = sec.contains("lore") ? sec.getStringList("lore") : defaultLore;
        return new ButtonTemplate(slot, mat, name, lore);
    }

    private static boolean isAirMaterial(@NotNull Material mat) {
        return mat == Material.AIR || mat == Material.CAVE_AIR || mat == Material.VOID_AIR;
    }

    @Nullable
    private static Material parseMaterial(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        String clean = name.trim();
        if (clean.regionMatches(true, 0, "minecraft:", 0, 10)) {
            clean = clean.substring(10);
        }
        try {
            return Material.valueOf(clean.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return Material.matchMaterial(name);
        }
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

    @NotNull
    private static String nonNullOr(@Nullable String value, @NotNull String fallback) {
        return value != null ? value : fallback;
    }

    @NotNull
    public static TagResolver homeNameResolver(@NotNull String homeDisplayName) {
        return Placeholder.unparsed("name", homeDisplayName);
    }
}
