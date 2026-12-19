package sealmc.swe3tie.sealcore.modules.rtp;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.Predicate;

/**
 * Thread-safe per-dimension safe-spot cache and player RTP cooldown tracker.
 */
public final class RtpSpotCache {

    public record CachedSpot(@NotNull String worldName, int x, int y, int z, long cachedAtMs) {
    }

    private final Map<RtpDimension, ConcurrentLinkedDeque<CachedSpot>> spots = new EnumMap<>(RtpDimension.class);
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public RtpSpotCache() {
        for (RtpDimension dim : RtpDimension.values()) {
            this.spots.put(dim, new ConcurrentLinkedDeque<>());
        }
    }

    public boolean offer(@NotNull RtpDimension dim, @NotNull CachedSpot spot, int maxSize) {
        if (maxSize <= 0) return false;
        ConcurrentLinkedDeque<CachedSpot> deque = this.spots.get(dim);
        if (deque == null || deque.size() >= maxSize) return false;
        deque.offerLast(spot);
        return true;
    }

    @Nullable
    public CachedSpot pollValid(@NotNull RtpDimension dim, @NotNull String expectedWorldName,
                                @NotNull Predicate<CachedSpot> borderCheck, long ttlMs, long nowMs) {
        ConcurrentLinkedDeque<CachedSpot> deque = this.spots.get(dim);
        if (deque == null) return null;

        CachedSpot spot;
        while ((spot = deque.pollFirst()) != null) {
            if (!spot.worldName().equals(expectedWorldName)) continue;
            if (ttlMs > 0L && nowMs - spot.cachedAtMs() > ttlMs) continue;
            if (!borderCheck.test(spot)) continue;
            return spot;
        }
        return null;
    }

    public int size(@NotNull RtpDimension dim) {
        ConcurrentLinkedDeque<CachedSpot> deque = this.spots.get(dim);
        return deque == null ? 0 : deque.size();
    }

    public void clearSpots() {
        for (ConcurrentLinkedDeque<CachedSpot> deque : this.spots.values()) {
            deque.clear();
        }
    }

    public long remainingCooldownSeconds(@NotNull UUID playerId, long cooldownSeconds, long nowMs) {
        if (cooldownSeconds <= 0L) return 0L;
        Long lastUsed = this.cooldowns.get(playerId);
        if (lastUsed == null) return 0L;
        long elapsedMs = nowMs - lastUsed;
        long totalMs = cooldownSeconds * 1000L;
        if (elapsedMs >= totalMs) {
            this.cooldowns.remove(playerId, lastUsed);
            return 0L;
        }
        return (totalMs - elapsedMs + 999L) / 1000L;
    }

    public void markCooldown(@NotNull UUID playerId, long nowMs) {
        this.cooldowns.put(playerId, nowMs);
    }

    public void purgeExpiredCooldowns(long cooldownSeconds, long nowMs) {
        if (cooldownSeconds <= 0L) {
            this.cooldowns.clear();
            return;
        }
        long totalMs = cooldownSeconds * 1000L;
        this.cooldowns.entrySet().removeIf(entry -> nowMs - entry.getValue() >= totalMs);
    }

    public void clear() {
        this.clearSpots();
        this.cooldowns.clear();
    }
}
