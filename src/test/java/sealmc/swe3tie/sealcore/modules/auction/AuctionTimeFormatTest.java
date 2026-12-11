package sealmc.swe3tie.sealcore.modules.auction;

import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.modules.auction.AuctionConfig.TimeFormatConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AuctionTimeFormatTest {

    @Test
    void formatsDaysAndHoursWhenAtLeastOneDay() {
        TimeFormatConfig templates = TimeFormatConfig.DEFAULT;
        // 2 days, 23 hours, 59 minutes, 59 seconds
        long seconds = (2L * 86_400L) + (23L * 3_600L) + (59L * 60L) + 59L;
        assertEquals("2 ngày, 23 tiếng", AuctionTimeFormat.formatSeconds(seconds, templates));
        assertEquals("1 ngày, 0 tiếng", AuctionTimeFormat.formatSeconds(86_400L, templates));
    }

    @Test
    void formatsHoursAndMinutesWhenUnderOneDay() {
        TimeFormatConfig templates = TimeFormatConfig.DEFAULT;
        // 23 hours, 59 minutes, 59 seconds
        long seconds = (23L * 3_600L) + (59L * 60L) + 59L;
        assertEquals("23 tiếng, 59 phút", AuctionTimeFormat.formatSeconds(seconds, templates));
        assertEquals("1 tiếng, 0 phút", AuctionTimeFormat.formatSeconds(3_600L, templates));
    }

    @Test
    void formatsMinutesAndSecondsWhenUnderOneHour() {
        TimeFormatConfig templates = TimeFormatConfig.DEFAULT;
        assertEquals("59 phút 59 giây", AuctionTimeFormat.formatSeconds(3_599L, templates));
        assertEquals("0 phút 45 giây", AuctionTimeFormat.formatSeconds(45L, templates));
        assertEquals("0 phút 1 giây", AuctionTimeFormat.formatSeconds(0L, templates));
    }

    @Test
    void formatsRemainingFromTimestamps() {
        long now = 1_000_000_000L;
        long threeDaysMinusFiveSec = now + (72L * 3_600_000L) - 5_000L;
        assertEquals(
            "2 ngày, 23 tiếng",
            AuctionTimeFormat.formatRemaining(threeDaysMinusFiveSec, now, TimeFormatConfig.DEFAULT)
        );
    }
}
