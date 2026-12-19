package sealmc.swe3tie.sealcore.modules.misc;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Immutable configuration snapshot for {@code modules/misc/config.yml}.
 */
public record MiscConfig(
    @NotNull CommandSpec discordCommand,
    @NotNull CommandSpec guideCommand,
    @NotNull CommandSpec rankCommand,
    @NotNull DiscordConfig discord,
    @NotNull RankConfig rank
) {

    public static final String DEFAULT_DISCORD_URL = "https://dsc.gg/sgcityvn";
    public static final String DEFAULT_CURRENCY = "coins";

    public record CommandSpec(@NotNull String name, @NotNull List<String> aliases, @NotNull String permission) {
        public CommandSpec {
            aliases = List.copyOf(aliases);
        }
    }

    public record DiscordConfig(@NotNull String url) {
    }

    public record RankPackage(
        @NotNull String id,
        @NotNull String displayName,
        @NotNull String permission,
        @NotNull List<String> higherPermissions,
        boolean purchasable,
        double price,
        @NotNull String consoleCommand,
        @NotNull String clickCommand
    ) {
        public RankPackage {
            higherPermissions = List.copyOf(higherPermissions);
        }

        /** Returns {@code true} if the player owns this exact rank permission. */
        public boolean isOwnedExact(@NotNull Predicate<String> hasPermission) {
            return !this.permission.isEmpty() && hasPermission.test(this.permission);
        }

        /** Returns {@code true} if the player owns this rank or any configured higher rank. */
        public boolean isOwnedOrHigher(@NotNull Predicate<String> hasPermission) {
            if (this.isOwnedExact(hasPermission)) {
                return true;
            }
            for (String higher : this.higherPermissions) {
                if (!higher.isEmpty() && hasPermission.test(higher)) {
                    return true;
                }
            }
            return false;
        }
    }

    public record RankConfig(
        @NotNull String currency,
        @NotNull Map<String, RankPackage> packages
    ) {
        public RankConfig {
            packages = Collections.unmodifiableMap(new LinkedHashMap<>(packages));
        }

        @Nullable
        public RankPackage findPackage(@NotNull String id) {
            return this.packages.get(id.toLowerCase(Locale.ROOT));
        }
    }

    @NotNull
    public static String formatConsoleCommand(@NotNull String template, @NotNull String playerName, @NotNull String playerUuid) {
        return template
            .replace("{PLAYER}", playerName)
            .replace("%player%", playerName)
            .replace("{UUID}", playerUuid)
            .replace("%uuid%", playerUuid);
    }

    @NotNull
    public static String formatConsoleCommand(@NotNull String template, @NotNull String playerName) {
        return formatConsoleCommand(template, playerName, "");
    }

    @NotNull
    public static MiscConfig load(@Nullable ConfigurationSection section) {
        ConfigurationSection cmdsSec = section == null ? null : section.getConfigurationSection("commands");
        CommandSpec discordCmd = loadCommand(
            cmdsSec == null ? null : cmdsSec.getConfigurationSection("discord"),
            "discord",
            List.of(),
            "sealcore.discord.use"
        );
        CommandSpec guideCmd = loadCommand(
            cmdsSec == null ? null : cmdsSec.getConfigurationSection("guide"),
            "huongdan",
            List.of("guide"),
            "sealcore.guide.use"
        );
        CommandSpec rankCmd = loadCommand(
            cmdsSec == null ? null : cmdsSec.getConfigurationSection("rank"),
            "rank",
            List.of("ranks"),
            "sealcore.rank.use"
        );

        ConfigurationSection discordSec = section == null ? null : section.getConfigurationSection("discord");
        String discordUrl = nonBlankOr(discordSec == null ? null : discordSec.getString("url"), DEFAULT_DISCORD_URL);

        ConfigurationSection rankSec = section == null ? null : section.getConfigurationSection("rank");
        String currency = nonBlankOr(rankSec == null ? null : rankSec.getString("currency"), DEFAULT_CURRENCY)
            .toLowerCase(Locale.ROOT);

        Map<String, RankPackage> packages = loadPackages(rankSec == null ? null : rankSec.getConfigurationSection("packages"));
        return new MiscConfig(
            discordCmd,
            guideCmd,
            rankCmd,
            new DiscordConfig(discordUrl),
            new RankConfig(currency, packages)
        );
    }

    @NotNull
    private static Map<String, RankPackage> loadPackages(@Nullable ConfigurationSection sec) {
        Map<String, RankPackage> defaults = defaultPackages();
        if (sec == null) {
            return defaults;
        }
        Map<String, RankPackage> out = new LinkedHashMap<>();
        for (String key : sec.getKeys(false)) {
            ConfigurationSection pkgSec = sec.getConfigurationSection(key);
            if (pkgSec == null) continue;
            String id = key.toLowerCase(Locale.ROOT);
            RankPackage def = defaults.get(id);
            String displayName = notNullOr(pkgSec.getString("display-name"), def != null ? def.displayName() : "<#9cc0d9>" + id);
            String permission = pkgSec.contains("permission")
                ? notNullOr(pkgSec.getString("permission"), "").trim()
                : (def != null ? def.permission() : "sealcore." + id);
            List<String> higherPermissions = pkgSec.contains("higher-permissions")
                ? pkgSec.getStringList("higher-permissions")
                : (def != null ? def.higherPermissions() : List.of());
            boolean purchasable = pkgSec.getBoolean("purchasable", def == null || def.purchasable());
            double rawPrice = pkgSec.getDouble("price", def != null ? def.price() : 0.0);
            double price = Double.isFinite(rawPrice) && rawPrice >= 0.0 ? rawPrice : (def != null ? def.price() : 0.0);
            String consoleCommand = notNullOr(
                pkgSec.getString("console-command"),
                def != null ? def.consoleCommand() : "lp user %player% parent add " + id
            );
            String clickCommand = notNullOr(
                pkgSec.getString("click-command"),
                def != null ? def.clickCommand() : ""
            );
            out.put(id, new RankPackage(
                id,
                displayName,
                permission,
                higherPermissions,
                purchasable,
                price,
                consoleCommand.trim(),
                clickCommand.trim()
            ));
        }
        return out.isEmpty() ? defaults : out;
    }

    @NotNull
    private static Map<String, RankPackage> defaultPackages() {
        Map<String, RankPackage> map = new LinkedHashMap<>();
        map.put("plus", new RankPackage(
            "plus",
            "<#9CC0D9>ᴘʟᴜѕ",
            "sealcore.plus",
            List.of("sealcore.spark", "sealcore.prime"),
            true,
            30.0,
            "lp user %player% parent add plus",
            ""
        ));
        map.put("spark", new RankPackage(
            "spark",
            "<#fcaed6>ѕᴘᴀʀᴋ",
            "sealcore.spark",
            List.of("sealcore.prime"),
            true,
            80.0,
            "lp user %player% parent add spark",
            ""
        ));
        map.put("prime", new RankPackage(
            "prime",
            "<#b491ff>ᴘʀɪᴍᴇ",
            "sealcore.prime",
            List.of(),
            true,
            150.0,
            "lp user %player% parent add prime",
            ""
        ));
        map.put("media", new RankPackage(
            "media",
            "<#f91954>ᴍᴇᴅɪᴀ",
            "sealcore.media",
            List.of(),
            false,
            0.0,
            "",
            "discord"
        ));
        return map;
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
        String perm = notNullOr(sec.getString("permission"), defaultPermission).trim();
        return new CommandSpec(name, aliases, perm);
    }

    @NotNull
    private static String nonBlankOr(@Nullable String value, @NotNull String fallback) {
        if (value == null) return fallback;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    @NotNull
    private static String notNullOr(@Nullable String value, @NotNull String fallback) {
        return value != null ? value : fallback;
    }
}
