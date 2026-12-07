package sealmc.swe3tie.sealcore.core.teleport;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WarmupServiceTest {

    @Test
    void warmupHelpersDetectMovementAndBypassCorrectly() {
        UUID worldA = UUID.randomUUID();
        UUID worldB = UUID.randomUUID();

        assertFalse(WarmupService.hasMovedBlock(worldA, 10, 64, -5, worldA, 10, 64, -5));
        assertTrue(WarmupService.hasMovedBlock(worldA, 10, 64, -5, worldA, 11, 64, -5));
        assertTrue(WarmupService.hasMovedBlock(worldA, 10, 64, -5, worldA, 10, 65, -5));
        assertTrue(WarmupService.hasMovedBlock(worldA, 10, 64, -5, worldA, 10, 64, -4));
        assertTrue(WarmupService.hasMovedBlock(worldA, 10, 64, -5, worldB, 10, 64, -5));

        assertTrue(WarmupService.shouldBypass(0, false));
        assertTrue(WarmupService.shouldBypass(5, true));
        assertFalse(WarmupService.shouldBypass(5, false));
    }
}
