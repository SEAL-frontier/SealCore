package sealmc.swe3tie.sealcore.core.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DurationFormatTest {

    private static final DurationFormat.Templates TEMPLATES = new DurationFormat.Templates(
        "{DAYS}d {HOURS}h",
        "{HOURS}h {MINUTES}m",
        "{MINUTES}m {SECONDS}s"
    );

    private static final DurationFormat.Templates EXPIRING = new DurationFormat.Templates(
        "{DAYS}d {HOURS}h",
        "{HOURS}h {MINUTES}m",
        "{MINUTES}m {SECONDS}s",
        "expired"
    );

    @Test
    void formatsDaysAndHours() {
        assertEquals("2d 3h", DurationFormat.formatSeconds(2L * 86_400L + 3L * 3_600L, TEMPLATES));
    }

    @Test
    void formatsHoursAndMinutes() {
        assertEquals("5h 30m", DurationFormat.formatSeconds(5L * 3_600L + 30L * 60L, TEMPLATES));
    }

    @Test
    void formatsMinutesAndSeconds() {
        assertEquals("4m 9s", DurationFormat.formatSeconds(249L, TEMPLATES));
    }

    @Test
    void clampsSubSecondRemaindersToOneSecond() {
        assertEquals("0m 1s", DurationFormat.formatSeconds(0L, TEMPLATES));
        assertEquals("0m 1s", DurationFormat.formatSeconds(-50L, TEMPLATES));
    }

    @Test
    void usesExpiredLabelWhenConfigured() {
        assertEquals("expired", DurationFormat.formatRemaining(1_000L, 2_000L, EXPIRING));
    }

    @Test
    void fallsBackToSmallestTemplateWithoutExpiredLabel() {
        assertEquals("0m 1s", DurationFormat.formatRemaining(1_000L, 2_000L, TEMPLATES));
    }

    @Test
    void formatsRemainingFromMilliseconds() {
        assertEquals("1h 0m", DurationFormat.formatRemaining(3_600_000L, 0L, TEMPLATES));
    }
}
