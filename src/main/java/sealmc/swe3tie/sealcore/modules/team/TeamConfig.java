package sealmc.swe3tie.sealcore.modules.team;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Immutable configuration snapshot for {@code modules/team/config.yml}.
 */
public record TeamConfig(
    @NotNull CommandSpec teamCommand,
    @NotNull LimitsConfig limits,
    long inviteExpireSeconds,
    int defaultMemberPermissions,
    @NotNull Set<String> blockedSetHomeWorlds,
    @NotNull Set<String> bypassWarmupWorlds,
    @NotNull SearchConfig search
) {

    public static final int DEFAULT_MEMBER_PERMS = TeamPermission.USE_HOME.bit() | TeamPermission.TEAM_CHAT.bit();

    public record CommandSpec(@NotNull String name, @NotNull List<String> aliases, @NotNull String permission) {
        public CommandSpec {
            aliases = List.copyOf(aliases);
        }
    }

    public record LimitsConfig(int defaultMaxMembers, int maxMembersCap, @NotNull String sizePermissionPrefix) {
    }

    public record SearchConfig(boolean preferVirtualSign, long timeoutSeconds, @NotNull List<String> signLines) {
        public SearchConfig {
            signLines = List.copyOf(signLines);
        }
    }

    public TeamConfig {
        blockedSetHomeWorlds = Set.copyOf(blockedSetHomeWorlds);
        bypassWarmupWorlds = Set.copyOf(bypassWarmupWorlds);
    }

    public boolean isBlockedSetHomeWorld(@Nullable String worldName) {
        if (worldName == null || worldName.isBlank()) return false;
        return this.blockedSetHomeWorlds.contains(worldName.trim().toLowerCase(Locale.ROOT));
    }

    public boolean bypassesWarmup(@Nullable String worldName) {
        if (worldName == null || worldName.isBlank()) return false;
        return this.bypassWarmupWorlds.contains(worldName.trim().toLowerCase(Locale.ROOT));
    }

    @NotNull
    public static TeamConfig load(@Nullable ConfigurationSection section) {
        ConfigurationSection cmdsSec = section == null ? null : section.getConfigurationSection("commands");
        ConfigurationSection teamCmdSec = cmdsSec == null ? null : cmdsSec.getConfigurationSection("team");
        CommandSpec teamCmd;
        if (teamCmdSec == null) {
            teamCmd = new CommandSpec("team", List.of("teams", "t"), "sealcore.team");
        } else {
            String name = nonBlankOr(teamCmdSec.getString("name"), "team").toLowerCase(Locale.ROOT);
            List<String> aliases = teamCmdSec.contains("aliases") ? teamCmdSec.getStringList("aliases") : List.of("teams", "t");
            String perm = teamCmdSec.getString("permission", "sealcore.team");
            teamCmd = new CommandSpec(name, aliases, perm == null ? "sealcore.team" : perm.trim());
        }

        ConfigurationSection limitsSec = section == null ? null : section.getConfigurationSection("limits");
        int cap = limitsSec == null ? 50 : Math.clamp(limitsSec.getInt("max-members-cap", 50), 2, 100);
        int defMax = limitsSec == null ? 10 : Math.clamp(limitsSec.getInt("default-max-members", 10), 2, cap);
        String prefix = limitsSec == null
            ? "sealcore.team.size."
            : nonBlankOr(limitsSec.getString("size-permission-prefix"), "sealcore.team.size.");

        long inviteExpire = section == null ? 60L : Math.clamp(section.getLong("invite-expire-seconds", 60L), 10L, 600L);

        int defaultPerms = DEFAULT_MEMBER_PERMS;
        if (section != null && section.contains("default-member-permissions")) {
            int parsed = 0;
            for (String raw : section.getStringList("default-member-permissions")) {
                TeamPermission p = TeamPermission.fromKey(raw);
                if (p != null) parsed |= p.bit();
            }
            defaultPerms = parsed;
        }

        Set<String> blockedWorlds = loadWorldSet(section, "blocked-set-home-worlds", Set.of("spawn", "afk"));
        Set<String> bypassWorlds = loadWorldSet(section, "bypass-warmup-worlds", Set.of("spawn", "afk"));

        ConfigurationSection searchSec = section == null ? null : section.getConfigurationSection("search");
        boolean preferSign = searchSec == null || searchSec.getBoolean("prefer-virtual-sign", true);
        long timeout = searchSec == null ? 30L : Math.max(5L, searchSec.getLong("timeout-seconds", 30L));
        List<String> signLines = loadSignLines(searchSec);

        return new TeamConfig(
            teamCmd,
            new LimitsConfig(defMax, cap, prefix),
            inviteExpire,
            defaultPerms,
            blockedWorlds,
            bypassWorlds,
            new SearchConfig(preferSign, timeout, signLines)
        );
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
    private static List<String> loadSignLines(@Nullable ConfigurationSection sec) {
        List<String> defaults = List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tìm Kiếm", "");
        if (sec == null || !sec.contains("sign-lines")) {
            return defaults;
        }
        List<String> raw = sec.getStringList("sign-lines");
        List<String> out = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            String line = i < raw.size() && raw.get(i) != null ? raw.get(i) : defaults.get(i);
            out.add(line);
        }
        return out;
    }

    @NotNull
    private static String nonBlankOr(@Nullable String value, @NotNull String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
