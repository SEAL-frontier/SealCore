package sealmc.swe3tie.sealcore.modules.stats;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StatsTimeFormatTest {

    @Test
    void formatsPlaytimeMatchingPromptSpec() {
        // 67d 23h 34m
        long seconds = 67L * 86_400L + 23L * 3_600L + 34L * 60L;
        assertEquals("67d 23h 34m", StatsTimeFormat.formatPlaytimeSeconds(seconds));
        assertEquals("67d 23h 34m", StatsTimeFormat.formatPlaytimeTicks(seconds * 20L));
    }

    @Test
    void handlesZeroMinutesHoursAndDaysBoundaries() {
        assertEquals("0m", StatsTimeFormat.formatPlaytimeTicks(0L));
        assertEquals("0m", StatsTimeFormat.formatPlaytimeTicks(-100L));
        assertEquals("0m", StatsTimeFormat.formatPlaytimeSeconds(45L));
        assertEquals("12m", StatsTimeFormat.formatPlaytimeSeconds(12L * 60L));
        assertEquals("3h 5m", StatsTimeFormat.formatPlaytimeSeconds(3L * 3_600L + 5L * 60L));
        assertEquals("2d 0h 1m", StatsTimeFormat.formatPlaytimeSeconds(2L * 86_400L + 60L));
    }
}
