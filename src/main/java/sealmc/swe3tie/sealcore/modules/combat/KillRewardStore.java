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
        return previous.handle((ignored, error) -> null).thenCompose(ignored -> {
            Long cached = this.cache.get(key);
            if (cached != null) {
                return CompletableFuture.completedFuture((nowMillis - cached) >= cooldownMs);
            }
            return this.storage.query(connection -> {
                String sql = "SELECT last_reward_at FROM " + this.storage.table("combat_kill_cooldown")
                    + " WHERE killer_uuid = ? AND victim_uuid = ?";
                long lastRewardAt = 0L;
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    ps.setString(1, killer.toString());
                    ps.setString(2, victim.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            lastRewardAt = rs.getLong("last_reward_at");
                        }
                    }
                }
                this.cache.put(key, lastRewardAt);
                return (nowMillis - lastRewardAt) >= cooldownMs;
            });
        });
    }

    @NotNull
    public CompletableFuture<Void> markRewarded(@NotNull UUID killer, @NotNull UUID victim, long nowMillis) {
        Key key = new Key(killer, victim);
        this.cache.put(key, nowMillis);

        CompletableFuture<Void> previous = this.writes.getOrDefault(key, CompletableFuture.completedFuture(null));
        CompletableFuture<Void> next = previous.handle((ignored, error) -> null).thenCompose(ignored ->
            this.storage.execute(connection -> upsert(connection, killer, victim, nowMillis))
        );
        this.writes.put(key, next);
        next.whenComplete((ignored, error) -> this.writes.remove(key, next));
        return next;
    }

    public void clear() {
        this.cache.clear();
        this.writes.clear();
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
