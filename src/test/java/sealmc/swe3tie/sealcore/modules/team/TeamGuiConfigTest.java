package sealmc.swe3tie.sealcore.modules.team;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TeamGuiConfigTest {

    @Test
    void loadsExactDefaultSlotsAndMaterials() {
        TeamGuiConfig cfg = TeamGuiConfig.load(null);

        assertEquals(6, cfg.main().rows());
        assertEquals(54, cfg.main().size());
        assertEquals("<dark_gray>ᴛᴇᴀᴍ — {PAGE}/{MAX_PAGE}", cfg.main().title());
        assertEquals(45, cfg.main().memberSlots());
        assertEquals(45, cfg.main().search().slot());
        assertEquals(Material.OAK_SIGN, cfg.main().search().material());
        assertEquals(46, cfg.main().sort().slot());
        assertEquals(Material.CAULDRON, cfg.main().sort().material());
        assertEquals(48, cfg.main().previousPage().slot());
        assertEquals(49, cfg.main().refresh().slot());
        assertEquals(Material.IRON_HELMET, cfg.main().refresh().material());
        assertEquals(50, cfg.main().nextPage().slot());
        assertEquals(52, cfg.main().teamHome().slot());
        assertEquals(Material.GRAY_BANNER, cfg.main().teamHome().unsetOwner().material());
        assertEquals(Material.BLUE_BANNER, cfg.main().teamHome().setPermitted().material());
        assertEquals(Material.RED_BANNER, cfg.main().teamHome().setNoPermission().material());
        assertEquals(53, cfg.main().pvp().slot());
        assertEquals(Material.IRON_SWORD, cfg.main().pvp().material());

        assertEquals(3, cfg.editMember().rows());
        assertEquals(27, cfg.editMember().size());
        assertEquals("<dark_gray>ᴄʜỉɴʜ ѕửᴀ {PLAYER_SMALL_CAPS}", cfg.editMember().title());
        assertEquals(10, cfg.editMember().permissions().get(TeamPermission.INVITE).slot());
        assertEquals(11, cfg.editMember().permissions().get(TeamPermission.KICK).slot());
        assertEquals(12, cfg.editMember().permissions().get(TeamPermission.MANAGE_PERMS).slot());
        assertEquals(13, cfg.editMember().permissions().get(TeamPermission.USE_HOME).slot());
        assertEquals(14, cfg.editMember().permissions().get(TeamPermission.TOGGLE_PVP).slot());
        assertEquals(15, cfg.editMember().permissions().get(TeamPermission.TEAM_CHAT).slot());
        assertEquals(16, cfg.editMember().kickAction().slot());
        assertEquals(Material.BARRIER, cfg.editMember().kickAction().material());

        assertEquals("<dark_gray>хáᴄ ɴʜậɴ хᴏá ᴛᴇᴀᴍ ʜᴏᴍᴇ", cfg.confirm().deleteHomeTitle());
        assertEquals(11, cfg.confirm().cancel().slot());
        assertEquals(13, cfg.confirm().leaveInfo().slot());
        assertEquals(13, cfg.confirm().deleteHomeInfo().slot());
        assertEquals(Material.BLUE_BANNER, cfg.confirm().deleteHomeInfo().material());
        assertEquals(15, cfg.confirm().confirm().slot());
    }

    @Test
    void parsesCustomYamlAndReplacesAccent() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("main.items.pvp.material", "minecraft:diamond_sword");
        yaml.set("edit-member.permissions.invite.slot", 10);

        TeamGuiConfig cfg = TeamGuiConfig.load(yaml);
        assertEquals(Material.DIAMOND_SWORD, cfg.main().pvp().material());
        assertEquals(9, cfg.editMember().permissions().get(TeamPermission.INVITE).slot());
        assertEquals("<#9CC0D9>ᴛᴇᴀᴍ", TeamGuiConfig.replaceAccent("<ACCENT_COLOR>ᴛᴇᴀᴍ"));
    }
}
