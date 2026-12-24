package sealmc.swe3tie.sealcore.modules.stats;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.RankedEntry;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Pure resolver for {@code %sealcore_stats_<params>%} PlaceholderAPI tokens.
 * <p>
 * Supports:
 * <ul>
 *   <li>{@code <section>_top_<pos>_name}</li>
 *   <li>{@code <section>_top_<pos>_value} / {@code _value_formatted} / {@code _value_raw}</li>
 *   <li>{@code <section>_number} / {@code <section>_rank}</li>
 *   <li>{@code <section>_value} / {@code <section>_value_formatted} / {@code <section>_value_raw}</li>
 *   <li>Shorthand aliases: {@code kills}, {@code deaths}, {@code playtime}, {@code money},
 *       {@code money_formatted}, {@code shards}, {@code shards_formatted}, {@code spent},
 *       {@code total_spent}, {@code spent_formatted}, {@code sold}, {@code total_sold},
 *       {@code sold_formatted}</li>
 * </ul>
 */
public final class StatsPlaceholders {

    public static final String EMPTY_NAME = "---";
    public static final String EMPTY_VALUE = "---";
    public static final String UNRANKED = "-";

    private StatsPlaceholders() {
    }

    /** Non-blocking read-only snapshot provider for placeholder evaluation. */
    public interface Context {
        @Nullable UUID playerId();
        @Nullable String playerName();
        @NotNull List<RankedEntry> ranked(@NotNull StatsSection section);
        double playerValue(@NotNull StatsSection section);
    }

    @Nullable
    public static String resolve(@NotNull Context ctx, @NotNull String rawParams) {
        String params = rawParams.trim().toLowerCase(Locale.ROOT);
        if (params.isEmpty()) return null;

        // Shorthand direct player aliases
        switch (params) {
            case "kills" -> {
                return hasPlayer(ctx) ? formatPlain(StatsSection.KILLS, ctx.playerValue(StatsSection.KILLS)) : null;
            }
            case "deaths" -> {
                return hasPlayer(ctx) ? formatPlain(StatsSection.DEATHS, ctx.playerValue(StatsSection.DEATHS)) : null;
            }
            case "playtime" -> {
                return hasPlayer(ctx) ? StatsTimeFormat.formatPlaytimeTicks((long) Math.floor(safe(ctx.playerValue(StatsSection.PLAYTIME)))) : null;
            }
            case "money" -> {
                return hasPlayer(ctx) ? MoneyFormat.formatStandard(safe(ctx.playerValue(StatsSection.MONEY))) : null;
            }
            case "money_formatted" -> {
                return hasPlayer(ctx) ? MoneyFormat.formatCompact(safe(ctx.playerValue(StatsSection.MONEY))) : null;
            }
            case "shards" -> {
                return hasPlayer(ctx) ? MoneyFormat.formatStandard(safe(ctx.playerValue(StatsSection.SHARDS))) : null;
            }
            case "shards_formatted" -> {
                return hasPlayer(ctx) ? MoneyFormat.formatCompact(safe(ctx.playerValue(StatsSection.SHARDS))) : null;
            }
            case "spent", "total_spent" -> {
                return hasPlayer(ctx) ? MoneyFormat.formatStandard(safe(ctx.playerValue(StatsSection.SPENT))) : null;
            }
            case "spent_formatted", "total_spent_formatted" -> {
                return hasPlayer(ctx) ? MoneyFormat.formatCompact(safe(ctx.playerValue(StatsSection.SPENT))) : null;
            }
            case "sold", "total_sold" -> {
                return hasPlayer(ctx) ? MoneyFormat.formatStandard(safe(ctx.playerValue(StatsSection.SOLD))) : null;
            }
            case "sold_formatted", "total_sold_formatted" -> {
                return hasPlayer(ctx) ? MoneyFormat.formatCompact(safe(ctx.playerValue(StatsSection.SOLD))) : null;
            }
            default -> {
            }
        }

        // Section-prefixed tokens: <section>_<rest>
        SectionMatch match = matchSectionPrefix(params);
        if (match == null) return null;

        StatsSection section = match.section();
        String rest = match.rest();

        // Global leaderboard entries: <section>_top_<pos>_<field>
        if (rest.startsWith("top_")) {
            return resolveTop(ctx, section, rest.substring("top_".length()));
        }

        // Player-scoped rank & value
        if (!hasPlayer(ctx)) return null;
        return switch (rest) {
            case "number", "rank" -> resolvePlayerRank(ctx, section);
            case "value" -> formatDisplay(section, ctx.playerValue(section));
            case "value_formatted" -> formatPlain(section, ctx.playerValue(section));
            case "value_raw" -> formatRaw(ctx.playerValue(section));
            default -> null;
        };
    }

