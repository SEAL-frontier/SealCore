package sealmc.swe3tie.sealcore.modules.spawner;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.storage.StorageService;
import sealmc.swe3tie.sealcore.core.storage.WriteChain;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * In-memory cached, SQL-backed storage for placed SealCore spawner blocks.
 */
public final class SpawnerStore {

    private final StorageService storage;
    private final Logger logger;
    private final Object indexLock = new Object();
    private final Map<SpawnerPos, SpawnerData> byPos = new ConcurrentHashMap<>();
    private final Map<UUID, Map<Long, Set<SpawnerPos>>> byWorldChunk = new ConcurrentHashMap<>();
    private final WriteChain writeChain;

    public SpawnerStore(@NotNull StorageService storage, @NotNull Logger logger) {
        this.storage = storage;
        this.logger = logger;
        this.writeChain = new WriteChain(logger, "Spawner");
    }

    public static void migrate(@NotNull StorageService storage) throws SQLException {
        storage.migrate("spawner", List.of(
            new StorageService.Migration(1, (connection, stSvc) -> {
                String table = stSvc.table("spawner_blocks");
                boolean mysql = stSvc.dialect() == StorageService.Dialect.MYSQL;
                String blobType = mysql ? "MEDIUMBLOB NOT NULL" : "BLOB NOT NULL";
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " ("
                        + "world_uuid VARCHAR(36) NOT NULL, "
                        + "x INT NOT NULL, "
                        + "y INT NOT NULL, "
                        + "z INT NOT NULL, "
                        + "type VARCHAR(32) NOT NULL, "
                        + "stack_count INT NOT NULL, "
                        + "items_blob " + blobType + ", "
                        + "PRIMARY KEY (world_uuid, x, y, z))");
                }
            })
        ));
    }

    public void loadAllSync() {
        try {
            List<SpawnerData> loaded = this.storage.query(this::queryAll).join();
            synchronized (this.indexLock) {
                this.byPos.clear();
                this.byWorldChunk.clear();
                for (SpawnerData data : loaded) {
                    this.byPos.put(data.pos(), data);
                    this.indexAdd(data.pos());
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load spawners from storage", e);
        }
    }

    public void clearCache() {
        synchronized (this.indexLock) {
            this.byPos.clear();
            this.byWorldChunk.clear();
        }
    }

    @Nullable
    public SpawnerData get(@NotNull SpawnerPos pos) {
        return this.byPos.get(pos);
    }

    @NotNull
    public List<SpawnerData> all() {
        return List.copyOf(this.byPos.values());
    }

    @NotNull
    public Map<UUID, Map<Long, List<SpawnerPos>>> snapshotByWorldChunk() {
        synchronized (this.indexLock) {
            Map<UUID, Map<Long, List<SpawnerPos>>> out = new java.util.HashMap<>();
            for (Map.Entry<UUID, Map<Long, Set<SpawnerPos>>> worldEntry : this.byWorldChunk.entrySet()) {
                Map<Long, List<SpawnerPos>> chunks = new java.util.HashMap<>();
                for (Map.Entry<Long, Set<SpawnerPos>> chunkEntry : worldEntry.getValue().entrySet()) {
                    if (!chunkEntry.getValue().isEmpty()) {
                        chunks.put(chunkEntry.getKey(), List.copyOf(chunkEntry.getValue()));
                    }
                }
                if (!chunks.isEmpty()) {
                    out.put(worldEntry.getKey(), chunks);
                }
            }
            return out;
        }
    }

    public void putAndSave(@NotNull SpawnerData data) {
        synchronized (this.indexLock) {
            this.byPos.put(data.pos(), data);
            this.indexAdd(data.pos());
        }
        this.saveAsync(data);
    }

    public void saveAsync(@NotNull SpawnerData data) {
        SpawnerPos pos = data.pos();
        String typeId = data.type().id();
        int stack = data.stackCount();
        byte[] blob = data.encodePages();
        data.markClean();

        this.enqueueWrite(conn -> this.upsert(conn, pos, typeId, stack, blob));
    }

    public void saveAllDirtyAsync() {
        List<PendingSave> dirty = new ArrayList<>();
        for (SpawnerData data : this.byPos.values()) {
            if (data.isDirty()) {
                dirty.add(new PendingSave(data.pos(), data.type().id(), data.stackCount(), data.encodePages()));
                data.markClean();
            }
        }
        if (dirty.isEmpty()) return;
        this.enqueueWrite(conn -> {
            String sql = upsertSql(this.storage.dialect(), this.storage.table("spawner_blocks"));
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (PendingSave save : dirty) {
                    ps.setString(1, save.pos.worldId().toString());
                    ps.setInt(2, save.pos.x());
                    ps.setInt(3, save.pos.y());
                    ps.setInt(4, save.pos.z());
                    ps.setString(5, save.typeId);
                    ps.setInt(6, save.stackCount);
                    ps.setBytes(7, save.blob);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }

    @Nullable
    public SpawnerData removeAndDelete(@NotNull SpawnerPos pos) {
        SpawnerData removed;
        synchronized (this.indexLock) {
            removed = this.byPos.remove(pos);
            this.indexRemove(pos);
        }
        if (removed != null) {
            this.enqueueWrite(conn -> {
                String sql = "DELETE FROM " + this.storage.table("spawner_blocks")
                    + " WHERE world_uuid = ? AND x = ? AND y = ? AND z = ?";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, pos.worldId().toString());
                    ps.setInt(2, pos.x());
                    ps.setInt(3, pos.y());
                    ps.setInt(4, pos.z());
                    ps.executeUpdate();
                }
            });
        }
        return removed;
    }

    public void flushAllSync(long timeoutSeconds) {
        this.saveAllDirtyAsync();
        long timeoutMillis = TimeUnit.SECONDS.toMillis(Math.max(1L, timeoutSeconds));
        if (!this.writeChain.drain(timeoutMillis)) {
            this.logger.warning("Timed out flushing spawner storage writes after " + timeoutSeconds + "s");
        }
    }

    private void indexAdd(@NotNull SpawnerPos pos) {
        this.byWorldChunk
            .computeIfAbsent(pos.worldId(), ignored -> new ConcurrentHashMap<>())
            .computeIfAbsent(pos.chunkKey(), ignored -> ConcurrentHashMap.newKeySet())
            .add(pos);
    }

    private void indexRemove(@NotNull SpawnerPos pos) {
        Map<Long, Set<SpawnerPos>> chunks = this.byWorldChunk.get(pos.worldId());
        if (chunks == null) return;
        Set<SpawnerPos> set = chunks.get(pos.chunkKey());
        if (set == null) return;
        set.remove(pos);
        if (set.isEmpty()) {
            chunks.remove(pos.chunkKey());
        }
        if (chunks.isEmpty()) {
            this.byWorldChunk.remove(pos.worldId());
        }
    }

    private List<SpawnerData> queryAll(@NotNull Connection conn) throws SQLException {
        String sql = "SELECT world_uuid, x, y, z, type, stack_count, items_blob FROM "
            + this.storage.table("spawner_blocks");
        List<SpawnerData> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID worldId;
                try {
                    worldId = UUID.fromString(rs.getString(1));
                } catch (IllegalArgumentException ignored) {
                    continue;
                }
                SpawnerType type = SpawnerType.fromId(rs.getString(5));
                if (type == null) continue;
                SpawnerPos pos = new SpawnerPos(worldId, rs.getInt(2), rs.getInt(3), rs.getInt(4));
                int stackCount = Math.max(1, rs.getInt(6));
                byte[] blob = rs.getBytes(7);
                out.add(new SpawnerData(pos, type, stackCount, SpawnerStorageCodec.decode(blob)));
            }
        }
        return out;
    }

    private void upsert(
        @NotNull Connection conn,
        @NotNull SpawnerPos pos,
        @NotNull String typeId,
        int stackCount,
        @NotNull byte[] blob
    ) throws SQLException {
        String sql = upsertSql(this.storage.dialect(), this.storage.table("spawner_blocks"));
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, pos.worldId().toString());
            ps.setInt(2, pos.x());
            ps.setInt(3, pos.y());
            ps.setInt(4, pos.z());
            ps.setString(5, typeId);
            ps.setInt(6, stackCount);
            ps.setBytes(7, blob);
            ps.executeUpdate();
        }
    }

    private static String upsertSql(@NotNull StorageService.Dialect dialect, @NotNull String table) {
        if (dialect == StorageService.Dialect.MYSQL) {
            return "INSERT INTO " + table + " (world_uuid, x, y, z, type, stack_count, items_blob) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE type = VALUES(type), stack_count = VALUES(stack_count), items_blob = VALUES(items_blob)";
        }
        return "INSERT INTO " + table + " (world_uuid, x, y, z, type, stack_count, items_blob) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?) "
            + "ON CONFLICT(world_uuid, x, y, z) DO UPDATE SET "
            + "type = excluded.type, stack_count = excluded.stack_count, items_blob = excluded.items_blob";
    }

    private CompletableFuture<Void> enqueueWrite(@NotNull StorageService.SqlConsumer<Connection> task) {
        return this.writeChain.enqueue(() -> this.storage.execute(task));
    }

    private record PendingSave(@NotNull SpawnerPos pos, @NotNull String typeId, int stackCount, @NotNull byte[] blob) {
    }
}
