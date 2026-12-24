package sealmc.swe3tie.sealcore.modules.misc;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import sealmc.swe3tie.sealcore.core.text.Strings;

/**
 * Immutable configuration snapshot for {@code modules/misc/config.yml}.
 */
public record MiscConfig(
    @NotNull CommandSpec discordCommand,
    @NotNull CommandSpec guideCommand,
    @NotNull CommandSpec rankCommand,
    @NotNull DiscordConfig discord,
    @NotNull RankConfig rank,
    @NotNull SpawnConfig spawn,
    @NotNull SpawnKitConfig spawnKit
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

    public record SpawnConfig(
        boolean enabled,
        @NotNull String warp,
        boolean onFirstJoin,
        boolean onJoin,
        boolean onRespawn,
        boolean overrideBedRespawn
    ) {
        public static final String DEFAULT_WARP = "spawn";
    }

    public record SpawnKitItem(
        @NotNull Material material,
        int amount,
        @Nullable String slot,
        @NotNull String name,
        @NotNull List<String> lore,
        @NotNull Map<String, Integer> enchants
    ) {
        public SpawnKitItem {
            amount = Math.max(1, amount);
            lore = List.copyOf(lore);
            enchants = Collections.unmodifiableMap(new LinkedHashMap<>(enchants));
        }
    }

    public record SpawnKitConfig(
        boolean enabled,
        boolean firstJoinOnly,
        boolean dropIfFull,
        @NotNull List<SpawnKitItem> items
    ) {
        public SpawnKitConfig {
            items = List.copyOf(items);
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
        String discordUrl = Strings.nonBlankOr(discordSec == null ? null : discordSec.getString("url"), DEFAULT_DISCORD_URL);

        ConfigurationSection rankSec = section == null ? null : section.getConfigurationSection("rank");
        String currency = Strings.nonBlankOr(rankSec == null ? null : rankSec.getString("currency"), DEFAULT_CURRENCY)
            .toLowerCase(Locale.ROOT);

        Map<String, RankPackage> packages = loadPackages(rankSec == null ? null : rankSec.getConfigurationSection("packages"));
        SpawnConfig spawn = loadSpawn(section == null ? null : section.getConfigurationSection("spawn"));
        SpawnKitConfig spawnKit = loadSpawnKit(section == null ? null : section.getConfigurationSection("spawn-kit"));
        return new MiscConfig(
            discordCmd,
            guideCmd,
            rankCmd,
            new DiscordConfig(discordUrl),
            new RankConfig(currency, packages),
            spawn,
            spawnKit
        );
    }

    @NotNull
    private static SpawnConfig loadSpawn(@Nullable ConfigurationSection sec) {
        if (sec == null) {
            return new SpawnConfig(true, SpawnConfig.DEFAULT_WARP, true, false, true, false);
        }
        boolean enabled = sec.getBoolean("enabled", true);
        String warp = Strings.nonBlankOr(sec.getString("warp"), SpawnConfig.DEFAULT_WARP).trim();
        boolean onFirstJoin = sec.getBoolean("on-first-join", true);
        boolean onJoin = sec.getBoolean("on-join", false);
        boolean onRespawn = sec.getBoolean("on-respawn", true);
        boolean overrideBedRespawn = sec.getBoolean("override-bed-respawn", false);
        return new SpawnConfig(enabled, warp, onFirstJoin, onJoin, onRespawn, overrideBedRespawn);
    }

    @NotNull
    private static SpawnKitConfig loadSpawnKit(@Nullable ConfigurationSection sec) {
        if (sec == null) {
            return new SpawnKitConfig(true, true, true, defaultSpawnKitItems());
        }
        boolean enabled = sec.getBoolean("enabled", true);
        boolean firstJoinOnly = sec.getBoolean("first-join-only", true);
        boolean dropIfFull = sec.getBoolean("drop-if-full", true);
        if (!sec.contains("items")) {
            return new SpawnKitConfig(enabled, firstJoinOnly, dropIfFull, defaultSpawnKitItems());
        }
        List<SpawnKitItem> items = new ArrayList<>();
        for (Map<?, ?> raw : sec.getMapList("items")) {
            SpawnKitItem parsed = parseSpawnKitItem(raw);
            if (parsed != null) items.add(parsed);
        }
        return new SpawnKitConfig(enabled, firstJoinOnly, dropIfFull, items);
    }

    @Nullable
    private static SpawnKitItem parseSpawnKitItem(@NotNull Map<?, ?> raw) {
        Object matObj = raw.get("material");
        if (!(matObj instanceof String matName) || matName.isBlank()) return null;
        String cleanMat = matName.trim();
        if (cleanMat.regionMatches(true, 0, "minecraft:", 0, 10)) {
            cleanMat = cleanMat.substring(10);
        }
        Material material = Material.matchMaterial(cleanMat.toUpperCase(Locale.ROOT));
        if (material == null || material == Material.AIR || material == Material.CAVE_AIR || material == Material.VOID_AIR) {
            return null;
        }
        int amount = raw.get("amount") instanceof Number num ? Math.max(1, num.intValue()) : 1;
        String slot = raw.get("slot") != null ? raw.get("slot").toString().trim() : null;
        if (slot != null && slot.isEmpty()) slot = null;
        String name = raw.get("name") instanceof String s ? s : "";
        List<String> lore = new ArrayList<>();
        if (raw.get("lore") instanceof List<?> rawLore) {
            for (Object line : rawLore) {
                if (line != null) lore.add(line.toString());
            }
        }
        Map<String, Integer> enchants = new LinkedHashMap<>();
        if (raw.get("enchants") instanceof Map<?, ?> rawEnchants) {
            for (Map.Entry<?, ?> entry : rawEnchants.entrySet()) {
                if (entry.getKey() == null || !(entry.getValue() instanceof Number lvl)) continue;
                int level = lvl.intValue();
                String enchKey = entry.getKey().toString().trim().toLowerCase(Locale.ROOT);
                if (!enchKey.isEmpty() && level > 0) {
                    enchants.put(enchKey, level);
                }
            }
        }
        return new SpawnKitItem(material, amount, slot, name, lore, enchants);
    }

    @NotNull
    private static List<SpawnKitItem> defaultSpawnKitItems() {
        return List.of(
            new SpawnKitItem(Material.IRON_SWORD, 1, null, "", List.of(), Map.of()),
            new SpawnKitItem(Material.IRON_PICKAXE, 1, null, "", List.of(), Map.of()),
            new SpawnKitItem(Material.IRON_AXE, 1, null, "", List.of(), Map.of()),
            new SpawnKitItem(Material.COOKED_BEEF, 16, null, "", List.of(), Map.of())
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
            String displayName = Strings.nonNullOr(pkgSec.getString("display-name"), def != null ? def.displayName() : "<#9cc0d9>" + id);
            String permission = pkgSec.contains("permission")
                ? Strings.nonNullOr(pkgSec.getString("permission"), "").trim()
                : (def != null ? def.permission() : "sealcore." + id);
            List<String> higherPermissions = pkgSec.contains("higher-permissions")
                ? pkgSec.getStringList("higher-permissions")
                : (def != null ? def.higherPermissions() : List.of());
            boolean purchasable = pkgSec.getBoolean("purchasable", def == null || def.purchasable());
            double rawPrice = pkgSec.getDouble("price", def != null ? def.price() : 0.0);
            double price = Double.isFinite(rawPrice) && rawPrice >= 0.0 ? rawPrice : (def != null ? def.price() : 0.0);
            String consoleCommand = Strings.nonNullOr(
                pkgSec.getString("console-command"),
                def != null ? def.consoleCommand() : "lp user %player% parent add " + id
            );
            String clickCommand = Strings.nonNullOr(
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
        String name = Strings.nonBlankOr(sec.getString("name"), defaultName).toLowerCase(Locale.ROOT);
        List<String> aliases = sec.contains("aliases") ? sec.getStringList("aliases") : defaultAliases;
        String perm = Strings.nonNullOr(sec.getString("permission"), defaultPermission).trim();
        return new CommandSpec(name, aliases, perm);
    }

    }
