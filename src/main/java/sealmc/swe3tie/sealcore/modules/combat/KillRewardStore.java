package sealmc.swe3tie.sealcore.modules.combat;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.storage.StorageService;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Persistent store tracking per-pair kill reward cooldowns. */
public final class KillRewardStore {

    public record Key(@NotNull UUID killer, @NotNull UUID victim) {
    }

    public record ReservationResult(boolean eligible, long previousLastRewardAt) {
    }

    private final StorageService storage;
    private final ConcurrentMap<Key, Long> cache = new ConcurrentHashMap<>();
    private final ConcurrentMap<Key, CompletableFuture<Void>> writes = new ConcurrentHashMap<>();

    public KillRewardStore(@NotNull StorageService storage) {
        this.storage = storage;
    }

    @NotNull
    public CompletableFuture<Boolean> isEligible(@NotNull UUID killer, @NotNull UUID victim, long cooldownMs) {
        return this.isEligible(killer, victim, cooldownMs, System.currentTimeMillis());
    }

    @NotNull
    public CompletableFuture<Boolean> isEligible(@NotNull UUID killer, @NotNull UUID victim, long cooldownMs, long nowMillis) {
        Key key = new Key(killer, victim);
        CompletableFuture<Void> previous = this.writes.getOrDefault(key, CompletableFuture.completedFuture(null));
        return previous.handle((ignored, error) -> null).thenCompose(ignored ->
            this.loadLastRewardAt(key).thenApply(lastRewardAt -> (nowMillis - lastRewardAt) >= cooldownMs)
        );
    }

    /**
     * Atomically checks cooldown eligibility and reserves the reward timestamp for this pair
     * so concurrent kills cannot pass eligibility before the first deposit completes.
     */
    @NotNull
    public CompletableFuture<ReservationResult> tryReserveReward(@NotNull UUID killer, @NotNull UUID victim,
                                                                 long cooldownMs, long nowMillis) {
        Key key = new Key(killer, victim);
        CompletableFuture<ReservationResult> result = new CompletableFuture<>();
        this.writes.compute(key, (k, previous) -> {
            CompletableFuture<Void> prev = previous != null ? previous : CompletableFuture.completedFuture(null);
            CompletableFuture<Void> next = prev.handle((ignored, error) -> null)
                .thenCompose(ignored -> this.loadLastRewardAt(k))
                .thenCompose(lastRewardAt -> {
                    if ((nowMillis - lastRewardAt) < cooldownMs) {
                        result.complete(new ReservationResult(false, lastRewardAt));
                        return CompletableFuture.completedFuture(null);
                    }
                    this.cache.put(k, nowMillis);
                    return this.storage.execute(connection -> upsert(connection, killer, victim, nowMillis))
                        .whenComplete((v, err) -> {
                            if (err != null) {
                                this.cache.put(k, lastRewardAt);
                                result.completeExceptionally(err);
                            } else {
                                result.complete(new ReservationResult(true, lastRewardAt));
                            }
                        });
                })
                .exceptionally(err -> {
                    if (!result.isDone()) result.completeExceptionally(err);
                    return null;
                });
            next.whenComplete((ignored, error) -> this.writes.remove(k, next));
            return next;
        });
        return result;
    }

    @NotNull
    public CompletableFuture<Void> rollbackReservation(@NotNull UUID killer, @NotNull UUID victim,
                                                       long reservedAt, long previousLastRewardAt) {
        Key key = new Key(killer, victim);
        CompletableFuture<Void> result = new CompletableFuture<>();
        this.writes.compute(key, (k, previous) -> {
            CompletableFuture<Void> prev = previous != null ? previous : CompletableFuture.completedFuture(null);
            CompletableFuture<Void> next = prev.handle((ignored, error) -> null).thenCompose(ignored -> {
                if (!this.cache.replace(k, reservedAt, previousLastRewardAt) && this.cache.get(k) != null) {
                    result.complete(null);
                    return CompletableFuture.completedFuture(null);
                }
                this.cache.put(k, previousLastRewardAt);
                return this.storage.execute(connection -> upsert(connection, killer, victim, previousLastRewardAt))
                    .whenComplete((v, err) -> {
                        if (err != null) result.completeExceptionally(err);
                        else result.complete(null);
                    });
            });
            next.whenComplete((ignored, error) -> this.writes.remove(k, next));
            return next;
        });
        return result;
    }

    @NotNull
    public CompletableFuture<Void> markRewarded(@NotNull UUID killer, @NotNull UUID victim, long nowMillis) {
        Key key = new Key(killer, victim);
        CompletableFuture<Void> result = new CompletableFuture<>();
        this.writes.compute(key, (k, previous) -> {
            CompletableFuture<Void> prev = previous != null ? previous : CompletableFuture.completedFuture(null);
            CompletableFuture<Void> next = prev.handle((ignored, error) -> null).thenCompose(ignored -> {
                this.cache.put(k, nowMillis);
                return this.storage.execute(connection -> upsert(connection, killer, victim, nowMillis))
                    .whenComplete((v, err) -> {
                        if (err != null) result.completeExceptionally(err);
                        else result.complete(null);
                    });
            });
            next.whenComplete((ignored, error) -> this.writes.remove(k, next));
            return next;
        });
        return result;
    }

    public void evict(@NotNull UUID playerId) {
        this.cache.keySet().removeIf(key -> key.killer().equals(playerId) || key.victim().equals(playerId));
    }

    public void clear() {
        this.cache.clear();
        this.writes.clear();
    }

    private CompletableFuture<Long> loadLastRewardAt(@NotNull Key key) {
        Long cached = this.cache.get(key);
        if (cached != null) {
            return CompletableFuture.completedFuture(cached);
        }
        return this.storage.query(connection -> {
            String sql = "SELECT last_reward_at FROM " + this.storage.table("combat_kill_cooldown")
                + " WHERE killer_uuid = ? AND victim_uuid = ?";
            long lastRewardAt = 0L;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, key.killer().toString());
                ps.setString(2, key.victim().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        lastRewardAt = rs.getLong("last_reward_at");
                    }
                }
            }
            this.cache.putIfAbsent(key, lastRewardAt);
            return this.cache.getOrDefault(key, lastRewardAt);
        });
    }

    private void upsert(java.sql.Connection connection, UUID killer, UUID victim, long nowMillis) throws SQLException {
        String table = this.storage.table("combat_kill_cooldown");
        String sql;
        if (this.storage.dialect() == StorageService.Dialect.MYSQL) {
            sql = "INSERT INTO " + table + " (killer_uuid, victim_uuid, last_reward_at) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE last_reward_at = VALUES(last_reward_at)";
        } else {
            sql = "INSERT INTO " + table + " (killer_uuid, victim_uuid, last_reward_at) VALUES (?, ?, ?) "
                + "ON CONFLICT(killer_uuid, victim_uuid) DO UPDATE SET last_reward_at = excluded.last_reward_at";
        }
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, killer.toString());
            ps.setString(2, victim.toString());
            ps.setLong(3, nowMillis);
            ps.executeUpdate();
        }
    }
}
