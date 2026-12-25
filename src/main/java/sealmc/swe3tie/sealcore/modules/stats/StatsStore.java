package sealmc.swe3tie.sealcore.modules.stats;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.storage.StorageService;
import sealmc.swe3tie.sealcore.core.storage.WriteChain;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.PlayerStats;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * In-memory cached, SQL-backed storage for per-player stats ({@code kills}, {@code deaths},
 * {@code playtime_ticks}, {@code total_spent}, {@code total_sold}).
 */
public final class StatsStore {

    private final StorageService storage;
    private final Logger logger;
    private final Object writeLock = new Object();
    private final Map<UUID, PlayerStats> statsById = new ConcurrentHashMap<>();
    private final WriteChain writeChain;

    public StatsStore(@NotNull StorageService storage, @NotNull Logger logger) {
        this.storage = storage;
        this.logger = logger;
        this.writeChain = new WriteChain(logger, "Stats");
    }

    public static void migrate(@NotNull StorageService storage) throws SQLException {
        storage.migrate("stats", List.of(
            new StorageService.Migration(1, (connection, stSvc) -> {
                String table = stSvc.table("player_stats");
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " ("
                        + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "player_name VARCHAR(32) NOT NULL, "
                        + "kills BIGINT NOT NULL DEFAULT 0, "
                        + "deaths BIGINT NOT NULL DEFAULT 0, "
                        + "playtime_ticks BIGINT NOT NULL DEFAULT 0, "
                        + "total_spent DOUBLE NOT NULL DEFAULT 0, "
                        + "total_sold DOUBLE NOT NULL DEFAULT 0, "
                        + "updated_at BIGINT NOT NULL)");
                }
                backfillHistoricalTotals(connection, stSvc, table);
            })
        ));
    }

    private static void backfillHistoricalTotals(
        @NotNull Connection connection,
        @NotNull StorageService stSvc,
        @NotNull String statsTable
    ) throws SQLException {
        Map<UUID, String> names = new HashMap<>();
        Map<UUID, Double> spent = new HashMap<>();
        Map<UUID, Double> sold = new HashMap<>();

        String ahHistoryTable = stSvc.table("auction_history");
        if (tableExists(connection, ahHistoryTable)) {
            String sql = "SELECT buyer_uuid, MAX(buyer_name), SUM(price) FROM " + ahHistoryTable + " GROUP BY buyer_uuid";
            try (PreparedStatement ps = connection.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = parseUuid(rs.getString(1));
                    if (uuid == null) continue;
                    String name = rs.getString(2);
                    double total = rs.getDouble(3);
                    if (name != null && !name.isBlank()) {
                        names.put(uuid, truncateName(name));
                    }
                    if (Double.isFinite(total) && total > 0D) {
                        spent.merge(uuid, total, Double::sum);
                    }
                }
            }
        }

        String sellProgressTable = stSvc.table("economy_sell_progress");
        if (tableExists(connection, sellProgressTable)) {
            String sql = "SELECT player_uuid, SUM(paid) FROM " + sellProgressTable + " GROUP BY player_uuid";
            try (PreparedStatement ps = connection.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = parseUuid(rs.getString(1));
                    if (uuid == null) continue;
                    double total = rs.getDouble(2);
                    if (Double.isFinite(total) && total > 0D) {
                        sold.merge(uuid, total, Double::sum);
                    }
                }
            }
        }

        if (spent.isEmpty() && sold.isEmpty()) return;

        Map<UUID, Boolean> all = new HashMap<>();
        spent.keySet().forEach(id -> all.put(id, Boolean.TRUE));
        sold.keySet().forEach(id -> all.put(id, Boolean.TRUE));

        long now = System.currentTimeMillis();
        String upsertSql = upsertSql(stSvc.dialect(), statsTable);
        try (PreparedStatement ps = connection.prepareStatement(upsertSql)) {
            for (UUID uuid : all.keySet()) {
                String name = names.getOrDefault(uuid, uuid.toString().substring(0, 8));
                ps.setString(1, uuid.toString());
                ps.setString(2, name);
                ps.setLong(3, 0L);
                ps.setLong(4, 0L);
                ps.setLong(5, 0L);
                ps.setDouble(6, spent.getOrDefault(uuid, 0D));
                ps.setDouble(7, sold.getOrDefault(uuid, 0D));
                ps.setLong(8, now);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private static boolean tableExists(@NotNull Connection conn, @NotNull String tableName) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        try (ResultSet rs = meta.getTables(null, null, tableName, new String[]{"TABLE"})) {
            if (rs.next()) return true;
        }
        try (ResultSet rs = meta.getTables(null, null, tableName.toUpperCase(Locale.ROOT), new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    @Nullable
    private static UUID parseUuid(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @NotNull
    private static String truncateName(@NotNull String name) {
        return name.length() <= 32 ? name : name.substring(0, 32);
    }

    @NotNull
    private static String upsertSql(@NotNull StorageService.Dialect dialect, @NotNull String table) {
        if (dialect == StorageService.Dialect.MYSQL) {
            return "INSERT INTO " + table
                + " (player_uuid, player_name, kills, deaths, playtime_ticks, total_spent, total_sold, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
                + " ON DUPLICATE KEY UPDATE"
                + " player_name = VALUES(player_name),"
                + " kills = VALUES(kills),"
                + " deaths = VALUES(deaths),"
                + " playtime_ticks = VALUES(playtime_ticks),"
                + " total_spent = VALUES(total_spent),"
                + " total_sold = VALUES(total_sold),"
                + " updated_at = VALUES(updated_at)";
        }
        return "INSERT INTO " + table
            + " (player_uuid, player_name, kills, deaths, playtime_ticks, total_spent, total_sold, updated_at)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
            + " ON CONFLICT(player_uuid) DO UPDATE SET"
            + " player_name = excluded.player_name,"
            + " kills = excluded.kills,"
            + " deaths = excluded.deaths,"
            + " playtime_ticks = excluded.playtime_ticks,"
            + " total_spent = excluded.total_spent,"
            + " total_sold = excluded.total_sold,"
            + " updated_at = excluded.updated_at";
    }

    public void loadAllSync() {
        try {
            List<PlayerStats> loaded = this.storage.query(this::queryAll).join();
            synchronized (this.writeLock) {
                this.statsById.clear();
                for (PlayerStats entry : loaded) {
                    this.statsById.put(entry.uuid(), entry);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load player stats from storage", e);
        }
    }

    public void clearCache() {
        synchronized (this.writeLock) {
            this.statsById.clear();
        }
    }

    @NotNull
    public List<PlayerStats> all() {
        return List.copyOf(this.statsById.values());
    }

    @Nullable
    public PlayerStats get(@NotNull UUID uuid) {
        return this.statsById.get(uuid);
    }

    @NotNull
    public PlayerStats getOrEmpty(@NotNull UUID uuid, @NotNull String fallbackName) {
        PlayerStats existing = this.statsById.get(uuid);
        if (existing != null) return existing;
        return new PlayerStats(uuid, truncateName(fallbackName), 0L, 0L, 0L, 0D, 0D, 0L);
    }

    /** Updates vanilla-sourced stats (keeps max to never regress historical totals). */
    public void syncVanillaStats(@NotNull UUID uuid, @NotNull String name, long kills, long deaths, long playtimeTicks) {
        String safeName = truncateName(name);
        long safeKills = Math.max(0L, kills);
        long safeDeaths = Math.max(0L, deaths);
        long safePlaytime = Math.max(0L, playtimeTicks);
        long now = System.currentTimeMillis();

        PlayerStats next;
        boolean changed;
        synchronized (this.writeLock) {
            PlayerStats prev = this.statsById.get(uuid);
            if (prev == null) {
                next = new PlayerStats(uuid, safeName, safeKills, safeDeaths, safePlaytime, 0D, 0D, now);
                changed = true;
            } else {
                long mergedKills = Math.max(prev.kills(), safeKills);
                long mergedDeaths = Math.max(prev.deaths(), safeDeaths);
                long mergedPlaytime = Math.max(prev.playtimeTicks(), safePlaytime);
                changed = !prev.name().equals(safeName)
                    || prev.kills() != mergedKills
                    || prev.deaths() != mergedDeaths
                    || prev.playtimeTicks() != mergedPlaytime;
                next = new PlayerStats(uuid, safeName, mergedKills, mergedDeaths, mergedPlaytime,
                    prev.totalSpent(), prev.totalSold(), now);
            }
            if (changed) {
                this.statsById.put(uuid, next);
            }
        }
        if (changed) {
            this.enqueueUpsert(next);
        }
    }

    public void addSpent(@NotNull UUID uuid, @NotNull String name, double amount) {
        if (!Double.isFinite(amount) || amount <= 0D) return;
        String safeName = truncateName(name);
        long now = System.currentTimeMillis();
        PlayerStats next;
        synchronized (this.writeLock) {
            PlayerStats prev = this.statsById.get(uuid);
            if (prev == null) {
                next = new PlayerStats(uuid, safeName, 0L, 0L, 0L, amount, 0D, now);
            } else {
                double updatedSpent = prev.totalSpent() + amount;
                if (!Double.isFinite(updatedSpent)) return;
                String effectiveName = safeName.isBlank() ? prev.name() : safeName;
                next = new PlayerStats(uuid, effectiveName, prev.kills(), prev.deaths(), prev.playtimeTicks(),
                    updatedSpent, prev.totalSold(), now);
            }
            this.statsById.put(uuid, next);
        }
        this.enqueueUpsert(next);
    }

    public void addSold(@NotNull UUID uuid, @NotNull String name, double amount) {
        if (!Double.isFinite(amount) || amount <= 0D) return;
        String safeName = truncateName(name);
        long now = System.currentTimeMillis();
        PlayerStats next;
        synchronized (this.writeLock) {
            PlayerStats prev = this.statsById.get(uuid);
            if (prev == null) {
                next = new PlayerStats(uuid, safeName, 0L, 0L, 0L, 0D, amount, now);
            } else {
                double updatedSold = prev.totalSold() + amount;
                if (!Double.isFinite(updatedSold)) return;
                String effectiveName = safeName.isBlank() ? prev.name() : safeName;
                next = new PlayerStats(uuid, effectiveName, prev.kills(), prev.deaths(), prev.playtimeTicks(),
                    prev.totalSpent(), updatedSold, now);
            }
            this.statsById.put(uuid, next);
        }
        this.enqueueUpsert(next);
    }

    private List<PlayerStats> queryAll(@NotNull Connection conn) throws SQLException {
        String sql = "SELECT player_uuid, player_name, kills, deaths, playtime_ticks, total_spent, total_sold, updated_at FROM "
            + this.storage.table("player_stats");
        Map<UUID, PlayerStats> out = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID uuid = parseUuid(rs.getString(1));
                if (uuid == null) continue;
                String name = rs.getString(2);
                if (name == null || name.isBlank()) {
                    name = uuid.toString().substring(0, 8);
                }
                out.put(uuid, new PlayerStats(
                    uuid,
                    name,
                    Math.max(0L, rs.getLong(3)),
                    Math.max(0L, rs.getLong(4)),
                    Math.max(0L, rs.getLong(5)),
                    Math.max(0D, rs.getDouble(6)),
                    Math.max(0D, rs.getDouble(7)),
                    rs.getLong(8)
                ));
            }
        }
        return List.copyOf(out.values());
    }

    private CompletableFuture<Void> enqueueUpsert(@NotNull PlayerStats stats) {
        return this.writeChain.enqueue(() -> this.storage.execute(conn -> {
            String sql = upsertSql(this.storage.dialect(), this.storage.table("player_stats"));
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, stats.uuid().toString());
                ps.setString(2, stats.name());
                ps.setLong(3, stats.kills());
                ps.setLong(4, stats.deaths());
                ps.setLong(5, stats.playtimeTicks());
                ps.setDouble(6, stats.totalSpent());
                ps.setDouble(7, stats.totalSold());
                ps.setLong(8, stats.updatedAt());
                ps.executeUpdate();
            }
        }));
    }

    public void flushSync(long timeoutSeconds) {
        long timeoutMillis = TimeUnit.SECONDS.toMillis(Math.max(1L, timeoutSeconds));
        if (!this.writeChain.drain(timeoutMillis)) {
            this.logger.warning("Timed out flushing stats storage writes after " + timeoutSeconds + "s");
        }
    }
}
