package sealmc.swe3tie.sealcore.modules.security;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityAndPermissionsInvariantTest {

    private static final List<String> SEALCORE_PLAYER_COMMANDS = List.of(
        "balance", "bal", "pay", "sell", "sel", "worth", "shop",
        "tpa", "tpahere", "tpaccept", "tpcancel", "warp", "warps",
        "rtp", "wild",
        "home", "homes", "sethome", "delhome", "deletehome", "rmhome",
        "team", "teams", "t",
        "ah", "auction",
        "order", "donhang",
        "msg", "w", "whisper", "tell", "r", "reply",
        "discord", "huongdan", "guide", "rank", "ranks"
    );

    @Test
    void paperPluginYmlDeclaresAllCoreAuctionAndOrderPermissions() throws Exception {
        YamlConfiguration plugin = new YamlConfiguration();
        plugin.options().pathSeparator('|');
        try (var reader = new InputStreamReader(
            Files.newInputStream(Path.of("src/main/resources/paper-plugin.yml")), StandardCharsets.UTF_8)) {
            plugin.load(reader);
        }
        ConfigurationSection perms = plugin.getConfigurationSection("permissions");
        assertNotNull(perms);

        for (String key : List.of(
            "sealcore.admin",
            "sealcore.command",
            "sealcore.command.reload",
            "sealcore.command.module",
            "sealcore.command.debug",
            "sealcore.command.warp",
            "sealcore.order",
            "sealcore.order.create",
            "sealcore.order.limit.*",
            "sealcore.auction.limit.*"
        )) {
            assertTrue(perms.contains(key), "Missing permission node in paper-plugin.yml: " + key);
        }

        ConfigurationSection auctionWildcard = perms.getConfigurationSection("sealcore.auction.limit.*|children");
        assertNotNull(auctionWildcard);
        for (int i = 1; i <= 26; i++) {
            String node = "sealcore.auction.limit." + i;
            assertTrue(perms.contains(node), "Missing " + node);
        }
        assertTrue(auctionWildcard.getBoolean("sealcore.auction.limit.26", false), "Missing wildcard child sealcore.auction.limit.26");

        ConfigurationSection orderWildcard = perms.getConfigurationSection("sealcore.order.limit.*|children");
        assertNotNull(orderWildcard);
        for (int i = 1; i <= 27; i++) {
            String node = "sealcore.order.limit." + i;
            assertTrue(perms.contains(node), "Missing " + node);
        }
        assertTrue(orderWildcard.getBoolean("sealcore.order.limit.27", false), "Missing wildcard child sealcore.order.limit.27");
    }

    @Test
    void defaultAndBundledAllowedCommandsContainAllSealCorePlayerCommands() throws IOException {
        Set<String> defaults = new HashSet<>(SecurityConfig.DEFAULT_ALLOWED_COMMANDS);
        for (String cmd : SEALCORE_PLAYER_COMMANDS) {
            assertTrue(defaults.contains(cmd), "Missing from SecurityConfig.DEFAULT_ALLOWED_COMMANDS: " + cmd);
        }

        YamlConfiguration yaml;
        try (var reader = new InputStreamReader(
            Files.newInputStream(Path.of("src/main/resources/modules/security/config.yml")), StandardCharsets.UTF_8)) {
            yaml = YamlConfiguration.loadConfiguration(reader);
        }
        Set<String> bundled = new HashSet<>(yaml.getStringList("allowed-commands"));
        for (String cmd : SEALCORE_PLAYER_COMMANDS) {
            assertTrue(bundled.contains(cmd), "Missing from modules/security/config.yml allowed-commands: " + cmd);
        }
    }
}
