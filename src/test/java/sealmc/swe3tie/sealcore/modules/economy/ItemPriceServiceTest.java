package sealmc.swe3tie.sealcore.modules.economy;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ItemPriceServiceTest {

    @Test
    void loadsPricesFromConfig() {
        ItemPriceService service = new ItemPriceService();
        YamlConfiguration config = new YamlConfiguration();
        config.set("prices.DIAMOND", 100);
        config.set("prices.EMERALD", 50.5);
        config.set("prices.UNKNOWN_ITEM_XYZ", 999);

        service.load(config.getConfigurationSection("prices"));

        assertEquals(100.0, service.getUnitPrice(Material.DIAMOND));
        assertEquals(50.5, service.getUnitPrice(Material.EMERALD));
        assertEquals(0.0, service.getUnitPrice(Material.DIRT));
    }

    @Test
    void matchesPotionSubtypeBeforeMaterialFallback() {
        ItemPriceService service = new ItemPriceService();
        YamlConfiguration config = new YamlConfiguration();
        config.set("prices.POTION", 15);
        config.set("prices.POTION:WATER", 3);
        service.load(config.getConfigurationSection("prices"));

        assertEquals(3.0, service.getUnitPrice(Material.POTION, "water", java.util.Map.of()));
        assertEquals(15.0, service.getUnitPrice(Material.POTION, null, java.util.Map.of()));
    }

    @Test
    void matchesEnchantedBookLevelsAndStackAmount() {
        ItemPriceService service = new ItemPriceService();
        YamlConfiguration config = new YamlConfiguration();
        config.set("prices.ENCHANTED_BOOK", 5);
        config.set("prices.ENCHANTED_BOOK:SHARPNESS_3", 60);
        service.load(config.getConfigurationSection("prices"));

        java.util.Map<String, Integer> enchantments = java.util.Map.of("sharpness", 3);
        assertEquals(60.0, service.getUnitPrice(Material.ENCHANTED_BOOK, null, enchantments));
        assertEquals(120.0, service.getItemPrice(Material.ENCHANTED_BOOK, 2, null, enchantments));
    }

    @Test
    void sumsConfiguredEnchantmentValues() {
        ItemPriceService service = new ItemPriceService();
        YamlConfiguration config = new YamlConfiguration();
        config.set("prices.ENCHANTED_BOOK:SHARPNESS_3", 60);
        config.set("prices.ENCHANTED_BOOK:UNBREAKING_2", 40);
        service.load(config.getConfigurationSection("prices"));

        assertEquals(100.0, service.getUnitPrice(Material.ENCHANTED_BOOK, null,
            java.util.Map.of("sharpness", 3, "unbreaking", 2)));
    }

    @Test
    void calculatesStackAmount() {
        ItemPriceService service = new ItemPriceService();
        YamlConfiguration config = new YamlConfiguration();
        config.set("prices.DIAMOND", 10);
        service.load(config.getConfigurationSection("prices"));

        assertEquals(20.0, service.getItemPrice(Material.DIAMOND, 2, null, java.util.Map.of()));
        assertEquals(0.0, service.getItemPrice(Material.DIRT, 1, null, java.util.Map.of()));
    }

    @Test
    void capsNestedContainerRecursionDepth() {
        ItemPriceService service = new ItemPriceService();
        YamlConfiguration config = new YamlConfiguration();
        config.set("prices.DIAMOND", 10);
        service.load(config.getConfigurationSection("prices"));

        // Depth 9 nested bundle should stop recursing at MAX_CONTAINER_DEPTH (8)
        ItemPriceService.TestItem inner = new ItemPriceService.TestItem(Material.DIAMOND, 1);
        for (int i = 0; i < 10; i++) {
            inner = new ItemPriceService.TestItem(Material.BUNDLE, 1, java.util.List.of(inner));
        }

        assertEquals(0.0, service.getItemWorth(inner.material(), inner.amount(), null, java.util.Map.of(), inner.containerContents()));
    }

    @Test
    void snapshotSwapIsSafeUnderConcurrentReadsAndReloads() throws Exception {
        ItemPriceService service = new ItemPriceService();
        YamlConfiguration config = new YamlConfiguration();
        config.set("prices.DIAMOND", 100);
        service.load(config.getConfigurationSection("prices"));

        java.util.concurrent.atomic.AtomicBoolean failed = new java.util.concurrent.atomic.AtomicBoolean(false);
        Thread writer = new Thread(() -> {
            for (int i = 0; i < 200; i++) {
                YamlConfiguration c = new YamlConfiguration();
                c.set("prices.DIAMOND", 100 + i);
                service.load(c.getConfigurationSection("prices"));
            }
        });
        Thread reader = new Thread(() -> {
            try {
                for (int i = 0; i < 500; i++) {
                    double price = service.getUnitPrice(Material.DIAMOND);
                    if (price < 100) failed.set(true);
                    service.allWorthItems().size();
                }
            } catch (Throwable t) {
                failed.set(true);
            }
        });

        writer.start();
        reader.start();
        writer.join();
        reader.join();
        assertEquals(false, failed.get());
    }

    @Test
    void skipsMalformedEnchantedBookLevels() {
        ItemPriceService service = new ItemPriceService();
        YamlConfiguration config = new YamlConfiguration();
        config.set("prices.ENCHANTED_BOOK:SHARPNESS_5", 80);
        config.set("prices.ENCHANTED_BOOK:SHARPNESS_ABC", 999);
        config.set("prices.ENCHANTED_BOOK:SHARPNESS_0", 999);
        config.set("prices.ENCHANTED_BOOK:SHARPNESS_-2", 999);
        config.set("prices.ENCHANTED_BOOK:LURE", 999);
        service.load(config.getConfigurationSection("prices"));

        assertEquals(80.0, service.getUnitPrice(Material.ENCHANTED_BOOK, null, java.util.Map.of("sharpness", 5)));
        // Malformed keys must not be registered under any level, including the old silent level-1 fallback.
        assertEquals(0.0, service.getUnitPrice(Material.ENCHANTED_BOOK, null, java.util.Map.of("sharpness", 1)));
        assertEquals(0.0, service.getUnitPrice(Material.ENCHANTED_BOOK, null, java.util.Map.of("sharpness", 0)));
        assertEquals(0.0, service.getUnitPrice(Material.ENCHANTED_BOOK, null, java.util.Map.of("lure", 1)));
        assertEquals(1, service.allWorthItems().size());
        assertEquals("ENCHANTED_BOOK:SHARPNESS_5", service.allWorthItems().get(0).id());
    }

    @Test
    void parseEnchantLevelRejectsNonPositiveAndNonNumericTokens() {
        assertEquals(5, ItemPriceService.parseEnchantLevel("5"));
        assertEquals(1, ItemPriceService.parseEnchantLevel("1"));
        assertEquals(-1, ItemPriceService.parseEnchantLevel("0"));
        assertEquals(-1, ItemPriceService.parseEnchantLevel("-3"));
        assertEquals(-1, ItemPriceService.parseEnchantLevel("abc"));
        assertEquals(-1, ItemPriceService.parseEnchantLevel(""));
        assertEquals(-1, ItemPriceService.parseEnchantLevel("2.5"));
        assertEquals(-1, ItemPriceService.parseEnchantLevel("99999999999999"));
    }

}
