package sealmc.swe3tie.sealcore.modules.rtp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.OptionalInt;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Resolves worlds, border bounds, and concrete safe spots.
 *
 * <p>Split out of {@link RtpService} so the cache/probe/teleport orchestration and the pure
 * "where is a safe block" logic stay separately readable. Every method here is a query: it reads
 * world state and configuration and never mutates the cache or schedules work.</p>
 */
final class RtpSpotFinder {

    private static final int[][] CHUNK_OFFSETS_OVERWORLD = {
        {3, 3},
        {11, 3},
        {3, 11},
        {11, 11}
    };

    private static final int[][] CHUNK_OFFSETS_SPARSE = {
        {2, 2}, {10, 2},
        {6, 6}, {14, 6},
        {2, 10}, {10, 10},
        {6, 14}, {14, 14}
    };

    private final RtpModule module;

    RtpSpotFinder(@NotNull RtpModule module) {
        this.module = module;
    }

    @Nullable
    World resolveWorld(@NotNull RtpDimension dim) {
        RtpConfig cfg = this.module.rtpConfig();
        RtpConfig.DimensionConfig dimCfg = cfg.dimension(dim);
        if (!dimCfg.enabled()) return null;

        if (dim == RtpDimension.THE_END && !Bukkit.getAllowEnd()) return null;
        if (dim == RtpDimension.NETHER && !Bukkit.getAllowNether()) return null;

        if (dimCfg.worldName().isBlank()) return null;
        return Bukkit.getWorld(dimCfg.worldName());
    }

    boolean isAccessible(@NotNull RtpDimension dim) {
        return this.resolveWorld(dim) != null;
    }

    @NotNull
    RtpCoordinates.BorderBounds liveBounds(@NotNull World world) {
        WorldBorder border = world.getWorldBorder();
        Location center = border.getCenter();
        return new RtpCoordinates.BorderBounds(center.getX(), center.getZ(), border.getSize() / 2.0);
    }

    boolean isInsideLiveBorder(@NotNull World world, int x, int z) {
        RtpConfig cfg = this.module.rtpConfig();
        double bx = x + 0.5;
        double bz = z + 0.5;
        if (!this.liveBounds(world).isInside(bx, bz, cfg.borderMargin(), cfg.maxRadius())) {
            return false;
        }
        return world.getWorldBorder().isInside(new Location(world, bx, 64.0, bz));
    }

    /** Samples a random block in the live border and returns the first safe spot found in that chunk. */
    @Nullable
    RtpCoordinates.BlockXZ sampleBlock(@NotNull World world) {
        RtpConfig cfg = this.module.rtpConfig();
        return this.liveBounds(world).sampleRandom(
            ThreadLocalRandom.current(),
            cfg.minRadius(),
            cfg.borderMargin(),
            cfg.maxRadius()
        );
    }

    @Nullable
    RtpSpotCache.CachedSpot findSafeSpotInChunk(@NotNull RtpDimension dim, @NotNull World world, int cx, int cz) {
        RtpConfig cfg = this.module.rtpConfig();
        RtpConfig.DimensionConfig dimCfg = cfg.dimension(dim);
        int minY = Math.max(world.getMinHeight() + 1, dimCfg.minY());
        int maxY = Math.min(world.getMaxHeight() - 2, dimCfg.maxY());
        if (maxY < minY) return null;

        int[][] offsets = dim == RtpDimension.OVERWORLD ? CHUNK_OFFSETS_OVERWORLD : CHUNK_OFFSETS_SPARSE;
        RtpCoordinates.BlockColumn col = worldColumn(world);
        int baseX = cx << 4;
        int baseZ = cz << 4;
        int startIdx = ThreadLocalRandom.current().nextInt(offsets.length);
        long now = System.currentTimeMillis();

        for (int i = 0; i < offsets.length; i++) {
            int[] offset = offsets[(startIdx + i) % offsets.length];
            int bx = baseX + offset[0];
            int bz = baseZ + offset[1];
            if (!this.isInsideLiveBorder(world, bx, bz)) continue;

            OptionalInt safeY = RtpCoordinates.findSafeY(dim, col, bx, bz, minY, maxY);
            if (safeY.isPresent()) {
                return new RtpSpotCache.CachedSpot(world.getName(), bx, safeY.getAsInt(), bz, now);
            }
        }
        return null;
    }

    @NotNull
    static RtpCoordinates.BlockColumn worldColumn(@NotNull World world) {
        return new RtpCoordinates.BlockColumn() {
            @Override
            public @NotNull Material materialAt(int x, int y, int z) {
                return world.getBlockAt(x, y, z).getType();
            }

            @Override
            public int highestSolidY(int x, int z) {
                return world.getHighestBlockYAt(x, z);
            }
        };
    }
}
