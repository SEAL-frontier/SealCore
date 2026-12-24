package sealmc.swe3tie.sealcore.modules.discord;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.storage.StorageService;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Persistent SQL store and in-memory index for Minecraft &lt;-&gt; Discord account links.
 */
public final class DiscordLinkStore {

    public record LinkRecord(
        @NotNull UUID playerUuid,
        @NotNull String playerName,
        @NotNull String discordId,
        @NotNull String discordTag,
        long linkedAt
    ) {
    }

    private final StorageService storage;
    private final ConcurrentMap<UUID, LinkRecord> byUuid = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, UUID> byDiscordId = new ConcurrentHashMap<>();
    private final Set<UUID> rewardedPlayers = ConcurrentHashMap.newKeySet();

    public DiscordLinkStore(@NotNull StorageService storage) {
        this.storage = storage;
    }

    public static void migrate(@NotNull StorageService storage) throws SQLException {
        storage.migrate("discord", List.of(
            new StorageService.Migration(1, (connection, s) -> {
                String links = s.table("discord_links");
                String rewards = s.table("discord_link_rewards");
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + links + " ("
                        + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "player_name VARCHAR(32) NOT NULL, "
                        + "discord_id VARCHAR(32) NOT NULL UNIQUE, "
                        + "discord_tag VARCHAR(64) NOT NULL, "
                        + "linked_at BIGINT NOT NULL)");
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + rewards + " ("
                        + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "rewarded_at BIGINT NOT NULL)");
                }
            })
        ));
    }

    public void loadAllSync() {
        this.byUuid.clear();
        this.byDiscordId.clear();
        this.rewardedPlayers.clear();

        this.storage.query(connection -> {
            String linksSql = "SELECT player_uuid, player_name, discord_id, discord_tag, linked_at FROM "
                + this.storage.table("discord_links");
            try (PreparedStatement ps = connection.prepareStatement(linksSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString(1));
                    LinkRecord record = new LinkRecord(
                        uuid,
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getLong(5)
                    );
                    this.byUuid.put(uuid, record);
                    this.byDiscordId.put(record.discordId(), uuid);
                }
            }

            String rewardsSql = "SELECT player_uuid FROM " + this.storage.table("discord_link_rewards");
            try (PreparedStatement ps = connection.prepareStatement(rewardsSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    this.rewardedPlayers.add(UUID.fromString(rs.getString(1)));
                }
            }
            return null;
        }).join();
    }

    @Nullable
    public LinkRecord findByUuid(@NotNull UUID playerUuid) {
        return this.byUuid.get(playerUuid);
    }

    @Nullable
    public LinkRecord findByDiscordId(@NotNull String discordId) {
        UUID uuid = this.byDiscordId.get(discordId);
        return uuid == null ? null : this.byUuid.get(uuid);
    }

    public int count() {
        return this.byUuid.size();
    }

    public boolean hasReceivedReward(@NotNull UUID playerUuid) {
        return this.rewardedPlayers.contains(playerUuid);
    }

    @NotNull
    public CompletableFuture<Void> saveLink(@NotNull LinkRecord record) {
        return this.storage.execute(connection -> {
            String table = this.storage.table("discord_links");
            String sql = this.storage.dialect() == StorageService.Dialect.MYSQL
                ? "INSERT INTO " + table + " (player_uuid, player_name, discord_id, discord_tag, linked_at) VALUES (?, ?, ?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE player_name = VALUES(player_name), discord_id = VALUES(discord_id), "
                    + "discord_tag = VALUES(discord_tag), linked_at = VALUES(linked_at)"
                : "INSERT INTO " + table + " (player_uuid, player_name, discord_id, discord_tag, linked_at) VALUES (?, ?, ?, ?, ?) "
                    + "ON CONFLICT(player_uuid) DO UPDATE SET player_name = excluded.player_name, "
                    + "discord_id = excluded.discord_id, discord_tag = excluded.discord_tag, linked_at = excluded.linked_at";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, record.playerUuid().toString());
                ps.setString(2, record.playerName());
                ps.setString(3, record.discordId());
                ps.setString(4, record.discordTag());
                ps.setLong(5, record.linkedAt());
                ps.executeUpdate();
            }
        }).thenRun(() -> {
            LinkRecord previous = this.byUuid.put(record.playerUuid(), record);
            if (previous != null && !previous.discordId().equals(record.discordId())) {
                this.byDiscordId.remove(previous.discordId(), record.playerUuid());
            }
            this.byDiscordId.put(record.discordId(), record.playerUuid());
        });
    }

    @NotNull
    public CompletableFuture<Void> deleteLink(@NotNull UUID playerUuid) {
        return this.storage.execute(connection -> {
            String sql = "DELETE FROM " + this.storage.table("discord_links") + " WHERE player_uuid = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.executeUpdate();
            }
        }).thenRun(() -> {
            LinkRecord removed = this.byUuid.remove(playerUuid);
            if (removed != null) {
                this.byDiscordId.remove(removed.discordId(), playerUuid);
            }
        });
    }

    @NotNull
    public CompletableFuture<Void> markRewarded(@NotNull UUID playerUuid, long rewardedAt) {
        return this.storage.execute(connection -> {
            String table = this.storage.table("discord_link_rewards");
            String sql = this.storage.dialect() == StorageService.Dialect.MYSQL
                ? "INSERT IGNORE INTO " + table + " (player_uuid, rewarded_at) VALUES (?, ?)"
                : "INSERT OR IGNORE INTO " + table + " (player_uuid, rewarded_at) VALUES (?, ?)";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setLong(2, rewardedAt);
                ps.executeUpdate();
            }
        }).thenRun(() -> this.rewardedPlayers.add(playerUuid));
    }

    public void clearCache() {
        this.byUuid.clear();
        this.byDiscordId.clear();
        this.rewardedPlayers.clear();
    }
}
