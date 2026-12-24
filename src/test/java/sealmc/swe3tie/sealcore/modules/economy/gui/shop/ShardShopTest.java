package sealmc.swe3tie.sealcore.modules.economy.gui.shop;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.modules.economy.gui.shop.ShopCategoryGuiConfig.ItemData;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ShardShopTest {
    private static YamlConfiguration bundled() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        try (var in = Objects.requireNonNull(ShardShopTest.class.getResourceAsStream("/modules/economy/shop/shards.yml"))) {
            config.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return config;
    }

    @Test
    void everyIconHasAnAvailableNonIconReward() throws Exception {
        var items = ShopCategoryGuiConfig.loadCategory("shards", bundled()).items();
        assertEquals(12, items.size());
        for (ItemData item : items.values()) {
            assertEquals("shards", item.currency());
            assertTrue(item.canPurchase("shards", 1, key -> true), item.id());
            if (item.spawner()) {
                EntityType type = ShopSpawnerListener.typeOf(item.id());
                assertNotNull(type);
                assertEquals(item.id(), type.name().toLowerCase(java.util.Locale.ROOT) + "_spawner");
                assertNull(item.rewardCurrency());
            } else {
                assertEquals(item.id(), item.rewardCurrency());
                assertFalse(item.canPurchase("shards", 1, "shards"::equals));
            }
        }
    }

    @Test
    void previousCatalogGetsPricesWithoutRecreatingDeletedItemsOrOverwritingPrices() throws Exception {
        var original = bundled();
        original.set("spawner-prices", null);
        original.set("items.zombie_spawner", null);
        original.set("items.cow_spawner.price", 123);
        YamlFile.mergeDefaults(original, bundled(), Set.of("items"));
        var items = ShopCategoryGuiConfig.loadCategory("shards", original).items();
        assertTrue(items.get(10).price() > 0);
        assertEquals(123, items.get(11).price());
        assertFalse(items.containsKey(15));
    }

    @Test
    void rejectsInvalidRewardsAndCostsBeforeWithdrawal() throws Exception {
        var config = bundled();
        var key = ShopCategoryGuiConfig.loadCategory("shards", config).items().get(2);
        assertFalse(key.canPurchase("shards", 0, k -> true));
        assertFalse(key.canPurchase("shards", Integer.MAX_VALUE, k -> true));
        assertFalse(key.canPurchase("shards", 1, "common_key"::equals));
        for (double price : new double[]{0, -1, 1.5, Double.NaN, Double.POSITIVE_INFINITY, Double.MAX_VALUE}) {
            config.set("items.common_key.price", price);
            assertFalse(ShopCategoryGuiConfig.loadCategory("shards", config).items().get(2)
                .canPurchase("shards", 2, k -> true));
        }
        config.set("items.common_key.price", 200);
        for (String reward : new String[]{"", "shards", "money", null}) {
            config.set("items.common_key.reward-currency", reward);
            assertFalse(ShopCategoryGuiConfig.loadCategory("shards", config).items().get(2)
                .canPurchase("shards", 1, k -> true));
        }
        config.set("items.pig_spawner.reward-currency", "common_key");
        assertFalse(ShopCategoryGuiConfig.loadCategory("shards", config).items().get(10)
            .canPurchase("shards", 1, k -> true));
        assertNull(ShopSpawnerListener.typeOf("unknown_spawner"));
    }
}
