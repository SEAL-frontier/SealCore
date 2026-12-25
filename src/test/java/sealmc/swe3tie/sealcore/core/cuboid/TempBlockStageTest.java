package sealmc.swe3tie.sealcore.core.cuboid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TempBlockStageTest {

    @Test
    void enforcesKothAntiWallAndHeadroomRules() {
        // Non-solid / cobweb always allowed
        assertTrue(TempBlockService.isKothPlacementAllowed(false, true, true, false));
        // Solid block on floor with 2+ headroom allowed (player can jump over 1 block)
        assertTrue(TempBlockService.isKothPlacementAllowed(true, false, false, true));
        // Stacking 2+ solid blocks vertically is blocked (prevents walls)
        assertFalse(TempBlockService.isKothPlacementAllowed(true, true, false, true));
        assertFalse(TempBlockService.isKothPlacementAllowed(true, false, true, true));
        // Placing under a ceiling / blocking a doorway headroom is blocked
        assertFalse(TempBlockService.isKothPlacementAllowed(true, false, false, false));

        // Margin check protects 1 block outside KoTH perimeter
        var koth = new Cuboid(Cuboid.Type.KOTH, "world", new Cuboid.Point(10, 64, 10), new Cuboid.Point(20, 70, 20));
        assertTrue(koth.containsWithHorizontalMargin(9, 64, 15, 1));
        assertTrue(koth.containsWithHorizontalMargin(21, 64, 15, 1));
        assertFalse(koth.containsWithHorizontalMargin(8, 64, 15, 1));
    }

    @Test
    void mapsElapsedDurationToMinecraftCrackStagesZeroThroughNine() {
        long duration = 20_000L;
        assertEquals(0, TempBlockService.computeBreakStage(0L, duration));
        assertEquals(0, TempBlockService.computeBreakStage(1_999L, duration));
        assertEquals(1, TempBlockService.computeBreakStage(2_000L, duration));
        assertEquals(5, TempBlockService.computeBreakStage(10_000L, duration));
        assertEquals(9, TempBlockService.computeBreakStage(19_500L, duration));
        assertEquals(9, TempBlockService.computeBreakStage(25_000L, duration));

        assertEquals(0.1f, TempBlockService.stageProgress(0), 0.0001f);
        assertEquals(0.5f, TempBlockService.stageProgress(4), 0.0001f);
        assertEquals(1.0f, TempBlockService.stageProgress(9), 0.0001f);
        assertEquals(0.1f, TempBlockService.stageProgress(-5), 0.0001f);
        assertEquals(1.0f, TempBlockService.stageProgress(99), 0.0001f);
    }
}
