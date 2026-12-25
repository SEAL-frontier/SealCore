package sealmc.swe3tie.sealcore.core.cuboid;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Inclusive block bounds. A whole world has no corners, so it also covers custom build heights. */
public record Cuboid(@NotNull Type type, @NotNull String world, @Nullable Point min, @Nullable Point max) {
    public enum Type {
        SPAWN, AFK, RTPQ, PVP, KOTH;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Point(int x, int y, int z) {}

    public Cuboid {
        if (world.isBlank()) throw new IllegalArgumentException("Missing world name");
        if ((min == null) != (max == null)) throw new IllegalArgumentException("Both corners are required");
        if (min != null) {
            Point first = min;
            min = new Point(Math.min(first.x, max.x), Math.min(first.y, max.y), Math.min(first.z, max.z));
            max = new Point(Math.max(first.x, max.x), Math.max(first.y, max.y), Math.max(first.z, max.z));
        }
    }

    public boolean contains(int x, int y, int z) {
        return min == null || (x >= min.x && x <= max.x && y >= min.y && y <= max.y && z >= min.z && z <= max.z);
    }

    /** Checks containment with an extra horizontal margin around the X/Z perimeter. */
    public boolean containsWithHorizontalMargin(int x, int y, int z, int margin) {
        if (min == null) return true;
        int m = Math.max(0, margin);
        return x >= min.x - m && x <= max.x + m
            && y >= min.y && y <= max.y
            && z >= min.z - m && z <= max.z + m;
    }
}