    @Nullable
    private static String resolveTop(@NotNull Context ctx, @NotNull StatsSection section, @NotNull String rest) {
        String field;
        String posText;
        if (rest.endsWith("_value_formatted")) {
            field = "value_formatted";
            posText = rest.substring(0, rest.length() - "_value_formatted".length());
        } else if (rest.endsWith("_value_raw")) {
            field = "value_raw";
            posText = rest.substring(0, rest.length() - "_value_raw".length());
        } else if (rest.endsWith("_value")) {
            field = "value";
            posText = rest.substring(0, rest.length() - "_value".length());
        } else if (rest.endsWith("_name")) {
            field = "name";
            posText = rest.substring(0, rest.length() - "_name".length());
        } else {
            return null;
        }
        if (!isDigits(posText)) return null;

        int pos;
        try {
            pos = Integer.parseInt(posText);
        } catch (NumberFormatException ignored) {
            return null;
        }
        if (pos < 1) return null;

        List<RankedEntry> entries = ctx.ranked(section);
        RankedEntry target = null;
        for (RankedEntry entry : entries) {
            if (entry.rank() == pos) {
                target = entry;
                break;
            }
        }
        if (target == null) {
            return switch (field) {
                case "name" -> EMPTY_NAME;
                case "value_raw" -> "0";
                default -> EMPTY_VALUE;
            };
        }
        return switch (field) {
            case "name" -> target.name();
            case "value" -> formatDisplay(section, target.value());
            case "value_formatted" -> formatPlain(section, target.value());
            case "value_raw" -> formatRaw(target.value());
            default -> null;
        };
    }

    @NotNull
    private static String resolvePlayerRank(@NotNull Context ctx, @NotNull StatsSection section) {
        UUID uuid = ctx.playerId();
        String name = ctx.playerName();
        if (uuid == null) return UNRANKED;
        RankedEntry self = StatsService.findSelfEntry(
            ctx.ranked(section),
            uuid,
            name != null ? name : "",
            ctx.playerValue(section)
        );
        return self.rank() > 0 ? Integer.toString(self.rank()) : UNRANKED;
    }

    /** Formats a value with currency symbol / shard star matching {@code /stats} and {@code /leaderboard}. */
    @NotNull
    public static String formatDisplay(@NotNull StatsSection section, double rawValue) {
        String formatted = formatPlain(section, rawValue);
        return switch (section.valueType()) {
            case MONEY -> "$" + formatted;
            case SHARDS -> formatted + "⭐";
            case COUNT, PLAYTIME -> formatted;
        };
    }

    /** Formats a value without currency prefix or shard star symbol. */
    @NotNull
    public static String formatPlain(@NotNull StatsSection section, double rawValue) {
        return section.formatRaw(safe(rawValue));
    }

    @NotNull
    static String formatRaw(double rawValue) {
        double safe = safe(rawValue);
        return BigDecimal.valueOf(safe).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static double safe(double value) {
        return (Double.isFinite(value) && value >= 0D) ? value : 0D;
    }

    private static boolean hasPlayer(@NotNull Context ctx) {
        return ctx.playerId() != null;
    }

    private record SectionMatch(@NotNull StatsSection section, @NotNull String rest) {
    }

    @Nullable
    private static SectionMatch matchSectionPrefix(@NotNull String params) {
        String[] candidates = {
            "total_spent_", "money_spent_", "total_sold_", "play_time_",
            "playtime_", "money_", "shards_", "kills_", "deaths_", "spent_", "sold_"
        };
        for (String prefix : candidates) {
            if (params.startsWith(prefix)) {
                String token = prefix.substring(0, prefix.length() - 1);
                StatsSection section = StatsSection.fromToken(token);
                if (section != null) {
                    return new SectionMatch(section, params.substring(prefix.length()));
                }
            }
        }
        return null;
    }

    private static boolean isDigits(@NotNull String text) {
        if (text.isEmpty()) return false;
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isDigit(text.charAt(i))) return false;
        }
        return true;
    }
}
