package sealmc.swe3tie.sealcore.core.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.cuboid.KothSchedule;
import sealmc.swe3tie.sealcore.core.cuboid.KothSchedule.KothSettings;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Immutable snapshot of {@code config.yml}, rebuilt on every load. */
public record CoreSettings(
    @NotNull String lang,
    boolean debug,
    @NotNull StorageSettings storage,
    @NotNull EconomySettings economy,
    @NotNull WarmupSettings warmup,
    @NotNull KothSettings koth,
    int pvpTempBlockSeconds,
    boolean parsePlaceholdersInMessages,
    boolean packetsEnabled,
    @NotNull Map<String, Boolean> moduleToggles
) {

    public record StorageSettings(
        @NotNull String type,
        @NotNull String file,
        @NotNull String host,
        int port,
        @NotNull String database,
        @NotNull String username,
        @NotNull String password,
        boolean useSsl,
        @NotNull String tablePrefix,
        int maximumPoolSize,
        int minimumIdle,
        long connectionTimeoutMs,
        long maxLifetimeMs
    ) {
        public boolean isMySql() {
            return "mysql".equals(this.type) || "mariadb".equals(this.type);
        }
    }

    public record EconomySettings(boolean required, @NotNull Map<String, String> currencies, @NotNull String defaultCurrency) {
    }

    public record WarmupSettings(
        int seconds,
        @NotNull String bypassPermission,
        boolean cancelOnMove,
        boolean cancelOnDamage
    ) {
        public static final int DEFAULT_SECONDS = 5;
        public static final String DEFAULT_BYPASS_PERMISSION = "sealcore.teleport.warmup.bypass";
    }

    public boolean isModuleEnabled(@NotNull String id) {
        return this.moduleToggles.getOrDefault(id.toLowerCase(Locale.ROOT), false);
    }

    @NotNull
    public static CoreSettings from(@NotNull YamlConfiguration c) {
        String lang = c.getString("lang", "en.yml").trim();
        if (lang.isEmpty()) lang = "en.yml";
        String lowerLang = lang.toLowerCase(Locale.ROOT);
        if (!lowerLang.endsWith(".yml") && !lowerLang.endsWith(".yaml")) {
            lang += ".yml";
        }

        StorageSettings storage = new StorageSettings(
            c.getString("storage.type", "sqlite").toLowerCase(Locale.ROOT),
            c.getString("storage.file", "sealcore.db"),
            c.getString("storage.host", "localhost"),
            c.getInt("storage.port", 3306),
            c.getString("storage.database", "sealcore"),
            c.getString("storage.username", "root"),
            c.getString("storage.password", ""),
            c.getBoolean("storage.use-ssl", false),
            c.getString("storage.table-prefix", "sealcore_"),
            Math.max(1, c.getInt("storage.pool.maximum-size", 10)),
            Math.max(0, c.getInt("storage.pool.minimum-idle", 2)),
            c.getLong("storage.pool.connection-timeout-ms", 10000L),
            c.getLong("storage.pool.max-lifetime-ms", 1800000L)
        );

        Map<String, String> currencies = new LinkedHashMap<>();
        ConfigurationSection currencySection = c.getConfigurationSection("hooks.excellent-economy.currencies");
        if (currencySection != null) {
            for (String key : currencySection.getKeys(false)) {
                String target = currencySection.getString(key);
                if (target != null && !target.isBlank()) {
                    currencies.put(key.trim().toLowerCase(Locale.ROOT), target.trim());
                }
            }
        }
        EconomySettings economy = new EconomySettings(
            c.getBoolean("hooks.excellent-economy.required", false),
            Collections.unmodifiableMap(currencies),
            c.getString("hooks.excellent-economy.default-currency", "money").toLowerCase(Locale.ROOT)
        );

        String warmupBypass = c.getString("warmup.bypass-permission", WarmupSettings.DEFAULT_BYPASS_PERMISSION);
        if (warmupBypass == null) warmupBypass = "";
        WarmupSettings warmup = new WarmupSettings(
            Math.max(0, c.getInt("warmup.seconds", WarmupSettings.DEFAULT_SECONDS)),
            warmupBypass.trim(),
            c.getBoolean("warmup.cancel-on-move", true),
            c.getBoolean("warmup.cancel-on-damage", true)
        );
        KothSettings koth = KothSchedule.KothSettings.load(c.getConfigurationSection("koth"));
        int pvpTempBlockSeconds = Math.max(1, c.getInt("pvp.temp-block-seconds", 20));

        Map<String, Boolean> toggles = new LinkedHashMap<>();
        ConfigurationSection modules = c.getConfigurationSection("modules");
        if (modules != null) {
            for (String id : modules.getKeys(false)) toggles.put(id.toLowerCase(Locale.ROOT), modules.getBoolean(id));
        }

        return new CoreSettings(
            lang,
            c.getBoolean("general.debug", false),
            storage,
            economy,
            warmup,
            koth,
            pvpTempBlockSeconds,
            c.getBoolean("hooks.placeholderapi.parse-in-messages", true),
            c.getBoolean("hooks.packetevents.enabled", true),
            Collections.unmodifiableMap(toggles)
        );
    }
}
