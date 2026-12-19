package sealmc.swe3tie.sealcore.modules.rtp;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.OptionalInt;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * Pure coordinate sampling and dimension-aware safe-spot verification logic for RTP.
 */
public final class RtpCoordinates {

    private static final int NETHER_MIN_Y = 32;
    private static final int NETHER_MAX_Y = 122;
    private static final int MAX_MIN_RADIUS_RETRIES = 16;

    private static final Set<Material> UNSAFE_FLOOR = EnumSet.of(
        Material.LAVA,
        Material.WATER,
        Material.MAGMA_BLOCK,
        Material.CACTUS,
        Material.FIRE,
        Material.SOUL_FIRE,
        Material.CAMPFIRE,
        Material.SOUL_CAMPFIRE,
        Material.SWEET_BERRY_BUSH,
        Material.WITHER_ROSE,
        Material.POINTED_DRIPSTONE,
        Material.POWDER_SNOW,
        Material.COBWEB,
        Material.SCAFFOLDING,
        Material.BIG_DRIPLEAF,
        Material.CAULDRON,
        Material.LAVA_CAULDRON,
        Material.WATER_CAULDRON,
        Material.POWDER_SNOW_CAULDRON,
        Material.END_PORTAL,
        Material.END_GATEWAY,
        Material.NETHER_PORTAL,
        Material.VOID_AIR,
        Material.AIR,
        Material.CAVE_AIR
    );

    private static final Set<Material> SAFE_VEGETATION = EnumSet.of(
        Material.SHORT_GRASS,
        Material.TALL_GRASS,
        Material.FERN,
        Material.LARGE_FERN,
        Material.DEAD_BUSH,
        Material.DANDELION,
        Material.POPPY,
        Material.SNOW
    );

    private RtpCoordinates() {
    }

    public record BlockXZ(int x, int z) {
    }

    public record BorderBounds(double centerX, double centerZ, double halfSize) {

        public double effectiveHalfSize(double borderMargin, double maxRadius) {
            double half = Math.max(0.0, this.halfSize - Math.max(0.0, borderMargin));
            if (maxRadius > 0.0) {
                half = Math.min(half, maxRadius);
            }
            return half;
        }

        public boolean isInside(double x, double z, double borderMargin, double maxRadius) {
            double half = this.effectiveHalfSize(borderMargin, maxRadius);
            return Math.abs(x - this.centerX) <= half && Math.abs(z - this.centerZ) <= half;
        }

        @NotNull
        public BlockXZ sampleRandom(@NotNull RandomGenerator rng, double minRadius, double borderMargin, double maxRadius) {
            double effectiveHalf = this.effectiveHalfSize(borderMargin, maxRadius);
            if (effectiveHalf < 1.0) {
                return new BlockXZ((int) Math.floor(this.centerX), (int) Math.floor(this.centerZ));
            }

            double effectiveMin = Math.min(Math.max(0.0, minRadius), effectiveHalf * 0.9);
            double dx = 0.0;
            double dz = 0.0;
            for (int attempt = 0; attempt <= MAX_MIN_RADIUS_RETRIES; attempt++) {
                dx = (rng.nextDouble() * 2.0 - 1.0) * effectiveHalf;
                dz = (rng.nextDouble() * 2.0 - 1.0) * effectiveHalf;
                if (effectiveMin <= 0.0 || Math.max(Math.abs(dx), Math.abs(dz)) >= effectiveMin) {
                    break;
                }
            }
            return new BlockXZ((int) Math.floor(this.centerX + dx), (int) Math.floor(this.centerZ + dz));
        }
    }

    public interface BlockColumn {
        @NotNull Material materialAt(int x, int y, int z);

        default boolean isSolidAt(int x, int y, int z) {
            return this.materialAt(x, y, z).isSolid();
        }

        int highestSolidY(int x, int z);
    }

