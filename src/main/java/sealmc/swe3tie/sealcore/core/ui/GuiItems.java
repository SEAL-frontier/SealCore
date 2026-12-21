package sealmc.swe3tie.sealcore.core.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;

import java.util.ArrayList;
import java.util.List;

/**
 * Single item builder for GUI buttons and previews.
 *
 * <p>Consolidates the four near-identical builders that lived in the auction, order, team and home GUI
 * configs. Behaviour is the union of the previous implementations: accent aliases are expanded (a no-op
 * for configs that never used them), air/non-item materials fall back to stone, and name/lore are
 * rendered through {@link LangService} with italics removed.</p>
 */
public final class GuiItems {

    private GuiItems() {
    }

    /** Renders a display item. Returns an empty {@link ItemStack} only when the material cannot be built. */
    @NotNull
    public static ItemStack build(@NotNull Player viewer,
                                  @NotNull LangService lang,
                                  @NotNull Material material,
                                  @NotNull String name,
                                  @NotNull List<String> lore,
                                  @NotNull TagResolver... resolvers) {
        Material safe = safeMaterial(material);
        ItemStack stack = new ItemStack(safe);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;

        String renderedName = GuiStyle.replaceAccent(name);
        if (!renderedName.isEmpty()) {
            meta.displayName(render(lang, renderedName, viewer, resolvers));
        }
        if (!lore.isEmpty()) {
            List<Component> lines = new ArrayList<>(lore.size());
            for (String line : lore) {
                lines.add(render(lang, GuiStyle.replaceAccent(line), viewer, resolvers));
            }
            meta.lore(lines);
        }
        stack.setItemMeta(meta);
        return stack;
    }

    /** Renders a single line without italics. */
    @NotNull
    public static Component render(@NotNull LangService lang,
                                   @NotNull String text,
                                   @Nullable Player viewer,
                                   @NotNull TagResolver... resolvers) {
        return lang.parse(text, viewer, resolvers).decoration(TextDecoration.ITALIC, false);
    }

    /** Air and non-item materials cannot be shown in a GUI, so they fall back to stone. */
    @NotNull
    public static Material safeMaterial(@Nullable Material material) {
        if (material == null || material.isAir() || !material.isItem()) return Material.STONE;
        return material;
    }
}
