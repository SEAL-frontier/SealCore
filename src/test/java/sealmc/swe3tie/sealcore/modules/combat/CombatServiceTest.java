package sealmc.swe3tie.sealcore.modules.combat;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatServiceTest {

    @Test
    void enterCombatAndCheckActive() {
        CombatService service = new CombatService();
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        long now = 100_000L;
        long duration = 20_000L;

        assertFalse(service.isInCombat(playerA, now));
        assertFalse(service.isInCombat(playerB, now));

        service.enterCombat(playerA, playerB, duration, now);

        assertTrue(service.isInCombat(playerA, now));
        assertTrue(service.isInCombat(playerB, now));
        assertEquals(playerA, service.lastAttacker(playerB));
        assertEquals(2, service.activeCombatants().size());
        assertTrue(service.activeCombatants().contains(playerA));
        assertTrue(service.activeCombatants().contains(playerB));

        // Time left math
        assertEquals(20_000L, service.timeLeftMillis(playerA, now));
        assertEquals(20, service.timeLeftSeconds(playerA, now));

        // Ceil math: 19.1s -> 20s
        assertEquals(20, service.timeLeftSeconds(playerA, now + 900L));
        // Ceil math: 18.9s -> 19s
        assertEquals(19, service.timeLeftSeconds(playerA, now + 1_100L));
        // Ceil math: 0.2s -> 1s
        assertEquals(1, service.timeLeftSeconds(playerA, now + 19_800L));

        // Expired
        assertFalse(service.isInCombat(playerA, now + 20_000L));
        assertEquals(0, service.timeLeftSeconds(playerA, now + 20_000L));
        assertEquals(0L, service.timeLeftMillis(playerA, now + 20_000L));
    }

    @Test
    void repeatedHitRefreshesExpiry() {
        CombatService service = new CombatService();
        UUID playerA = UUID.randomUUID();
        long t0 = 100_000L;
        long duration = 20_000L;

        service.enterCombat(playerA, duration, t0);
        assertEquals(20, service.timeLeftSeconds(playerA, t0));

        // Hit again at t0 + 10s -> resets timer to 20s from t0 + 10s
        long t1 = t0 + 10_000L;
        service.enterCombat(playerA, duration, t1);
        assertEquals(20, service.timeLeftSeconds(playerA, t1));
        assertEquals(20_000L, service.timeLeftMillis(playerA, t1));

        // At t0 + 25s (which is t1 + 15s), still in combat
        assertTrue(service.isInCombat(playerA, t0 + 25_000L));
        assertEquals(5, service.timeLeftSeconds(playerA, t0 + 25_000L));

        // At t1 + 20s = t0 + 30s -> expired
        assertFalse(service.isInCombat(playerA, t0 + 30_000L));
    }

    @Test
    void expiryClearsRememberedAttacker() {
        CombatService service = new CombatService();
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        long now = 100_000L;

        // Only A hit B, so B must not be remembered as A's attacker.
        service.enterCombat(playerA, playerB, 20_000L, now);
        assertEquals(playerA, service.lastAttacker(playerB));
        assertNull(service.lastAttacker(playerA));

        // A query after expiry must drop the attacker as well, not just the timer.
        assertFalse(service.isInCombat(playerB, now + 20_000L));
        assertNull(service.lastAttacker(playerB));
    }

    @Test
    void timeLeftExpiryAlsoClearsAttacker() {
        CombatService service = new CombatService();
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        long now = 100_000L;

        service.enterCombat(playerA, playerB, 20_000L, now);
        assertEquals(0L, service.timeLeftMillis(playerB, now + 20_000L));
        assertNull(service.lastAttacker(playerB));
    }

    @Test
    void endCombatAndClear() {
        CombatService service = new CombatService();
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        long now = 100_000L;

        service.enterCombat(playerA, playerB, 20_000L, now);
        assertTrue(service.isInCombat(playerA, now));

        assertTrue(service.endCombat(playerA, CombatEndReason.DEATH));
        assertFalse(service.isInCombat(playerA, now));
        assertFalse(service.endCombat(playerA, CombatEndReason.DEATH));

        // playerB still in combat
        assertTrue(service.isInCombat(playerB, now));

        service.clear();
        assertFalse(service.isInCombat(playerB, now));
        assertTrue(service.activeCombatants().isEmpty());
    }

    @Test
    void blockedCommandDetection() {
        Set<String> blocked = Set.of("spawn", "tpa", "tpaccept", "home", "warp");

        // Simple matching
        assertTrue(CombatConfig.isBlockedCommand("/spawn", blocked));
        assertTrue(CombatConfig.isBlockedCommand("/tpa", blocked));
        assertTrue(CombatConfig.isBlockedCommand("/home", blocked));

        // Case insensitivity
        assertTrue(CombatConfig.isBlockedCommand("/SPAWN", blocked));
        assertTrue(CombatConfig.isBlockedCommand("/tPa", blocked));

        // With arguments
        assertTrue(CombatConfig.isBlockedCommand("/tpa friend", blocked));
        assertTrue(CombatConfig.isBlockedCommand("/spawn world 1 2 3", blocked));

        // Namespace prefix
        assertTrue(CombatConfig.isBlockedCommand("/essentials:spawn", blocked));
        assertTrue(CombatConfig.isBlockedCommand("/minecraft:spawn", blocked));
        assertTrue(CombatConfig.isBlockedCommand("/essentials:tpa user", blocked));

        // Leading slashes / whitespace
        assertTrue(CombatConfig.isBlockedCommand("//spawn", blocked));
        assertTrue(CombatConfig.isBlockedCommand("   /spawn", blocked));
        assertTrue(CombatConfig.isBlockedCommand("spawn", blocked));

        // Prefix trap: /spawnxxx should NOT match /spawn
        assertFalse(CombatConfig.isBlockedCommand("/spawnxxx", blocked));
        assertFalse(CombatConfig.isBlockedCommand("/spawning", blocked));
        assertFalse(CombatConfig.isBlockedCommand("/homestead", blocked));
        assertFalse(CombatConfig.isBlockedCommand("/essentials:spawnxxx", blocked));

        // Unblocked commands
        assertFalse(CombatConfig.isBlockedCommand("/msg friend hello", blocked));
        assertFalse(CombatConfig.isBlockedCommand("/balance", blocked));
        assertFalse(CombatConfig.isBlockedCommand("/pay user 100", blocked));

        // Empty / blanks
        assertFalse(CombatConfig.isBlockedCommand("", blocked));
        assertFalse(CombatConfig.isBlockedCommand("   ", blocked));
        assertFalse(CombatConfig.isBlockedCommand("/", blocked));
        assertFalse(CombatConfig.isBlockedCommand("///", blocked));
    }

    @Test
    void killRewardCooldownMath() {
        long cooldownMs = 21_600 * 1000L; // 6h
        long now = 1_000_000_000L;

        // Never rewarded (last = 0)
        long firstTime = 0L;
        assertTrue(now - firstTime >= cooldownMs);

        // Rewarded 1 hour ago
        long oneHourAgo = now - 3_600_000L;
        assertFalse(now - oneHourAgo >= cooldownMs);

        // Rewarded exactly 6 hours ago
        long sixHoursAgo = now - cooldownMs;
        assertTrue(now - sixHoursAgo >= cooldownMs);

        // Rewarded 7 hours ago
        long sevenHoursAgo = now - 7 * 3_600_000L;
        assertTrue(now - sevenHoursAgo >= cooldownMs);
    }

    @Test
    void configDefaults() {
        CombatConfig config = CombatConfig.load(null);
        assertEquals(20, config.combatSeconds());
        assertEquals("sealcore.combat.bypass", config.bypassPermission());
        assertEquals(10.0, config.killRewardAmount());
        assertEquals("shards", config.killRewardCurrency());
        assertEquals(21600L, config.killRewardCooldownSeconds());
        assertEquals(21600_000L, config.killRewardCooldownMillis());
        assertTrue(config.blockedCommands().contains("spawn"));
        assertTrue(config.blockedCommands().contains("tpa"));
        assertTrue(config.blockedCommands().contains("rtp"));
    }

    @Test
    void nonFiniteOrNegativeKillRewardAmountClampsToZero() {
        org.bukkit.configuration.file.YamlConfiguration yaml = new org.bukkit.configuration.file.YamlConfiguration();
        yaml.set("kill-reward.amount", Double.POSITIVE_INFINITY);
        assertEquals(0.0, CombatConfig.load(yaml).killRewardAmount());

        yaml.set("kill-reward.amount", Double.NaN);
        assertEquals(0.0, CombatConfig.load(yaml).killRewardAmount());

        yaml.set("kill-reward.amount", -10.0);
        assertEquals(0.0, CombatConfig.load(yaml).killRewardAmount());
    }
}
