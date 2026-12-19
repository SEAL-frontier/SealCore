package sealmc.swe3tie.sealcore.modules.rtp;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class RtpGuiConfigTest {

    @Test
    void defaultsMatchExpectedSlots() {
        RtpGuiConfig cfg = RtpGuiConfig.load(null);
        assertEquals(11, cfg.items().get(RtpDimension.OVERWORLD).slot());
        assertEquals(13, cfg.items().get(RtpDimension.NETHER).slot());
        assertEquals(15, cfg.items().get(RtpDimension.THE_END).slot());
    }

    @Test
    void loadsOneBasedSlotsAndMatchesBundledYaml() throws Exception {
        YamlConfiguration overrideYaml = new YamlConfiguration();
        overrideYaml.set("items.overworld.slot", 12);
        overrideYaml.set("items.nether.slot", 14);
        overrideYaml.set("items.the-end.slot", 16);
        RtpGuiConfig cfg = RtpGuiConfig.load(overrideYaml);
        assertEquals(11, cfg.items().get(RtpDimension.OVERWORLD).slot());
        assertEquals(13, cfg.items().get(RtpDimension.NETHER).slot());
        assertEquals(15, cfg.items().get(RtpDimension.THE_END).slot());

        try (InputStream in = RtpGuiConfigTest.class.getResourceAsStream("/modules/rtp/gui/rtp-gui.yml")) {
            assertNotNull(in);
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            assertEquals(12, yaml.getInt("items.overworld.slot"));
            assertEquals(14, yaml.getInt("items.nether.slot"));
            assertEquals(16, yaml.getInt("items.the-end.slot"));
        }
    }
}
