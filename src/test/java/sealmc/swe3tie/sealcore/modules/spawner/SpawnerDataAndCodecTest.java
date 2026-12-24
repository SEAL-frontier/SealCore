package sealmc.swe3tie.sealcore.modules.spawner;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnerDataAndCodecTest {

    @Test
    void verifiesAllSevenTypesDropsAndIcons() {
        assertEquals(7, SpawnerType.values().length);
        assertEquals(Material.PORKCHOP, SpawnerType.PIG.dropMaterial());
        assertEquals(Material.SPAWNER, SpawnerType.PIG.iconMaterial());
        assertEquals(Material.BEEF, SpawnerType.COW.dropMaterial());
        assertEquals(Material.SPAWNER, SpawnerType.COW.iconMaterial());
        assertEquals(Material.BONE, SpawnerType.SKELETON.dropMaterial());
        assertEquals(Material.SKELETON_SKULL, SpawnerType.SKELETON.iconMaterial());
        assertEquals(Material.GUNPOWDER, SpawnerType.CREEPER.dropMaterial());
        assertEquals(Material.CREEPER_HEAD, SpawnerType.CREEPER.iconMaterial());
        assertEquals(Material.BLAZE_ROD, SpawnerType.BLAZE.dropMaterial());
        assertEquals(Material.SPAWNER, SpawnerType.BLAZE.iconMaterial());
        assertEquals(Material.ROTTEN_FLESH, SpawnerType.ZOMBIE.dropMaterial());
        assertEquals(Material.ZOMBIE_HEAD, SpawnerType.ZOMBIE.iconMaterial());
        assertEquals(Material.IRON_INGOT, SpawnerType.IRON_GOLEM.dropMaterial());
        assertEquals(Material.SPAWNER, SpawnerType.IRON_GOLEM.iconMaterial());

        assertNull(SpawnerType.fromId("witch"));
        assertNull(SpawnerType.fromId("witch_spawner"));
        assertEquals(SpawnerType.ZOMBIE, SpawnerType.fromId("zombie_spawner"));
        assertEquals(SpawnerType.IRON_GOLEM, SpawnerType.fromId("iron_golem"));
    }

    @Test
    void encodesAndDecodesSparsePagesLosslessly() {
        TreeMap<Integer, int[]> pages = new TreeMap<>();
        int[] page0 = new int[SpawnerStorageCodec.SLOTS_PER_PAGE];
        page0[0] = 64;
        page0[17] = 13;
        pages.put(0, page0);

        int[] page2 = new int[SpawnerStorageCodec.SLOTS_PER_PAGE];
        page2[44] = 32;
        pages.put(2, page2);

        byte[] blob = SpawnerStorageCodec.encode(pages);
        assertTrue(blob.length > 0);

        TreeMap<Integer, int[]> decoded = SpawnerStorageCodec.decode(blob);
        assertEquals(2, decoded.size());
        assertArrayEquals(page0, decoded.get(0));
        assertNull(decoded.get(1));
        assertArrayEquals(page2, decoded.get(2));
        assertEquals(0, SpawnerStorageCodec.encode(Map.of()).length);
        assertTrue(SpawnerStorageCodec.decode(new byte[0]).isEmpty());
    }

    @Test
    void handlesStackingCapacityBlankPageOnClearAndCollapse() {
        SpawnerPos pos = new SpawnerPos(UUID.randomUUID(), 10, 64, -20);
        SpawnerData data = new SpawnerData(pos, SpawnerType.ZOMBIE, 1, Map.of());

        assertEquals(3, data.maxPages(3));
        assertEquals(3L * SpawnerData.ITEMS_PER_PAGE, data.maxItems(3));
        assertEquals(0, data.filledPercent(3));

        // Add more than 1 full page (2880 + 100 = 2980 items -> fills page 0 and puts 100 on page 1)
        assertEquals(2980, data.addProducedItems(2980, 3));
        assertEquals(2980L, data.totalItems());
        assertEquals(2, data.displayMaxPage());
        assertEquals(2880, data.pageItemCount(0));
        assertEquals(100, data.pageItemCount(1));

        // Clearing page 0 (Drop All) leaves page 0 blank while page 1 still holds 100 items
        int[] dropped = data.clearPage(0);
        assertEquals(64, dropped[0]);
        assertEquals(0, data.pageItemCount(0));
        assertEquals(100, data.pageItemCount(1));
        assertEquals(100L, data.totalItems());
        assertEquals(2, data.displayMaxPage());

        // Navigating collapses empty page 0 so old page 1 becomes new page 0
        assertTrue(data.collapseEmptyPages());
        assertEquals(100, data.pageItemCount(0));
        assertEquals(0, data.pageItemCount(1));
        assertEquals(1, data.displayMaxPage());
        assertFalse(data.collapseEmptyPages());

        // Taking from slot updates totals and removes empty page cleanly
        assertEquals(30, data.takeFromSlot(0, 0, 30));
        assertEquals(70L, data.totalItems());
        assertEquals(34, data.pageContents(0)[0]);

        // Stack cap respected at 192
        assertEquals(191, data.addStack(300, 192));
        assertEquals(192, data.stackCount());
        assertEquals(0, data.addStack(1, 192));
        assertEquals(64, data.removeStack(64));
        assertEquals(128, data.stackCount());
    }
}
