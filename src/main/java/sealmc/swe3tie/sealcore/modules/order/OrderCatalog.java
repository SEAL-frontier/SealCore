package sealmc.swe3tie.sealcore.modules.order;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.modules.economy.WorthItem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Cached legal Minecraft item catalog and Paper registry-backed enchantment helper.
 */
public final class OrderCatalog {

    public record CatalogEntry(
        @NotNull Material material,
        @NotNull String displayName,
        @NotNull String searchText,
        @NotNull OrderCategory category
    ) {
    }

    private volatile List<CatalogEntry> entries = List.of();

    public void rebuild(@NotNull OrderModule module) {
        Set<String> blacklist = module.orderConfig().illegalItems();
        List<CatalogEntry> built = new ArrayList<>();
        for (Material mat : Material.values()) {
            if (isDisallowed(mat, blacklist)) continue;
            String displayName = WorthItem.formatMaterialName(mat);
            String rawName = mat.name().replace('_', ' ');
            String searchText = (displayName + " " + rawName).toLowerCase(Locale.ROOT);
            OrderCategory category = module.resolveCategory(mat);
            built.add(new CatalogEntry(mat, displayName, searchText, category));
        }
        this.entries = List.copyOf(built);
    }

    @NotNull
    public List<CatalogEntry> filterAndSort(
        @NotNull OrderCategory filter,
        @NotNull OrderItemSort sort,
        @Nullable String searchQuery
    ) {
        String normalized = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<CatalogEntry> filtered = new ArrayList<>();
        for (CatalogEntry entry : this.entries) {
            if (!filter.matches(entry.category().id())) continue;
            if (!normalized.isEmpty() && !entry.searchText().contains(normalized)) continue;
            filtered.add(entry);
        }
        if (sort == OrderItemSort.NAME_ASC) {
            filtered.sort(Comparator.comparing(CatalogEntry::displayName, String.CASE_INSENSITIVE_ORDER));
        } else if (sort == OrderItemSort.NAME_DESC) {
            filtered.sort(Comparator.comparing(CatalogEntry::displayName, String.CASE_INSENSITIVE_ORDER).reversed());
        }
        return filtered;
    }

    public static boolean isDisallowed(@NotNull Material mat, @NotNull Set<String> blacklist) {
        if (!mat.isItem() || mat.isAir() || mat.isLegacy()) return true;
        String name = mat.name();
        if (name.endsWith("_SPAWN_EGG") || name.startsWith("INFESTED_")) return true;
        return blacklist.contains(name);
    }

    @NotNull
    public static List<Enchantment> compatibleEnchantments(@NotNull Material material) {
        if (!material.isItem() || material.isAir()) return List.of();
        Registry<Enchantment> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
        boolean isBook = material == Material.ENCHANTED_BOOK;
        ItemStack sample = isBook ? null : new ItemStack(material);
        List<Enchantment> result = new ArrayList<>();
        for (Enchantment ench : registry) {
            if (isBook || ench.canEnchantItem(sample)) {
                result.add(ench);
            }
        }
        result.sort(Comparator.comparing(OrderCatalog::enchantmentDisplayName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    @Nullable
    public static Enchantment resolveEnchantment(@NotNull String keyString) {
        NamespacedKey key = NamespacedKey.fromString(keyString.trim().toLowerCase(Locale.ROOT));
        if (key == null) return null;
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT).get(key);
    }

    @Nullable
    public static Enchantment findConflict(@NotNull Enchantment candidate, @NotNull Map<String, Integer> selected) {
        String selfKey = candidate.getKey().asString();
        for (String key : selected.keySet()) {
            if (key.equals(selfKey)) continue;
            Enchantment other = resolveEnchantment(key);
            if (other != null && candidate.conflictsWith(other)) {
                return other;
            }
        }
        return null;
    }

    @NotNull
    public static String enchantmentDisplayName(@NotNull Enchantment enchantment) {
        return OrderEnchantmentCodec.formatKeyName(enchantment.getKey().asString());
    }

    @NotNull
    public static String formatEnchantmentEntry(@NotNull String key, int level) {
        Enchantment ench = resolveEnchantment(key);
        String name = ench != null ? enchantmentDisplayName(ench) : OrderEnchantmentCodec.formatKeyName(key);
        return ench != null && ench.getMaxLevel() == 1 && level == 1
            ? name
            : name + " " + OrderEnchantmentCodec.toRoman(level);
    }

    @NotNull
    public static List<String> formatEnchantmentLines(@NotNull Map<String, Integer> enchants) {
        if (enchants.isEmpty()) return List.of();
        List<String> lines = new ArrayList<>(enchants.size());
        for (Map.Entry<String, Integer> entry : enchants.entrySet()) {
            lines.add(formatEnchantmentEntry(entry.getKey(), entry.getValue()));
        }
        return lines;
    }

    @NotNull
    public static ItemStack applyEnchantments(@NotNull ItemStack item, @NotNull Map<String, Integer> enchants) {
        if (enchants.isEmpty()) return item;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        boolean isBook = item.getType() == Material.ENCHANTED_BOOK && meta instanceof EnchantmentStorageMeta;
        for (Map.Entry<String, Integer> entry : enchants.entrySet()) {
            Enchantment ench = resolveEnchantment(entry.getKey());
            if (ench == null) continue;
            if (isBook) {
                ((EnchantmentStorageMeta) meta).addStoredEnchant(ench, entry.getValue(), true);
            } else {
                meta.addEnchant(ench, entry.getValue(), true);
            }
        }
        item.setItemMeta(meta);
        return item;
    }

    @NotNull
    public static String plainDisplayName(@NotNull ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            var comp = meta.displayName();
            if (comp != null) {
                String plain = PlainTextComponentSerializer.plainText().serialize(comp).trim();
                if (!plain.isEmpty()) return plain;
            }
        }
        return WorthItem.formatMaterialName(item.getType());
    }

    @NotNull
    public static String formatItemSummary(@NotNull Material material, @NotNull Map<String, Integer> enchants) {
        String base = WorthItem.formatMaterialName(material);
        if (enchants.isEmpty()) return base;
        return base + " (" + String.join(", ", formatEnchantmentLines(enchants)) + ")";
    }

    @NotNull
    public static String buildSearchText(@NotNull Material material, @NotNull Map<String, Integer> enchants, @NotNull String ownerName) {
        String base = WorthItem.formatMaterialName(material);
        String rawMat = material.name().replace('_', ' ');
        String enchantPart = enchants.isEmpty() ? "" : String.join(" ", formatEnchantmentLines(enchants));
        return (base + " " + rawMat + " " + enchantPart + " " + ownerName).toLowerCase(Locale.ROOT);
    }

    @Nullable
    public static Material parseMaterial(@NotNull String materialName) {
        Material mat = Material.matchMaterial(materialName);
        return mat != null && mat.isItem() && !mat.isAir() ? mat : null;
    }

    @NotNull
    public static Material parseMaterialOrStone(@NotNull String materialName) {
        Material mat = parseMaterial(materialName);
        return mat != null ? mat : Material.STONE;
    }
}
