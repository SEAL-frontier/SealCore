package sealmc.swe3tie.sealcore.modules.spawner;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.ui.GuiTemplates.ButtonTemplate;

import java.util.List;
import java.util.Locale;

/**
 * Immutable GUI configuration parsed from {@code modules/spawner/gui/main.yml}.
 */
public record SpawnerGuiConfig(
    int rows,
    @NotNull String title,
    int itemSlots,
    @NotNull ButtonTemplate previousPage,
    @NotNull InfoButtonConfig info,
    @NotNull ButtonTemplate sellAll,
    @NotNull ButtonTemplate dropAll,
    @NotNull ButtonTemplate nextPage
) {

    public record InfoButtonConfig(
        int slot,
        @NotNull String name,
        @NotNull List<String> lore
    ) {
        public InfoButtonConfig {
            lore = List.copyOf(lore);
        }

        public int zeroBasedSlot() {
            return Math.max(0, this.slot - 1);
        }
    }

    public int size() {
        return this.rows * 9;
    }

    @NotNull
    public static SpawnerGuiConfig load(@Nullable ConfigurationSection sec) {
        int rows = clampRows(sec != null ? sec.getInt("rows", 6) : 6, 6);
        int size = rows * 9;
        String title = str(sec, "title", "<dark_gray>{AMOUNT} {TYPE} ѕᴘᴀᴡɴᴇʀ — {PAGE}/{MAX_PAGE}");
        int itemSlots = Math.max(1, Math.min(45, sec != null ? sec.getInt("item-slots", 45) : 45));

        ConfigurationSection itemsSec = sec != null ? sec.getConfigurationSection("items") : null;
        ButtonTemplate prev = loadButton(itemsSec, "previous-page", 46, size,
            Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ", List.of("<white>Nhấp để quay về trang trước"));

        ConfigurationSection infoSec = itemsSec != null ? itemsSec.getConfigurationSection("info") : null;
        InfoButtonConfig info = new InfoButtonConfig(
            clampSlot(infoSec != null ? infoSec.getInt("slot", 50) : 50, size, 50),
            str(infoSec, "name", "<#9CC0D9>{AMOUNT} {TYPE} ѕᴘᴀᴡɴᴇʀ"),
            strList(infoSec, "lore", List.of(
                "<#9CC0D9>{ITEM_AMOUNT} <white>{ITEM_NAME}",
                "<#9CC0D9>{FILLED_PERCENT}% <white>đã đầy"
            ))
        );

        ButtonTemplate sellAll = loadButton(itemsSec, "sell-all", 52, size,
            Material.GOLD_INGOT, "<#9CC0D9>ʙáɴ ᴛấᴛ ᴄả", List.of(
                "<white>Bán tất cả vật phẩm trong trang",
                "<dark_gray>(<green>+${MONEY_FORMATTED}<dark_gray>)"
            ));

        ButtonTemplate dropAll = loadButton(itemsSec, "drop-all", 53, size,
            Material.DROPPER, "<#9CC0D9>ᴛʜả ᴛấᴛ ᴄả", List.of(
                "<white>Thả tất cả vật phẩm trong trang"
            ));

        ButtonTemplate next = loadButton(itemsSec, "next-page", 54, size,
            Material.ARROW, "<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ", List.of("<white>Nhấp để sang trang sau"));

        return new SpawnerGuiConfig(rows, title, itemSlots, prev, info, sellAll, dropAll, next);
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
        return (rows >= 1 && rows <= 6) ? rows : fallback;
    }

    private static int clampSlot(int slot, int maxSlot, int fallback) {
        if (slot < 1 || slot > maxSlot) return Math.min(fallback, maxSlot);
        return slot;
    }
}
