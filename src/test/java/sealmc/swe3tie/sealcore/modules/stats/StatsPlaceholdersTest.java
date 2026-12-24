package sealmc.swe3tie.sealcore.modules.stats;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.RankedEntry;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StatsPlaceholdersTest {

    @Test
    void resolvesHologramTopAndViewerPlaceholders() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();

        Map<StatsSection, List<RankedEntry>> boards = Map.of(
            StatsSection.MONEY, List.of(
                new RankedEntry(1, alice, "Alice", 2_500_000D),
                new RankedEntry(2, bob, "Bob", 1_200D)
            ),
            StatsSection.SHARDS, List.of(
                new RankedEntry(1, alice, "Alice", 3_500D)
            ),
            StatsSection.KILLS, List.of(
                new RankedEntry(1, bob, "Bob", 42D),
                new RankedEntry(2, viewer, "Steve", 7D)
            ),
            StatsSection.DEATHS, List.of(
                new RankedEntry(1, viewer, "Steve", 15D)
            ),
            StatsSection.PLAYTIME, List.of(
                new RankedEntry(1, alice, "Alice", (67L * 86_400L + 23L * 3_600L + 34L * 60L) * 20L)
            )
        );

        StatsPlaceholders.Context ctx = new StatsPlaceholders.Context() {
            @Override
            public @Nullable UUID playerId() {
                return viewer;
            }

            @Override
            public @Nullable String playerName() {
                return "Steve";
            }

            @Override
            public @NotNull List<RankedEntry> ranked(@NotNull StatsSection section) {
                return boards.getOrDefault(section, List.of());
            }

            @Override
            public double playerValue(@NotNull StatsSection section) {
                return switch (section) {
                    case MONEY -> 500D;
                    case SHARDS -> 20D;
                    case KILLS -> 7D;
                    case DEATHS -> 15D;
                    case PLAYTIME -> 3600L * 20L;
                    case SPENT -> 1500D;
                    case SOLD -> 2500D;
                };
            }
        };

        // Top entries matching FancyHolograms format
        assertEquals("Alice", StatsPlaceholders.resolve(ctx, "money_top_1_name"));
        assertEquals("$2.5M", StatsPlaceholders.resolve(ctx, "money_top_1_value"));
        assertEquals("2.5M", StatsPlaceholders.resolve(ctx, "money_top_1_value_formatted"));
        assertEquals("2500000", StatsPlaceholders.resolve(ctx, "money_top_1_value_raw"));
        assertEquals("---", StatsPlaceholders.resolve(ctx, "money_top_10_name"));
        assertEquals("---", StatsPlaceholders.resolve(ctx, "money_top_10_value"));

        assertEquals("3.5K⭐", StatsPlaceholders.resolve(ctx, "shards_top_1_value"));
        assertEquals("42", StatsPlaceholders.resolve(ctx, "kills_top_1_value"));
        assertEquals("67d 23h 34m", StatsPlaceholders.resolve(ctx, "playtime_top_1_value"));

        // Viewer rank & value
        assertEquals("-", StatsPlaceholders.resolve(ctx, "money_number"));
        assertEquals("$500", StatsPlaceholders.resolve(ctx, "money_value"));
        assertEquals("2", StatsPlaceholders.resolve(ctx, "kills_number"));
        assertEquals("7", StatsPlaceholders.resolve(ctx, "kills_value"));
        assertEquals("1", StatsPlaceholders.resolve(ctx, "deaths_number"));
        assertEquals("15", StatsPlaceholders.resolve(ctx, "deaths_value"));
        assertEquals("1h 0m", StatsPlaceholders.resolve(ctx, "playtime_value"));
        assertEquals("$1.5K", StatsPlaceholders.resolve(ctx, "spent_value"));
        assertEquals("$2.5K", StatsPlaceholders.resolve(ctx, "total_sold_value"));
        assertEquals("1.5K", StatsPlaceholders.resolve(ctx, "total_spent_formatted"));
        assertEquals("2.5K", StatsPlaceholders.resolve(ctx, "total_sold_formatted"));
        assertNull(StatsPlaceholders.resolve(ctx, "unknown_placeholder"));
    }
}
