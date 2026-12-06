package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TpaConfigTest {

    @Test
    void loadsDefaultsWhenSectionIsNull() {
        TpaConfig cfg = TpaConfig.load(null);
        assertEquals("tpa", cfg.tpaCommand().name());
        assertEquals("tpahere", cfg.tpahereCommand().name());
        assertEquals("tpaccept", cfg.tpacceptCommand().name());
        assertEquals("tpcancel", cfg.tpcancelCommand().name());
        assertEquals(60L, cfg.requestTimeoutSeconds());
        assertEquals(5L, cfg.cooldownSeconds());
        assertEquals("sealcore.teleport.tpa.bypass", cfg.bypassPermission());
    }

    @Test
    void parsesCustomValuesAndClampsBounds() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("submodules.tpa.commands.tpa.name", "asktp");
        yaml.set("submodules.tpa.commands.tpa.aliases", List.of("tpreq"));
        yaml.set("submodules.tpa.request-timeout-seconds", 1);
        yaml.set("submodules.tpa.cooldown-seconds", -10);
        yaml.set("submodules.tpa.bypass-permission", "custom.tpa.bypass");

        TpaConfig cfg = TpaConfig.load(yaml.getConfigurationSection("submodules.tpa"));
        assertEquals("asktp", cfg.tpaCommand().name());
        assertEquals(List.of("tpreq"), cfg.tpaCommand().aliases());
        assertEquals(5L, cfg.requestTimeoutSeconds());
        assertEquals(0L, cfg.cooldownSeconds());
        assertEquals("custom.tpa.bypass", cfg.bypassPermission());
    }
}
