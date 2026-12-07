package sealmc.swe3tie.sealcore.modules.home;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Immutable saved home entry bound to a player's 1-based slot ({@code 1..10}).
 */
public record HomeEntry(
    @NotNull UUID playerId,
    int slot,
    @Nullable String name,
    @NotNull String worldName,
    double x,
    double y,
    double z,
    float yaw,
    float pitch,
    long updatedAt
) {

    @NotNull
    public String displayName() {
        return this.name != null && !this.name.isBlank()
            ? this.name
            : String.valueOf(this.slot);
    }

    @NotNull
    public HomeEntry withName(@Nullable String newName, long updatedAt) {
        return new HomeEntry(
            this.playerId,
            this.slot,
            newName,
            this.worldName,
            this.x,
            this.y,
            this.z,
            this.yaw,
            this.pitch,
            updatedAt
        );
    }
}
