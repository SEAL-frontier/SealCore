package sealmc.swe3tie.sealcore.modules.economy;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EconomyInvariantsTest {

    @Test
    void bundledPricesHaveValidMaterialKeysAndPositiveFiniteValues() throws IOException {
        YamlConfiguration pricesYaml = loadYaml(Path.of("src/main/resources/modules/economy/prices.yml"));
        ConfigurationSection prices = pricesYaml.getConfigurationSection("prices");
        assertNotNull(prices);

        List<String> problems = new ArrayList<>();
        for (String catKey : prices.getKeys(false)) {
            ConfigurationSection catSec = prices.getConfigurationSection(catKey);
            assertNotNull(catSec, "Category should be a section: " + catKey);
            assertNotNull(SellCategory.fromId(catKey), "Unknown sell category: " + catKey);
            for (String rawKey : catSec.getKeys(false)) {
                double val = catSec.getDouble(rawKey, Double.NaN);
                if (!(val > 0D) || !Double.isFinite(val)) {
                    problems.add(catKey + "." + rawKey + "=" + val);
                }
                String matName = rawKey.contains(":")
                    ? rawKey.substring(0, rawKey.indexOf(':'))
                    : rawKey;
                Material mat = Material.matchMaterial(matName.toUpperCase(Locale.ROOT));
                if (mat == null || mat == Material.AIR) {
                    problems.add("Invalid material key: " + catKey + "." + rawKey);
                }
            }
        }
        assertTrue(problems.isEmpty(), "Invalid entries in prices.yml: " + problems);
    }

    @Test
    void categorySpecificItemsLiveInMatchingSections() throws IOException {
        YamlConfiguration pricesYaml = loadYaml(Path.of("src/main/resources/modules/economy/prices.yml"));
        ConfigurationSection prices = pricesYaml.getConfigurationSection("prices");
        assertNotNull(prices);

        List<String> problems = new ArrayList<>();
        for (String catKey : prices.getKeys(false)) {
            ConfigurationSection catSec = prices.getConfigurationSection(catKey);
            if (catSec == null) continue;
            for (String rawKey : catSec.getKeys(false)) {
                if (rawKey.startsWith("ENCHANTED_BOOK:") && !"books".equals(catKey)) {
                    problems.add(catKey + "." + rawKey + " should live in books");
                }
                if (rawKey.endsWith("_SPAWN_EGG") && !"mobs".equals(catKey)) {
                    problems.add(catKey + "." + rawKey + " should live in mobs");
                }
            }
        }
        assertTrue(problems.isEmpty(), "Misplaced entries in prices.yml: " + problems);
    }

    @Test
    void everyMoneyShopBuyPriceBeatsMaxSellMultiplierPayout() throws IOException {
        YamlConfiguration pricesYaml = loadYaml(Path.of("src/main/resources/modules/economy/prices.yml"));
        ItemPriceService priceService = new ItemPriceService();
        priceService.load(pricesYaml.getConfigurationSection("prices"));

        List<String> exploits = new ArrayList<>();
        Path shopDir = Path.of("src/main/resources/modules/economy/shop");
        try (Stream<Path> files = Files.list(shopDir)) {
            for (Path shopFile : files.filter(p -> p.toString().endsWith(".yml")).sorted().toList()) {
                YamlConfiguration shop = loadYaml(shopFile);
                String currency = shop.getString("currency", "money");
                if (!"money".equalsIgnoreCase(currency)) continue;
                ConfigurationSection items = shop.getConfigurationSection("items");
                if (items == null) continue;
                for (String itemId : items.getKeys(false)) {
                    ConfigurationSection sec = items.getConfigurationSection(itemId);
                    if (sec == null) continue;
                    String matName = sec.getString("material", "");
                    Material mat = Material.matchMaterial(matName);
                    if (mat == null) {
                        exploits.add(shopFile.getFileName() + ":" + itemId + " unknown material " + matName);
                        continue;
                    }
                    int amount = Math.max(1, sec.getInt("amount", 1));
                    double buyUnitPrice = sec.getDouble("price", 0D) / amount;
                    String potionType = sec.getString("potion-type");
                    double sellBase = priceService.getUnitPrice(mat, potionType, Map.of());
                    double maxSell = sellBase * SellProgress.MAX_MULTIPLIER;
                    if (sellBase > 0D && buyUnitPrice <= maxSell) {
                        exploits.add(shopFile.getFileName() + ":" + itemId
                            + " buy=" + buyUnitPrice + " <= maxSell=" + maxSell + " (base=" + sellBase + ")");
                    }
                }
            }
        }
        assertTrue(exploits.isEmpty(), "Shop/sell arbitrage found: " + exploits);
    }

    @Test
    void noCraftingOrSmeltingArbitrageInBundledPrices() throws IOException {
        YamlConfiguration pricesYaml = loadYaml(Path.of("src/main/resources/modules/economy/prices.yml"));
        ItemPriceService priceService = new ItemPriceService();
        priceService.load(pricesYaml.getConfigurationSection("prices"));

        record Rule(String label, Material input, double inputCount, Material output, double outputCount) {}
        List<Rule> rules = List.of(
            new Rule("strip oak log", Material.OAK_LOG, 1, Material.STRIPPED_OAK_LOG, 1),
            new Rule("strip mangrove log", Material.MANGROVE_LOG, 1, Material.STRIPPED_MANGROVE_LOG, 1),
            new Rule("strip cherry log", Material.CHERRY_LOG, 1, Material.STRIPPED_CHERRY_LOG, 1),
            new Rule("blaze rod -> powder", Material.BLAZE_ROD, 1, Material.BLAZE_POWDER, 2),
            new Rule("cook porkchop", Material.PORKCHOP, 1, Material.COOKED_PORKCHOP, 1),
            new Rule("cook beef", Material.BEEF, 1, Material.COOKED_BEEF, 1),
            new Rule("cook chicken", Material.CHICKEN, 1, Material.COOKED_CHICKEN, 1),
            new Rule("cook rabbit", Material.RABBIT, 1, Material.COOKED_RABBIT, 1),
            new Rule("bake potato", Material.POTATO, 1, Material.BAKED_POTATO, 1),
            new Rule("fill water bucket", Material.BUCKET, 1, Material.WATER_BUCKET, 1),
            new Rule("fill lava bucket", Material.BUCKET, 1, Material.LAVA_BUCKET, 1),
            new Rule("fill milk bucket", Material.BUCKET, 1, Material.MILK_BUCKET, 1),
            new Rule("smelt ancient debris", Material.ANCIENT_DEBRIS, 1, Material.NETHERITE_SCRAP, 1),
            new Rule("craft stone pickaxe", Material.COBBLESTONE, 3, Material.STONE_PICKAXE, 1),
            new Rule("craft iron bars", Material.IRON_INGOT, 6, Material.IRON_BARS, 16),
            new Rule("craft diamond block", Material.DIAMOND, 9, Material.DIAMOND_BLOCK, 1),
            new Rule("craft snow block", Material.SNOWBALL, 4, Material.SNOW_BLOCK, 1),
            new Rule("craft glowstone", Material.GLOWSTONE_DUST, 4, Material.GLOWSTONE, 1),
            new Rule("bone -> bone meal", Material.BONE, 1, Material.BONE_MEAL, 3),
            new Rule("craft bone block", Material.BONE_MEAL, 9, Material.BONE_BLOCK, 1),
            new Rule("ferment spider eye", Material.SPIDER_EYE, 1, Material.FERMENTED_SPIDER_EYE, 1),
            new Rule("uncraft hay block", Material.HAY_BLOCK, 1, Material.WHEAT, 9)
        );

        List<String> exploits = new ArrayList<>();
        for (Rule r : rules) {
            double inVal = priceService.getUnitPrice(r.input()) * r.inputCount();
            double outVal = priceService.getUnitPrice(r.output()) * r.outputCount();
            if (outVal > inVal + 1e-9) {
                exploits.add(r.label() + ": out=" + outVal + " > in=" + inVal);
            }
        }
        assertTrue(exploits.isEmpty(), "Crafting/smelting arbitrage found: " + exploits);
    }

    @Test
    void durabilityScaleHandlesFullPartialBrokenAndNonDamageable() {
        assertTrue(Math.abs(ItemPriceService.durabilityScale(0, 100) - 1.0) < 1e-9);
        assertTrue(Math.abs(ItemPriceService.durabilityScale(-5, 100) - 1.0) < 1e-9);
        assertTrue(Math.abs(ItemPriceService.durabilityScale(25, 100) - 0.75) < 1e-9);
        assertTrue(Math.abs(ItemPriceService.durabilityScale(50, 100) - 0.5) < 1e-9);
        assertTrue(Math.abs(ItemPriceService.durabilityScale(100, 100) - 0.0) < 1e-9);
        assertTrue(Math.abs(ItemPriceService.durabilityScale(150, 100) - 0.0) < 1e-9);
        assertTrue(Math.abs(ItemPriceService.durabilityScale(10, 0) - 1.0) < 1e-9);
    }

    private static YamlConfiguration loadYaml(Path path) throws IOException {
        try (var reader = new InputStreamReader(Files.newInputStream(path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
