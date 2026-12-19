package sealmc.swe3tie.sealcore.modules.auction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.economy.WorthItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Item serialization, display formatting, and safe inventory delivery helpers for {@code auction}.
 */
public final class AuctionItemHelper {

    private AuctionItemHelper() {
    }

    public static byte @NotNull [] serialize(@NotNull ItemStack item) {
        return item.serializeAsBytes();
    }

    @NotNull
    public static ItemStack deserialize(byte @NotNull [] bytes) {
        return ItemStack.deserializeBytes(bytes);
    }

    public static boolean isEmpty(@Nullable ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getAmount() <= 0;
    }

    @NotNull
    public static String plainDisplayName(@NotNull ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            Component comp = meta.displayName();
            if (comp != null) {
                String plain = PlainTextComponentSerializer.plainText().serialize(comp).trim();
                if (!plain.isEmpty()) {
                    return plain;
                }
            }
        }
        return WorthItem.formatMaterialName(item.getType());
    }

    @NotNull
    public static String formatLabel(@NotNull String displayName, int amount) {
        return amount > 1 ? "x" + amount + " " + displayName : displayName;
    }

    @NotNull
    public static String buildSearchText(@NotNull ItemStack item, @NotNull String sellerName) {
        String plain = plainDisplayName(item);
        String materialName = item.getType().name().replace('_', ' ');
        return (plain + " " + materialName + " " + sellerName).toLowerCase(Locale.ROOT);
    }

    @NotNull
    public static ItemStack buildItemAppendLore(
        @NotNull ItemStack source,
        @NotNull Player viewer,
        @NotNull LangService lang,
        @NotNull List<String> extraLoreTemplates,
        @NotNull TagResolver... resolvers
    ) {
        ItemStack copy = source.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta != null) {
            if (!meta.hasDisplayName()) {
                meta.displayName(lang.parse("<white>" + WorthItem.formatMaterialName(copy.getType()), viewer)
                    .decoration(TextDecoration.ITALIC, false));
            }
            List<Component> merged = new ArrayList<>();
            List<Component> existing = meta.lore();
            if (existing != null && !existing.isEmpty()) {
                merged.addAll(existing);
                merged.add(Component.empty());
            }
            for (String line : extraLoreTemplates) {
                merged.add(lang.parse(line, viewer, resolvers).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(merged);
            copy.setItemMeta(meta);
        }
        return copy;
    }

    @NotNull
    public static ItemStack buildHistoryItem(
        byte @NotNull [] itemBytes,
        @NotNull String fallbackName,
        @NotNull Player viewer,
        @NotNull LangService lang,
        @NotNull List<String> loreTemplates,
        @NotNull TagResolver... resolvers
    ) {
        ItemStack copy = deserialize(itemBytes);
        ItemMeta meta = copy.getItemMeta();
        if (meta != null) {
            if (!meta.hasDisplayName()) {
                meta.displayName(lang.parse("<white><name>", viewer,
                    net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("name", fallbackName))
                    .decoration(TextDecoration.ITALIC, false));
            }
            List<Component> lore = new ArrayList<>(loreTemplates.size());
            for (String line : loreTemplates) {
                lore.add(lang.parse(line, viewer, resolvers).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
            copy.setItemMeta(meta);
        }
        return copy;
    }

    /**
     * Gives {@code item} to {@code player}'s inventory, dropping any overflow safely at their feet.
     *
     * @return {@code true} if anything overflowed to the ground
     */
    public static boolean giveOrDrop(@NotNull Player player, @NotNull ItemStack item) {
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        if (overflow.isEmpty()) return false;
        Location loc = player.getLocation();
        for (ItemStack extra : overflow.values()) {
            if (!isEmpty(extra)) {
                player.getWorld().dropItemNaturally(loc, extra);
            }
        }
        return true;
    }
}
