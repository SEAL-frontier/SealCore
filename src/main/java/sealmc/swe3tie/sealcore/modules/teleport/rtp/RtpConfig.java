package sealmc.swe3tie.sealcore.modules.teleport.rtp;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable configuration snapshot for the {@code teleport} module's {@code rtp} submodule.
 */
public record RtpConfig(
    @NotNull CommandConfig command,
    long cooldownSeconds,
    @NotNull String bypassPermission,
    double borderMargin,
    double maxRadius,
    double minRadius,
    int maxAttempts,
    boolean generateChunks,
    @NotNull CacheConfig cache,
    @NotNull Map<RtpDimension, DimensionConfig> dimensions
) {

    public record CommandConfig(@NotNull String name, @NotNull List<String> aliases, @NotNull String permission) {
        public CommandConfig {
            aliases = List.copyOf(aliases);
        }
    }

    public record CacheConfig(int sizePerDimension, long refillIntervalTicks, int maxInFlightPerDimension, long ttlSeconds) {
    }

    public record DimensionConfig(boolean enabled, @NotNull String worldName, int minY, int maxY) {
    }

    public RtpConfig {
        dimensions = Collections.unmodifiableMap(new EnumMap<>(dimensions));
    }

    @NotNull
    public DimensionConfig dimension(@NotNull RtpDimension dimension) {
        DimensionConfig cfg = this.dimensions.get(dimension);
        return cfg != null ? cfg : defaultDimension(dimension);
    }

    @NotNull
    public static RtpConfig load(@Nullable ConfigurationSection section) {
        ConfigurationSection cmdSec = section == null ? null : section.getConfigurationSection("command");
        String cmdName = cmdSec == null ? "rtp" : nonBlankOr(cmdSec.getString("name"), "rtp");
        List<String> aliases = cmdSec == null || !cmdSec.contains("aliases")
            ? List.of("wild")
            : cmdSec.getStringList("aliases");
        String cmdPerm = cmdSec == null ? "sealcore.teleport.rtp" : cmdSec.getString("permission", "sealcore.teleport.rtp");
        if (cmdPerm == null) cmdPerm = "sealcore.teleport.rtp";

        long cooldownSeconds = section == null ? 30L : Math.max(0L, section.getLong("cooldown-seconds", 30L));
        String bypassPerm = section == null
            ? "sealcore.teleport.rtp.bypass"
            : nonBlankOr(section.getString("bypass-permission"), "sealcore.teleport.rtp.bypass");

        double borderMargin = section == null ? 16.0 : Math.max(0.0, section.getDouble("border-margin", 16.0));
        double maxRadius = section == null ? 0.0 : Math.max(0.0, section.getDouble("max-radius", 0.0));
        double minRadius = section == null ? 0.0 : Math.max(0.0, section.getDouble("min-radius", 0.0));
        int maxAttempts = section == null ? 32 : Math.max(1, section.getInt("max-attempts", 32));
        boolean generateChunks = section == null || section.getBoolean("generate-chunks", true);

        ConfigurationSection cacheSec = section == null ? null : section.getConfigurationSection("cache");
        int cacheSize = cacheSec == null ? 10 : Math.max(0, cacheSec.getInt("size-per-dimension", 10));
        long refillTicks = cacheSec == null ? 20L : Math.max(5L, cacheSec.getLong("refill-interval-ticks", 20L));
        int maxInFlight = cacheSec == null ? 3 : Math.max(1, cacheSec.getInt("max-in-flight-per-dimension", 3));
        long ttlSeconds = cacheSec == null ? 600L : Math.max(0L, cacheSec.getLong("ttl-seconds", 600L));
        CacheConfig cache = new CacheConfig(cacheSize, refillTicks, maxInFlight, ttlSeconds);

        Map<RtpDimension, DimensionConfig> dims = new EnumMap<>(RtpDimension.class);
        ConfigurationSection dimsSec = section == null ? null : section.getConfigurationSection("dimensions");
        for (RtpDimension dim : RtpDimension.values()) {
            DimensionConfig def = defaultDimension(dim);
            ConfigurationSection dimSec = dimsSec == null ? null : dimsSec.getConfigurationSection(dim.key());
            if (dimSec == null) {
                dims.put(dim, def);
            } else {
                boolean enabled = dimSec.getBoolean("enabled", def.enabled());
                String worldName = dimSec.getString("world", def.worldName());
                if (worldName == null) worldName = def.worldName();
                int minY = dimSec.getInt("min-y", def.minY());
                int maxY = dimSec.getInt("max-y", def.maxY());
                if (maxY < minY) maxY = minY;
                dims.put(dim, new DimensionConfig(enabled, worldName.trim(), minY, maxY));
            }
        }

        return new RtpConfig(
            new CommandConfig(cmdName, aliases, cmdPerm.trim()),
            cooldownSeconds,
            bypassPerm,
            borderMargin,
            maxRadius,
            minRadius,
            maxAttempts,
            generateChunks,
            cache,
            dims
        );
    }

    @NotNull
    private static DimensionConfig defaultDimension(@NotNull RtpDimension dimension) {
        return switch (dimension) {
            case OVERWORLD -> new DimensionConfig(true, "world", -60, 318);
            case NETHER -> new DimensionConfig(true, "world_nether", 32, 120);
            case THE_END -> new DimensionConfig(true, "world_the_end", 40, 120);
        };
    }

    @NotNull
    private static String nonBlankOr(@Nullable String value, @NotNull String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
