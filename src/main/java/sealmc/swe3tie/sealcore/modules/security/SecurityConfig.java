package sealmc.swe3tie.sealcore.modules.security;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Immutable configuration snapshot and rule matcher for {@code modules/security/config.yml}.
 */
public record SecurityConfig(
    @NotNull Mode mode,
    @NotNull String bypassPermission,
    @NotNull NamespaceConfig blockNamespaces,
    @NotNull TabCompleteConfig tabComplete,
    @NotNull MessagesConfig messages,
    @NotNull List<CommandRule> blockedCommands,
    @NotNull List<CommandRule> allowedCommands
) {

    public static final String DEFAULT_BYPASS_PERMISSION = "sealcore.security.bypass";
    public static final String DEFAULT_DENIED_SOUND = "minecraft:entity.villager.no";

    public enum Mode {
        BLACKLIST,
        WHITELIST;

        @NotNull
        public static Mode parse(@Nullable String raw) {
            if (raw != null && raw.trim().equalsIgnoreCase("whitelist")) {
                return WHITELIST;
            }
            return BLACKLIST;
        }
    }

    public enum BlockReason {
        NONE,
        NAMESPACE,
        COMMAND
    }

    public record NamespaceConfig(boolean enabled, @NotNull Set<String> allowedNamespaces) {
        public NamespaceConfig {
            allowedNamespaces = Set.copyOf(allowedNamespaces);
        }
    }

    public record TabCompleteConfig(
        boolean hideBlockedCommands,
        boolean hideAllCommands,
        boolean blockAllTabComplete,
        @NotNull List<CommandRule> blockedTabCommands
    ) {
        public TabCompleteConfig {
            blockedTabCommands = List.copyOf(blockedTabCommands);
        }
    }

    public record MessagesConfig(
        @NotNull String commandDenied,
        @NotNull String namespaceDenied,
        @NotNull String deniedSound,
        @NotNull Map<String, String> perCommand
    ) {
        public MessagesConfig {
            perCommand = Collections.unmodifiableMap(new LinkedHashMap<>(perCommand));
        }

        public boolean isDisabled(@NotNull String value) {
            return value.equalsIgnoreCase("none") || value.equalsIgnoreCase("off") || value.equalsIgnoreCase("false");
        }
    }

    public record BlockResult(
        @NotNull BlockReason reason,
        @NotNull String commandToken,
        @Nullable String bareToken,
        @Nullable String matchedRule
    ) {
        public static final BlockResult ALLOWED = new BlockResult(BlockReason.NONE, "", null, null);

        public boolean blocked() {
            return this.reason != BlockReason.NONE;
        }
    }

    /**
     * Compiled command rule supporting exact commands ({@code pl}), double-slash commands ({@code //calc}),
     * trailing wildcards ({@code //*}, {@code ia*}), and subcommand prefixes ({@code k admin}).
     */
    public record CommandRule(
        @NotNull String raw,
        @NotNull String pattern,
        @NotNull String prefix,
        boolean wildcard,
        boolean multiWord,
        boolean hasNamespace,
        int specificity
    ) {
        @Nullable
        public static CommandRule parse(@Nullable String input) {
            String normalized = normalizeCommandText(input);
            if (normalized.isEmpty()) return null;

            boolean wildcard = normalized.endsWith("*");
            String prefix = wildcard ? normalized.substring(0, normalized.length() - 1) : normalized;
            if (wildcard && prefix.isEmpty()) {
                // '*' alone matches everything with lowest specificity
                return new CommandRule(input.trim(), normalized, "", true, false, false, 0);
            }

            int space = prefix.indexOf(' ');
            boolean multiWord = space >= 0;
            String headToken = multiWord ? prefix.substring(0, space) : prefix;
            boolean hasNamespace = headToken.indexOf(':') >= 0;

            int specificity = prefix.length() + (wildcard ? 0 : 500) + (multiWord ? 1000 : 0);
            return new CommandRule(input.trim(), normalized, prefix, wildcard, multiWord, hasNamespace, specificity);
        }

        public boolean matches(@NotNull String normalizedLine, @NotNull String firstToken) {
            if (this.wildcard) {
                if (this.multiWord) {
                    return normalizedLine.startsWith(this.prefix);
                }
                return firstToken.startsWith(this.prefix);
            }
            if (this.multiWord) {
                return normalizedLine.equals(this.pattern) || normalizedLine.startsWith(this.pattern + " ");
            }
            return firstToken.equals(this.pattern);
        }

        /** Matches a root literal (from {@code PlayerCommandSendEvent}) without arguments. */
        public boolean matchesRootForBlock(@NotNull String rootToken) {
            if (this.multiWord) return false;
            return this.wildcard ? rootToken.startsWith(this.prefix) : rootToken.equals(this.pattern);
        }

        /** Matches a root literal when evaluating whitelist allowances (multi-word allows its root command). */
        public boolean matchesRootForAllow(@NotNull String rootToken) {
            if (!this.multiWord) {
                return this.wildcard ? rootToken.startsWith(this.prefix) : rootToken.equals(this.pattern);
            }
            int space = this.prefix.indexOf(' ');
            String head = space >= 0 ? this.prefix.substring(0, space) : this.prefix;
            return rootToken.equals(head);
        }
    }

    public static final List<String> DEFAULT_BLOCKED_COMMANDS = List.of(
        // Server / plugin info & help leaks
        "pl", "plugins", "ver", "version", "about", "icanhasbukkit", "?", "help", "ehelp",
        "tps", "mspt", "timings", "spark", "paper", "spigot", "bukkit", "leaf", "purpur",
        "info", "einfo", "seed",
        // SealCore & permission / server administration
        "sealcore", "sc", "lp", "luckperms", "luckpermsbukkit", "perm", "perms", "permissions",
        "plugman", "plm", "plugmanx", "papi", "placeholderapi", "plan", "sonar", "grim", "grimac",
        "lagfixer", "lf", "uar", "ultimateautorestart", "autorestart", "chunky", "worlds", "world",
        "maintenance", "sealagent", "sa", "sealauth", "sealmoji", "keyskeysbridge", "kkb",
        "op", "deop", "stop", "restart", "reload", "rl",
        // Protocol / visual / admin plugin commands
        "protocol", "protocollib", "packetevents", "pe", "viaversion", "viaver", "vv",
        "viabackwards", "vb", "tab", "bossbar", "fancynpcs", "npc", "npcs", "fancyholograms",
        "holo", "hologram", "holograms", "advancedserverlist", "asl", "floodgate", "fwhitelist",
        "geyser", "interactivechat", "gravesmodule", "sr", "skinsrestorer", "nlogin", "nloginc",
        "unregister", "stellarity", "incendium", "nightcore", "vault", "vaultunlocked",
        "execo", "excellenteconomy", "ecoset", "ecotake", "eco", "eenchants", "excellentenchants",
        // WorldEdit / WorldGuard / ItemsAdder / LibsDisguises
        "//*", "/.s", "we", "worldedit", "wg", "worldguard", "region", "rg",
        "allowfire", "halt-activity", "slay", "stack",
        "ia", "ia*", "crops",
        "libsdisguises", "disguise", "disguise*", "copydisguise", "undisguise", "d", "dis",
        // Vanilla admin / exploit / unused commands
        "me", "say", "tellraw", "teammsg", "tm", "trigger", "advancement", "attribute",
        "clone", "credits", "damage", "data", "datapack", "debug", "defaultgamemode", "difficulty",
        "effect", "enchant", "execute", "experience", "xp", "fill", "forceload", "function",
        "gamemode", "gm", "gamerule", "give", "i", "item", "jfr", "kick", "kill", "locate",
        "loot", "pardon", "pardon-ip", "particle", "perf", "place", "playsound", "random",
        "recipe", "return", "ride", "rotate", "save-all", "save-off", "save-on", "schedule",
        "scoreboard", "setblock", "setidletimeout", "setworldspawn", "spawnpoint", "spectate",
        "spreadplayers", "stopsound", "summon", "tag", "teleport", "tp", "tphere", "tpall",
        "tpo", "tpohere", "time", "day", "night", "title", "transfer", "waypoint", "weather",
        "sun", "rain", "storm", "whitelist", "worldborder",
        // Essentials admin / unused commands & e-prefixed aliases
        "essentials", "ess", "antioch", "beezooka", "kittycannon", "nuke", "burn", "fireball",
        "lightning", "smite", "thor", "thunder", "sudo", "backup", "ban", "ban-ip", "banip",
        "ipban", "ipkick", "tempban", "tempmute", "mute", "unban", "banlist", "jail",
        "accounthistory", "alts", "blame", "history", "god", "heal", "feed", "vanish", "v",
        "speed", "clear", "ci", "clearinventory", "spawner", "more", "jump", "top", "thru",
        "descend", "ascend", "tree", "bigtree", "ice", "ext", "dispose", "condense", "anvil",
        "depth", "getpos", "compass", "itemdb", "whois", "seen", "realname", "near", "xmpp",
        "setxmpp", "broadcast", "bc", "broadcastworld", "bcast", "createkit", "delkit",
        "setwarp", "delwarp", "setspawn", "settpr", "tpr", "socialspy", "invsee", "endersee",
        "editsign", "itemlore", "itemname", "powertool", "pt", "rest", "skull", "unlimited",
        "break", "gc", "mem", "memory", "lag",
        "eafk", "eback", "ebal", "ebalance", "ebalancetop", "ebaltop", "eclearinventory",
        "edelhome", "eenderchest", "efix", "efly", "egm", "egamemode", "egive", "ehelpop",
        "ehome", "eignore", "eitemdb", "ekit", "ekits", "elist", "eme", "emotd", "emsg",
        "enick", "epay", "epaytoggle", "eping", "epm", "er", "erepair", "ereply", "erules",
        "esay", "esell", "esethome", "espawn", "esuicide", "et", "etell", "etpa", "etpaccept",
        "etpahere", "etpdeny", "ew", "ewarp", "ewarps", "ewhisper", "eworkbench", "eworth"
    );

    public static final List<String> DEFAULT_ALLOWED_COMMANDS = List.of(
        // SealCore
        "balance", "bal", "pay", "sell", "sel", "worth", "shop",
        "tpa", "tpahere", "tpaccept", "tpcancel", "warp", "warps", "rtp", "wild",
        "home", "homes", "sethome", "delhome", "deletehome", "rmhome",
        "team", "teams", "t", "ah", "auction", "order", "donhang",
        "msg", "w", "whisper", "tell", "r", "reply",
        "discord", "huongdan", "guide", "rank", "ranks",
        // nLogin
        "login", "l", "log", "register", "reg", "changepass", "changepassword",
        "recover", "premium", "offline", "cracked", "email",
        // Gameplay & Essentials player commands
        "spawn", "back", "tpdeny", "afk", "rules", "luatle", "lenh", "commands",
        "caidat", "settings", "ignore", "helpop", "suicide", "list", "ping", "motd",
        "kit", "kits", "mail", "nick", "hat", "workbench", "wb", "craft",
        "enderchest", "ec", "repair", "fix", "balancetop", "baltop", "paytoggle", "wallet",
        "fly", "hide",
        // Kingdoms / AuraSkills / SkinsRestorer / GravesX / TAB / InteractiveChat
        "k", "kingdom", "kingdoms", "cancel",
        "skill", "skills", "sk", "skillrank", "skilltop", "stats", "mana", "abtoggle",
        "agility", "alchemy", "archery", "defense", "enchanting", "excavation",
        "farming", "fighting", "fishing", "foraging", "mining",
        "skin", "skins", "graves", "grave", "sb", "ic"
    );

    public SecurityConfig {
        blockedCommands = List.copyOf(blockedCommands);
        allowedCommands = List.copyOf(allowedCommands);
    }

    /**
     * Evaluates a typed command string (with or without leading {@code /}) against namespace,
     * blacklist, and whitelist rules.
     */
    @NotNull
    public BlockResult evaluate(@Nullable String rawCommand) {
        ParsedCommand parsed = parseCommandInput(rawCommand);
        if (parsed == null) {
            return BlockResult.ALLOWED;
        }

        if (parsed.namespace != null && this.blockNamespaces.enabled()) {
            boolean nsAllowed = this.blockNamespaces.allowedNamespaces().contains(parsed.namespace)
                || this.hasExplicitNamespaceAllow(parsed.normalizedLine, parsed.firstToken);
            if (!nsAllowed) {
                return new BlockResult(BlockReason.NAMESPACE, parsed.firstToken, parsed.bareToken, null);
            }
        }

        CommandRule bestAllowed = this.findBestMatch(this.allowedCommands, parsed);
        CommandRule bestBlocked = this.findBestMatch(this.blockedCommands, parsed);

        if (this.mode == Mode.WHITELIST) {
            if (bestAllowed == null) {
                return new BlockResult(BlockReason.COMMAND, parsed.firstToken, parsed.bareToken, null);
            }
            if (bestBlocked != null && bestBlocked.specificity() >= bestAllowed.specificity()) {
                return new BlockResult(BlockReason.COMMAND, parsed.firstToken, parsed.bareToken, bestBlocked.pattern());
            }
            return BlockResult.ALLOWED;
        }

        if (bestBlocked == null) {
            return BlockResult.ALLOWED;
        }
        if (bestAllowed != null && bestAllowed.specificity() >= bestBlocked.specificity()) {
            return BlockResult.ALLOWED;
        }
        return new BlockResult(BlockReason.COMMAND, parsed.firstToken, parsed.bareToken, bestBlocked.pattern());
    }

    /**
     * Returns {@code true} if the root command literal (e.g. from {@code PlayerCommandSendEvent})
     * should be hidden from the player's client command tree.
     */
    public boolean shouldHideRootCommand(@Nullable String rootLiteral) {
        if (rootLiteral == null || rootLiteral.isBlank()) return false;
        if (this.tabComplete.hideAllCommands()) return true;

        String token = rootLiteral.trim().toLowerCase(Locale.ROOT);
        int colon = token.indexOf(':');
        String namespace = colon >= 0 ? token.substring(0, colon) : null;
        String bareToken = colon >= 0 ? token.substring(colon + 1) : null;

        if (namespace != null && this.blockNamespaces.enabled()) {
            boolean nsAllowed = this.blockNamespaces.allowedNamespaces().contains(namespace)
                || this.hasExplicitNamespaceRootAllow(token);
            if (!nsAllowed) {
                return true;
            }
        }

        if (!this.tabComplete.hideBlockedCommands()) {
            return false;
        }

        CommandRule bestAllowed = this.findBestRootMatch(this.allowedCommands, token, bareToken, true);
        CommandRule bestBlocked = this.findBestRootMatch(this.blockedCommands, token, bareToken, false);

        if (this.mode == Mode.WHITELIST) {
            if (bestAllowed == null) return true;
            return bestBlocked != null && bestBlocked.specificity() >= bestAllowed.specificity();
        }

        if (bestBlocked == null) return false;
        return bestAllowed == null || bestBlocked.specificity() > bestAllowed.specificity();
    }

    /**
     * Evaluates a live tab-complete buffer (from {@code AsyncTabCompleteEvent} / {@code TabCompleteEvent}).
     *
     * @return {@code true} if tab completion should be cancelled completely for this buffer
     */
    public boolean shouldCancelTabComplete(@Nullable String rawBuffer) {
        if (this.tabComplete.blockAllTabComplete()) return true;
        if (rawBuffer == null || rawBuffer.isEmpty()) return false;

        String stripped = stripSingleLeadingSlashAndSpaces(rawBuffer);
        if (stripped.isEmpty()) {
            return false;
        }

        boolean hasArgs = hasWhitespace(stripped);
        if (hasArgs) {
            if (this.evaluate(rawBuffer).blocked()) {
                return true;
            }
            ParsedCommand parsed = parseCommandInput(rawBuffer);
            return parsed != null && this.findBestMatch(this.tabComplete.blockedTabCommands(), parsed) != null;
        }

        // Still typing the command token without whitespace (e.g. "/pl" or "/bukkit:")
        String token = stripped.toLowerCase(Locale.ROOT);
        int colon = token.indexOf(':');
        if (colon >= 0 && this.blockNamespaces.enabled()) {
            String namespace = token.substring(0, colon);
            boolean nsAllowed = this.blockNamespaces.allowedNamespaces().contains(namespace)
                || this.hasExplicitNamespaceRootAllow(token);
            if (!nsAllowed) {
                return true;
            }
        }
        return this.evaluate(rawBuffer).blocked();
    }

    public static boolean hasArgumentContext(@Nullable String rawBuffer) {
        if (rawBuffer == null || rawBuffer.isEmpty()) return false;
        String stripped = stripSingleLeadingSlashAndSpaces(rawBuffer);
        return hasWhitespace(stripped);
    }

    @Nullable
    public String resolvePerCommandMessage(@NotNull BlockResult result) {
        Map<String, String> map = this.messages.perCommand();
        if (map.isEmpty()) return null;

        String msg = map.get(result.commandToken());
        if (msg == null && result.matchedRule() != null) {
            msg = map.get(result.matchedRule());
        }
        if (msg == null && result.reason() != BlockReason.NAMESPACE && result.bareToken() != null) {
            msg = map.get(result.bareToken());
        }
        return msg;
    }

    private boolean hasExplicitNamespaceAllow(@NotNull String normalizedLine, @NotNull String firstToken) {
        for (CommandRule rule : this.allowedCommands) {
            if (rule.hasNamespace() && rule.matches(normalizedLine, firstToken)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasExplicitNamespaceRootAllow(@NotNull String rootToken) {
        for (CommandRule rule : this.allowedCommands) {
            if (rule.hasNamespace() && rule.matchesRootForAllow(rootToken)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private CommandRule findBestMatch(@NotNull List<CommandRule> rules, @NotNull ParsedCommand parsed) {
        CommandRule best = null;
        for (CommandRule rule : rules) {
            boolean matched = rule.matches(parsed.normalizedLine, parsed.firstToken);
            if (!matched && parsed.bareToken != null && !rule.hasNamespace()) {
                matched = rule.matches(parsed.bareLine, parsed.bareToken);
            }
            if (matched && (best == null || rule.specificity() > best.specificity())) {
                best = rule;
            }
        }
        return best;
    }

    @Nullable
    private CommandRule findBestRootMatch(
        @NotNull List<CommandRule> rules,
        @NotNull String token,
        @Nullable String bareToken,
        boolean allowMode
    ) {
        CommandRule best = null;
        for (CommandRule rule : rules) {
            boolean matched = allowMode ? rule.matchesRootForAllow(token) : rule.matchesRootForBlock(token);
            if (!matched && bareToken != null && !rule.hasNamespace()) {
                matched = allowMode ? rule.matchesRootForAllow(bareToken) : rule.matchesRootForBlock(bareToken);
            }
            if (matched && (best == null || rule.specificity() > best.specificity())) {
                best = rule;
            }
        }
        return best;
    }

    private record ParsedCommand(
        @NotNull String normalizedLine,
        @NotNull String firstToken,
        @Nullable String namespace,
        @Nullable String bareToken,
        @Nullable String bareLine
    ) {
    }

    @Nullable
    static ParsedCommand parseCommandInput(@Nullable String rawInput) {
        String normalizedLine = normalizeCommandText(rawInput);
        if (normalizedLine.isEmpty()) return null;

        int space = normalizedLine.indexOf(' ');
        String firstToken = space < 0 ? normalizedLine : normalizedLine.substring(0, space);
        String rest = space < 0 ? "" : normalizedLine.substring(space);

        int colon = firstToken.indexOf(':');
        if (colon >= 0) {
            String ns = firstToken.substring(0, colon);
            String bare = firstToken.substring(colon + 1);
            String bareLine = bare + rest;
            return new ParsedCommand(normalizedLine, firstToken, ns, bare, bareLine);
        }
        return new ParsedCommand(normalizedLine, firstToken, null, null, null);
    }

    /**
     * Trims whitespace, removes at most ONE leading command slash (preserving WorldEdit's {@code //}
     * as {@code /}), collapses internal whitespace, and lowercases.
     */
    @NotNull
    public static String normalizeCommandText(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = stripSingleLeadingSlashAndSpaces(raw);
        if (s.isEmpty()) return "";

        StringBuilder sb = new StringBuilder(s.length());
        boolean prevSpace = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                if (!prevSpace) {
                    sb.append(' ');
                    prevSpace = true;
                }
            } else {
                sb.append(Character.toLowerCase(c));
                prevSpace = false;
            }
        }
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == ' ') {
            sb.setLength(len - 1);
        }
        return sb.toString();
    }

    @NotNull
    private static String stripSingleLeadingSlashAndSpaces(@NotNull String raw) {
        int i = 0;
        int len = raw.length();
        while (i < len && Character.isWhitespace(raw.charAt(i))) {
            i++;
        }
        if (i < len && raw.charAt(i) == '/') {
            i++;
        }
        while (i < len && Character.isWhitespace(raw.charAt(i))) {
            i++;
        }
        return raw.substring(i);
    }

    private static boolean hasWhitespace(@NotNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) return true;
        }
        return false;
    }

    @NotNull
    public static SecurityConfig load(@Nullable ConfigurationSection section) {
        Mode mode = Mode.parse(section == null ? null : section.getString("mode"));
        String bypassPerm = section == null
            ? DEFAULT_BYPASS_PERMISSION
            : notNullOr(section.getString("bypass-permission"), DEFAULT_BYPASS_PERMISSION).trim();

        ConfigurationSection nsSec = section == null ? null : section.getConfigurationSection("block-namespaces");
        boolean blockNs = nsSec == null || nsSec.getBoolean("enabled", true);
        Set<String> allowedNs = new HashSet<>();
        if (nsSec != null) {
            for (String ns : nsSec.getStringList("allowed-namespaces")) {
                if (ns == null || ns.isBlank()) continue;
                String clean = ns.trim().toLowerCase(Locale.ROOT);
                while (clean.endsWith(":")) {
                    clean = clean.substring(0, clean.length() - 1).trim();
                }
                if (!clean.isEmpty()) allowedNs.add(clean);
            }
        }

        ConfigurationSection tabSec = section == null ? null : section.getConfigurationSection("tab-complete");
        boolean hideBlocked = tabSec == null || tabSec.getBoolean("hide-blocked-commands", true);
        boolean hideAll = tabSec != null && tabSec.getBoolean("hide-all-commands", false);
        boolean blockAllTab = tabSec != null && tabSec.getBoolean("block-all-tab-complete", false);
        List<CommandRule> blockedTab = parseRules(tabSec == null ? List.of() : tabSec.getStringList("blocked-tab-commands"));

        ConfigurationSection msgSec = section == null ? null : section.getConfigurationSection("messages");
        String cmdDenied = msgSec == null ? "" : notNullOr(msgSec.getString("command-denied"), "").trim();
        String nsDenied = msgSec == null ? "" : notNullOr(msgSec.getString("namespace-denied"), "").trim();
        String deniedSound = msgSec == null
            ? DEFAULT_DENIED_SOUND
            : notNullOr(msgSec.getString("denied-sound"), DEFAULT_DENIED_SOUND).trim();

        Map<String, String> perCommand = new LinkedHashMap<>();
        ConfigurationSection perSec = msgSec == null ? null : msgSec.getConfigurationSection("per-command");
        if (perSec != null) {
            for (String key : perSec.getKeys(false)) {
                String normalizedKey = normalizeCommandText(key);
                String val = perSec.getString(key);
                if (!normalizedKey.isEmpty() && val != null) {
                    perCommand.put(normalizedKey, val.trim());
                }
            }
        }

        List<CommandRule> blocked = (section != null && section.isList("blocked-commands"))
            ? parseRules(section.getStringList("blocked-commands"))
            : parseRules(DEFAULT_BLOCKED_COMMANDS);

        List<CommandRule> allowed = (section != null && section.isList("allowed-commands"))
            ? parseRules(section.getStringList("allowed-commands"))
            : parseRules(DEFAULT_ALLOWED_COMMANDS);

        return new SecurityConfig(
            mode,
            bypassPerm,
            new NamespaceConfig(blockNs, allowedNs),
            new TabCompleteConfig(hideBlocked, hideAll, blockAllTab, blockedTab),
            new MessagesConfig(cmdDenied, nsDenied, deniedSound, perCommand),
            blocked,
            allowed
        );
    }

    @NotNull
    private static List<CommandRule> parseRules(@NotNull List<String> entries) {
        List<CommandRule> out = new ArrayList<>(entries.size());
        for (String entry : entries) {
            CommandRule rule = CommandRule.parse(entry);
            if (rule != null) {
                out.add(rule);
            }
        }
        return out;
    }

    @NotNull
    private static String notNullOr(@Nullable String value, @NotNull String fallback) {
        return value != null ? value : fallback;
    }
}
