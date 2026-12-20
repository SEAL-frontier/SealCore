package sealmc.swe3tie.sealcore.modules.rtp;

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
        assertEquals("sealcore.rtp", cfg.command().permission());
        assertEquals("sealcore.rtp.bypass", cfg.bypassPermission());
        assertEquals(30L, cfg.cooldownSeconds());
        assertEquals(16.0, cfg.borderMargin());
        assertEquals(32, cfg.maxAttempts());
        assertEquals(20, cfg.cache().sizePerDimension());
        assertEquals(20L, cfg.cache().refillIntervalTicks());
        assertEquals(4, cfg.cache().maxInFlightPerDimension());
        assertEquals(1800L, cfg.cache().ttlSeconds());
        assertEquals("world", cfg.dimension(RtpDimension.OVERWORLD).worldName());
        assertEquals("world_nether", cfg.dimension(RtpDimension.NETHER).worldName());
        assertEquals("world_the_end", cfg.dimension(RtpDimension.THE_END).worldName());
    }

    @Test
    void parsesCustomValuesAndClampsBounds() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("command.name", "wildtp");
        yaml.set("command.aliases", List.of("rtp"));
        yaml.set("cooldown-seconds", -5);
        yaml.set("bypass-permission", "custom.rtp.bypass");
        yaml.set("border-margin", 32.0);
        yaml.set("max-radius", 5000.0);
        yaml.set("min-radius", 250.0);
        yaml.set("max-attempts", 0);
        yaml.set("generate-chunks", false);
        yaml.set("cache.size-per-dimension", 5);
        yaml.set("cache.refill-interval-ticks", 1);
        yaml.set("dimensions.the-end.enabled", false);
        yaml.set("dimensions.nether.world", "custom_nether");

        RtpConfig cfg = RtpConfig.load(yaml);
        assertEquals("wildtp", cfg.command().name());
        assertEquals(List.of("rtp"), cfg.command().aliases());
        assertEquals("custom.rtp.bypass", cfg.bypassPermission());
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
