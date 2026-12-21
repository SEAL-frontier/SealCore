package sealmc.swe3tie.sealcore.core.permission;

import org.jetbrains.annotations.NotNull;

import java.util.function.IntPredicate;
import java.util.function.Predicate;

/**
 * Resolves a numeric permission tier (home slots, auction listings, buy orders, team size).
 *
 * <p>Every module used to re-implement the same descending scan, which drifted in edge cases
 * (whether {@code isOp()} counts, whether the wildcard is {@code prefix + "*"}, whether the default is
 * clamped). This helper is pure so the precedence rules are unit-testable without a server:
 * wildcard/admin wins, then the highest granted numeric tier, then the configured default.</p>
 */
public final class PermissionLimitResolver {

    /** Admin bypass node honoured by every module. */
    public static final String ADMIN_PERMISSION = "sealcore.admin";

    private PermissionLimitResolver() {
    }

    /**
     * Resolves the effective tier.
     *
     * @param defaultLimit          fallback when no numeric tier is granted
     * @param maxCap                highest tier that can be granted
     * @param minValue              lowest tier that can be granted (inclusive)
     * @param hasWildcardOrAdmin    whether the holder has the wildcard or admin bypass
     * @param hasNumericPermission  tests a single numeric tier
     * @return the effective tier, always within {@code [minValue, clamped cap]}
     */
    public static int resolve(int defaultLimit, int maxCap, int minValue,
                              boolean hasWildcardOrAdmin,
                              @NotNull IntPredicate hasNumericPermission) {
        int floor = Math.max(1, minValue);
        int clampedCap = Math.max(floor, maxCap);
        int clampedDefault = Math.clamp(defaultLimit, floor, clampedCap);
        if (hasWildcardOrAdmin) {
            return clampedCap;
        }
        for (int tier = clampedCap; tier >= floor; tier--) {
            if (hasNumericPermission.test(tier)) {
                return tier;
            }
        }
        return clampedDefault;
    }

    /** Convenience overload for modules whose tiers start at 1 and use {@code prefix + "*"} as wildcard. */
    public static int resolve(int defaultLimit, int maxCap,
                              @NotNull Predicate<String> hasPermission,
                              @NotNull String permissionPrefix) {
        boolean wildcard = hasPermission.test(ADMIN_PERMISSION)
            || hasPermission.test(permissionPrefix + "*");
        return resolve(defaultLimit, maxCap, 1, wildcard,
            tier -> hasPermission.test(permissionPrefix + tier));
    }
}
