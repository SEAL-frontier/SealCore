package sealmc.swe3tie.sealcore.modules.stats;

import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.RankedEntry;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.RawLeaderboardEntry;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StatsLeaderboardLogicTest {

    @Test
    void preservesTrueRankAcrossSortAndSearch() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        UUID carol = UUID.randomUUID();

        List<RawLeaderboardEntry> raw = List.of(
            new RawLeaderboardEntry(bob, "Bob", 500D),
            new RawLeaderboardEntry(alice, "Alice", 2000D),
            new RawLeaderboardEntry(carol, "Carol", 1000D)
        );

        List<RankedEntry> desc = StatsService.buildRankedEntries(raw, StatsSort.DESC, "");
        assertEquals(1, desc.get(0).rank());
        assertEquals("Alice", desc.get(0).name());
        assertEquals(2, desc.get(1).rank());
        assertEquals("Carol", desc.get(1).name());
        assertEquals(3, desc.get(2).rank());
        assertEquals("Bob", desc.get(2).name());

        List<RankedEntry> asc = StatsService.filterAndSortRanked(desc, StatsSort.ASC, "");
        assertEquals("Bob", asc.get(0).name());
        assertEquals(3, asc.get(0).rank());
        assertEquals("Alice", asc.get(2).name());
        assertEquals(1, asc.get(2).rank());

        List<RankedEntry> searched = StatsService.filterAndSortRanked(desc, StatsSort.DESC, "aro");
        assertEquals(1, searched.size());
        assertEquals("Carol", searched.get(0).name());
        assertEquals(2, searched.get(0).rank());

        RankedEntry selfCarol = StatsService.findSelfEntry(desc, carol, "Carol", 0D);
        assertEquals(2, selfCarol.rank());
        assertEquals(1000D, selfCarol.value());

        UUID dave = UUID.randomUUID();
        RankedEntry selfDave = StatsService.findSelfEntry(desc, dave, "Dave", 123D);
        assertEquals(0, selfDave.rank());
        assertEquals(123D, selfDave.value());
    }

    @Test
    void resolvesSectionAliases() {
        assertEquals(StatsSection.MONEY, StatsSection.fromToken("money"));
        assertEquals(StatsSection.SHARDS, StatsSection.fromToken("SHARDS"));
        assertEquals(StatsSection.KILLS, StatsSection.fromToken("kills"));
        assertEquals(StatsSection.DEATHS, StatsSection.fromToken("deaths"));
        assertEquals(StatsSection.PLAYTIME, StatsSection.fromToken("play_time"));
        assertEquals(StatsSection.SPENT, StatsSection.fromToken("total_spent"));
        assertEquals(StatsSection.SOLD, StatsSection.fromToken("total-sold"));
    }
}
