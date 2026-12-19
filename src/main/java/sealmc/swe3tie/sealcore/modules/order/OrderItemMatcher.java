package sealmc.swe3tie.sealcore.modules.order;

import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Strict vanilla + full-durability + exact-enchantment matcher and Shulker Box unpacker for deliveries.
 */
public final class OrderItemMatcher {

    public record DeliveryExtraction(
        @NotNull List<ItemStack> acceptedStacks,
        int acceptedCount,
        @NotNull List<ItemStack> returnedItems
    ) {
        public DeliveryExtraction {
            acceptedStacks = List.copyOf(acceptedStacks);
            returnedItems = List.copyOf(returnedItems);
        }
    }

    private OrderItemMatcher() {
    }

    public static boolean isPlainMatchingItem(
        @Nullable ItemStack item,
        @NotNull Material targetMaterial,
        @NotNull Map<String, Integer> requiredEnchants
    ) {
        if (item == null || item.getType() != targetMaterial || item.getAmount() <= 0) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return requiredEnchants.isEmpty();
        }
        if (meta.hasDisplayName() || meta.hasLore() || meta.hasAttributeModifiers() || meta.hasCustomModelDataComponent()) {
            return false;
        }
        if (!meta.getPersistentDataContainer().isEmpty()) {
            return false;
        }
        if (meta instanceof Damageable damageable && damageable.getDamage() > 0) {
            return false;
        }

        Map<String, Integer> actualEnchants = extractEnchantments(item, meta);
        return OrderEnchantmentCodec.matchesExact(actualEnchants, requiredEnchants);
    }

    @NotNull
    public static Map<String, Integer> extractEnchantments(@NotNull ItemStack item, @NotNull ItemMeta meta) {
        Map<Enchantment, Integer> source;
        if (item.getType() == Material.ENCHANTED_BOOK && meta instanceof EnchantmentStorageMeta storageMeta) {
            source = storageMeta.getStoredEnchants();
        } else {
            source = meta.getEnchants();
        }
        if (source.isEmpty()) return Map.of();
        TreeMap<String, Integer> out = new TreeMap<>();
        for (Map.Entry<Enchantment, Integer> entry : source.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) continue;
            out.put(entry.getKey().getKey().asString(), entry.getValue());
        }
        return out;
    }

    @NotNull
    public static DeliveryExtraction extractFromInventory(
        @NotNull Inventory deliverInventory,
        @NotNull Material targetMaterial,
        @NotNull Map<String, Integer> requiredEnchants,
        int maxNeeded
    ) {
        List<ItemStack> accepted = new ArrayList<>();
        List<ItemStack> returned = new ArrayList<>();
        int remaining = Math.max(0, maxNeeded);
        int acceptedCount = 0;

        for (int i = 0; i < deliverInventory.getSize(); i++) {
            ItemStack slotItem = deliverInventory.getItem(i);
            if (slotItem == null || slotItem.getType() == Material.AIR || slotItem.getAmount() <= 0) {
                continue;
            }

            if (isShulkerBox(slotItem)) {
                if (remaining > 0 && slotItem.getItemMeta() instanceof BlockStateMeta blockStateMeta
                    && blockStateMeta.getBlockState() instanceof ShulkerBox shulker) {
                    Inventory shulkerInv = shulker.getInventory();
                    boolean modified = false;
                    for (int s = 0; s < shulkerInv.getSize() && remaining > 0; s++) {
                        ItemStack inner = shulkerInv.getItem(s);
                        if (!isPlainMatchingItem(inner, targetMaterial, requiredEnchants)) continue;
                        int take = Math.min(remaining, inner.getAmount());
                        ItemStack taken = inner.clone();
                        taken.setAmount(take);
                        accepted.add(taken);
                        acceptedCount += take;
                        remaining -= take;

                        int left = inner.getAmount() - take;
                        if (left <= 0) {
                            shulkerInv.setItem(s, null);
                        } else {
                            ItemStack keep = inner.clone();
                            keep.setAmount(left);
                            shulkerInv.setItem(s, keep);
                        }
                        modified = true;
                    }
                    if (modified) {
                        blockStateMeta.setBlockState(shulker);
                        slotItem.setItemMeta(blockStateMeta);
                    }
                }
                returned.add(slotItem.clone());
                continue;
            }

            if (remaining > 0 && isPlainMatchingItem(slotItem, targetMaterial, requiredEnchants)) {
                int take = Math.min(remaining, slotItem.getAmount());
                ItemStack taken = slotItem.clone();
                taken.setAmount(take);
                accepted.add(taken);
                acceptedCount += take;
                remaining -= take;

                int left = slotItem.getAmount() - take;
                if (left > 0) {
                    ItemStack excess = slotItem.clone();
                    excess.setAmount(left);
                    returned.add(excess);
                }
                continue;
            }

            returned.add(slotItem.clone());
        }

        return new DeliveryExtraction(accepted, acceptedCount, returned);
    }

    private static boolean isShulkerBox(@NotNull ItemStack item) {
        String name = item.getType().name();
        return name.equals("SHULKER_BOX") || name.endsWith("_SHULKER_BOX");
    }
}
