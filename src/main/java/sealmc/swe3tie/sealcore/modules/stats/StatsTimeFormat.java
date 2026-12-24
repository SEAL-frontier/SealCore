package sealmc.swe3tie.sealcore.modules.stats;

import org.jetbrains.annotations.NotNull;

/**
 * Formats player playtime ticks into compact {@code 67d 23h 34m} style strings.
 * <p>
 * Pure logic with no Bukkit dependency so it can be unit-tested directly.
 */
public final class StatsTimeFormat {

    private static final long TICKS_PER_SECOND = 20L;
    private static final long MINUTES_PER_HOUR = 60L;
    private static final long HOURS_PER_DAY = 24L;
    private static final long MINUTES_PER_DAY = MINUTES_PER_HOUR * HOURS_PER_DAY;

    private StatsTimeFormat() {
    }

    @NotNull
    public static String formatPlaytimeTicks(long ticks) {
        if (ticks <= 0L) return "0m";
        long totalSeconds = ticks / TICKS_PER_SECOND;
        return formatPlaytimeSeconds(totalSeconds);
    }

    @NotNull
    public static String formatPlaytimeSeconds(long totalSeconds) {
        if (totalSeconds <= 0L) return "0m";
        long totalMinutes = totalSeconds / 60L;
        long days = totalMinutes / MINUTES_PER_DAY;
        long hours = (totalMinutes % MINUTES_PER_DAY) / MINUTES_PER_HOUR;
        long minutes = totalMinutes % MINUTES_PER_HOUR;

        if (days > 0L) {
            return days + "d " + hours + "h " + minutes + "m";
        }
        if (hours > 0L) {
            return hours + "h " + minutes + "m";
        }
        return minutes + "m";
    }
}
