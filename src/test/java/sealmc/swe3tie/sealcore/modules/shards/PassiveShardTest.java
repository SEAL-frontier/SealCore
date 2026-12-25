package sealmc.swe3tie.sealcore.modules.shards;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.core.config.ConfigException;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PassiveShardTest {
    private YamlConfiguration resource(String path) throws Exception {
        var yaml = new YamlConfiguration();
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream(path))) {
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return yaml;
    }

    @Test
    void onlyEligibleRanksReceiveHighestRankInterval() throws Exception {
        var config = ShardsConfig.from(resource("/modules/shards/config.yml"), resource("/modules/misc/config.yml"));
        assertEquals(0, config.passiveIntervalSeconds(p -> false));
        assertEquals(0, config.passiveIntervalSeconds("sealcore.other"::equals));
        assertEquals(60, config.passiveIntervalSeconds("sealcore.plus"::equals));
        assertEquals(45, config.passiveIntervalSeconds("sealcore.spark"::equals));
        assertEquals(45, config.passiveIntervalSeconds("sealcore.media"::equals));
        assertEquals(30, config.passiveIntervalSeconds("sealcore.prime"::equals));
        assertEquals(30, config.passiveIntervalSeconds(Set.of("sealcore.plus", "sealcore.spark", "sealcore.prime")::contains));
    }

    @Test
    void validatesAndHonorsConfiguredIntervalsInRankOrder() throws Exception {
        var config = resource("/modules/shards/config.yml");
        var misc = resource("/modules/misc/config.yml");
        config.set("passive.prime-interval-seconds", 80);
        assertEquals(80, ShardsConfig.from(config, misc).passiveIntervalSeconds(Set.of("sealcore.plus", "sealcore.prime")::contains));
        for (Object invalid : new Object[]{0, 86401, 1.5, "30"}) {
            config.set("passive.plus-interval-seconds", invalid);
            assertThrows(ConfigException.class, () -> ShardsConfig.from(config, misc));
        }
    }
}
