package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Immutable configuration snapshot for the {@code teleport} module's {@code tpa} submodule.
 */
public record TpaConfig(
    @NotNull CommandConfig tpaCommand,
    @NotNull CommandConfig tpahereCommand,
    @NotNull CommandConfig tpacceptCommand,
    @NotNull CommandConfig tpcancelCommand,
    long requestTimeoutSeconds,
    long cooldownSeconds,
    @NotNull String bypassPermission
) {

    public record CommandConfig(@NotNull String name, @NotNull List<String> aliases, @NotNull String permission) {
        public CommandConfig {
            aliases = List.copyOf(aliases);
        }
    }

    @NotNull
    public static TpaConfig load(@Nullable ConfigurationSection section) {
        ConfigurationSection cmds = section == null ? null : section.getConfigurationSection("commands");
        CommandConfig tpa = readCommand(cmds, "tpa", "sealcore.teleport.tpa");
        CommandConfig tpahere = readCommand(cmds, "tpahere", "sealcore.teleport.tpahere");
        CommandConfig tpaccept = readCommand(cmds, "tpaccept", "sealcore.teleport.tpaccept");
        CommandConfig tpcancel = readCommand(cmds, "tpcancel", "sealcore.teleport.tpcancel");

        long timeout = section == null ? 60L : Math.max(5L, section.getLong("request-timeout-seconds", 60L));
        long cooldown = section == null ? 5L : Math.max(0L, section.getLong("cooldown-seconds", 5L));
        String bypass = section == null
            ? "sealcore.teleport.tpa.bypass"
            : nonBlankOr(section.getString("bypass-permission"), "sealcore.teleport.tpa.bypass");

        return new TpaConfig(tpa, tpahere, tpaccept, tpcancel, timeout, cooldown, bypass);
    }

    @NotNull
    private static CommandConfig readCommand(@Nullable ConfigurationSection cmds,
                                             @NotNull String defaultName,
                                             @NotNull String defaultPermission) {
        ConfigurationSection sec = cmds == null ? null : cmds.getConfigurationSection(defaultName);
        if (sec == null) {
            return new CommandConfig(defaultName, List.of(), defaultPermission);
        }
        String name = nonBlankOr(sec.getString("name"), defaultName);
        List<String> aliases = sec.contains("aliases") ? sec.getStringList("aliases") : List.of();
        String perm = sec.getString("permission", defaultPermission);
        if (perm == null) perm = defaultPermission;
        return new CommandConfig(name, aliases, perm.trim());
    }

    @NotNull
    private static String nonBlankOr(@Nullable String value, @NotNull String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
