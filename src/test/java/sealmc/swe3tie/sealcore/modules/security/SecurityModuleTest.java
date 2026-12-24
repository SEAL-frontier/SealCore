package sealmc.swe3tie.sealcore.modules.security;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityModuleTest {

    @Test
    void blocksUnnecessaryCommandsAndAllowsGameplayCommandsInDefaultBlacklist() {
        SecurityConfig cfg = SecurityConfig.load(null);
        assertEquals(SecurityConfig.Mode.BLACKLIST, cfg.mode());
        assertTrue(cfg.blockNamespaces().enabled());
        assertTrue(cfg.tabComplete().hideBlockedCommands());

        // Blocked recon & admin commands
        assertBlockedCommand(cfg, "/pl", "pl");
        assertBlockedCommand(cfg, "/PL", "pl");
        assertBlockedCommand(cfg, "/  plugins  arg", "plugins");
        assertBlockedCommand(cfg, "/ver", "ver");
        assertBlockedCommand(cfg, "/version", "version");
        assertBlockedCommand(cfg, "/?", "?");
        assertBlockedCommand(cfg, "/help 2", "help");
        assertBlockedCommand(cfg, "/lp user Steve info", "lp");
        assertBlockedCommand(cfg, "/plugman list", "plugman");
        assertBlockedCommand(cfg, "/sealcore reload", "sealcore");
        assertBlockedCommand(cfg, "/sc debug", "sc");
        assertBlockedCommand(cfg, "//calc 1+1", "/calc");
        assertBlockedCommand(cfg, "//", "/");
        assertBlockedCommand(cfg, "/.s", ".s");
        assertBlockedCommand(cfg, "/ia", "ia");
        assertBlockedCommand(cfg, "/iagive Steve test", "iagive");
        assertBlockedCommand(cfg, "/ewarp afk", "ewarp");

        // Allowed player commands
        assertAllowed(cfg, "/home");
        assertAllowed(cfg, "/home farm 2");
        assertAllowed(cfg, "/tpa Steve");
        assertAllowed(cfg, "/msg Steve hi");
        assertAllowed(cfg, "/w Steve hi");
        assertAllowed(cfg, "/r ok");
        assertAllowed(cfg, "/discord");
        assertAllowed(cfg, "/huongdan");
        assertAllowed(cfg, "/rank");
        assertAllowed(cfg, "/k home");
        assertAllowed(cfg, "/skill");
        assertAllowed(cfg, "/skin set Steve");
        assertAllowed(cfg, "/back");
        assertAllowed(cfg, "/sb");
        assertAllowed(cfg, "/afk");
        assertAllowed(cfg, "/login secret");
        assertAllowed(cfg, "/email");
        assertAllowed(cfg, "/s");
    }

    @Test
    void blocksAllCommandNamespacesUnlessExplicitlyAllowed() {
        SecurityConfig cfg = SecurityConfig.load(null);

        assertBlockedNamespace(cfg, "/bukkit:plugins", "bukkit:plugins");
        assertBlockedNamespace(cfg, "/minecraft:me hello", "minecraft:me");
        assertBlockedNamespace(cfg, "/sealcore:home", "sealcore:home");
        assertBlockedNamespace(cfg, "/essentials:pay Steve 10", "essentials:pay");
        assertBlockedNamespace(cfg, "/:weird", ":weird");

        assertTrue(cfg.shouldHideRootCommand("bukkit:pl"));
        assertTrue(cfg.shouldHideRootCommand("minecraft:me"));
        assertTrue(cfg.shouldHideRootCommand("sealcore:home"));
        assertTrue(cfg.shouldHideRootCommand("essentials:warp"));

        // Exempting a namespace still blocks blacklisted commands inside it
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("block-namespaces.enabled", true);
        yaml.set("block-namespaces.allowed-namespaces", List.of("sealcore"));
        yaml.set("blocked-commands", List.of("sealcore", "pl"));
        SecurityConfig custom = SecurityConfig.load(yaml);

        assertAllowed(custom, "/sealcore:home");
        assertFalse(custom.shouldHideRootCommand("sealcore:home"));
        assertBlockedCommand(custom, "/sealcore:pl", "sealcore:pl");
        assertTrue(custom.shouldHideRootCommand("sealcore:pl"));
        assertBlockedNamespace(custom, "/bukkit:pl", "bukkit:pl");
    }

    @Test
    void tabCompletionHidingAndCancellationWorkCorrectly() {
        SecurityConfig cfg = SecurityConfig.load(null);

        // Root command hiding for PlayerCommandSendEvent
        assertTrue(cfg.shouldHideRootCommand("pl"));
        assertTrue(cfg.shouldHideRootCommand("plugins"));
        assertTrue(cfg.shouldHideRootCommand("/calc"));
        assertTrue(cfg.shouldHideRootCommand("/"));
        assertTrue(cfg.shouldHideRootCommand(".s"));
        assertTrue(cfg.shouldHideRootCommand("iainfo"));
        assertTrue(cfg.shouldHideRootCommand("bukkit:help"));

        assertFalse(cfg.shouldHideRootCommand("home"));
        assertFalse(cfg.shouldHideRootCommand("tpa"));
        assertFalse(cfg.shouldHideRootCommand("discord"));
        assertFalse(cfg.shouldHideRootCommand("k"));

        // Argument / buffer tab completion blocking
        assertTrue(cfg.shouldCancelTabComplete("/pl "));
        assertTrue(cfg.shouldCancelTabComplete("/lp user "));
        assertTrue(cfg.shouldCancelTabComplete("/bukkit:"));
        assertTrue(cfg.shouldCancelTabComplete("/bukkit:pl "));
        assertTrue(cfg.shouldCancelTabComplete("//calc 1"));
        assertFalse(cfg.shouldCancelTabComplete("/"));
        assertFalse(cfg.shouldCancelTabComplete("/tpa St"));
        assertFalse(cfg.shouldCancelTabComplete("/home "));

        // Extra blocked-tab-commands stops arg completion even for allowed commands
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("tab-complete.blocked-tab-commands", List.of("skin"));
        SecurityConfig tabRestricted = SecurityConfig.load(yaml);
        assertAllowed(tabRestricted, "/skin set Steve");
        assertTrue(tabRestricted.shouldCancelTabComplete("/skin "));
        assertFalse(tabRestricted.shouldCancelTabComplete("/tpa "));
    }

    @Test
    void whitelistModeAndSubcommandRulesWork() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("mode", "whitelist");
        yaml.set("allowed-commands", List.of("home", "tpa", "k", "warp afk"));
        yaml.set("blocked-commands", List.of("k admin"));
        SecurityConfig cfg = SecurityConfig.load(yaml);

        assertAllowed(cfg, "/home");
        assertAllowed(cfg, "/tpa Steve");
        assertAllowed(cfg, "/k home");
        assertAllowed(cfg, "/warp afk");

        assertBlockedCommand(cfg, "/warp spawn", "warp");
        assertBlockedCommand(cfg, "/k admin", "k");
        assertBlockedCommand(cfg, "/k admin reload", "k");
        assertBlockedCommand(cfg, "/pl", "pl");
        assertBlockedNamespace(cfg, "/sealcore:home", "sealcore:home");

        assertFalse(cfg.shouldHideRootCommand("home"));
        assertFalse(cfg.shouldHideRootCommand("k"));
        assertFalse(cfg.shouldHideRootCommand("warp"));
        assertTrue(cfg.shouldHideRootCommand("pl"));
        assertTrue(cfg.shouldHideRootCommand("sealcore:home"));
    }

    @Test
    void customDeniedMessagesLoadAndResolvePerCommand() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("messages.command-denied", "<red>Blocked: /{COMMAND}");
        yaml.set("messages.namespace-denied", "<red>No colons: /{COMMAND}");
        yaml.set("messages.denied-sound", "ENTITY_VILLAGER_NO");
        yaml.set("messages.per-command./plugins", "<yellow>No plugin list for {PLAYER}!");
        yaml.set("messages.per-command.//*", "<red>No WorldEdit!");

        SecurityConfig cfg = SecurityConfig.load(yaml);
        assertEquals("<red>Blocked: /{COMMAND}", cfg.messages().commandDenied());
        assertEquals("<red>No colons: /{COMMAND}", cfg.messages().namespaceDenied());
        assertEquals("ENTITY_VILLAGER_NO", cfg.messages().deniedSound());

        SecurityConfig.BlockResult pluginsResult = cfg.evaluate("/plugins");
        assertEquals("<yellow>No plugin list for {PLAYER}!", cfg.resolvePerCommandMessage(pluginsResult));

        SecurityConfig.BlockResult weResult = cfg.evaluate("//calc 1+1");
        assertEquals("<red>No WorldEdit!", cfg.resolvePerCommandMessage(weResult));

        SecurityConfig.BlockResult verResult = cfg.evaluate("/ver");
        assertNull(cfg.resolvePerCommandMessage(verResult));
    }

    @Test
    void bundledSecurityYamlLoadsWithoutError() throws Exception {
        try (InputStream in = SecurityModuleTest.class.getClassLoader().getResourceAsStream("modules/security/config.yml")) {
            assertNotNull(in, "Missing bundled modules/security/config.yml");
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));

            SecurityConfig cfg = SecurityConfig.load(yaml);
            assertEquals(SecurityConfig.Mode.BLACKLIST, cfg.mode());
            assertTrue(cfg.blockNamespaces().enabled());
            assertTrue(cfg.tabComplete().hideBlockedCommands());
            assertFalse(cfg.blockedCommands().isEmpty());
            assertFalse(cfg.allowedCommands().isEmpty());
            assertBlockedCommand(cfg, "/pl", "pl");
            assertBlockedNamespace(cfg, "/bukkit:ver", "bukkit:ver");
            assertAllowed(cfg, "/home");
            assertAllowed(cfg, "/discord");
        }
    }

    @Test
    void allowsSpawnInDefaultBlacklistAndWhitelistModes() {
        SecurityConfig blacklist = SecurityConfig.load(null);
        assertAllowed(blacklist, "/spawn");
        assertFalse(blacklist.shouldHideRootCommand("spawn"));

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("mode", "whitelist");
        SecurityConfig whitelist = SecurityConfig.load(yaml);
        assertAllowed(whitelist, "/spawn");
        assertFalse(whitelist.shouldHideRootCommand("spawn"));
    }

    private static void assertAllowed(SecurityConfig cfg, String command) {
        SecurityConfig.BlockResult result = cfg.evaluate(command);
        assertFalse(result.blocked(), "Expected allowed for '" + command + "' but got " + result);
    }

    private static void assertBlockedCommand(SecurityConfig cfg, String command, String expectedToken) {
        SecurityConfig.BlockResult result = cfg.evaluate(command);
        assertTrue(result.blocked(), "Expected blocked for '" + command + "'");
        assertEquals(SecurityConfig.BlockReason.COMMAND, result.reason(), "Unexpected reason for '" + command + "'");
        assertEquals(expectedToken, result.commandToken());
    }

    private static void assertBlockedNamespace(SecurityConfig cfg, String command, String expectedToken) {
        SecurityConfig.BlockResult result = cfg.evaluate(command);
        assertTrue(result.blocked(), "Expected namespace-blocked for '" + command + "'");
        assertEquals(SecurityConfig.BlockReason.NAMESPACE, result.reason(), "Unexpected reason for '" + command + "'");
        assertEquals(expectedToken, result.commandToken());
    }
}
