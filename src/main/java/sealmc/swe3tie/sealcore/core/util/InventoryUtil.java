package sealmc.swe3tie.sealcore.core.util;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Safe inventory hand-off helpers shared by {@code auction}, {@code order}, and {@code economy}.
 * <p>
 * Every caller must run these on the owning region thread; they touch the player inventory and world.
 */
public final class InventoryUtil {

    private InventoryUtil() {
    }

    /** @return {@code true} when the stack is {@code null}, empty, or air. */
    public static boolean isEmpty(@Nullable ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() <= 0;
    }

    /**
     * Gives {@code item} to {@code player}'s inventory, dropping any overflow safely at their feet.
     *
     * @return {@code true} if anything overflowed to the ground
     */
    public static boolean giveOrDrop(@NotNull Player player, @Nullable ItemStack item) {
        if (isEmpty(item)) return false;
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        return dropOverflow(player, overflow);
    }

    /**
     * Gives every stack in {@code items} to {@code player}, dropping overflow at their feet.
     *
     * @return {@code true} if anything overflowed to the ground
     */
    public static boolean giveOrDropAll(@NotNull Player player, @NotNull List<ItemStack> items) {
        boolean overflowed = false;
        for (ItemStack item : items) {
            if (giveOrDrop(player, item)) {
                overflowed = true;
            }
        }
        return overflowed;
    }

    /**
     * Drops every non-empty stack of an {@link org.bukkit.inventory.Inventory#addItem} overflow map.
     *
     * @return {@code true} if anything was dropped
     */
    public static boolean dropOverflow(@NotNull Player player, @NotNull Map<Integer, ItemStack> overflow) {
        if (overflow.isEmpty()) return false;
        Location loc = player.getLocation();
        boolean dropped = false;
        for (ItemStack extra : overflow.values()) {
            if (isEmpty(extra)) continue;
            player.getWorld().dropItemNaturally(loc, extra);
            dropped = true;
        }
        return dropped;
    }

    /** @return {@code true} when the material can exist as an inventory item (not air, not a block-only state). */
    public static boolean isItemMaterial(@Nullable Material material) {
        return material != null && material.isItem() && !material.isAir();
    }
}