    public static boolean isSafeFloor(@NotNull Material mat) {
        return isSafeFloor(mat, mat.isSolid());
    }

    public static boolean isSafeFloor(@NotNull Material mat, boolean solid) {
        return solid && !UNSAFE_FLOOR.contains(mat);
    }

    public static boolean isSafePassable(@NotNull Material mat) {
        return mat == Material.AIR || mat == Material.CAVE_AIR || SAFE_VEGETATION.contains(mat);
    }

    public static boolean isHazardousNeighbor(@NotNull Material mat) {
        return mat == Material.LAVA || mat == Material.FIRE || mat == Material.SOUL_FIRE;
    }

    @NotNull
    public static OptionalInt findSafeY(@NotNull RtpDimension dim, @NotNull BlockColumn col,
                                        int x, int z, int minY, int maxY) {
        return switch (dim) {
            case OVERWORLD -> {
                int floorY = col.highestSolidY(x, z);
                if (floorY < minY || floorY > maxY - 2) {
                    yield OptionalInt.empty();
                }
                int feetY = floorY + 1;
                yield isSafeSpot(dim, col, x, feetY, z) ? OptionalInt.of(feetY) : OptionalInt.empty();
            }
            case NETHER -> {
                int top = Math.min(maxY, NETHER_MAX_Y);
                int bottom = Math.max(minY, NETHER_MIN_Y);
                for (int y = top; y >= bottom; y--) {
                    if (isSafeSpot(dim, col, x, y, z)) {
                        yield OptionalInt.of(y);
                    }
                }
                yield OptionalInt.empty();
            }
            case THE_END -> {
                int floorY = col.highestSolidY(x, z);
                if (floorY < minY || floorY > maxY - 2) {
                    yield OptionalInt.empty();
                }
                int feetY = floorY + 1;
                yield isSafeSpot(dim, col, x, feetY, z) ? OptionalInt.of(feetY) : OptionalInt.empty();
            }
        };
    }

    public static boolean isSafeSpot(@NotNull RtpDimension dim, @NotNull BlockColumn col, int x, int feetY, int z) {
        Material floor = col.materialAt(x, feetY - 1, z);
        Material feet = col.materialAt(x, feetY, z);
        Material head = col.materialAt(x, feetY + 1, z);

        if (!isSafeFloor(floor, col.isSolidAt(x, feetY - 1, z)) || !isSafePassable(feet) || !isSafePassable(head)) {
            return false;
        }

        if (dim == RtpDimension.NETHER) {
            if (floor == Material.BEDROCK || feetY >= 123) {
                return false;
            }
            for (int dy = 0; dy <= 2; dy++) {
                int y = feetY + dy;
                if (isHazardousNeighbor(col.materialAt(x + 1, y, z))
                    || isHazardousNeighbor(col.materialAt(x - 1, y, z))
                    || isHazardousNeighbor(col.materialAt(x, y, z + 1))
                    || isHazardousNeighbor(col.materialAt(x, y, z - 1))) {
                    return false;
                }
            }
        } else if (dim == RtpDimension.THE_END) {
            int solidNeighbors = 0;
            if (hasSupportAt(col, x + 1, feetY, z)) solidNeighbors++;
            if (hasSupportAt(col, x - 1, feetY, z)) solidNeighbors++;
            if (hasSupportAt(col, x, feetY, z + 1)) solidNeighbors++;
            if (hasSupportAt(col, x, feetY, z - 1)) solidNeighbors++;
            if (solidNeighbors < 2) {
                return false;
            }
        }

        return true;
    }

    private static boolean hasSupportAt(@NotNull BlockColumn col, int x, int feetY, int z) {
        return isSafeFloor(col.materialAt(x, feetY - 1, z), col.isSolidAt(x, feetY - 1, z))
            || isSafeFloor(col.materialAt(x, feetY - 2, z), col.isSolidAt(x, feetY - 2, z));
    }
}
