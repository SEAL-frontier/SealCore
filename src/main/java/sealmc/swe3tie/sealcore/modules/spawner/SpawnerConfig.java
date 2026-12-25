package sealmc.swe3tie.sealcore.modules.spawner;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Immutable configuration snapshot parsed from {@code modules/spawner/config.yml}.
 */
public record SpawnerConfig(
    int maxStack,
    int pagesPerSpawner,
    int itemsPerCycle,
    int cycleSeconds,
    int activationRadius,
    int shiftBreakAmount,
    @NotNull Map<SpawnerType, String> mobLabels,
    @NotNull Map<SpawnerType, String> dropLabels,
    @NotNull String spawnerItemName
) {
    public SpawnerConfig {
        mobLabels = Map.copyOf(mobLabels);
        dropLabels = Map.copyOf(dropLabels);
    }

    @NotNull
    public String mobLabel(@NotNull SpawnerType type) {
        return this.mobLabels.getOrDefault(type, type.defaultMobLabel());
    }

    @NotNull
    public String dropLabel(@NotNull SpawnerType type) {
        return this.dropLabels.getOrDefault(type, type.defaultDropLabel());
    }

    @NotNull
    public static SpawnerConfig load(@Nullable ConfigurationSection sec) {
        int maxStack = clamp(sec != null ? sec.getInt("max-stack", 192) : 192, 1, 1024);
        int pagesPerSpawner = clamp(sec != null ? sec.getInt("pages-per-spawner", 3) : 3, 1, 50);
        int itemsPerCycle = clamp(sec != null ? sec.getInt("production.items-per-cycle", 2) : 2, 1, 64);
        int cycleSeconds = clamp(sec != null ? sec.getInt("production.cycle-seconds", 30) : 30, 1, 3600);
        int activationRadius = clamp(sec != null ? sec.getInt("production.activation-radius", 16) : 16, 1, 128);
        int shiftBreakAmount = clamp(sec != null ? sec.getInt("shift-break-amount", 64) : 64, 1, maxStack);

        ConfigurationSection mobSec = sec != null ? sec.getConfigurationSection("labels.mobs") : null;
        ConfigurationSection dropSec = sec != null ? sec.getConfigurationSection("labels.drops") : null;
        Map<SpawnerType, String> mobs = new EnumMap<>(SpawnerType.class);
        Map<SpawnerType, String> drops = new EnumMap<>(SpawnerType.class);
        for (SpawnerType type : SpawnerType.values()) {
            mobs.put(type, str(mobSec, type.id(), type.defaultMobLabel()));
            drops.put(type, str(dropSec, type.id(), type.defaultDropLabel()));
        }

        String itemName = str(sec, "item-name", "<yellow>ʟồɴɢ ѕɪɴʜ ѕảɴ {TYPE}");
        return new SpawnerConfig(
            maxStack,
            pagesPerSpawner,
            itemsPerCycle,
            cycleSeconds,
            activationRadius,
            shiftBreakAmount,
            mobs,
            drops,
            itemName
        );
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String str(@Nullable ConfigurationSection sec, @NotNull String path, @NotNull String def) {
        if (sec == null) return def;
        String value = sec.getString(path);
        return (value == null || value.isBlank()) ? def : value;
    }
}
