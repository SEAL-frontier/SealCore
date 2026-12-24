package sealmc.swe3tie.sealcore.modules.discord;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DiscordLinkTest {

    @Test
    void loadsDefaultsWhenSectionIsNull() {
        DiscordConfig cfg = DiscordConfig.load(null);
        assertEquals("link", cfg.linkCommand().name());
        assertEquals(List.of("discordlink"), cfg.linkCommand().aliases());
        assertEquals("sealcore.discord.link", cfg.linkCommand().permission());
        assertEquals("unlink", cfg.unlinkCommand().name());
        assertEquals(List.of(), cfg.unlinkCommand().aliases());
        assertEquals("sealcore.discord.unlink", cfg.unlinkCommand().permission());
        assertEquals(6, cfg.codeLength());
        assertEquals(300L, cfg.codeExpireSeconds());
        assertFalse(cfg.reward().enabled());
        assertEquals("shards", cfg.reward().currency());
        assertEquals(0D, cfg.reward().amount());
        assertTrue(cfg.reward().onceOnly());
    }

    @Test
    void loadsBundledDiscordConfig() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("modules/discord/config.yml")) {
            assertNotNull(in, "bundled modules/discord/config.yml must exist");
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            DiscordConfig cfg = DiscordConfig.load(yaml);
            assertEquals("link", cfg.linkCommand().name());
            assertEquals(List.of("discordlink"), cfg.linkCommand().aliases());
            assertEquals("unlink", cfg.unlinkCommand().name());
            assertEquals(6, cfg.codeLength());
            assertEquals(300L, cfg.codeExpireSeconds());
            assertFalse(cfg.reward().enabled());
            assertEquals("shards", cfg.reward().currency());
            assertEquals(25.0D, cfg.reward().amount());
            assertTrue(cfg.reward().onceOnly());
        }
    }

    @Test
    void clampsOutOfRangeCodeLengthExpiryAndNegativeReward() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("code-length", 99);
        yaml.set("code-expire-seconds", 5);
        yaml.set("reward.enabled", true);
        yaml.set("reward.currency", "Coins");
        yaml.set("reward.amount", -10D);
        yaml.set("reward.once-only", false);

        DiscordConfig cfg = DiscordConfig.load(yaml);
        assertEquals(12, cfg.codeLength());
        assertEquals(30L, cfg.codeExpireSeconds());
        assertTrue(cfg.reward().enabled());
        assertEquals("coins", cfg.reward().currency());
        assertEquals(0D, cfg.reward().amount());
        assertFalse(cfg.reward().onceOnly());
    }

    @Test
    void issuesReplacesConsumesRestoresAndExpiresCodes() {
        DiscordLinkService service = new DiscordLinkService();
        UUID player = UUID.randomUUID();
        long t0 = 1_000_000L;

        DiscordLinkService.PendingCode first = service.issueCode(player, "Alice", 6, 300, t0);
        assertEquals(6, first.code().length());
        assertEquals(player, first.playerUuid());

        // Re-issuing replaces the previous code for the same player.
        DiscordLinkService.PendingCode second = service.issueCode(player, "Alice", 8, 300, t0 + 1_000L);
        assertEquals(8, second.code().length());
        assertNull(service.consumeCode(first.code(), t0 + 2_000L));

        // Case-insensitive consume with surrounding whitespace.
        String lowerPadded = "  " + second.code().toLowerCase(Locale.ROOT) + " ";
        DiscordLinkService.PendingCode consumed = service.consumeCode(lowerPadded, t0 + 2_000L);
        assertNotNull(consumed);
        assertEquals(second.code(), consumed.code());
        assertNull(service.consumeCode(second.code(), t0 + 3_000L));

        // Restore works while still unexpired and fails once expired.
        service.restoreCode(consumed, t0 + 4_000L);
        assertNotNull(service.consumeCode(consumed.code(), t0 + 5_000L));

        // Expired codes cannot be consumed or restored.
        long afterExpiry = consumed.expiresAtMs();
        service.restoreCode(consumed, afterExpiry);
        assertNull(service.consumeCode(consumed.code(), afterExpiry));
    }
}
