package sealmc.swe3tie.sealcore.modules.team;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.storage.StorageService;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamHome;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamMember;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * In-memory cached, SQL-backed store for teams and team members.
 * <p>
 * All reads hit the in-memory maps lock-free so Folia region/entity threads never block on SQL;
 * writes update memory immediately and serialize asynchronously onto {@link StorageService}.
 */
public final class TeamStore {

    private final StorageService storage;
    private final Logger logger;
    private final Object writeLock = new Object();
    private final Map<String, TeamRecord> teamsById = new ConcurrentHashMap<>();
    private final Map<UUID, String> teamIdByPlayer = new ConcurrentHashMap<>();
    private final Map<String, String> teamIdByLowerName = new ConcurrentHashMap<>();
    private CompletableFuture<Void> writeChain = CompletableFuture.completedFuture(null);

    public TeamStore(@NotNull StorageService storage, @NotNull Logger logger) {
        this.storage = storage;
        this.logger = logger;
    }

    public static void migrate(@NotNull StorageService storage) throws SQLException {
        storage.migrate("team", List.of(
            new StorageService.Migration(1, (connection, stSvc) -> {
                String teamsTable = stSvc.table("teams");
                String membersTable = stSvc.table("team_members");
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + teamsTable + " ("
                        + "id VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "name VARCHAR(32) NOT NULL UNIQUE, "
                        + "name_lower VARCHAR(32) NOT NULL UNIQUE, "
                        + "owner_uuid VARCHAR(36) NOT NULL, "
                        + "pvp_enabled BOOLEAN NOT NULL, "
                        + "home_world VARCHAR(128), "
                        + "home_x DOUBLE, "
                        + "home_y DOUBLE, "
                        + "home_z DOUBLE, "
                        + "home_yaw FLOAT, "
                        + "home_pitch FLOAT, "
                        + "created_at BIGINT NOT NULL)");
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + membersTable + " ("
                        + "team_id VARCHAR(36) NOT NULL, "
                        + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "player_name VARCHAR(32) NOT NULL, "
                        + "permissions INT NOT NULL, "
                        + "joined_at BIGINT NOT NULL)");
                }
            })
        ));
    }

    public void loadAllSync() {
        try {
            Map<String, TeamRecord> loaded = this.storage.query(this::queryAllTeams).join();
            synchronized (this.writeLock) {
                this.teamsById.clear();
                this.teamIdByPlayer.clear();
                this.teamIdByLowerName.clear();
                for (TeamRecord team : loaded.values()) {
                    this.teamsById.put(team.id(), team);
                    this.teamIdByLowerName.put(team.name().toLowerCase(Locale.ROOT), team.id());
                    for (UUID memberId : team.members().keySet()) {
                        this.teamIdByPlayer.put(memberId, team.id());
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load teams from storage", e);
        }
    }

    public void flushSync(long timeoutSeconds) {
        CompletableFuture<Void> pending;
        synchronized (this.writeLock) {
            pending = this.writeChain;
        }
        try {
            pending.get(Math.max(1L, timeoutSeconds), java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            this.logger.log(Level.WARNING, "Timed out or failed flushing team storage writes", e);
        }
    }

    public void clearCache() {
        synchronized (this.writeLock) {
            this.teamsById.clear();
            this.teamIdByPlayer.clear();
            this.teamIdByLowerName.clear();
        }
    }

    @Nullable
    public TeamRecord teamOf(@NotNull UUID playerId) {
        String id = this.teamIdByPlayer.get(playerId);
        return id == null ? null : this.teamsById.get(id);
    }

    @Nullable
    public TeamRecord teamById(@NotNull String teamId) {
        return this.teamsById.get(teamId);
    }

    @Nullable
    public TeamRecord teamByName(@NotNull String name) {
        String id = this.teamIdByLowerName.get(name.trim().toLowerCase(Locale.ROOT));
        return id == null ? null : this.teamsById.get(id);
    }

    public boolean isNameTaken(@NotNull String name) {
        return this.teamIdByLowerName.containsKey(name.trim().toLowerCase(Locale.ROOT));
    }

    @NotNull
    public List<String> teamNames() {
        return this.teamsById.values().stream().map(TeamRecord::name).sorted().toList();
    }

    public boolean tryCreateTeam(@NotNull TeamRecord team) {
        synchronized (this.writeLock) {
            String lowerName = team.name().toLowerCase(Locale.ROOT);
            if (this.teamIdByLowerName.containsKey(lowerName)) {
                return false;
            }
            for (UUID memberId : team.members().keySet()) {
                if (this.teamIdByPlayer.containsKey(memberId)) {
                    return false;
                }
            }
            this.teamsById.put(team.id(), team);
            this.teamIdByLowerName.put(lowerName, team.id());
            for (UUID memberId : team.members().keySet()) {
                this.teamIdByPlayer.put(memberId, team.id());
            }
        }
        this.enqueueWrite(conn -> {
            this.insertTeam(conn, team);
            for (TeamMember member : team.members().values()) {
                this.upsertMemberRow(conn, team.id(), member);
            }
        });
        return true;
    }

    public void createTeam(@NotNull TeamRecord team) {
        this.tryCreateTeam(team);
    }

    @Nullable
    public TeamRecord tryAddMember(@NotNull String teamId, @NotNull TeamMember member, int maxMembers) {
        TeamRecord updated;
        synchronized (this.writeLock) {
            if (this.teamIdByPlayer.containsKey(member.playerId())) return null;
            TeamRecord existing = this.teamsById.get(teamId);
            if (existing == null || existing.memberCount() >= maxMembers) return null;
            updated = existing.withMember(member);
            this.teamsById.put(teamId, updated);
            this.teamIdByPlayer.put(member.playerId(), teamId);
        }
        this.enqueueWrite(conn -> this.upsertMemberRow(conn, teamId, member));
        return updated;
    }

    @Nullable
    public TeamRecord addOrUpdateMember(@NotNull String teamId, @NotNull TeamMember member) {
        TeamRecord updated;
        synchronized (this.writeLock) {
            TeamRecord existing = this.teamsById.get(teamId);
            if (existing == null) return null;
            updated = existing.withMember(member);
            this.teamsById.put(teamId, updated);
            this.teamIdByPlayer.put(member.playerId(), teamId);
        }
        this.enqueueWrite(conn -> this.upsertMemberRow(conn, teamId, member));
        return updated;
    }

    @Nullable
    public TeamRecord removeMember(@NotNull String teamId, @NotNull UUID playerId) {
        TeamRecord updated;
        synchronized (this.writeLock) {
            TeamRecord existing = this.teamsById.get(teamId);
            if (existing == null) return null;
            updated = existing.withoutMember(playerId);
            this.teamsById.put(teamId, updated);
            this.teamIdByPlayer.remove(playerId, teamId);
        }
        this.enqueueWrite(conn -> this.deleteMemberRow(conn, playerId));
        return updated;
    }

    @Nullable
    public TeamRecord updatePvp(@NotNull String teamId, boolean pvpEnabled) {
        TeamRecord updated;
        synchronized (this.writeLock) {
            TeamRecord existing = this.teamsById.get(teamId);
            if (existing == null) return null;
            updated = existing.withPvp(pvpEnabled);
            this.teamsById.put(teamId, updated);
        }
        this.enqueueWrite(conn -> {
            String sql = "UPDATE " + this.storage.table("teams") + " SET pvp_enabled = ? WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setBoolean(1, pvpEnabled);
                ps.setString(2, teamId);
                ps.executeUpdate();
            }
        });
        return updated;
    }

    @Nullable
    public TeamRecord updateHome(@NotNull String teamId, @Nullable TeamHome home) {
        TeamRecord updated;
        synchronized (this.writeLock) {
            TeamRecord existing = this.teamsById.get(teamId);
            if (existing == null) return null;
            updated = existing.withHome(home);
            this.teamsById.put(teamId, updated);
        }
        this.enqueueWrite(conn -> {
            String sql = "UPDATE " + this.storage.table("teams")
                + " SET home_world = ?, home_x = ?, home_y = ?, home_z = ?, home_yaw = ?, home_pitch = ? WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                bindHome(ps, 1, home);
                ps.setString(7, teamId);
                ps.executeUpdate();
            }
        });
        return updated;
    }

    @Nullable
    public TeamRecord disbandTeam(@NotNull String teamId) {
        TeamRecord removed;
        synchronized (this.writeLock) {
            removed = this.teamsById.remove(teamId);
            if (removed == null) return null;
            this.teamIdByLowerName.remove(removed.name().toLowerCase(Locale.ROOT), teamId);
            for (UUID memberId : removed.members().keySet()) {
                this.teamIdByPlayer.remove(memberId, teamId);
            }
        }
        this.enqueueWrite(conn -> {
            try (PreparedStatement ps1 = conn.prepareStatement("DELETE FROM " + this.storage.table("team_members") + " WHERE team_id = ?")) {
                ps1.setString(1, teamId);
                ps1.executeUpdate();
            }
            try (PreparedStatement ps2 = conn.prepareStatement("DELETE FROM " + this.storage.table("teams") + " WHERE id = ?")) {
                ps2.setString(1, teamId);
                ps2.executeUpdate();
            }
        });
        return removed;
    }

    private void enqueueWrite(@NotNull StorageService.SqlConsumer<Connection> work) {
        synchronized (this.writeLock) {
            this.writeChain = this.writeChain
                .handle((ignored, err) -> null)
                .thenCompose(ignored -> this.storage.execute(work))
                .whenComplete((ignored, err) -> {
                    if (err != null) {
                        this.logger.log(Level.WARNING, "Team storage write failed", err);
                    }
                });
        }
    }

    @NotNull
    private Map<String, TeamRecord> queryAllTeams(@NotNull Connection conn) throws SQLException {
        Map<String, TeamRecord> rawTeams = new LinkedHashMap<>();
        Map<String, Map<UUID, TeamMember>> membersByTeam = new LinkedHashMap<>();

        String membersSql = "SELECT team_id, player_uuid, player_name, permissions, joined_at FROM "
            + this.storage.table("team_members") + " ORDER BY joined_at ASC";
        try (PreparedStatement ps = conn.prepareStatement(membersSql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String teamId = rs.getString("team_id");
                UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                String name = rs.getString("player_name");
                int perms = rs.getInt("permissions");
                long joinedAt = rs.getLong("joined_at");
                membersByTeam.computeIfAbsent(teamId, ignored -> new LinkedHashMap<>())
                    .put(uuid, new TeamMember(uuid, name, perms, joinedAt));
            }
        }

        String teamsSql = "SELECT id, name, owner_uuid, pvp_enabled, home_world, home_x, home_y, home_z, home_yaw, home_pitch, created_at FROM "
            + this.storage.table("teams");
        try (PreparedStatement ps = conn.prepareStatement(teamsSql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String id = rs.getString("id");
                String name = rs.getString("name");
                UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                boolean pvp = rs.getBoolean("pvp_enabled");
                String homeWorld = rs.getString("home_world");
                TeamHome home = homeWorld == null ? null : new TeamHome(
                    homeWorld,
                    rs.getDouble("home_x"),
                    rs.getDouble("home_y"),
                    rs.getDouble("home_z"),
                    rs.getFloat("home_yaw"),
                    rs.getFloat("home_pitch")
                );
                long createdAt = rs.getLong("created_at");
                Map<UUID, TeamMember> members = membersByTeam.getOrDefault(id, Map.of());
                rawTeams.put(id, new TeamRecord(id, name, owner, pvp, home, createdAt, members));
            }
        }

        return rawTeams;
    }

    private void insertTeam(@NotNull Connection conn, @NotNull TeamRecord team) throws SQLException {
        String sql = "INSERT INTO " + this.storage.table("teams")
            + " (id, name, name_lower, owner_uuid, pvp_enabled, home_world, home_x, home_y, home_z, home_yaw, home_pitch, created_at) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, team.id());
            ps.setString(2, team.name());
            ps.setString(3, team.name().toLowerCase(Locale.ROOT));
            ps.setString(4, team.ownerId().toString());
            ps.setBoolean(5, team.pvpEnabled());
            bindHome(ps, 6, team.home());
            ps.setLong(12, team.createdAt());
            ps.executeUpdate();
        }
    }

    private void upsertMemberRow(@NotNull Connection conn, @NotNull String teamId, @NotNull TeamMember member) throws SQLException {
        String table = this.storage.table("team_members");
        String sql = this.storage.dialect() == StorageService.Dialect.MYSQL
            ? "INSERT INTO " + table + " (team_id, player_uuid, player_name, permissions, joined_at) "
                + "VALUES (?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE team_id = VALUES(team_id), player_name = VALUES(player_name), "
                + "permissions = VALUES(permissions), joined_at = VALUES(joined_at)"
            : "INSERT INTO " + table + " (team_id, player_uuid, player_name, permissions, joined_at) "
                + "VALUES (?, ?, ?, ?, ?) "
                + "ON CONFLICT(player_uuid) DO UPDATE SET team_id = excluded.team_id, "
                + "player_name = excluded.player_name, permissions = excluded.permissions, joined_at = excluded.joined_at";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, teamId);
            ps.setString(2, member.playerId().toString());
            ps.setString(3, member.lastKnownName());
            ps.setInt(4, member.permissions());
            ps.setLong(5, member.joinedAt());
            ps.executeUpdate();
        }
    }

    private void deleteMemberRow(@NotNull Connection conn, @NotNull UUID playerId) throws SQLException {
        String sql = "DELETE FROM " + this.storage.table("team_members") + " WHERE player_uuid = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, playerId.toString());
            ps.executeUpdate();
        }
    }

    private static void bindHome(@NotNull PreparedStatement ps, int startIndex, @Nullable TeamHome home) throws SQLException {
        if (home == null) {
            ps.setNull(startIndex, Types.VARCHAR);
            ps.setNull(startIndex + 1, Types.DOUBLE);
            ps.setNull(startIndex + 2, Types.DOUBLE);
            ps.setNull(startIndex + 3, Types.DOUBLE);
            ps.setNull(startIndex + 4, Types.FLOAT);
            ps.setNull(startIndex + 5, Types.FLOAT);
        } else {
            ps.setString(startIndex, home.worldName());
            ps.setDouble(startIndex + 1, home.x());
            ps.setDouble(startIndex + 2, home.y());
            ps.setDouble(startIndex + 3, home.z());
            ps.setFloat(startIndex + 4, home.yaw());
            ps.setFloat(startIndex + 5, home.pitch());
        }
    }
}
