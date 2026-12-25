package sealmc.swe3tie.sealcore.modules.spawner;

import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Immutable block position key for a placed SealCore spawner.
 */
public record SpawnerPos(@NotNull UUID worldId, int x, int y, int z) {

    public int chunkX() {
        return this.x >> 4;
    }

    public int chunkZ() {
        return this.z >> 4;
    }

    public long chunkKey() {
        return chunkKey(this.chunkX(), this.chunkZ());
    }

    public static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
    }
}
