package sealmc.swe3tie.sealcore.modules.teleport;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeleportConfigTest {

    @Test
    void loadsWarmupDefaultsWhenSectionIsNull() {
        TeleportConfig cfg = TeleportConfig.load(null);
        assertEquals(5, cfg.warmupSeconds());
        assertEquals("sealcore.teleport.warmup.bypass", cfg.warmupBypassPermission());
        assertTrue(cfg.cancelOnMove());
        assertTrue(cfg.cancelOnDamage());
    }

    @Test
    void parsesCustomWarmupSettingsAndClampsNegativeSeconds() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("warmup.seconds", -3);
        yaml.set("warmup.bypass-permission", "custom.bypass");
        yaml.set("warmup.cancel-on-move", false);
        yaml.set("warmup.cancel-on-damage", false);

        TeleportConfig cfg = TeleportConfig.load(yaml);
        assertEquals(0, cfg.warmupSeconds());
        assertEquals("custom.bypass", cfg.warmupBypassPermission());
        assertFalse(cfg.cancelOnMove());
        assertFalse(cfg.cancelOnDamage());
    }

    @Test
    void warmupHelpersDetectMovementAndBypassCorrectly() {
        UUID worldA = UUID.randomUUID();
        UUID worldB = UUID.randomUUID();

        assertFalse(TeleportWarmupService.hasMovedBlock(worldA, 10, 64, -5, worldA, 10, 64, -5));
        assertTrue(TeleportWarmupService.hasMovedBlock(worldA, 10, 64, -5, worldA, 11, 64, -5));
        assertTrue(TeleportWarmupService.hasMovedBlock(worldA, 10, 64, -5, worldA, 10, 65, -5));
        assertTrue(TeleportWarmupService.hasMovedBlock(worldA, 10, 64, -5, worldA, 10, 64, -4));
        assertTrue(TeleportWarmupService.hasMovedBlock(worldA, 10, 64, -5, worldB, 10, 64, -5));

        assertTrue(TeleportWarmupService.shouldBypass(0, false));
        assertTrue(TeleportWarmupService.shouldBypass(5, true));
        assertFalse(TeleportWarmupService.shouldBypass(5, false));
    }
}
