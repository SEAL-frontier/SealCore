package sealmc.swe3tie.sealcore.core.cuboid;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Pure daily schedule configuration and trigger evaluator for KoTH events.
 * <p>
 * Supports fixed {@code HH:mm} start times every day, upcoming-start announcements (including
 * midnight wrap such as a 5-minute warning at {@code 23:55} for a {@code 00:00} KoTH), and
 * winner reward definitions.
 */
public final class KothSchedule {

    public static final String DEFAULT_TIMEZONE = "Asia/Ho_Chi_Minh";
    public static final List<String> DEFAULT_TIMES = List.of("12:00", "20:00");
    public static final List<Integer> DEFAULT_ANNOUNCE_MINUTES = List.of(10, 5, 1);
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private KothSchedule() {
    }

    public record KothSettings(
        boolean enabled,
        @NotNull ZoneId zoneId,
        @NotNull List<LocalTime> scheduleTimes,
        @NotNull List<Integer> announceMinutes,
        int captureSeconds,
        int graceSeconds,
        int maxDurationMinutes,
        int tempBlockSeconds,
        int maxBlocksPerPlayer,
        double moneyReward,
        double shardsReward,
        @NotNull List<String> rewardCommands
    ) {
        public KothSettings {
            scheduleTimes = List.copyOf(scheduleTimes);
            announceMinutes = List.copyOf(announceMinutes);
            rewardCommands = List.copyOf(rewardCommands);
        }

        public static @NotNull KothSettings load(@Nullable ConfigurationSection sec) {
            boolean enabled = sec == null || sec.getBoolean("enabled", true);
            String tzRaw = sec != null ? sec.getString("timezone", DEFAULT_TIMEZONE) : DEFAULT_TIMEZONE;
            ZoneId zone = parseZone(tzRaw);

            List<String> rawTimes = (sec != null && sec.contains("schedule"))
                ? sec.getStringList("schedule")
                : DEFAULT_TIMES;
            List<LocalTime> times = parseTimes(rawTimes);

            List<Integer> rawAnnounce = (sec != null && sec.contains("announce-minutes"))
                ? sec.getIntegerList("announce-minutes")
                : DEFAULT_ANNOUNCE_MINUTES;
            List<Integer> announce = normalizeAnnounceMinutes(rawAnnounce);

            int captureSeconds = Math.max(1, sec != null ? sec.getInt("capture-seconds", KothTracker.DEFAULT_CAPTURE_SECONDS)
                : KothTracker.DEFAULT_CAPTURE_SECONDS);
            int graceSeconds = Math.max(0, sec != null ? sec.getInt("grace-seconds", KothTracker.DEFAULT_GRACE_SECONDS)
                : KothTracker.DEFAULT_GRACE_SECONDS);
            int maxDurationMinutes = Math.max(0, sec != null ? sec.getInt("max-duration-minutes", 30) : 30);
            int tempBlockSeconds = Math.max(1, sec != null ? sec.getInt("temp-block-seconds", 8) : 8);
            int maxBlocksPerPlayer = Math.max(1, sec != null ? sec.getInt("max-blocks-per-player", 4) : 4);

            double money = sanitizePositive(sec != null ? sec.getDouble("rewards.money", 50000D) : 50000D);
            double shards = sanitizePositive(sec != null ? sec.getDouble("rewards.shards", 50D) : 50D);
            List<String> commands = sec != null ? List.copyOf(sec.getStringList("rewards.commands")) : List.of();

            return new KothSettings(
                enabled,
                zone,
                times,
                announce,
                captureSeconds,
                graceSeconds,
                maxDurationMinutes,
                tempBlockSeconds,
                maxBlocksPerPlayer,
                money,
                shards,
                commands
            );
        }
    }

    public enum TriggerType {
        UPCOMING,
        START
    }

