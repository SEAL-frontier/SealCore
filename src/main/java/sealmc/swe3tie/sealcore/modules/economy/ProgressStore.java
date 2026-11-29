package sealmc.swe3tie.sealcore.modules.economy;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.storage.StorageService;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Persistent, serialized per-player category sell progress. */
public final class ProgressStore {

    private final StorageService storage;
    private final ConcurrentMap<UUID, Map<SellCategory, Double>> cache = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, CompletableFuture<Void>> writes = new ConcurrentHashMap<>();

    public ProgressStore(@NotNull StorageService storage) {
        this.storage = storage;
    }

    @NotNull
    public CompletableFuture<Map<SellCategory, Double>> load(@NotNull UUID playerId) {
        Map<SellCategory, Double> existing = this.cache.get(playerId);
        if (existing != null) return CompletableFuture.completedFuture(existing);

        CompletableFuture<Void> previous = this.writes.getOrDefault(playerId, CompletableFuture.completedFuture(null));
        return previous.handle((ignored, error) -> null).thenCompose(ignored -> this.loadUnchained(playerId));
    }

    private CompletableFuture<Map<SellCategory, Double>> loadUnchained(@NotNull UUID playerId) {
        Map<SellCategory, Double> loaded = this.cache.get(playerId);
        if (loaded != null) return CompletableFuture.completedFuture(loaded);
        return this.storage.query(connection -> {
            EnumMap<SellCategory, Double> values = empty();
            String sql = "SELECT category, paid FROM " + this.storage.table("economy_sell_progress")
                + " WHERE player_uuid = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerId.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        SellCategory category = SellCategory.fromId(rs.getString("category"));
                        if (category != null) values.put(category, Math.max(0D, rs.getDouble("paid")));
                    }
                }
            }
            Map<SellCategory, Double> immutable = Map.copyOf(values);
            Map<SellCategory, Double> prior = this.cache.putIfAbsent(playerId, immutable);
            return prior != null ? prior : immutable;
        });
    }

    @NotNull
    public CompletableFuture<Map<SellCategory, Double>> add(@NotNull UUID playerId, @NotNull SellCategory category,
                                                              double amount) {
        if (!(amount > 0D) || !Double.isFinite(amount)) return this.load(playerId);
        CompletableFuture<Map<SellCategory, Double>> result = new CompletableFuture<>();
        this.writes.compute(playerId, (id, previous) -> {
            CompletableFuture<Void> prev = previous != null ? previous : CompletableFuture.completedFuture(null);
            CompletableFuture<Void> next = prev.handle((ignored, error) -> null)
                .thenCompose(ignored -> this.loadUnchained(playerId))
                .thenCompose(values -> {
                    double paid = values.getOrDefault(category, 0D) + amount;
                    EnumMap<SellCategory, Double> updated = new EnumMap<>(SellCategory.class);
                    updated.putAll(values);
                    updated.put(category, paid);
                    Map<SellCategory, Double> immutable = Map.copyOf(updated);
                    return this.storage.execute(connection -> upsert(connection, playerId, category, paid))
                        .whenComplete((v, err) -> {
                            if (err != null) {
                                result.completeExceptionally(err);
                            } else {
                                this.cache.put(playerId, immutable);
                                result.complete(immutable);
                            }
                        });
                })
                .exceptionally(err -> {
                    if (!result.isDone()) result.completeExceptionally(err);
                    return null;
                });
            next.whenComplete((ignored, error) -> this.writes.remove(id, next));
            return next;
        });
        return result;
    }

    public void evict(@NotNull UUID playerId) {
        this.cache.remove(playerId);
    }

    public void clear() {
        this.cache.clear();
        this.writes.clear();
    }

    private void upsert(java.sql.Connection connection, UUID playerId, SellCategory category, double paid)
        throws SQLException {
        String table = this.storage.table("economy_sell_progress");
        String sql;
        if (this.storage.dialect() == StorageService.Dialect.MYSQL) {
            sql = "INSERT INTO " + table + " (player_uuid, category, paid) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE paid = VALUES(paid)";
        } else {
            sql = "INSERT INTO " + table + " (player_uuid, category, paid) VALUES (?, ?, ?) "
                + "ON CONFLICT(player_uuid, category) DO UPDATE SET paid = excluded.paid";
        }
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, playerId.toString());
            ps.setString(2, category.id());
            ps.setDouble(3, paid);
            ps.executeUpdate();
        }
    }

    private static EnumMap<SellCategory, Double> empty() {
        EnumMap<SellCategory, Double> map = new EnumMap<>(SellCategory.class);
        for (SellCategory category : SellCategory.values()) map.put(category, 0D);
        return map;
    }
}
