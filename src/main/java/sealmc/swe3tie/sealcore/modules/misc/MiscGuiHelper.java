package sealmc.swe3tie.sealcore.modules.misc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.ui.GuiStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shared GUI item building, hex color parsing, and inventory closing helpers for {@code misc} GUIs.
 */
final class MiscGuiHelper {

    private MiscGuiHelper() {
    }

    @NotNull
    static Material parseMaterial(@Nullable String raw, @NotNull Material fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String clean = raw.trim();
        if (clean.regionMatches(true, 0, "minecraft:", 0, 10)) {
            clean = clean.substring(10);
        }
        Material parsed;
        try {
            parsed = Material.valueOf(clean.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            parsed = Material.matchMaterial(raw.trim());
        }
        if (parsed == null || parsed == Material.AIR || parsed == Material.CAVE_AIR || parsed == Material.VOID_AIR) {
            return fallback;
        }
        if (Bukkit.getServer() != null && (!parsed.isItem() || parsed.isAir())) {
            return fallback;
        }
        return parsed;
    }

    @NotNull
    static Color parseHexColor(@Nullable String hex, @NotNull Color fallback) {
        if (hex == null || hex.isBlank()) return fallback;
        String normalized = hex.trim();
        if (normalized.startsWith("#")) {
            normalized = normalized.substring(1);
        }
        if (normalized.length() != 6) return fallback;
        try {
            int rgb = Integer.parseInt(normalized, 16);
            return Color.fromRGB(rgb);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    @NotNull
    static String ensureNonItalic(@NotNull String miniMessage) {
        String trimmed = miniMessage.trim();
        if (trimmed.startsWith("<!italic>")) {
            return miniMessage;
        }
        return "<!italic>" + miniMessage;
    }

    @NotNull
    static ItemStack buildItem(
        @NotNull Material material,
        @Nullable String colorHex,
        boolean hideFlags,
        boolean ownHead,
        @NotNull String nameTemplate,
        @NotNull List<String> loreTemplates,
        @NotNull Player player,
        @NotNull LangService lang,
        @NotNull Map<String, String> placeholders
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        if (ownHead && meta instanceof SkullMeta skullMeta) {
            skullMeta.setOwningPlayer(player);
        }

        if (colorHex != null && !colorHex.isBlank() && meta instanceof LeatherArmorMeta leatherMeta) {
            leatherMeta.setColor(parseHexColor(colorHex, Color.fromRGB(0x9CC0D9)));
        }

        if (hideFlags) {
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE);
        }

        String renderedName = applyPlaceholders(nameTemplate, placeholders);
        if (!renderedName.isEmpty()) {
            meta.displayName(lang.parse(ensureNonItalic(renderedName), player).decoration(TextDecoration.ITALIC, false));
        }

        if (!loreTemplates.isEmpty()) {
            List<Component> lore = new ArrayList<>(loreTemplates.size());
            for (String line : loreTemplates) {
                String substituted = applyPlaceholders(line, placeholders);
                lore.add(lang.parse(ensureNonItalic(substituted), player).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
        }

        item.setItemMeta(meta);
        return item;
    }

    /**
     * Substitutes {@code {KEY}} tokens, matching the key in its original, lower and upper case so a
     * template written as {@code {Player}} or {@code {PLAYER}} resolves the same value.
     */
    @NotNull
    static String applyPlaceholders(@NotNull String text, @NotNull Map<String, String> placeholders) {
        String out = GuiStyle.replaceAccent(text);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String value = entry.getValue();
            String key = entry.getKey();
            out = out.replace("{" + key + "}", value);
            out = out.replace("{" + key.toLowerCase(Locale.ROOT) + "}", value);
            out = out.replace("{" + key.toUpperCase(Locale.ROOT) + "}", value);
        }
        return out;
    }

    static <T extends InventoryHolder> void closeAll(@NotNull SealCore core, @NotNull Class<T> holderClass) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Runnable close = () -> {
                if (holderClass.isInstance(player.getOpenInventory().getTopInventory().getHolder())) {
                    player.closeInventory();
                }
            };
            if (core.scheduler().owns(player)) {
                close.run();
            } else {
                core.scheduler().entity(player, close);
            }
        }
    }
}
