package sealmc.swe3tie.sealcore.modules.order;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.modules.order.OrderConfig.TimeFormatConfig;

/**
 * Formats remaining order duration for {@code {TIME_LEFT}}.
 */
public final class OrderTimeFormat {

    private static final long SECONDS_PER_MINUTE = 60L;
    private static final long SECONDS_PER_HOUR = 3_600L;
    private static final long SECONDS_PER_DAY = 86_400L;

    private OrderTimeFormat() {
    }

    @NotNull
    public static String formatRemaining(long expireAtMillis, long nowMillis, @NotNull TimeFormatConfig templates) {
        long diffMillis = expireAtMillis - nowMillis;
        if (diffMillis <= 0L) {
            return templates.expiredLabel();
        }
        long remainingSeconds = Math.max(1L, diffMillis / 1000L);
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
