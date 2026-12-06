package sealmc.swe3tie.sealcore.modules.teleport.warp;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Immutable configuration snapshot for the {@code teleport} module's {@code warp} submodule.
 */
public record WarpConfig(
    @NotNull CommandConfig command,
    @NotNull Set<String> warmupBypassWorlds
) {

    public record CommandConfig(@NotNull String name, @NotNull List<String> aliases, @NotNull String permission) {
        public CommandConfig {
            aliases = List.copyOf(aliases);
        }
    }

    public WarpConfig {
        warmupBypassWorlds = Collections.unmodifiableSet(new LinkedHashSet<>(warmupBypassWorlds));
    }

    public boolean bypassesWarmup(@Nullable String worldName) {
        if (worldName == null || worldName.isBlank()) return false;
        return this.warmupBypassWorlds.contains(worldName.trim().toLowerCase(Locale.ROOT));
    }

    @NotNull
    public static WarpConfig load(@Nullable ConfigurationSection section) {
        ConfigurationSection cmdSec = section == null ? null : section.getConfigurationSection("command");
        String cmdName = cmdSec == null ? "warp" : nonBlankOr(cmdSec.getString("name"), "warp");
        List<String> aliases = cmdSec == null || !cmdSec.contains("aliases")
            ? List.of("warps")
            : cmdSec.getStringList("aliases");
        String cmdPerm = cmdSec == null ? "sealcore.teleport.warp" : cmdSec.getString("permission", "sealcore.teleport.warp");
        if (cmdPerm == null) cmdPerm = "sealcore.teleport.warp";

        Set<String> bypassWorlds = new LinkedHashSet<>();
        if (section != null && section.contains("warmup-bypass-worlds")) {
            for (String world : section.getStringList("warmup-bypass-worlds")) {
                if (world != null && !world.isBlank()) {
                    bypassWorlds.add(world.trim().toLowerCase(Locale.ROOT));
                }
            }
        } else {
            bypassWorlds.add("spawn");
            bypassWorlds.add("afk");
        }

        return new WarpConfig(new CommandConfig(cmdName, aliases, cmdPerm.trim()), bypassWorlds);
    }

    @NotNull
    private static String nonBlankOr(@Nullable String value, @NotNull String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
