package sealmc.swe3tie.sealcore.modules.teleport.rtp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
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
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable GUI configuration for {@code modules/teleport/gui/rtp-gui.yml}.
 */
public record RtpGuiConfig(
    @NotNull String title,
    int rows,
    @NotNull Map<RtpDimension, GuiItem> items
) {

    public static final String DEFAULT_TITLE = "<dark_gray>ᴅịᴄʜ ᴄʜᴜʏểɴ ɴɢẫᴜ ɴʜɪêɴ";
    public static final int DEFAULT_ROWS = 3;

    public RtpGuiConfig {
        items = Collections.unmodifiableMap(new EnumMap<>(items));
    }

    public int size() {
        return this.rows * 9;
    }

    public record GuiItem(
        int slot,
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> lore,
        @NotNull List<String> lockedLore
    ) {
        public GuiItem {
            lore = List.copyOf(lore);
            lockedLore = List.copyOf(lockedLore);
        }

        @NotNull
        public ItemStack createItemStack(@NotNull Player player, @NotNull LangService lang, boolean accessible) {
            ItemStack item = new ItemStack(this.material);
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return item;

            String renderedName = replaceAccent(this.name);
            if (!renderedName.isEmpty()) {
                meta.displayName(lang.parse(renderedName, player).decoration(TextDecoration.ITALIC, false));
            }

            List<String> sourceLore = accessible ? this.lore : this.lockedLore;
            if (!sourceLore.isEmpty()) {
                List<Component> renderedLore = new ArrayList<>(sourceLore.size());
                for (String line : sourceLore) {
                    renderedLore.add(lang.parse(replaceAccent(line), player).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(renderedLore);
            }

            item.setItemMeta(meta);
            return item;
        }
    }

    @NotNull
    public static RtpGuiConfig load(@Nullable YamlConfiguration config) {
        String title = config == null ? DEFAULT_TITLE : config.getString("title", DEFAULT_TITLE);
        if (title == null) title = DEFAULT_TITLE;
        int rows = config == null ? DEFAULT_ROWS : Math.clamp(config.getInt("rows", DEFAULT_ROWS), 1, 6);

        ConfigurationSection itemsSec = config == null ? null : config.getConfigurationSection("items");
        Map<RtpDimension, GuiItem> items = new EnumMap<>(RtpDimension.class);
        for (RtpDimension dim : RtpDimension.values()) {
            GuiItem def = defaultItem(dim);
            ConfigurationSection sec = itemsSec == null ? null : itemsSec.getConfigurationSection(dim.key());
            if (sec == null) {
                items.put(dim, def);
                continue;
            }
            int slot = sec.contains("slot") ? Math.max(0, sec.getInt("slot") - 1) : def.slot();
            Material material = parseMaterial(sec.getString("material"));
            if (material == null || !material.isItem() || material.isAir()) {
                material = def.material();
            }
            String name = sec.getString("name", def.name());
            if (name == null) name = def.name();
            List<String> lore = sec.contains("lore") ? sec.getStringList("lore") : def.lore();
            List<String> lockedLore = sec.contains("locked-lore") ? sec.getStringList("locked-lore") : def.lockedLore();
            items.put(dim, new GuiItem(slot, material, name, lore, lockedLore));
        }

        return new RtpGuiConfig(title, rows, items);
    }

    @NotNull
    private static GuiItem defaultItem(@NotNull RtpDimension dimension) {
        return switch (dimension) {
            case OVERWORLD -> new GuiItem(
                10,
                Material.GRASS_BLOCK,
                "<#9CC0D9>ᴏᴠᴇʀᴡᴏʀʟᴅ",
                List.of("<white>Nhấp để dịch chuyển ngẫu nhiên"),
                List.of("<red>Thế giới này hiện đang bị khóa")
            );
            case NETHER -> new GuiItem(
                11,
                Material.NETHERRACK,
                "<#9CC0D9>ɴᴇᴛʜᴇʀ",
                List.of("<white>Nhấp để dịch chuyển ngẫu nhiên"),
                List.of("<red>Thế giới này hiện đang bị khóa")
            );
            case THE_END -> new GuiItem(
                12,
                Material.END_STONE,
                "<#9CC0D9>ᴛʜᴇ ᴇɴᴅ",
                List.of("<white>Nhấp để dịch chuyển ngẫu nhiên"),
                List.of("<red>Thế giới này hiện đang bị khóa")
            );
        };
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
    private static String replaceAccent(@NotNull String text) {
        return text.replace("<accent>", "<#9CC0D9>").replace("</accent>", "</#9CC0D9>");
    }
}
