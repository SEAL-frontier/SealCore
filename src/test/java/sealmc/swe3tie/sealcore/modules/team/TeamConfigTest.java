package sealmc.swe3tie.sealcore.modules.team;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeamConfigTest {

    @Test
    void loadsDefaultsWhenSectionIsNull() {
        TeamConfig cfg = TeamConfig.load(null);
        assertEquals("team", cfg.teamCommand().name());
        assertEquals(List.of("teams", "t"), cfg.teamCommand().aliases());
        assertEquals("sealcore.team", cfg.teamCommand().permission());

        assertEquals(10, cfg.limits().defaultMaxMembers());
        assertEquals(50, cfg.limits().maxMembersCap());
        assertEquals("sealcore.team.size.", cfg.limits().sizePermissionPrefix());
        assertEquals(60L, cfg.inviteExpireSeconds());
        assertEquals(TeamPermission.USE_HOME.bit() | TeamPermission.TEAM_CHAT.bit(), cfg.defaultMemberPermissions());

        assertTrue(cfg.isBlockedSetHomeWorld("spawn"));
        assertTrue(cfg.bypassesWarmup("AFK"));
        assertFalse(cfg.bypassesWarmup("world"));
        assertTrue(cfg.search().preferVirtualSign());
        assertEquals(List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tìm Kiếm", ""), cfg.search().signLines());
    }

    @Test
    void parsesCustomValuesAndClampsBounds() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("commands.team.name", "GUILD");
        yaml.set("commands.team.aliases", List.of("g"));
        yaml.set("limits.max-members-cap", 20);
        yaml.set("limits.default-max-members", 25);
        yaml.set("invite-expire-seconds", 2);
        yaml.set("default-member-permissions", List.of("INVITE", "USE_HOME"));
        yaml.set("blocked-set-home-worlds", List.of("Hub"));
        yaml.set("bypass-warmup-worlds", List.of());
        yaml.set("search.prefer-virtual-sign", false);
        yaml.set("search.timeout-seconds", 1);

        TeamConfig cfg = TeamConfig.load(yaml);
        assertEquals("guild", cfg.teamCommand().name());
        assertEquals(List.of("g"), cfg.teamCommand().aliases());
        assertEquals(20, cfg.limits().maxMembersCap());
        assertEquals(20, cfg.limits().defaultMaxMembers());
        assertEquals(10L, cfg.inviteExpireSeconds());
        assertEquals(TeamPermission.INVITE.bit() | TeamPermission.USE_HOME.bit(), cfg.defaultMemberPermissions());
        assertTrue(cfg.isBlockedSetHomeWorld("hub"));
        assertFalse(cfg.bypassesWarmup("spawn"));
        assertFalse(cfg.search().preferVirtualSign());
        assertEquals(5L, cfg.search().timeoutSeconds());
    }
}
