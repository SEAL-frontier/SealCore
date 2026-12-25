package sealmc.swe3tie.sealcore.modules.shards.mythic;

import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static sealmc.swe3tie.sealcore.modules.shards.mythic.ToolType.*;

class MythicToolsTest {
    @Test void validatesIdsAndBudgets() {
        for (var type : ToolType.values()) assertSame(type, ToolType.find(type.id));
        assertNull(ToolType.find(null));
        assertNull(ToolType.find("amethyst_hoe"));
        assertNull(ToolType.find("amethyst_bucket "));
        assertEquals(86400042, AMETHYST_AXE.budget("86400", 42));
        assertEquals(604741000, AMETHYST_PICKAXE.budget("6D23h59M1s", 0));
        assertEquals(Integer.MAX_VALUE, AMETHYST_BUCKET.budget("2147483647", 99));
        for (String s : List.of("", "0", "-1", "1.2", "1y", "10s!", "0s", "2d 3h", "x2h",
            "3h7", "9223372036854775807d", "9223372036854775807", "999999999999999999999999")) {
            assertThrows(IllegalArgumentException.class, () -> AMETHYST_SHOVEL.budget(s, 0), s);
        }
        assertThrows(IllegalArgumentException.class, () -> AMETHYST_AXE.budget("1", Long.MAX_VALUE - 999));
        for (String s : List.of("1s", "-1", "0", "2147483648", "4294967297", "1.5", "+3")) {
            assertThrows(IllegalArgumentException.class, () -> AMETHYST_SELL_AXE.budget(s, 1), s);
        }
    }

    @Test void timeIncludesInteriorZeros() {
        assertEquals("0s", ToolType.time(-1));
        assertEquals("30s", ToolType.time(29999));
        assertEquals("2h 15m 0s", ToolType.time(8100000));
        assertEquals("7d 0h 0m 0s", ToolType.time(604800000));
    }

    @Test void planesExcludeTheCenter() {
        for (var face : List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.EAST, BlockFace.WEST, BlockFace.NORTH, BlockFace.SOUTH)) {
            var offsets = Mining.plane(face);
            assertEquals(8, new HashSet<>(offsets).size());
            for (var o : offsets) {
                assertEquals(1, Math.max(Math.abs(o.x()), Math.max(Math.abs(o.y()), Math.abs(o.z()))));
                assertEquals(0, o.x() * face.getModX() + o.y() * face.getModY() + o.z() * face.getModZ());
            }
        }
    }

    @Test void familiesAndFoliage() {
        assertEquals("DARK_OAK", Mining.family("STRIPPED_DARK_OAK_LOG"));
        assertEquals("DARK_OAK", Mining.family("DARK_OAK_WOOD"));
        assertEquals(Mining.family("CRIMSON_STEM"), Mining.family("STRIPPED_CRIMSON_HYPHAE"));
        assertNull(Mining.family("OAK_PLANKS"));
        assertTrue(Mining.foliage("OAK", "OAK_LEAVES"));
        assertFalse(Mining.foliage("OAK", "DARK_OAK_LEAVES"));
        assertTrue(Mining.foliage("OAK", "AZALEA_LEAVES"));
        assertTrue(Mining.foliage("OAK", "FLOWERING_AZALEA_LEAVES"));
        assertTrue(Mining.foliage("CRIMSON", "NETHER_WART_BLOCK"));
        assertTrue(Mining.foliage("WARPED", "WARPED_WART_BLOCK"));
        assertFalse(Mining.foliage("WARPED", "NETHER_WART_BLOCK"));
        assertTrue(Mining.foliage("WARPED", "SHROOMLIGHT"));
        assertTrue(Mining.foliage("CRIMSON", "SHROOMLIGHT"));
    }

    @Test void saleReservesSlotsAndRollsBackOnlyOnFailure() {
        var slots = Map.of(0, "stone", 8, "apple");
        var chest = new HashMap<>(slots);
        chest.put(1, "tool");
        assertFalse(ChestSales.commit(slots, chest::put, () -> {
            assertNull(chest.get(0));
            assertNull(chest.get(8));
            return false;
        }));
        assertEquals("stone", chest.get(0));
        assertThrows(IllegalStateException.class, () -> ChestSales.commit(slots, chest::put, () -> {
            throw new IllegalStateException();
        }));
        assertEquals("apple", chest.get(8));
        assertTrue(ChestSales.commit(slots, chest::put, () -> true));
        assertNull(chest.get(0));
        assertNull(chest.get(8));
        assertEquals("tool", chest.get(1));
    }
}
