package sealmc.swe3tie.sealcore.core.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CoreSettingsTest {

    @Test
    void normalizesLanguageSetting() {
        assertEquals("vi.yml", loadWithLang(" vi ").lang());
        assertEquals("en.yml", loadWithLang("").lang());
        assertEquals("en.yml", loadWithLang("   ").lang());
        assertEquals("custom.yaml", loadWithLang("custom.yaml").lang());
        assertEquals("en.yml", loadWithLang("en.yml").lang());
    }

    private static CoreSettings loadWithLang(String lang) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("lang", lang);
        return CoreSettings.from(yaml);
    }
}
