package sealmc.swe3tie.sealcore.modules.teleport.rtp;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RtpCoordinatesTest {

    private record Key(int x, int y, int z) {
    }

    private static final Set<Material> NON_SOLID_MATERIALS = EnumSet.of(
        Material.AIR,
        Material.CAVE_AIR,
        Material.VOID_AIR,
        Material.WATER,
        Material.LAVA,
        Material.FIRE,
        Material.SOUL_FIRE,
        Material.SHORT_GRASS,
        Material.TALL_GRASS,
        Material.FERN,
        Material.LARGE_FERN,
        Material.DEAD_BUSH,
        Material.DANDELION,
        Material.POPPY,
        Material.SNOW
    );

    private static final class MapBlockColumn implements RtpCoordinates.BlockColumn {
        private final Map<Key, Material> blocks = new HashMap<>();
        private final Material defaultMaterial;

        MapBlockColumn(@NotNull Material defaultMaterial) {
            this.defaultMaterial = defaultMaterial;
        }

        void set(int x, int y, int z, @NotNull Material mat) {
            this.blocks.put(new Key(x, y, z), mat);
        }

        @Override
        public @NotNull Material materialAt(int x, int y, int z) {
            return this.blocks.getOrDefault(new Key(x, y, z), this.defaultMaterial);
        }

        @Override
        public boolean isSolidAt(int x, int y, int z) {
            return !NON_SOLID_MATERIALS.contains(this.materialAt(x, y, z));
        }

        @Override
        public int highestSolidY(int x, int z) {
            int max = Integer.MIN_VALUE;
            for (Map.Entry<Key, Material> entry : this.blocks.entrySet()) {
                Key k = entry.getKey();
                if (k.x == x && k.z == z && !RtpCoordinates.isSafePassable(entry.getValue()) && entry.getValue() != Material.VOID_AIR) {
                    if (k.y > max) max = k.y;
                }
            }
            return max == Integer.MIN_VALUE ? -64 : max;
        }
    }

    @Test
    void borderBoundsSamplesStayInsideAndRespectMarginAndMaxRadius() {
        RtpCoordinates.BorderBounds bounds = new RtpCoordinates.BorderBounds(150.0, -250.0, 500.0);
        Random rng = new Random(42L);
        for (int i = 0; i < 1000; i++) {
            RtpCoordinates.BlockXZ xz = bounds.sampleRandom(rng, 20.0, 16.0, 200.0);
            assertTrue(bounds.isInside(xz.x() + 0.5, xz.z() + 0.5, 16.0, 200.0));
            assertTrue(Math.abs((xz.x() + 0.5) - 150.0) <= 200.0);
            assertTrue(Math.abs((xz.z() + 0.5) + 250.0) <= 200.0);
        }
    }

    @Test
    void borderBoundsRejectsSpotAfterLiveShrink() {
        RtpCoordinates.BorderBounds before = new RtpCoordinates.BorderBounds(0.0, 0.0, 1000.0);
        RtpCoordinates.BorderBounds shrunk = new RtpCoordinates.BorderBounds(0.0, 0.0, 100.0);

        assertTrue(before.isInside(300.5, 300.5, 16.0, 0.0));
        assertFalse(shrunk.isInside(300.5, 300.5, 16.0, 0.0));
        assertFalse(shrunk.isInside(90.5, 0.5, 16.0, 0.0));
        assertTrue(shrunk.isInside(80.5, 0.5, 16.0, 0.0));
    }

    @Test
    void overworldAcceptsGrassAndRejectsWaterAndLava() {
        MapBlockColumn col = new MapBlockColumn(Material.AIR);
        col.set(0, 64, 0, Material.GRASS_BLOCK);
        assertEquals(OptionalInt.of(65), RtpCoordinates.findSafeY(RtpDimension.OVERWORLD, col, 0, 0, -60, 318));

        col.set(0, 65, 0, Material.SHORT_GRASS);
        assertEquals(OptionalInt.of(65), RtpCoordinates.findSafeY(RtpDimension.OVERWORLD, col, 0, 0, -60, 318));

        col.set(1, 64, 0, Material.WATER);
        assertTrue(RtpCoordinates.findSafeY(RtpDimension.OVERWORLD, col, 1, 0, -60, 318).isEmpty());

        col.set(2, 64, 0, Material.LAVA);
        assertTrue(RtpCoordinates.findSafeY(RtpDimension.OVERWORLD, col, 2, 0, -60, 318).isEmpty());

        col.set(3, 64, 0, Material.CACTUS);
        assertTrue(RtpCoordinates.findSafeY(RtpDimension.OVERWORLD, col, 3, 0, -60, 318).isEmpty());
    }

    @Test
    void netherSkipsBedrockRoofAndFindsSafeCavern() {
        MapBlockColumn col = new MapBlockColumn(Material.NETHERRACK);
        col.set(10, 127, 10, Material.BEDROCK);
        // Carve a cavern at y=60..62 over netherrack at y=59
        col.set(10, 60, 10, Material.AIR);
        col.set(10, 61, 10, Material.AIR);
        col.set(10, 62, 10, Material.AIR);

        OptionalInt found = RtpCoordinates.findSafeY(RtpDimension.NETHER, col, 10, 10, 32, 120);
        assertEquals(OptionalInt.of(60), found);
    }

    @Test
    void netherRejectsLavaNeighborsAndSolidColumns() {
        MapBlockColumn solid = new MapBlockColumn(Material.NETHERRACK);
        assertTrue(RtpCoordinates.findSafeY(RtpDimension.NETHER, solid, 0, 0, 32, 120).isEmpty());

        MapBlockColumn nearLava = new MapBlockColumn(Material.NETHERRACK);
        nearLava.set(5, 70, 5, Material.AIR);
        nearLava.set(5, 71, 5, Material.AIR);
        nearLava.set(6, 70, 5, Material.LAVA);
        assertTrue(RtpCoordinates.findSafeY(RtpDimension.NETHER, nearLava, 5, 5, 32, 120).isEmpty());
    }

    @Test
    void theEndRejectsVoidAndOneByOnePillarsAndAcceptsIslands() {
        MapBlockColumn voidCol = new MapBlockColumn(Material.AIR);
        assertTrue(RtpCoordinates.findSafeY(RtpDimension.THE_END, voidCol, 0, 0, 40, 120).isEmpty());

        MapBlockColumn pillar = new MapBlockColumn(Material.AIR);
        pillar.set(0, 55, 0, Material.END_STONE);
        assertTrue(RtpCoordinates.findSafeY(RtpDimension.THE_END, pillar, 0, 0, 40, 120).isEmpty());

        MapBlockColumn island = new MapBlockColumn(Material.AIR);
        island.set(0, 55, 0, Material.END_STONE);
        island.set(1, 55, 0, Material.END_STONE);
        island.set(0, 54, 1, Material.END_STONE);
        assertEquals(OptionalInt.of(56), RtpCoordinates.findSafeY(RtpDimension.THE_END, island, 0, 0, 40, 120));

        // Portal block is unsafe
        island.set(0, 55, 0, Material.END_PORTAL);
        assertTrue(RtpCoordinates.findSafeY(RtpDimension.THE_END, island, 0, 0, 40, 120).isEmpty());
    }

    @Test
    void isSafeSpotDetectsModifiedSpot() {
        MapBlockColumn col = new MapBlockColumn(Material.AIR);
        col.set(4, 70, 4, Material.STONE);
        assertTrue(RtpCoordinates.isSafeSpot(RtpDimension.OVERWORLD, col, 4, 71, 4));

        col.set(4, 70, 4, Material.LAVA);
        assertFalse(RtpCoordinates.isSafeSpot(RtpDimension.OVERWORLD, col, 4, 71, 4));
    }
}
