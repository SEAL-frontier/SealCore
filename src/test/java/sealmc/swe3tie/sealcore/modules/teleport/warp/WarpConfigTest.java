package sealmc.swe3tie.sealcore.modules.teleport.warp;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WarpConfigTest {

    @Test
    void loadsDefaultsWithSpawnAndAfkWarmupBypass() {
        WarpConfig cfg = WarpConfig.load(null);
        assertEquals("warp", cfg.command().name());
        assertEquals(List.of("warps"), cfg.command().aliases());
        assertEquals("sealcore.teleport.warp", cfg.command().permission());
        assertTrue(cfg.bypassesWarmup("spawn"));
        assertTrue(cfg.bypassesWarmup("SPAWN"));
        assertTrue(cfg.bypassesWarmup("afk"));
        assertFalse(cfg.bypassesWarmup("world"));
        assertFalse(cfg.bypassesWarmup(null));
    }

    @Test
    void parsesCustomBypassWorldsAndCommandConfig() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("submodules.warp.command.name", "w");
        yaml.set("submodules.warp.command.aliases", List.of("warp"));
        yaml.set("submodules.warp.warmup-bypass-worlds", List.of("Hub", "Lobby"));

        WarpConfig cfg = WarpConfig.load(yaml.getConfigurationSection("submodules.warp"));
        assertEquals("w", cfg.command().name());
        assertEquals(List.of("warp"), cfg.command().aliases());
        assertTrue(cfg.bypassesWarmup("hub"));
        assertTrue(cfg.bypassesWarmup("LOBBY"));
        assertFalse(cfg.bypassesWarmup("spawn"));
    }
}
