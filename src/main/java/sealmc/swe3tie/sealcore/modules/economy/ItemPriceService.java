package sealmc.swe3tie.sealcore.modules.economy;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import sealmc.swe3tie.sealcore.modules.economy.util.ContainerHelper;

/** Manages item sell unit prices loaded from configuration. Thread-safe via immutable snapshot swap. */
public final class ItemPriceService {

    private record PriceSnapshot(
        @NotNull Map<String, Double> materialPrices,
        @NotNull Map<String, Double> subtypePrices,
        @NotNull Map<String, SellCategory> materialCategories,
        @NotNull Map<String, SellCategory> subtypeCategories,
        @NotNull List<WorthItem> worthItems
    ) {
        static final PriceSnapshot EMPTY = new PriceSnapshot(Map.of(), Map.of(), Map.of(), Map.of(), List.of());
    }

    private final NamespacedKey excludedMarker;

    public ItemPriceService() {
        this(null);
    }

    ItemPriceService(@Nullable NamespacedKey excludedMarker) {
        this.excludedMarker = excludedMarker;
    }

    private volatile PriceSnapshot snapshot = PriceSnapshot.EMPTY;

    /** Loads either flat prices or category sections under {@code prices}. */
    public void load(@Nullable ConfigurationSection section) {
        if (section == null) {
            this.snapshot = PriceSnapshot.EMPTY;
            return;
        }

        Map<String, Double> materialPrices = new HashMap<>();
        Map<String, Double> subtypePrices = new HashMap<>();
        Map<String, SellCategory> materialCategories = new HashMap<>();
        Map<String, SellCategory> subtypeCategories = new HashMap<>();
        List<WorthItem> worthItems = new ArrayList<>();

        for (String rawKey : section.getKeys(false)) {
            ConfigurationSection categorySection = section.getConfigurationSection(rawKey);
            SellCategory category = SellCategory.fromId(rawKey);
            if (categorySection != null && category != null) {
                loadPrices(categorySection, category, materialPrices, subtypePrices, materialCategories, subtypeCategories, worthItems);
            } else if (categorySection == null) {
                loadPrice(rawKey, section.getDouble(rawKey, 0D), null, materialPrices, subtypePrices, materialCategories, subtypeCategories, worthItems);
            }
        }

        this.snapshot = new PriceSnapshot(
            Collections.unmodifiableMap(materialPrices),
            Collections.unmodifiableMap(subtypePrices),
            Collections.unmodifiableMap(materialCategories),
            Collections.unmodifiableMap(subtypeCategories),
            List.copyOf(worthItems)
        );
    }

    private static void loadPrices(@NotNull ConfigurationSection section, @NotNull SellCategory category,
                                   Map<String, Double> materialPrices, Map<String, Double> subtypePrices,
                                   Map<String, SellCategory> materialCategories, Map<String, SellCategory> subtypeCategories,
                                   List<WorthItem> worthItems) {
        for (String rawKey : section.getKeys(false)) {
            loadPrice(rawKey, section.getDouble(rawKey, 0D), category, materialPrices, subtypePrices, materialCategories, subtypeCategories, worthItems);
        }
    }

    private static void loadPrice(@NotNull String rawKey, double price, @Nullable SellCategory category,
                                  Map<String, Double> materialPrices, Map<String, Double> subtypePrices,
                                  Map<String, SellCategory> materialCategories, Map<String, SellCategory> subtypeCategories,
                                  List<WorthItem> worthItems) {
        if (!(price > 0D) || !Double.isFinite(price)) return;
        String key = normalize(rawKey);
        int colon = key.indexOf(':');
        if (colon > 0) {
            String matName = key.substring(0, colon);
            String sub = key.substring(colon + 1);
            Material mat = parseMaterial(matName);
            if (mat == Material.ENCHANTED_BOOK) {
                // Enchanted book keys must be <enchantment>_<positive level>; lookups are built as
                // ENCHANTED_BOOK:<enchantment>_<level>, so a malformed suffix can never match. Skip it
                // instead of silently registering a bogus level-1 price.
                int under = sub.lastIndexOf('_');
                if (under <= 0) return;
                String enchantName = sub.substring(0, under);
                int level = parseEnchantLevel(sub.substring(under + 1));
                if (level <= 0) return;
                subtypePrices.put(key, price);
                if (category != null) subtypeCategories.put(key, category);
                String display = "Enchanted Book (" + formatDisplayName(enchantName) + " " + level + ")";
                worthItems.add(new WorthItem(key, mat, null, Map.of(enchantName.toLowerCase(Locale.ROOT), level), price, category, display));
                return;
            }
            subtypePrices.put(key, price);
            if (category != null) subtypeCategories.put(key, category);
            if (mat != null) {
                String display = WorthItem.formatMaterialName(mat) + " (" + formatDisplayName(sub) + ")";
                worthItems.add(new WorthItem(key, mat, sub.toLowerCase(Locale.ROOT), Map.of(), price, category, display));
            }
        } else {
            materialPrices.put(key, price);
            if (category != null) materialCategories.put(key, category);
            Material mat = parseMaterial(key);
            if (mat != null && isRuntimeItem(mat)) {
                worthItems.add(new WorthItem(key, mat, null, Map.of(), price, category, WorthItem.formatMaterialName(mat)));
            }
        }
    }

