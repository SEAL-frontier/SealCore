package sealmc.swe3tie.sealcore.modules.teleport.rtp;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RtpSpotCacheTest {

    @Test
    void offerEnforcesMaxSizeAndPollValidFiltersInvalidEntries() {
        RtpSpotCache cache = new RtpSpotCache();
        long now = 1_000_000L;

        assertTrue(cache.offer(RtpDimension.OVERWORLD, new RtpSpotCache.CachedSpot("old_world", 10, 70, 10, now), 3));
        assertTrue(cache.offer(RtpDimension.OVERWORLD, new RtpSpotCache.CachedSpot("world", 20, 70, 20, now - 500_000L), 3));
        assertTrue(cache.offer(RtpDimension.OVERWORLD, new RtpSpotCache.CachedSpot("world", 999, 70, 999, now), 3));
        assertFalse(cache.offer(RtpDimension.OVERWORLD, new RtpSpotCache.CachedSpot("world", 30, 70, 30, now), 3));

        // Poll rejects wrong world, expired entry, and out-of-border entry
        assertNull(cache.pollValid(
            RtpDimension.OVERWORLD,
            "world",
            spot -> Math.abs(spot.x()) <= 100,
            60_000L,
            now
        ));
        assertEquals(0, cache.size(RtpDimension.OVERWORLD));

        // Offer a valid spot and verify it is returned
        assertTrue(cache.offer(RtpDimension.OVERWORLD, new RtpSpotCache.CachedSpot("world", 42, 68, -12, now), 3));
        RtpSpotCache.CachedSpot polled = cache.pollValid(
            RtpDimension.OVERWORLD,
            "world",
            spot -> Math.abs(spot.x()) <= 100,
            60_000L,
            now + 5_000L
        );
        assertNotNull(polled);
        assertEquals(42, polled.x());
        assertEquals(68, polled.y());
        assertEquals(-12, polled.z());
    }

    @Test
    void tracksAndClearsCooldowns() {
        RtpSpotCache cache = new RtpSpotCache();
        UUID player = UUID.randomUUID();

        assertEquals(0L, cache.remainingCooldownSeconds(player, 30L, 10_000L));
        cache.markCooldown(player, 10_000L);
        assertEquals(30L, cache.remainingCooldownSeconds(player, 30L, 10_000L));
        assertEquals(15L, cache.remainingCooldownSeconds(player, 30L, 25_000L));
        assertEquals(0L, cache.remainingCooldownSeconds(player, 30L, 40_000L));

        cache.markCooldown(player, 50_000L);
        cache.clear();
        assertEquals(0L, cache.remainingCooldownSeconds(player, 30L, 50_000L));
    }
}
