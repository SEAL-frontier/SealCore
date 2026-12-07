package sealmc.swe3tie.sealcore.modules.home;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Immutable configuration snapshot for {@code modules/home/config.yml}.
 */
public record HomeConfig(
    @NotNull CommandSpec homeCommand,
    @NotNull CommandSpec sethomeCommand,
    @NotNull CommandSpec delhomeCommand,
    @NotNull LimitsConfig limits,
    @NotNull Set<String> blockedSetWorlds,
    @NotNull Set<String> bypassWarmupWorlds,
    @NotNull RenameConfig rename
) {

    public static final int MAX_SLOTS_CAP = 10;

    public record CommandSpec(@NotNull String name, @NotNull List<String> aliases, @NotNull String permission) {
        public CommandSpec {
            aliases = List.copyOf(aliases);
        }
    }

    public record LimitsConfig(int defaultLimit, int maxSlots, @NotNull String permissionPrefix) {
    }

    public record RenameConfig(boolean preferVirtualSign, long timeoutSeconds, @NotNull List<String> signLines) {
        public RenameConfig {
            signLines = List.copyOf(signLines);
        }
    }

    public HomeConfig {
        blockedSetWorlds = Set.copyOf(blockedSetWorlds);
        bypassWarmupWorlds = Set.copyOf(bypassWarmupWorlds);
    }

    public boolean isBlockedSetWorld(@Nullable String worldName) {
        if (worldName == null || worldName.isBlank()) return false;
        return this.blockedSetWorlds.contains(worldName.trim().toLowerCase(Locale.ROOT));
    }

    public boolean bypassesWarmup(@Nullable String worldName) {
        if (worldName == null || worldName.isBlank()) return false;
        return this.bypassWarmupWorlds.contains(worldName.trim().toLowerCase(Locale.ROOT));
    }

    @NotNull
    public static HomeConfig load(@Nullable ConfigurationSection section) {
        ConfigurationSection cmdsSec = section == null ? null : section.getConfigurationSection("commands");
        CommandSpec homeCmd = loadCommand(
            cmdsSec == null ? null : cmdsSec.getConfigurationSection("home"),
            "home",
            List.of("homes"),
            "sealcore.home"
        );
        CommandSpec sethomeCmd = loadCommand(
            cmdsSec == null ? null : cmdsSec.getConfigurationSection("sethome"),
            "sethome",
            List.of(),
            "sealcore.home.sethome"
        );
        CommandSpec delhomeCmd = loadCommand(
            cmdsSec == null ? null : cmdsSec.getConfigurationSection("delhome"),
            "delhome",
            List.of("deletehome", "rmhome"),
            "sealcore.home.delhome"
        );

        ConfigurationSection limitsSec = section == null ? null : section.getConfigurationSection("limits");
        int maxSlots = limitsSec == null ? MAX_SLOTS_CAP : Math.clamp(limitsSec.getInt("max-slots", MAX_SLOTS_CAP), 1, MAX_SLOTS_CAP);
        int defaultLimit = limitsSec == null ? 2 : Math.clamp(limitsSec.getInt("default-limit", 2), 1, maxSlots);
        String prefix = limitsSec == null
            ? "sealcore.home.limit."
            : nonBlankOr(limitsSec.getString("permission-prefix"), "sealcore.home.limit.");

        Set<String> blockedWorlds = loadWorldSet(section, "blocked-set-worlds", Set.of("spawn", "afk"));
        Set<String> bypassWorlds = loadWorldSet(section, "bypass-warmup-worlds", Set.of("spawn", "afk"));

        ConfigurationSection renameSec = section == null ? null : section.getConfigurationSection("rename");
        boolean preferSign = renameSec == null || renameSec.getBoolean("prefer-virtual-sign", true);
        long timeoutSeconds = renameSec == null ? 30L : Math.max(5L, renameSec.getLong("timeout-seconds", 30L));
        List<String> signLines = loadSignLines(renameSec);

        return new HomeConfig(
            homeCmd,
            sethomeCmd,
            delhomeCmd,
            new LimitsConfig(defaultLimit, maxSlots, prefix),
            blockedWorlds,
            bypassWorlds,
            new RenameConfig(preferSign, timeoutSeconds, signLines)
        );
    }

    @NotNull
    private static CommandSpec loadCommand(
        @Nullable ConfigurationSection sec,
        @NotNull String defaultName,
        @NotNull List<String> defaultAliases,
        @NotNull String defaultPermission
    ) {
        if (sec == null) {
            return new CommandSpec(defaultName, defaultAliases, defaultPermission);
        }
        String name = nonBlankOr(sec.getString("name"), defaultName).toLowerCase(Locale.ROOT);
        List<String> aliases = sec.contains("aliases") ? sec.getStringList("aliases") : defaultAliases;
        String perm = sec.getString("permission", defaultPermission);
        if (perm == null) perm = defaultPermission;
        return new CommandSpec(name, aliases, perm.trim());
    }

    @NotNull
    private static Set<String> loadWorldSet(
        @Nullable ConfigurationSection section,
        @NotNull String key,
        @NotNull Set<String> defaults
    ) {
        if (section == null || !section.contains(key)) {
            return defaults;
        }
        Set<String> out = new HashSet<>();
        for (String world : section.getStringList(key)) {
            if (world != null && !world.isBlank()) {
                out.add(world.trim().toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    @NotNull
    private static List<String> loadSignLines(@Nullable ConfigurationSection renameSec) {
        List<String> defaults = List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tên Home", "");
        if (renameSec == null || !renameSec.contains("sign-lines")) {
            return defaults;
        }
        List<String> raw = renameSec.getStringList("sign-lines");
        List<String> out = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            String line = i < raw.size() && raw.get(i) != null ? raw.get(i) : defaults.get(i);
            out.add(line);
        }
        return out;
    }

    @NotNull
    private static String nonBlankOr(@Nullable String value, @NotNull String fallback) {
        if (value == null || value.isBlank()) return fallback;
        return value.trim();
    }
}
