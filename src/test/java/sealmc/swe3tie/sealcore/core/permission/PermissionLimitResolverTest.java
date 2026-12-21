package sealmc.swe3tie.sealcore.core.permission;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PermissionLimitResolverTest {

    @Test
    void wildcardAndAdminWinOverNumericTiers() {
        assertEquals(26, PermissionLimitResolver.resolve(3, 26, Set.of("sealcore.auction.limit.*")::contains,
            "sealcore.auction.limit."));
        assertEquals(26, PermissionLimitResolver.resolve(3, 26, Set.of("sealcore.admin")::contains,
            "sealcore.auction.limit."));
        assertEquals(26, PermissionLimitResolver.resolve(3, 26, 1, true, tier -> false));
    }

    @Test
    void highestGrantedTierWinsNotTheFirstMatch() {
        Set<String> granted = Set.of("sealcore.order.limit.4", "sealcore.order.limit.19", "sealcore.order.limit.7");
        assertEquals(19, PermissionLimitResolver.resolve(2, 27, granted::contains, "sealcore.order.limit."));
    }

    @Test
    void fallsBackToDefaultWhenNoTierIsGranted() {
        assertEquals(3, PermissionLimitResolver.resolve(3, 26, Set.<String>of()::contains, "sealcore.auction.limit."));
    }

    @Test
    void clampsDefaultIntoValidRange() {
        assertEquals(1, PermissionLimitResolver.resolve(0, 26, Set.<String>of()::contains, "sealcore.auction.limit."));
        assertEquals(26, PermissionLimitResolver.resolve(99, 26, Set.<String>of()::contains, "sealcore.auction.limit."));
    }

    @Test
    void respectsModuleSpecificFloor() {
        // Team size tiers start at 2, so tier 1 must never be probed or returned.
        assertEquals(2, PermissionLimitResolver.resolve(1, 50, 2, false, tier -> tier == 1));
        assertEquals(20, PermissionLimitResolver.resolve(5, 50, 2, false, tier -> tier == 15 || tier == 20));
        assertEquals(50, PermissionLimitResolver.resolve(5, 50, 2, true, tier -> false));
    }

    @Test
    void ignoresTiersAboveTheCap() {
        Set<String> granted = Set.of("sealcore.auction.limit.30", "sealcore.auction.limit.5");
        assertEquals(5, PermissionLimitResolver.resolve(1, 26, granted::contains, "sealcore.auction.limit."));
    }
}
