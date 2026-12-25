package sealmc.swe3tie.sealcore.modules.shards;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.core.config.ConfigException;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ShardsConfigTest {
    private YamlConfiguration resource(String name) throws Exception {
        var yaml = new YamlConfiguration();
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream(name))) {
            yaml.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        }
        return yaml;
    }

    @Test
    void defaultsMatchMiscRankBenefitsAndInheritedPermissionsPickFastest() throws Exception {
        var config = ShardsConfig.from(resource("/modules/shards/config.yml"), resource("/modules/misc/config.yml"));
        assertEquals("shards", config.currency());
        assertEquals(60, config.intervalSeconds(p -> false));
        assertEquals(45, config.intervalSeconds("sealcore.plus"::equals));
        assertEquals(45, config.intervalSeconds("sealcore.spark"::equals));
        assertEquals(30, config.intervalSeconds("sealcore.prime"::equals));
        assertEquals(30, config.intervalSeconds(Set.of("sealcore.plus", "sealcore.spark", "sealcore.prime")::contains));
    }

    @Test
    void readsRankPermissionFromMiscRatherThanHardCoding() throws Exception {
        var misc = resource("/modules/misc/config.yml");
        misc.set("rank.packages.plus.permission", "custom.plus");
        var config = ShardsConfig.from(resource("/modules/shards/config.yml"), misc);
        assertEquals(60, config.intervalSeconds("sealcore.plus"::equals));
        assertEquals(45, config.intervalSeconds("custom.plus"::equals));
    }

    @Test
    void rejectsUnknownRanksBlankCurrencyAndInvalidIntervals() throws Exception {
        var misc = resource("/modules/misc/config.yml");
        for (Object interval : new Object[]{0, -1, 86_401L, Double.NaN, 1.5, "30"}) {
            var yaml = resource("/modules/shards/config.yml");
            yaml.set("afk.default-interval-seconds", interval);
            assertThrows(ConfigException.class, () -> ShardsConfig.from(yaml, misc));
        }
        var yaml = resource("/modules/shards/config.yml");
        yaml.set("afk.rank-intervals-seconds.unknown", 10);
        assertThrows(ConfigException.class, () -> ShardsConfig.from(yaml, misc));
        yaml.set("afk.rank-intervals-seconds.unknown", null);
        yaml.set("currency", " ");
        assertThrows(ConfigException.class, () -> ShardsConfig.from(yaml, misc));
    }

    @Test
    void excellentEconomyTemplatesDefineAllShardAndKeyCurrenciesWithoutExchange() throws Exception {
        for (String key : Set.of("shards", "common_key", "gold_key", "prime_key", "crimson_key", "amethyst_key")) {
            var yaml = resource("/integrations/excellenteconomy/currencies/" + key + ".yml");
            assertEquals(key, yaml.getString("Column_Name"));
            assertEquals(key, yaml.getString("Command_Aliases"));
            assertFalse(yaml.getBoolean("Decimal"));
            assertFalse(yaml.getBoolean("Exchange.Allowed"));
            assertEquals(0, yaml.getInt("Start_Value"));
        }
    }

    @Test
    void bothLanguagesHaveAfkMessagesAndAccentIsCorrect() throws Exception {
        for (String language : Set.of("vi", "en")) {
            var yaml = resource("/languages/" + language + ".yml");
            assertEquals("<dark_purple>ᴀꜰᴋ", yaml.getString("shards.afk.title"));
            assertEquals("<dark_purple>+1 shard", yaml.getString("shards.afk.reward"));
            assertTrue(yaml.getString("shards.afk.subtitle").contains("{TIME}"));
            assertTrue(yaml.getString("shards.afk.countdown").contains("<#9CC0D9>{TIME_LEFT}"));
        }
    }
}