    /**
     * Parses an enchantment level suffix, returning {@code -1} when the token is not a positive integer.
     * Kept static and package-private so malformed price keys are testable without a server registry.
     */
    static int parseEnchantLevel(@NotNull String token) {
        try {
            int level = Integer.parseInt(token);
            return level > 0 ? level : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static boolean isRuntimeItem(@NotNull Material mat) {
        if (org.bukkit.Bukkit.getServer() == null) {
            return true;
        }
        return mat.isItem() && !mat.isAir();
    }

    private static String formatDisplayName(String name) {
        String clean = name.toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] words = clean.split(" ");
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (words[i].isEmpty()) continue;
            if (i > 0) builder.append(' ');
            builder.append(Character.toUpperCase(words[i].charAt(0))).append(words[i].substring(1));
        }
        return builder.toString();
    }

    private static Material parseMaterial(String name) {
        try {
            return Material.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return Material.matchMaterial(name);
        }
    }

    /** Returns all sellable items configured for display in worth lookup. */
    @NotNull
    public List<WorthItem> allWorthItems() {
        return this.snapshot.worthItems();
    }

    /** Returns unit price for material, or 0 if unsellable. */
    public double getUnitPrice(@NotNull Material material) {
        return this.snapshot.materialPrices().getOrDefault(material.name(), 0D);
    }

    /** Returns unit price for item metadata, scaled by remaining durability for damageable items. */
    public double getUnitPrice(@NotNull ItemStack item) {
        if (ContainerHelper.isEmptyOrAir(item)) return 0D;
        if (excludedMarker != null && item.getPersistentDataContainer().has(excludedMarker)) return 0D;
        Metadata metadata = metadata(item);
        double base = this.getUnitPrice(item.getType(), metadata.potionType(), metadata.enchantments());
        if (!(base > 0D)) return 0D;
        int maxDurability = item.getType().getMaxDurability();
        if (maxDurability > 0 && item.hasItemMeta() && item.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable dmg) {
            return base * durabilityScale(dmg.getDamage(), maxDurability);
        }
        return base;
    }

    /** Linear remaining-durability scale in {@code [0.0, 1.0]}. Pure logic for unit tests. */
    public static double durabilityScale(int damage, int maxDurability) {
        if (maxDurability <= 0 || damage <= 0) return 1.0D;
        if (damage >= maxDurability) return 0.0D;
        return (double) (maxDurability - damage) / (double) maxDurability;
    }

    /** Direct metadata lookup for pure tests and Netty-safe packet worth calculation. */
    public double getUnitPrice(@NotNull Material material, @Nullable String potionType,
                               @NotNull Map<String, Integer> enchantments) {
        PriceSnapshot snap = this.snapshot;
        if (potionType != null) {
            Double price = snap.subtypePrices().get(material.name() + ':' + normalize(potionType));
            if (price != null) return price;
        }

        if (material == Material.ENCHANTED_BOOK && !enchantments.isEmpty()) {
            double total = 0D;
            boolean found = false;
            for (Map.Entry<String, Integer> entry : enchantments.entrySet()) {
                String key = material.name() + ':' + normalize(entry.getKey()) + '_' + entry.getValue();
                Double price = snap.subtypePrices().get(key);
                if (price != null) {
                    total += price;
                    found = true;
                }
            }
            if (found) return total;
        }
        return snap.materialPrices().getOrDefault(material.name(), 0D);
    }

    /** Returns category for item, or null when item has no configured price. */
    @Nullable
    public SellCategory category(@Nullable ItemStack item) {
        if (ContainerHelper.isEmptyOrAir(item)) return null;
        Metadata metadata = metadata(item);
        return this.category(item.getType(), metadata.potionType(), metadata.enchantments());
    }

    /** Pure category lookup for tests and non-server logic. */
    @Nullable
    SellCategory category(@NotNull Material material, @Nullable String potionType,
                          @NotNull Map<String, Integer> enchantments) {
        PriceSnapshot snap = this.snapshot;
        if (potionType != null) {
            SellCategory category = snap.subtypeCategories().get(material.name() + ':' + normalize(potionType));
            if (category != null) return category;
        }
        if (material == Material.ENCHANTED_BOOK && !enchantments.isEmpty()) {
            for (String enchantment : enchantments.keySet()) {
                SellCategory category = snap.subtypeCategories().get(
                    material.name() + ':' + normalize(enchantment) + '_' + enchantments.get(enchantment));
                if (category != null) return category;
            }
        }
        return snap.materialCategories().get(material.name());
    }

    /** Returns total price for item stack, or 0 if item cannot be sold. */
    public double getItemPrice(@Nullable ItemStack item) {
        if (ContainerHelper.isEmptyOrAir(item)) return 0D;
        return this.getUnitPrice(item) * item.getAmount();
    }

