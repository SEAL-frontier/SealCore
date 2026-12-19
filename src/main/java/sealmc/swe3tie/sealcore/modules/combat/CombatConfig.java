package sealmc.swe3tie.sealcore.modules.combat;

import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Immutable configuration snapshot for {@link CombatModule}. */
public record CombatConfig(
    int combatSeconds,
    @NotNull Set<String> blockedCommands,
    @NotNull String bypassPermission,
    double killRewardAmount,
    @NotNull String killRewardCurrency,
    long killRewardCooldownSeconds,
    boolean punishQuit,
    boolean quitLightning
) {

    public static final int DEFAULT_COMBAT_SECONDS = 20;
    public static final String DEFAULT_BYPASS_PERMISSION = "sealcore.combat.bypass";
    public static final double DEFAULT_KILL_REWARD_AMOUNT = 10.0;
    public static final String DEFAULT_KILL_REWARD_CURRENCY = "shards";
    public static final long DEFAULT_KILL_REWARD_COOLDOWN_SECONDS = 21600L;
    public static final boolean DEFAULT_PUNISH_QUIT = true;
    public static final boolean DEFAULT_QUIT_LIGHTNING = true;
    public static final Set<String> DEFAULT_BLOCKED_COMMANDS = Set.of(
        "tpa", "tpahere", "tpaccept", "tpdeny", "tpcancel", "spawn", "home", "homes", "warp", "back", "rtp", "wild"
    );

    public long killRewardCooldownMillis() {
        return this.killRewardCooldownSeconds * 1000L;
    }

    @NotNull
    public static CombatConfig load(@Nullable YamlConfiguration yaml) {
        if (yaml == null) {
            return new CombatConfig(
                DEFAULT_COMBAT_SECONDS,
                DEFAULT_BLOCKED_COMMANDS,
                DEFAULT_BYPASS_PERMISSION,
                DEFAULT_KILL_REWARD_AMOUNT,
                DEFAULT_KILL_REWARD_CURRENCY,
                DEFAULT_KILL_REWARD_COOLDOWN_SECONDS,
                DEFAULT_PUNISH_QUIT,
                DEFAULT_QUIT_LIGHTNING
            );
        }

        int combatSec = yaml.getInt("combat-seconds", DEFAULT_COMBAT_SECONDS);
        if (combatSec <= 0) combatSec = DEFAULT_COMBAT_SECONDS;

        List<String> rawBlocked = yaml.getStringList("blocked-commands");
        Set<String> blocked = new HashSet<>();
        // An explicit empty list means "block nothing"; only a missing key falls back to defaults.
        if (!yaml.isList("blocked-commands")) {
            blocked.addAll(DEFAULT_BLOCKED_COMMANDS);
        } else {
            for (String cmd : rawBlocked) {
                if (cmd == null || cmd.isBlank()) continue;
                String clean = cmd.trim().toLowerCase(Locale.ROOT);
                while (clean.startsWith("/")) clean = clean.substring(1);
                if (!clean.isBlank()) blocked.add(clean);
            }
        }

        String bypassPerm = yaml.getString("bypass-permission", DEFAULT_BYPASS_PERMISSION);
        if (bypassPerm.isBlank()) bypassPerm = DEFAULT_BYPASS_PERMISSION;

        double amount = yaml.getDouble("kill-reward.amount", DEFAULT_KILL_REWARD_AMOUNT);
        if (!Double.isFinite(amount) || amount < 0D) amount = 0D;
        String currency = yaml.getString("kill-reward.currency", DEFAULT_KILL_REWARD_CURRENCY);
        if (currency.isBlank()) currency = DEFAULT_KILL_REWARD_CURRENCY;

        long cooldownSec = yaml.getLong("kill-reward.cooldown-seconds", DEFAULT_KILL_REWARD_COOLDOWN_SECONDS);
        if (cooldownSec < 0) cooldownSec = DEFAULT_KILL_REWARD_COOLDOWN_SECONDS;

        boolean punishQuit = yaml.getBoolean("punish-quit", DEFAULT_PUNISH_QUIT);
        boolean quitLightning = yaml.getBoolean("quit-lightning", DEFAULT_QUIT_LIGHTNING);

        return new CombatConfig(
            combatSec,
            Collections.unmodifiableSet(blocked),
            bypassPerm,
            amount,
            currency,
            cooldownSec,
            punishQuit,
            quitLightning
        );
    }

    /**
     * Checks if a command message matches any blocked command in {@code blockedCommands}.
     * Handles leading slashes, arguments, and plugin namespace prefixes (e.g. {@code /essentials:spawn}).
     */
    public static boolean isBlockedCommand(@NotNull String rawMessage, @NotNull Set<String> blockedCommands) {
        if (rawMessage.isBlank() || blockedCommands.isEmpty()) return false;
        int start = 0;
        while (start < rawMessage.length() && (rawMessage.charAt(start) == '/' || Character.isWhitespace(rawMessage.charAt(start)))) {
            start++;
        }
        if (start >= rawMessage.length()) return false;
        int end = start;
        while (end < rawMessage.length() && !Character.isWhitespace(rawMessage.charAt(end))) {
            end++;
        }
        String token = rawMessage.substring(start, end).toLowerCase(Locale.ROOT);
        if (blockedCommands.contains(token)) return true;
        int colon = token.indexOf(':');
        if (colon >= 0 && colon + 1 < token.length()) {
            String sub = token.substring(colon + 1);
            if (blockedCommands.contains(sub)) return true;
        }
        return false;
    }
}
