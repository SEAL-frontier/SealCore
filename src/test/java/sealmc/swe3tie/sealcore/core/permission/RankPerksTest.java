package sealmc.swe3tie.sealcore.core.permission;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RankPerksTest {
    @Test
    void resolvesHighestOwnedRankAndMediaGetsSparkBenefits() {
        assertEquals(RankPerks.NONE, RankPerks.resolve(p -> false));
        assertEquals(RankPerks.PLUS, RankPerks.resolve("sealcore.plus"::equals));
        assertEquals(RankPerks.SPARK, RankPerks.resolve("sealcore.spark"::equals));
        assertEquals(RankPerks.PRIME, RankPerks.resolve("sealcore.prime"::equals));
        assertEquals(RankPerks.SPARK, RankPerks.resolve("sealcore.media"::equals));
        assertEquals(RankPerks.PRIME, RankPerks.resolve(Set.of("sealcore.plus", "sealcore.spark", "sealcore.prime")::contains));
    }

    @Test
    void ranksSupplyAdvertisedDefaultsAndNumericPermsOverrideThem() {
        assertEquals(2, RankPerks.NONE.homeLimit(2));
        assertEquals(5, RankPerks.NONE.auctionLimit(5));
        assertEquals(5, RankPerks.NONE.orderLimit(5));
        assertEquals(6, RankPerks.PLUS.homeLimit(2));
        assertEquals(16, RankPerks.PLUS.auctionLimit(5));
        assertEquals(16, RankPerks.PLUS.orderLimit(5));
        assertEquals(8, RankPerks.SPARK.homeLimit(2));
        assertEquals(22, RankPerks.SPARK.auctionLimit(5));
        assertEquals(22, RankPerks.SPARK.orderLimit(5));
        assertEquals(10, RankPerks.PRIME.homeLimit(2));
        assertEquals(26, RankPerks.PRIME.auctionLimit(5));
        assertEquals(27, RankPerks.PRIME.orderLimit(5));
    }

    @Test
    void killRewardAmountsMatchRankLadder() {
        assertEquals(10, RankPerks.NONE.killReward(10));
        assertEquals(15, RankPerks.PLUS.killReward(10));
        assertEquals(20, RankPerks.SPARK.killReward(10));
        assertEquals(25, RankPerks.PRIME.killReward(10));
        assertEquals(100, RankPerks.NONE.killReward(100));
        assertEquals(15, RankPerks.PLUS.killReward(100));
        assertEquals(20, RankPerks.SPARK.killReward(100));
        assertEquals(25, RankPerks.PRIME.killReward(100));
    }
}
