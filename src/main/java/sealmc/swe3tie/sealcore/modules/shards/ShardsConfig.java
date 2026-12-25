package sealmc.swe3tie.sealcore.modules.shards;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.config.ConfigException;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Rank ownership permissions come from misc; the fastest owned rank wins, including inherited ranks. */
public record ShardsConfig(@NotNull String currency, long defaultSeconds, @NotNull List<RankInterval> ranks,
                           long passivePlusSeconds, long passiveSparkSeconds, long passivePrimeSeconds) {
    public record RankInterval(String permission, long seconds) {}

    public static ShardsConfig from(ConfigurationSection config, ConfigurationSection misc) throws ConfigException {
        String currency = config.getString("currency", "shards").trim();
        if (currency.isEmpty()) throw new ConfigException("shards.currency must not be blank");
        long base = interval(config, "afk.default-interval-seconds");
        var ranks = new ArrayList<RankInterval>();
        ConfigurationSection intervals = config.getConfigurationSection("afk.rank-intervals-seconds");
        if (intervals != null) {
            for (String rank : intervals.getKeys(false)) {
                String permission = misc.getString("rank.packages." + rank + ".permission", "").trim();
                if (permission.isEmpty()) throw new ConfigException("Unknown misc rank permission for shards rank " + rank);
                ranks.add(new RankInterval(permission, interval(intervals, rank)));
            }
        }
        return new ShardsConfig(currency, base, List.copyOf(ranks),
            interval(config, "passive.plus-interval-seconds"), interval(config, "passive.spark-interval-seconds"),
            interval(config, "passive.prime-interval-seconds"));
    }

    private static long interval(ConfigurationSection config, String path) throws ConfigException {
        if (!config.isInt(path) && !config.isLong(path)) throw new ConfigException("Expected integer seconds at shards." + path);
        long value = config.getLong(path);
        if (value < 1 || value > 86_400) throw new ConfigException("shards." + path + " must be 1..86400 seconds");
        return value;
    }

    public long passiveIntervalSeconds(Predicate<String> permissions) {
        if (permissions.test("sealcore.prime")) return this.passivePrimeSeconds;
        if (permissions.test("sealcore.spark") || permissions.test("sealcore.media")) return this.passiveSparkSeconds;
        if (permissions.test("sealcore.plus")) return this.passivePlusSeconds;
        return 0;
    }

    public long intervalSeconds(Predicate<String> permissions) {
        long interval = this.defaultSeconds;
        for (RankInterval rank : this.ranks) {
            if (permissions.test(rank.permission)) interval = Math.min(interval, rank.seconds);
        }
        return interval;
    }
}
