package sealmc.swe3tie.sealcore.core.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreSettingsTest {

    @Test
    void normalizesLanguageSetting() {
        assertEquals("vi.yml", loadWithLang(" vi ").lang());
        assertEquals("en.yml", loadWithLang("").lang());
        assertEquals("en.yml", loadWithLang("   ").lang());
        assertEquals("custom.yaml", loadWithLang("custom.yaml").lang());
        assertEquals("en.yml", loadWithLang("en.yml").lang());
    }

    @Test
    void loadsWarmupDefaultsAndClampsNegativeSeconds() {
        CoreSettings defaults = CoreSettings.from(new YamlConfiguration());
        assertEquals(CoreSettings.WarmupSettings.DEFAULT_SECONDS, defaults.warmup().seconds());
        assertEquals(CoreSettings.WarmupSettings.DEFAULT_BYPASS_PERMISSION, defaults.warmup().bypassPermission());
        assertTrue(defaults.warmup().cancelOnMove());
        assertTrue(defaults.warmup().cancelOnDamage());

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("warmup.seconds", -3);
        yaml.set("warmup.bypass-permission", "custom.bypass");
        yaml.set("warmup.cancel-on-move", false);
        yaml.set("warmup.cancel-on-damage", false);

        CoreSettings custom = CoreSettings.from(yaml);
        assertEquals(0, custom.warmup().seconds());
        assertEquals("custom.bypass", custom.warmup().bypassPermission());
        assertFalse(custom.warmup().cancelOnMove());
        assertFalse(custom.warmup().cancelOnDamage());
    }

    private static CoreSettings loadWithLang(String lang) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("lang", lang);
        return CoreSettings.from(yaml);
    }
}
