package sealmc.swe3tie.sealcore.modules.order;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.ShulkerBox;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.BannerMeta;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.FireworkEffectMeta;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.inventory.meta.SuspiciousStewMeta;
import org.bukkit.inventory.meta.WritableBookMeta;
import org.bukkit.potion.PotionType;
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

    // Vanilla default leather color (matches Bukkit ItemFactory.getDefaultLeatherColor()).
    private static final Color DEFAULT_LEATHER_COLOR = Color.fromRGB(0xA06540);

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
        if (meta.hasDisplayName()
            || meta.hasItemName()
            || meta.hasLore()
            || meta.hasAttributeModifiers()
            || meta.hasCustomModelDataComponent()
            || meta.isUnbreakable()
            || !meta.getItemFlags().isEmpty()) {
            return false;
        }
        if (!meta.getPersistentDataContainer().isEmpty()) {
            return false;
        }
        if (meta instanceof Damageable damageable && damageable.getDamage() > 0) {
            return false;
        }
        if (meta instanceof Repairable repairable && repairable.hasRepairCost()) {
            return false;
        }
        if (meta instanceof BundleMeta bundleMeta && bundleMeta.hasItems()) {
            return false;
        }
        if (meta instanceof BlockStateMeta blockStateMeta && blockStateMeta.hasBlockState()) {
            BlockState state = blockStateMeta.getBlockState();
            if (state instanceof ShulkerBox shulker) {
                if (!shulker.getInventory().isEmpty()) {
                    return false;
                }
            } else if (state instanceof Container container) {
                if (!container.getInventory().isEmpty()) {
                    return false;
                }
            } else {
                return false;
            }
        }
        if (meta instanceof PotionMeta potionMeta) {
            if (potionMeta.hasCustomEffects() || potionMeta.hasColor() || potionMeta.hasCustomPotionName()) {
                return false;
            }
            if (potionMeta.hasBasePotionType() && potionMeta.getBasePotionType() != PotionType.WATER) {
                return false;
            }
        }
        if (meta instanceof ArmorMeta armorMeta && armorMeta.hasTrim()) {
            return false;
        }
        if (meta instanceof LeatherArmorMeta leatherMeta && !DEFAULT_LEATHER_COLOR.equals(leatherMeta.getColor())) {
            return false;
        }
        if (meta instanceof FireworkMeta fireworkMeta && fireworkMeta.hasEffects()) {
            return false;
        }
        if (meta instanceof FireworkEffectMeta effectMeta && effectMeta.hasEffect()) {
            return false;
        }
        if (meta instanceof CompassMeta compassMeta && compassMeta.hasLodestone()) {
            return false;
        }
        if (meta instanceof BookMeta bookMeta && (bookMeta.hasAuthor() || bookMeta.hasTitle() || bookMeta.hasPages())) {
            return false;
        }
        if (meta instanceof WritableBookMeta writableMeta && writableMeta.hasPages()) {
            return false;
        }
        if (meta instanceof MapMeta mapMeta && (mapMeta.hasMapView() || mapMeta.hasColor())) {
            return false;
        }
        if (meta instanceof CrossbowMeta crossbowMeta && crossbowMeta.hasChargedProjectiles()) {
            return false;
        }
        if (meta instanceof SuspiciousStewMeta stewMeta && stewMeta.hasCustomEffects()) {
            return false;
        }
        if (meta instanceof BannerMeta bannerMeta && bannerMeta.numberOfPatterns() > 0) {
            return false;
        }
        if (item.getType() == Material.ENCHANTED_BOOK && !meta.getEnchants().isEmpty()) {
            return false;
        }
        if (item.getType() != Material.ENCHANTED_BOOK
            && meta instanceof EnchantmentStorageMeta storageMeta
            && !storageMeta.getStoredEnchants().isEmpty()) {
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
                boolean isEmptyPlainTarget = targetMaterial == slotItem.getType()
                    && isEmptyShulkerBox(slotItem)
                    && isPlainMatchingItem(slotItem, targetMaterial, requiredEnchants);
                if (!isEmptyPlainTarget) {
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

    private static boolean isEmptyShulkerBox(@NotNull ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof BlockStateMeta blockStateMeta) || !blockStateMeta.hasBlockState()) {
            return true;
        }
        return !(blockStateMeta.getBlockState() instanceof ShulkerBox shulker) || shulker.getInventory().isEmpty();
    }

    private static boolean isShulkerBox(@NotNull ItemStack item) {
        String name = item.getType().name();
        return name.equals("SHULKER_BOX") || name.endsWith("_SHULKER_BOX");
    }
}
