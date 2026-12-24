package sealmc.swe3tie.sealcore.modules.discord;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.text.Strings;

import java.util.List;
import java.util.Locale;

/**
 * Immutable configuration snapshot for {@code modules/discord/config.yml}.
 */
public record DiscordConfig(
    @NotNull CommandSpec linkCommand,
    @NotNull CommandSpec unlinkCommand,
    int codeLength,
    long codeExpireSeconds,
    @NotNull RewardConfig reward
) {

    public record CommandSpec(@NotNull String name, @NotNull List<String> aliases, @NotNull String permission) {
        public CommandSpec {
            aliases = List.copyOf(aliases);
        }
    }

    public record RewardConfig(boolean enabled, @NotNull String currency, double amount, boolean onceOnly) {
    }

    @NotNull
    public static DiscordConfig load(@Nullable ConfigurationSection section) {
        ConfigurationSection cmds = section == null ? null : section.getConfigurationSection("commands");
        CommandSpec linkCmd = loadCommand(
            cmds == null ? null : cmds.getConfigurationSection("link"),
            "link",
            List.of("discordlink"),
            "sealcore.discord.link"
        );
        CommandSpec unlinkCmd = loadCommand(
            cmds == null ? null : cmds.getConfigurationSection("unlink"),
            "unlink",
            List.of(),
            "sealcore.discord.unlink"
        );

        int codeLength = section == null ? 6 : Math.clamp(section.getInt("code-length", 6), 4, 12);
        long codeExpireSeconds = section == null ? 300L : Math.clamp(section.getLong("code-expire-seconds", 300L), 30L, 3600L);

        ConfigurationSection rewardSec = section == null ? null : section.getConfigurationSection("reward");
        boolean rewardEnabled = rewardSec != null && rewardSec.getBoolean("enabled", false);
        String rewardCurrency = Strings.nonBlankOr(rewardSec == null ? null : rewardSec.getString("currency"), "shards")
            .toLowerCase(Locale.ROOT);
        double rawAmount = rewardSec == null ? 0D : rewardSec.getDouble("amount", 0D);
        double rewardAmount = Double.isFinite(rawAmount) && rawAmount > 0D ? rawAmount : 0D;
        boolean onceOnly = rewardSec == null || rewardSec.getBoolean("once-only", true);

        return new DiscordConfig(
            linkCmd,
            unlinkCmd,
            codeLength,
            codeExpireSeconds,
            new RewardConfig(rewardEnabled, rewardCurrency, rewardAmount, onceOnly)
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
        String name = Strings.nonBlankOr(sec.getString("name"), defaultName).toLowerCase(Locale.ROOT);
        List<String> aliases = sec.contains("aliases") ? sec.getStringList("aliases") : defaultAliases;
        String perm = Strings.nonNullOr(sec.getString("permission"), defaultPermission).trim();
        return new CommandSpec(name, aliases, perm);
    }
}
