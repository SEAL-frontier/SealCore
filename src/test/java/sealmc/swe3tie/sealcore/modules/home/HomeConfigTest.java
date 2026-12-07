package sealmc.swe3tie.sealcore.modules.home;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomeConfigTest {

    @Test
    void loadsDefaultsWhenSectionIsNull() {
        HomeConfig cfg = HomeConfig.load(null);
        assertEquals("home", cfg.homeCommand().name());
        assertEquals(List.of("homes"), cfg.homeCommand().aliases());
        assertEquals("sealcore.home", cfg.homeCommand().permission());
        assertEquals("sethome", cfg.sethomeCommand().name());
        assertEquals("delhome", cfg.delhomeCommand().name());

        assertEquals(2, cfg.limits().defaultLimit());
        assertEquals(10, cfg.limits().maxSlots());
        assertEquals("sealcore.home.limit.", cfg.limits().permissionPrefix());

        assertTrue(cfg.isBlockedSetWorld("spawn"));
        assertTrue(cfg.isBlockedSetWorld("AFK"));
        assertFalse(cfg.isBlockedSetWorld("world"));

        assertTrue(cfg.bypassesWarmup("SPAWN"));
        assertTrue(cfg.bypassesWarmup("afk"));
        assertFalse(cfg.bypassesWarmup("world"));

        assertTrue(cfg.rename().preferVirtualSign());
        assertEquals(30L, cfg.rename().timeoutSeconds());
        assertEquals(List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tên Home", ""), cfg.rename().signLines());
    }

    @Test
    void parsesCustomValuesAndClampsBounds() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("commands.home.name", "BASE");
        yaml.set("commands.home.aliases", List.of("b"));
        yaml.set("limits.max-slots", 20);
        yaml.set("limits.default-limit", 0);
        yaml.set("limits.permission-prefix", "custom.home.");
        yaml.set("blocked-set-worlds", List.of("Hub"));
        yaml.set("bypass-warmup-worlds", List.of());
        yaml.set("rename.prefer-virtual-sign", false);
        yaml.set("rename.timeout-seconds", 1);
        yaml.set("rename.sign-lines", List.of("", "Line 2", "Line 3"));

        HomeConfig cfg = HomeConfig.load(yaml);
        assertEquals("base", cfg.homeCommand().name());
        assertEquals(List.of("b"), cfg.homeCommand().aliases());
        assertEquals(10, cfg.limits().maxSlots());
        assertEquals(1, cfg.limits().defaultLimit());
        assertEquals("custom.home.", cfg.limits().permissionPrefix());
        assertTrue(cfg.isBlockedSetWorld("hub"));
        assertFalse(cfg.isBlockedSetWorld("spawn"));
        assertFalse(cfg.bypassesWarmup("spawn"));
        assertFalse(cfg.rename().preferVirtualSign());
        assertEquals(5L, cfg.rename().timeoutSeconds());
        assertEquals(List.of("", "Line 2", "Line 3", ""), cfg.rename().signLines());
    }
}
