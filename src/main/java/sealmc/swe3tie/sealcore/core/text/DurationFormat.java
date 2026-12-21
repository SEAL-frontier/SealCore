package sealmc.swe3tie.sealcore.core.text;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Formats a remaining duration into the localized templates used by {@code auction} and {@code order}
 * ({@code {DAYS}/{HOURS}}, {@code {HOURS}/{MINUTES}}, {@code {MINUTES}/{SECONDS}}).
 * <p>
 * Pure logic: no Bukkit types, so it is covered by plain JUnit 5 tests.
 */
public final class DurationFormat {

    private static final long SECONDS_PER_MINUTE = 60L;
    private static final long SECONDS_PER_HOUR = 3_600L;
    private static final long SECONDS_PER_DAY = 86_400L;

    /**
     * Localized templates for each magnitude.
     *
     * @param expiredLabel text shown when the deadline already passed, or {@code null} to fall back
     *                     to the smallest template instead
     */
    public record Templates(
        @NotNull String daysHours,
        @NotNull String hoursMinutes,
        @NotNull String minutesSeconds,
        @Nullable String expiredLabel
    ) {
        public Templates(@NotNull String daysHours, @NotNull String hoursMinutes, @NotNull String minutesSeconds) {
            this(daysHours, hoursMinutes, minutesSeconds, null);
        }
    }

    private DurationFormat() {
    }

    /**
     * Formats the time left until {@code expireAtMillis}.
     *
     * @return {@link Templates#expiredLabel()} when already expired and one is configured, otherwise
     *         the formatted remaining time clamped to at least one second
     */
    @NotNull
    public static String formatRemaining(long expireAtMillis, long nowMillis, @NotNull Templates templates) {
        long diffMillis = expireAtMillis - nowMillis;
        if (diffMillis <= 0L && templates.expiredLabel() != null) {
            return templates.expiredLabel();
        }
        return formatSeconds(Math.max(1L, diffMillis / 1000L), templates);
    }

    @NotNull
    public static String formatSeconds(long remainingSeconds, @NotNull Templates templates) {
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
