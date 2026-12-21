package sealmc.swe3tie.sealcore.core.ui;

import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.lang.LangService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Reusable GUI templates shared by every module.
 *
 * <p>These records were duplicated in the auction, order, team and home GUI configs with small
 * divergences (some clamped the slot, some did not; some skipped empty lore, some did not). The
 * behaviour here is the union, so every existing YAML renders the same.</p>
 */
public final class GuiTemplates {

    private GuiTemplates() {
    }

    /** A display-only item (preview, info pane) without a slot. */
    public record ItemTemplate(@NotNull Material material, @NotNull String name, @NotNull List<String> lore) {

        public ItemTemplate {
            lore = List.copyOf(lore);
        }

        @NotNull
        public ItemStack createItem(@NotNull Player viewer, @NotNull LangService lang,
                                    @NotNull TagResolver... resolvers) {
            return GuiItems.build(viewer, lang, this.material, this.name, this.lore, resolvers);
        }

        /** Renders the item with extra lore appended after the configured lines. */
        @NotNull
        public ItemStack createItemWithExtraLore(@NotNull Player viewer, @NotNull LangService lang,
                                                 @NotNull List<String> extraLore,
                                                 @NotNull TagResolver... resolvers) {
            if (extraLore.isEmpty()) return createItem(viewer, lang, resolvers);
            List<String> merged = new ArrayList<>(this.lore.size() + extraLore.size());
            merged.addAll(this.lore);
            merged.addAll(extraLore);
            return GuiItems.build(viewer, lang, this.material, this.name, merged, resolvers);
        }
    }

    /** A clickable button at a 1-based configured slot. */
    public record ButtonTemplate(int slot, @NotNull Material material, @NotNull String name,
                                 @NotNull List<String> lore) {

        public ButtonTemplate {
            lore = List.copyOf(lore);
        }

        /** Configured slots are 1-based; inventory slots are 0-based and never negative. */
        public int zeroBasedSlot() {
            return Math.max(0, this.slot - 1);
        }

        @NotNull
        public ItemStack createItem(@NotNull Player viewer, @NotNull LangService lang,
                                    @NotNull TagResolver... resolvers) {
            return GuiItems.build(viewer, lang, this.material, this.name, this.lore, resolvers);
        }
    }

    /** A button that cycles through enum values, rendering every option with an active/inactive prefix. */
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
        public ItemStack createItem(@NotNull Player viewer,
                                    @NotNull LangService lang,
                                    @NotNull E[] order,
                                    @NotNull E selected,
                                    @NotNull Function<E, String> defaultLabel) {
            List<String> lines = new ArrayList<>(order.length);
            for (E option : order) {
                String label = this.labels.getOrDefault(option, defaultLabel.apply(option));
                String prefix = option == selected ? this.activePrefix : this.inactivePrefix;
                lines.add(prefix + label);
            }
            return GuiItems.build(viewer, lang, this.material, this.name, lines);
        }
    }

    /** A search button with distinct idle and active lore. */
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
}
