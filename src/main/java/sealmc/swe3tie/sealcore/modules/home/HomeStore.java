package sealmc.swe3tie.sealcore.modules.home;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.storage.StorageService;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Persistent SQL store and in-memory cache for player homes.
 */
public final class HomeStore {

    private final StorageService storage;
    private final ConcurrentMap<UUID, ConcurrentMap<Integer, HomeEntry>> cache = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, CompletableFuture<Void>> writes = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, AtomicLong> generations = new ConcurrentHashMap<>();

    public HomeStore(@NotNull StorageService storage) {
        this.storage = storage;
    }

    private AtomicLong generationOf(@NotNull UUID playerId) {
        return this.generations.computeIfAbsent(playerId, ignored -> new AtomicLong());
    }

    public static void migrate(@NotNull StorageService storage) throws SQLException {
        storage.migrate("home", List.of(
            new StorageService.Migration(1, (connection, stSvc) -> {
                String table = stSvc.table("homes");
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " ("
                        + "player_uuid VARCHAR(36) NOT NULL, "
                        + "slot INT NOT NULL, "
                        + "name VARCHAR(32), "
                        + "world VARCHAR(128) NOT NULL, "
                        + "x DOUBLE NOT NULL, "
                        + "y DOUBLE NOT NULL, "
                        + "z DOUBLE NOT NULL, "
                        + "yaw FLOAT NOT NULL, "
                        + "pitch FLOAT NOT NULL, "
                        + "updated_at BIGINT NOT NULL, "
                        + "PRIMARY KEY (player_uuid, slot))");
                }
            })
        ));
    }

    @NotNull
    public CompletableFuture<Map<Integer, HomeEntry>> loadPlayer(@NotNull UUID playerId) {
        long gen = this.generationOf(playerId).get();
        CompletableFuture<Void> pending = this.writes.getOrDefault(playerId, CompletableFuture.completedFuture(null));
        return pending.handle((ignored, err) -> null).thenCompose(ignored ->
            this.storage.query(connection -> this.queryPlayerHomes(connection, playerId))
        ).thenApply(loaded -> {
            if (this.generationOf(playerId).get() == gen) {
                ConcurrentMap<Integer, HomeEntry> map = new ConcurrentHashMap<>(loaded);
                this.cache.put(playerId, map);
                return Collections.unmodifiableMap(new TreeMap<>(map));
            }
            ConcurrentMap<Integer, HomeEntry> current = this.cache.get(playerId);
            return current == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(current));
        });
    }

    @NotNull
    public CompletableFuture<Map<Integer, HomeEntry>> ensureLoaded(@NotNull UUID playerId) {
        ConcurrentMap<Integer, HomeEntry> existing = this.cache.get(playerId);
        if (existing != null) {
            return CompletableFuture.completedFuture(Collections.unmodifiableMap(new TreeMap<>(existing)));
        }
        return this.loadPlayer(playerId);
    }

    @NotNull
    public Map<Integer, HomeEntry> cachedHomes(@NotNull UUID playerId) {
        ConcurrentMap<Integer, HomeEntry> existing = this.cache.get(playerId);
        if (existing == null || existing.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new TreeMap<>(existing));
    }

    @Nullable
    public HomeEntry getSlot(@NotNull UUID playerId, int slot) {
        ConcurrentMap<Integer, HomeEntry> existing = this.cache.get(playerId);
        return existing == null ? null : existing.get(slot);
    }

    public boolean isLoaded(@NotNull UUID playerId) {
        return this.cache.containsKey(playerId);
    }

    public void evict(@NotNull UUID playerId) {
        this.generationOf(playerId).incrementAndGet();
        this.cache.remove(playerId);
    }

    public void clearCache() {
        this.generations.values().forEach(AtomicLong::incrementAndGet);
        this.cache.clear();
    }

    @NotNull
    public CompletableFuture<Void> save(@NotNull HomeEntry entry) {
        this.generationOf(entry.playerId()).incrementAndGet();
        ConcurrentMap<Integer, HomeEntry> map = this.cache.computeIfAbsent(entry.playerId(), ignored -> new ConcurrentHashMap<>());
        map.put(entry.slot(), entry);

        CompletableFuture<Void> result = new CompletableFuture<>();
        this.writes.compute(entry.playerId(), (id, prev) -> {
            CompletableFuture<Void> previous = prev != null ? prev : CompletableFuture.completedFuture(null);
            CompletableFuture<Void> next = previous.handle((ignored, err) -> null)
                .thenCompose(ignored -> this.storage.execute(connection -> this.upsertEntry(connection, entry)))
                .whenComplete((v, err) -> {
                    if (err != null) {
                        result.completeExceptionally(err);
                    } else {
                        result.complete(null);
                    }
                });
            next.whenComplete((ignored, err) -> this.writes.remove(id, next));
            return next;
        });
        return result;
    }

    @NotNull
    public CompletableFuture<Void> delete(@NotNull UUID playerId, int slot) {
        this.generationOf(playerId).incrementAndGet();
        ConcurrentMap<Integer, HomeEntry> map = this.cache.get(playerId);
        if (map != null) {
            map.remove(slot);
        }

        CompletableFuture<Void> result = new CompletableFuture<>();
        this.writes.compute(playerId, (id, prev) -> {
            CompletableFuture<Void> previous = prev != null ? prev : CompletableFuture.completedFuture(null);
            CompletableFuture<Void> next = previous.handle((ignored, err) -> null)
                .thenCompose(ignored -> this.storage.execute(connection -> this.deleteEntry(connection, playerId, slot)))
                .whenComplete((v, err) -> {
                    if (err != null) {
                        result.completeExceptionally(err);
                    } else {
                        result.complete(null);
                    }
                });
            next.whenComplete((ignored, err) -> this.writes.remove(id, next));
            return next;
        });
        return result;
    }

    /**
     * Resolves a home by custom name (case-insensitive) or 1-based slot number ({@code 1..10}).
     */
    @Nullable
    public static HomeEntry resolveByQuery(@NotNull Map<Integer, HomeEntry> homes, @NotNull String query) {
        String trimmed = query.trim();
        if (trimmed.isEmpty()) return null;

        for (HomeEntry entry : homes.values()) {
            String custom = entry.name();
            if (custom != null && custom.equalsIgnoreCase(trimmed)) {
                return entry;
            }
        }
        try {
            int slot = Integer.parseInt(trimmed);
            if (slot >= 1 && slot <= HomeConfig.MAX_SLOTS_CAP) {
                return homes.get(slot);
            }
        } catch (NumberFormatException ignored) {
            // Not a numeric slot query.
        }
        return null;
    }

    /**
     * Returns the lowest unlocked slot {@code 1..limit} with no saved home, or {@code -1} if full.
     */
    public static int firstAvailableSlot(@NotNull Map<Integer, HomeEntry> homes, int limit) {
        for (int slot = 1; slot <= limit; slot++) {
            if (!homes.containsKey(slot)) {
                return slot;
            }
        }
        return -1;
    }

    @NotNull
    private Map<Integer, HomeEntry> queryPlayerHomes(@NotNull Connection connection, @NotNull UUID playerId) throws SQLException {
        String sql = "SELECT slot, name, world, x, y, z, yaw, pitch, updated_at FROM "
            + this.storage.table("homes") + " WHERE player_uuid = ? ORDER BY slot ASC";
        Map<Integer, HomeEntry> out = new LinkedHashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, playerId.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int slot = rs.getInt("slot");
                    String name = rs.getString("name");
                    String world = rs.getString("world");
                    double x = rs.getDouble("x");
                    double y = rs.getDouble("y");
                    double z = rs.getDouble("z");
                    float yaw = rs.getFloat("yaw");
                    float pitch = rs.getFloat("pitch");
                    long updatedAt = rs.getLong("updated_at");
                    out.put(slot, new HomeEntry(playerId, slot, name, world, x, y, z, yaw, pitch, updatedAt));
                }
            }
        }
        return out;
    }

    private void upsertEntry(@NotNull Connection connection, @NotNull HomeEntry entry) throws SQLException {
        String table = this.storage.table("homes");
        String sql = this.storage.dialect() == StorageService.Dialect.MYSQL
            ? "INSERT INTO " + table + " (player_uuid, slot, name, world, x, y, z, yaw, pitch, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE name = VALUES(name), world = VALUES(world), x = VALUES(x), "
                + "y = VALUES(y), z = VALUES(z), yaw = VALUES(yaw), pitch = VALUES(pitch), updated_at = VALUES(updated_at)"
            : "INSERT INTO " + table + " (player_uuid, slot, name, world, x, y, z, yaw, pitch, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(player_uuid, slot) DO UPDATE SET name = excluded.name, world = excluded.world, "
                + "x = excluded.x, y = excluded.y, z = excluded.z, yaw = excluded.yaw, pitch = excluded.pitch, "
                + "updated_at = excluded.updated_at";

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, entry.playerId().toString());
            ps.setInt(2, entry.slot());
            if (entry.name() != null) {
                ps.setString(3, entry.name());
            } else {
                ps.setNull(3, Types.VARCHAR);
            }
            ps.setString(4, entry.worldName());
            ps.setDouble(5, entry.x());
            ps.setDouble(6, entry.y());
            ps.setDouble(7, entry.z());
            ps.setFloat(8, entry.yaw());
            ps.setFloat(9, entry.pitch());
            ps.setLong(10, entry.updatedAt());
            ps.executeUpdate();
        }
    }

    private void deleteEntry(@NotNull Connection connection, @NotNull UUID playerId, int slot) throws SQLException {
        String sql = "DELETE FROM " + this.storage.table("homes") + " WHERE player_uuid = ? AND slot = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, playerId.toString());
            ps.setInt(2, slot);
            ps.executeUpdate();
        }
    }
}
