package sealmc.swe3tie.sealcore.modules.teleport.rtp;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RtpConfigTest {

    @Test
    void loadsDefaultsWhenSectionIsNull() {
        RtpConfig cfg = RtpConfig.load(null);
        assertEquals("rtp", cfg.command().name());
        assertEquals(List.of("wild"), cfg.command().aliases());
        assertEquals("sealcore.teleport.rtp", cfg.command().permission());
        assertEquals(30L, cfg.cooldownSeconds());
        assertEquals(16.0, cfg.borderMargin());
        assertEquals(32, cfg.maxAttempts());
        assertEquals(10, cfg.cache().sizePerDimension());
        assertEquals(20L, cfg.cache().refillIntervalTicks());
        assertEquals(3, cfg.cache().maxInFlightPerDimension());
        assertEquals("world", cfg.dimension(RtpDimension.OVERWORLD).worldName());
        assertEquals("world_nether", cfg.dimension(RtpDimension.NETHER).worldName());
        assertEquals("world_the_end", cfg.dimension(RtpDimension.THE_END).worldName());
    }

    @Test
    void parsesCustomValuesAndClampsBounds() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("submodules.rtp.command.name", "wildtp");
        yaml.set("submodules.rtp.command.aliases", List.of("rtp"));
        yaml.set("submodules.rtp.cooldown-seconds", -5);
        yaml.set("submodules.rtp.border-margin", 32.0);
        yaml.set("submodules.rtp.max-radius", 5000.0);
        yaml.set("submodules.rtp.min-radius", 250.0);
        yaml.set("submodules.rtp.max-attempts", 0);
        yaml.set("submodules.rtp.generate-chunks", false);
        yaml.set("submodules.rtp.cache.size-per-dimension", 5);
        yaml.set("submodules.rtp.cache.refill-interval-ticks", 1);
        yaml.set("submodules.rtp.dimensions.the-end.enabled", false);
        yaml.set("submodules.rtp.dimensions.nether.world", "custom_nether");

        RtpConfig cfg = RtpConfig.load(yaml.getConfigurationSection("submodules.rtp"));
        assertEquals("wildtp", cfg.command().name());
        assertEquals(List.of("rtp"), cfg.command().aliases());
        assertEquals(0L, cfg.cooldownSeconds());
        assertEquals(32.0, cfg.borderMargin());
        assertEquals(5000.0, cfg.maxRadius());
        assertEquals(250.0, cfg.minRadius());
        assertEquals(1, cfg.maxAttempts());
        assertFalse(cfg.generateChunks());
        assertEquals(5, cfg.cache().sizePerDimension());
        assertEquals(5L, cfg.cache().refillIntervalTicks());
        assertFalse(cfg.dimension(RtpDimension.THE_END).enabled());
        assertTrue(cfg.dimension(RtpDimension.NETHER).enabled());
        assertEquals("custom_nether", cfg.dimension(RtpDimension.NETHER).worldName());
    }
}