    /** Pure stack total, kept package-private for tests without a server registry. */
    double getItemPrice(@NotNull Material material, int amount, @Nullable String potionType,
                        @NotNull Map<String, Integer> enchantments) {
        if (amount <= 0) return 0D;
        return this.getUnitPrice(material, potionType, enchantments) * amount;
    }

    /**
     * Returns total worth of item, recursively inspecting Shulker Boxes and Bundles.
     * Empty containers return their configured unit price if any.
     */
    private static final int MAX_CONTAINER_NODES = 256;

    public double getItemWorth(@Nullable ItemStack item) {
        return this.getItemWorth(item, 0, new int[]{0});
    }

    private double getItemWorth(@Nullable ItemStack item, int depth, int[] visited) {
        if (ContainerHelper.isEmptyOrAir(item)) return 0D;
        if (++visited[0] > MAX_CONTAINER_NODES) {
            return this.getItemPrice(item);
        }
        if (depth < ContainerHelper.MAX_CONTAINER_DEPTH) {
            if (ContainerHelper.isShulkerBox(item)) {
                List<ItemStack> inner = ContainerHelper.getShulkerItems(item);
                if (!inner.isEmpty()) {
                    double total = 0D;
                    for (ItemStack in : inner) total += this.getItemWorth(in, depth + 1, visited);
                    return total * Math.max(1, item.getAmount());
                }
            } else if (ContainerHelper.isBundle(item)) {
                List<ItemStack> inner = ContainerHelper.getBundleItems(item);
                if (!inner.isEmpty()) {
                    double total = 0D;
                    for (ItemStack in : inner) total += this.getItemWorth(in, depth + 1, visited);
                    return total * Math.max(1, item.getAmount());
                }
            }
        }
        return this.getItemPrice(item);
    }

    /**
     * Pure container/item worth calculation for testing and non-server logic without ItemStack/Bukkit Registry.
     */
    double getItemWorth(@NotNull Material material, int amount, @Nullable String potionType,
                        @NotNull Map<String, Integer> enchantments, @NotNull List<TestItem> containerContents) {
        return this.getItemWorth(material, amount, potionType, enchantments, containerContents, 0);
    }

    private double getItemWorth(@NotNull Material material, int amount, @Nullable String potionType,
                                @NotNull Map<String, Integer> enchantments, @NotNull List<TestItem> containerContents,
                                int depth) {
        if (amount <= 0 || ContainerHelper.isAirMaterial(material)) return 0D;
        if (depth < ContainerHelper.MAX_CONTAINER_DEPTH && ContainerHelper.isContainer(material) && !containerContents.isEmpty()) {
            double total = 0D;
            for (TestItem in : containerContents) {
                total += this.getItemWorth(in.material(), in.amount(), in.potionType(), in.enchantments(), in.containerContents(), depth + 1);
            }
            return total * amount;
        }
        return this.getItemPrice(material, amount, potionType, enchantments);
    }

    /** Helper record for testing container contents without ItemStack. */
    record TestItem(
        @NotNull Material material,
        int amount,
        @Nullable String potionType,
        @NotNull Map<String, Integer> enchantments,
        @NotNull List<TestItem> containerContents
    ) {
        TestItem(@NotNull Material material, int amount) {
            this(material, amount, null, Map.of(), List.of());
        }
        TestItem(@NotNull Material material, int amount, @NotNull List<TestItem> containerContents) {
            this(material, amount, null, Map.of(), containerContents);
        }
    }

    /** Pure container worth calculation for testing and non-server logic. */
    double calculateContainerWorth(@NotNull List<ItemStack> contents) {
        double total = 0D;
        for (ItemStack item : contents) {
            total += this.getItemWorth(item);
        }
        return total;
    }

    /** Calculates total value of all sellable items in the inventory. */
    public double calculateTotal(@NotNull Inventory inventory) {
        double total = 0D;
        for (ItemStack item : inventory.getContents()) total += this.getItemWorth(item);
        return total;
    }

    /** Calculates total value only in the configured sell slots. */
    public double calculateTotal(@NotNull Inventory inventory, @NotNull Set<Integer> slots) {
        double total = 0D;
        for (int slot : slots) total += this.getItemWorth(inventory.getItem(slot));
        return total;
    }

    private static Metadata metadata(@NotNull ItemStack item) {
        String potionType = null;
        Map<String, Integer> enchantments = Map.of();
        try {
            ItemMeta meta = item.getItemMeta();
            if (meta instanceof PotionMeta potion && potion.getBasePotionType() != null) {
                potionType = potion.getBasePotionType().key().value();
            } else if (meta instanceof EnchantmentStorageMeta book && !book.getStoredEnchants().isEmpty()) {
                Map<String, Integer> stored = new HashMap<>();
                for (Map.Entry<Enchantment, Integer> entry : book.getStoredEnchants().entrySet()) {
                    stored.put(entry.getKey().key().value(), entry.getValue());
                }
                enchantments = stored;
            }
        } catch (Throwable ignored) {
            // Server registry not available in unit tests
        }
        return new Metadata(potionType, enchantments);
    }

    private static String normalize(String key) {
        return key.trim().toUpperCase(Locale.ROOT);
    }

    private record Metadata(String potionType, Map<String, Integer> enchantments) {
    }
}