    public record Trigger(
        @NotNull TriggerType type,
        @NotNull LocalDate targetDate,
        @NotNull LocalTime targetTime,
        int minutesBefore
    ) {
        @NotNull
        public String key() {
            String suffix = this.type == TriggerType.START ? "START" : "WARN_" + this.minutesBefore;
            return this.targetDate + "|" + this.targetTime.format(HH_MM) + "|" + suffix;
        }

        @NotNull
        public String formattedTime() {
            return this.targetTime.format(HH_MM);
        }
    }

    /**
     * Checks whether any scheduled KoTH start or upcoming-start announcement should fire at {@code now}.
     * Deduplicates via {@code firedKeys} so each trigger fires at most once per day/slot.
     */
    @Nullable
    public static Trigger pollTrigger(
        @NotNull KothSettings settings,
        @NotNull ZonedDateTime now,
        @NotNull Set<String> firedKeys
    ) {
        if (!settings.enabled() || settings.scheduleTimes().isEmpty()) return null;

        LocalDate today = now.toLocalDate();
        LocalDate tomorrow = today.plusDays(1);

        // Check START triggers first for today's scheduled slots (within the 60s window after start time).
        for (LocalTime time : settings.scheduleTimes()) {
            ZonedDateTime startAt = ZonedDateTime.of(today, time, settings.zoneId());
            long secondsSince = Duration.between(startAt, now).getSeconds();
            if (secondsSince >= 0L && secondsSince < 60L) {
                Trigger trigger = new Trigger(TriggerType.START, today, time, 0);
                if (firedKeys.add(trigger.key())) {
                    return trigger;
                }
            }
        }

        // Check UPCOMING warnings for both today and tomorrow (handles midnight wrap cleanly).
        for (LocalDate date : new LocalDate[]{today, tomorrow}) {
            for (LocalTime time : settings.scheduleTimes()) {
                ZonedDateTime startAt = ZonedDateTime.of(date, time, settings.zoneId());
                long secondsUntil = Duration.between(now, startAt).getSeconds();
                if (secondsUntil <= 0L) continue;

                for (int warnMinutes : settings.announceMinutes()) {
                    long warnWindowStart = (long) warnMinutes * 60L;
                    long warnWindowEnd = warnWindowStart - 60L;
                    if (secondsUntil <= warnWindowStart && secondsUntil > warnWindowEnd) {
                        Trigger trigger = new Trigger(TriggerType.UPCOMING, date, time, warnMinutes);
                        if (firedKeys.add(trigger.key())) {
                            return trigger;
                        }
                    }
                }
            }
        }
        return null;
    }

    @NotNull
    public static ZoneId parseZone(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return ZoneId.of(DEFAULT_TIMEZONE);
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (DateTimeException ignored) {
            return ZoneId.of(DEFAULT_TIMEZONE);
        }
    }

    @NotNull
    public static List<LocalTime> parseTimes(@NotNull List<String> rawTimes) {
        TreeSet<LocalTime> unique = new TreeSet<>();
        for (String raw : rawTimes) {
            if (raw == null || raw.isBlank()) continue;
            String trimmed = raw.trim();
            try {
                // Support both "9:00" and "09:00"
                if (trimmed.length() == 4 && trimmed.charAt(1) == ':') {
                    trimmed = "0" + trimmed;
                }
                LocalTime parsed = LocalTime.parse(trimmed, HH_MM);
                unique.add(parsed);
            } catch (DateTimeException ignored) {
                // Ignore invalid schedule entries
            }
        }
        return List.copyOf(unique);
    }

    @NotNull
    public static List<Integer> normalizeAnnounceMinutes(@NotNull List<Integer> raw) {
        List<Integer> out = new ArrayList<>();
        for (Integer value : raw) {
            if (value != null && value > 0 && value <= 1440 && !out.contains(value)) {
                out.add(value);
            }
        }
        out.sort(Comparator.reverseOrder());
        return List.copyOf(out);
    }

    private static double sanitizePositive(double value) {
        return (Double.isFinite(value) && value > 0D) ? value : 0D;
    }
}
