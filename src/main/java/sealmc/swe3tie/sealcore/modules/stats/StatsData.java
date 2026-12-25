package sealmc.swe3tie.sealcore.modules.stats;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Immutable data records used by the {@code stats} module.
 */
public final class StatsData {

    private StatsData() {
    }

    /** Persisted per-player stats stored in SQL. */
    public record PlayerStats(
        @NotNull UUID uuid,
        @NotNull String name,
        long kills,
        long deaths,
        long playtimeTicks,
        double totalSpent,
        double totalSold,
        long updatedAt
    ) {
        public double valueFor(@NotNull StatsSection section) {
            return switch (section) {
                case KILLS -> this.kills;
                case DEATHS -> this.deaths;
                case PLAYTIME -> this.playtimeTicks;
                case SPENT -> this.totalSpent;
                case SOLD -> this.totalSold;
                case MONEY, SHARDS -> 0D;
            };
        }
    }

    /** Combined stats shown in the {@code /stats [player]} GUI. */
    public record StatsSnapshot(
        @NotNull UUID uuid,
        @NotNull String name,
        double money,
        double shards,
        long kills,
        long deaths,
        long playtimeTicks,
        double totalSpent,
        double totalSold
    ) {
    }

    /** Raw candidate before ranking. */
    public record RawLeaderboardEntry(
        @Nullable UUID uuid,
        @NotNull String name,
        double value
    ) {
    }

    /** Ranked entry displayed in the leaderboard detail GUI. */
    public record RankedEntry(
        int rank,
        @Nullable UUID uuid,
        @NotNull String name,
        double value
    ) {
    }
}
