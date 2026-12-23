package sealmc.swe3tie.sealcore.core.permission;

import org.jetbrains.annotations.NotNull;

import java.util.function.Predicate;

/** Default benefits of the highest owned rank. Numeric permissions override these limits. */
public enum RankPerks {
    NONE(0, 0, 0, 10), PLUS(6, 16, 16, 15), SPARK(8, 22, 22, 20), PRIME(10, 26, 27, 25);

    private final int homes;
    private final int auctions;
    private final int orders;
    private final int killReward;

    RankPerks(int homes, int auctions, int orders, int killBonus) {
        this.homes = homes;
        this.auctions = auctions;
        this.orders = orders;
        this.killReward = killBonus;
    }

    public static RankPerks resolve(@NotNull Predicate<String> permissions) {
        if (permissions.test("sealcore.prime")) return PRIME;
        if (permissions.test("sealcore.spark") || permissions.test("sealcore.media")) return SPARK;
        if (permissions.test("sealcore.plus")) return PLUS;
        return NONE;
    }

    public int homeLimit(int fallback) { return this == NONE ? fallback : this.homes; }
    public int auctionLimit(int fallback) { return this == NONE ? fallback : this.auctions; }
    public int orderLimit(int fallback) { return this == NONE ? fallback : this.orders; }
    public double killReward(double fallback) { return this == NONE ? fallback : this.killReward; }
}
