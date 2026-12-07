package sealmc.swe3tie.sealcore.modules.team;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable team domain records cached in memory and persisted via {@link TeamStore}.
 */
public final class TeamData {

    private TeamData() {
    }

    public record TeamHome(
        @NotNull String worldName,
        double x,
        double y,
        double z,
        float yaw,
        float pitch
    ) {
    }

    public record TeamMember(
        @NotNull UUID playerId,
        @NotNull String lastKnownName,
        int permissions,
        long joinedAt
    ) {
        public boolean has(@NotNull TeamPermission permission) {
            return TeamPermission.has(this.permissions, permission);
        }

        @NotNull
        public TeamMember withPermissions(int newPermissions) {
            return new TeamMember(this.playerId, this.lastKnownName, newPermissions, this.joinedAt);
        }

        @NotNull
        public TeamMember withName(@NotNull String newName) {
            return new TeamMember(this.playerId, newName, this.permissions, this.joinedAt);
        }
    }

    public record TeamRecord(
        @NotNull String id,
        @NotNull String name,
        @NotNull UUID ownerId,
        boolean pvpEnabled,
        @Nullable TeamHome home,
        long createdAt,
        @NotNull Map<UUID, TeamMember> members
    ) {
        public TeamRecord {
            members = Collections.unmodifiableMap(new LinkedHashMap<>(members));
        }

        public boolean isOwner(@NotNull UUID playerId) {
            return this.ownerId.equals(playerId);
        }

        public boolean hasPermission(@NotNull UUID playerId, @NotNull TeamPermission permission) {
            if (this.ownerId.equals(playerId)) return true;
            TeamMember member = this.members.get(playerId);
            return member != null && member.has(permission);
        }

        @Nullable
        public TeamMember member(@NotNull UUID playerId) {
            return this.members.get(playerId);
        }

        public int memberCount() {
            return this.members.size();
        }

        @NotNull
        public TeamRecord withMember(@NotNull TeamMember member) {
            Map<UUID, TeamMember> copy = new LinkedHashMap<>(this.members);
            copy.put(member.playerId(), member);
            return new TeamRecord(this.id, this.name, this.ownerId, this.pvpEnabled, this.home, this.createdAt, copy);
        }

        @NotNull
        public TeamRecord withoutMember(@NotNull UUID playerId) {
            Map<UUID, TeamMember> copy = new LinkedHashMap<>(this.members);
            copy.remove(playerId);
            return new TeamRecord(this.id, this.name, this.ownerId, this.pvpEnabled, this.home, this.createdAt, copy);
        }

        @NotNull
        public TeamRecord withPvp(boolean newPvp) {
            return new TeamRecord(this.id, this.name, this.ownerId, newPvp, this.home, this.createdAt, this.members);
        }

        @NotNull
        public TeamRecord withHome(@Nullable TeamHome newHome) {
            return new TeamRecord(this.id, this.name, this.ownerId, this.pvpEnabled, newHome, this.createdAt, this.members);
        }
    }
}
