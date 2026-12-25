package sealmc.swe3tie.sealcore.modules.stats;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Immutable configuration snapshot parsed from {@code modules/stats/config.yml}.
 */
public record StatsConfig(
    @NotNull String moneyCurrency,
    @NotNull String shardsCurrency,
    long syncIntervalSeconds,
    long inputTimeoutSeconds,
    @NotNull String chatCancelKeyword,
    @NotNull InputSettings input,
    @NotNull CommandSettings statsCommand,
    @NotNull CommandSettings leaderboardCommand,
    @NotNull CommandSettings baltopCommand
) {

    public static final List<String> DEFAULT_SEARCH_LINES = List.of(
        "",
        "↑↑↑↑↑↑↑↑↑↑↑↑",
        "Tên Người Chơi"
    );

    public record InputSettings(
        boolean preferVirtualSign,
        @NotNull List<String> searchLines
    ) {
        public InputSettings {
            searchLines = List.copyOf(searchLines);
        }
    }

    public record CommandSettings(
        @NotNull String name,
        @NotNull List<String> aliases,
        @NotNull String permission,
        @NotNull String othersPermission
    ) {
        public CommandSettings {
            aliases = List.copyOf(aliases);
        }
    }

    @NotNull
    public static StatsConfig load(@Nullable ConfigurationSection sec) {
        String moneyCurrency = str(sec, "currencies.money", "money");
        String shardsCurrency = str(sec, "currencies.shards", "shards");
        long syncInterval = clampLong(sec != null ? sec.getLong("sync-interval-seconds", 60L) : 60L, 10L, 3600L);
        long timeout = clampLong(sec != null ? sec.getLong("input-timeout-seconds", 30L) : 30L, 5L, 180L);
        String cancelKw = str(sec, "chat-cancel-keyword", "cancel");

        boolean preferSign = sec == null || sec.getBoolean("input.prefer-virtual-sign", true);
        List<String> searchLines = strList(sec, "input.search-lines", DEFAULT_SEARCH_LINES);
        if (searchLines.isEmpty()) {
            searchLines = DEFAULT_SEARCH_LINES;
        }

        ConfigurationSection statsCmdSec = sec != null ? sec.getConfigurationSection("commands.stats") : null;
        CommandSettings statsCmd = new CommandSettings(
            str(statsCmdSec, "name", "stats"),
            strList(statsCmdSec, "aliases", List.of()),
            str(statsCmdSec, "permission", "sealcore.stats"),
            str(statsCmdSec, "others-permission", "sealcore.stats.others")
        );

        ConfigurationSection lbCmdSec = sec != null ? sec.getConfigurationSection("commands.leaderboard") : null;
        CommandSettings lbCmd = new CommandSettings(
            str(lbCmdSec, "name", "leaderboard"),
            strList(lbCmdSec, "aliases", List.of("lb", "bxh", "bangxephang")),
            str(lbCmdSec, "permission", "sealcore.leaderboard"),
            ""
        );

        ConfigurationSection baltopCmdSec = sec != null ? sec.getConfigurationSection("commands.baltop") : null;
        CommandSettings baltopCmd = new CommandSettings(
            str(baltopCmdSec, "name", "baltop"),
            strList(baltopCmdSec, "aliases", List.of("balancetop")),
            str(baltopCmdSec, "permission", "sealcore.leaderboard"),
            ""
        );

        return new StatsConfig(
            moneyCurrency,
            shardsCurrency,
            syncInterval,
            timeout,
            cancelKw,
            new InputSettings(preferSign, searchLines),
            statsCmd,
            lbCmd,
            baltopCmd
        );
    }

    private static String str(@Nullable ConfigurationSection sec, @NotNull String path, @NotNull String def) {
        if (sec == null) return def;
        String value = sec.getString(path);
        return (value == null || value.isBlank()) ? def : value.trim();
    }

    private static List<String> strList(@Nullable ConfigurationSection sec, @NotNull String path, @NotNull List<String> def) {
        if (sec == null || !sec.contains(path)) return def;
        List<String> list = sec.getStringList(path);
        return list.isEmpty() ? List.of() : List.copyOf(list);
    }

    private static long clampLong(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }
}
