package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory store for active TPA requests and per-sender request cooldowns.
 * <p>
 * Rules:
 * <ul>
 *     <li>Multiple incoming requests are allowed per receiver.</li>
 *     <li>At most one active outgoing request exists per {@code (senderId, receiverId)} pair;
 *     re-sending refreshes it.</li>
 * </ul>
 */
public final class TpaRequestStore {

    public record TpaRequest(
        @NotNull UUID senderId,
        @NotNull String senderName,
        @NotNull UUID receiverId,
        @NotNull String receiverName,
        @NotNull TpaType type,
        long createdAtMs,
        long expiresAtMs
    ) {
        public boolean isExpired(long nowMs) {
            return nowMs >= this.expiresAtMs;
        }
    }

    private record PairKey(@NotNull UUID senderId, @NotNull UUID receiverId) {
    }

    private final Map<PairKey, TpaRequest> requests = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public synchronized void put(@NotNull TpaRequest request) {
        this.requests.put(new PairKey(request.senderId(), request.receiverId()), request);
    }

    @Nullable
    public synchronized TpaRequest latestIncoming(@NotNull UUID receiverId, long nowMs) {
        TpaRequest latest = null;
        Iterator<Map.Entry<PairKey, TpaRequest>> it = this.requests.entrySet().iterator();
        while (it.hasNext()) {
            TpaRequest req = it.next().getValue();
            if (!req.receiverId().equals(receiverId)) continue;
            if (req.isExpired(nowMs)) {
                it.remove();
                continue;
            }
            if (latest == null || req.createdAtMs() >= latest.createdAtMs()) {
                latest = req;
            }
        }
        return latest;
    }

    @Nullable
    public synchronized TpaRequest incomingFrom(@NotNull UUID receiverId, @NotNull String senderName, long nowMs) {
        Iterator<Map.Entry<PairKey, TpaRequest>> it = this.requests.entrySet().iterator();
        while (it.hasNext()) {
            TpaRequest req = it.next().getValue();
            if (!req.receiverId().equals(receiverId)) continue;
            if (req.isExpired(nowMs)) {
                it.remove();
                continue;
            }
            if (req.senderName().equalsIgnoreCase(senderName)) {
                return req;
            }
        }
        return null;
    }

    @Nullable
    public synchronized TpaRequest incomingFrom(@NotNull UUID receiverId, @NotNull UUID senderId, long nowMs) {
        PairKey key = new PairKey(senderId, receiverId);
        TpaRequest req = this.requests.get(key);
        if (req == null) return null;
        if (req.isExpired(nowMs)) {
            this.requests.remove(key);
            return null;
        }
        return req;
    }

    @NotNull
    public synchronized List<String> incomingSenders(@NotNull UUID receiverId, long nowMs) {
        List<String> names = new ArrayList<>();
        Iterator<Map.Entry<PairKey, TpaRequest>> it = this.requests.entrySet().iterator();
        while (it.hasNext()) {
            TpaRequest req = it.next().getValue();
            if (!req.receiverId().equals(receiverId)) continue;
            if (req.isExpired(nowMs)) {
                it.remove();
                continue;
            }
            names.add(req.senderName());
        }
        return names;
    }

    @Nullable
    public synchronized TpaRequest latestOutgoing(@NotNull UUID senderId, long nowMs) {
        TpaRequest latest = null;
        Iterator<Map.Entry<PairKey, TpaRequest>> it = this.requests.entrySet().iterator();
        while (it.hasNext()) {
            TpaRequest req = it.next().getValue();
            if (!req.senderId().equals(senderId)) continue;
            if (req.isExpired(nowMs)) {
                it.remove();
                continue;
            }
            if (latest == null || req.createdAtMs() >= latest.createdAtMs()) {
                latest = req;
            }
        }
        return latest;
    }

    @Nullable
    public synchronized TpaRequest outgoingTo(@NotNull UUID senderId, @NotNull String receiverName, long nowMs) {
        Iterator<Map.Entry<PairKey, TpaRequest>> it = this.requests.entrySet().iterator();
        while (it.hasNext()) {
            TpaRequest req = it.next().getValue();
            if (!req.senderId().equals(senderId)) continue;
            if (req.isExpired(nowMs)) {
                it.remove();
                continue;
            }
            if (req.receiverName().equalsIgnoreCase(receiverName)) {
                return req;
            }
        }
        return null;
    }

    @NotNull
    public synchronized List<String> outgoingTargets(@NotNull UUID senderId, long nowMs) {
        List<String> names = new ArrayList<>();
        Iterator<Map.Entry<PairKey, TpaRequest>> it = this.requests.entrySet().iterator();
        while (it.hasNext()) {
            TpaRequest req = it.next().getValue();
            if (!req.senderId().equals(senderId)) continue;
            if (req.isExpired(nowMs)) {
                it.remove();
                continue;
            }
            names.add(req.receiverName());
        }
        return names;
    }

    @Nullable
    public synchronized TpaRequest remove(@NotNull UUID senderId, @NotNull UUID receiverId) {
        return this.requests.remove(new PairKey(senderId, receiverId));
    }

    public synchronized void removeAllForPlayer(@NotNull UUID playerId) {
        this.requests.entrySet().removeIf(e ->
            e.getKey().senderId().equals(playerId) || e.getKey().receiverId().equals(playerId)
        );
    }

    public synchronized void purgeExpired(long nowMs) {
        this.requests.entrySet().removeIf(e -> e.getValue().isExpired(nowMs));
    }

    public long remainingCooldownSeconds(@NotNull UUID senderId, long cooldownSeconds, long nowMs) {
        if (cooldownSeconds <= 0L) return 0L;
        Long lastSent = this.cooldowns.get(senderId);
        if (lastSent == null) return 0L;
        long elapsedMs = nowMs - lastSent;
        long totalMs = cooldownSeconds * 1000L;
        if (elapsedMs >= totalMs) {
            this.cooldowns.remove(senderId, lastSent);
            return 0L;
        }
        return (totalMs - elapsedMs + 999L) / 1000L;
    }

    public void markCooldown(@NotNull UUID senderId, long nowMs) {
        this.cooldowns.put(senderId, nowMs);
    }

    public void purgeExpiredCooldowns(long cooldownSeconds, long nowMs) {
        if (cooldownSeconds <= 0L) {
            this.cooldowns.clear();
            return;
        }
        long totalMs = cooldownSeconds * 1000L;
        this.cooldowns.entrySet().removeIf(entry -> nowMs - entry.getValue() >= totalMs);
    }

    public synchronized void clear() {
        this.requests.clear();
        this.cooldowns.clear();
    }
}
