package sealmc.swe3tie.sealcore.modules.auction;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.modules.auction.AuctionConfig.TimeFormatConfig;

/**
 * Formats remaining auction listing duration for {@code {EXPIRE_IN}}.
 */
public final class AuctionTimeFormat {

    private static final long SECONDS_PER_MINUTE = 60L;
    private static final long SECONDS_PER_HOUR = 3_600L;
    private static final long SECONDS_PER_DAY = 86_400L;

    private AuctionTimeFormat() {
    }

    @NotNull
    public static String formatRemaining(long expireAtMillis, long nowMillis, @NotNull TimeFormatConfig templates) {
        long remainingSeconds = Math.max(1L, (expireAtMillis - nowMillis) / 1000L);
        return formatSeconds(remainingSeconds, templates);
    }

    @NotNull
    public static String formatSeconds(long remainingSeconds, @NotNull TimeFormatConfig templates) {
        long clamped = Math.max(1L, remainingSeconds);
        if (clamped >= SECONDS_PER_DAY) {
            long days = clamped / SECONDS_PER_DAY;
            long hours = (clamped % SECONDS_PER_DAY) / SECONDS_PER_HOUR;
            return templates.daysHours()
                .replace("{DAYS}", Long.toString(days))
                .replace("{HOURS}", Long.toString(hours));
        }
        if (clamped >= SECONDS_PER_HOUR) {
            long hours = clamped / SECONDS_PER_HOUR;
            long minutes = (clamped % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE;
            return templates.hoursMinutes()
                .replace("{HOURS}", Long.toString(hours))
                .replace("{MINUTES}", Long.toString(minutes));
        }
        long minutes = clamped / SECONDS_PER_MINUTE;
        long seconds = clamped % SECONDS_PER_MINUTE;
        return templates.minutesSeconds()
            .replace("{MINUTES}", Long.toString(minutes))
            .replace("{SECONDS}", Long.toString(seconds));
    }
}
