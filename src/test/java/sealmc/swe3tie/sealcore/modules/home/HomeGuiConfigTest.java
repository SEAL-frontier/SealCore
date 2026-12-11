package sealmc.swe3tie.sealcore.modules.home;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HomeGuiConfigTest {

    @Test
    void loadsExactDefaultSlotsAndMaterials() {
        HomeGuiConfig cfg = HomeGuiConfig.load(null);

        assertEquals(6, cfg.main().rows());
        assertEquals(54, cfg.main().size());
        assertEquals("<dark_gray>ʜᴏᴍᴇ", cfg.main().title());
        assertEquals(List.of(12, 13, 14, 15, 16, 30, 31, 32, 33, 34), cfg.main().homeSlots());
        assertEquals(List.of(21, 22, 23, 24, 25, 39, 40, 41, 42, 43), cfg.main().deleteSlots());

        assertEquals(Material.GRAY_BED, cfg.main().homeUnset().material());
        assertEquals(Material.BLUE_BED, cfg.main().homeSet().material());
        assertEquals(Material.RED_BED, cfg.main().homeLocked().material());
        assertEquals(Material.GRAY_DYE, cfg.main().deleteUnset().material());
        assertEquals(Material.BLUE_DYE, cfg.main().deleteSet().material());
        assertEquals(Material.RED_DYE, cfg.main().deleteLocked().material());
        assertEquals(19, cfg.main().teamHomeSlot());
        assertEquals(28, cfg.main().teamDeleteSlot());
        assertEquals(Material.GRAY_DYE, cfg.main().teamDeleteNoTeam().material());
        assertEquals(Material.BLUE_DYE, cfg.main().teamDeleteSetOwner().material());
        assertEquals(Material.RED_DYE, cfg.main().teamDeleteSetNoPermission().material());

        assertEquals(3, cfg.deleteConfirm().rows());
        assertEquals(27, cfg.deleteConfirm().size());
        assertEquals("<dark_gray>хáᴄ ɴʜậɴ хᴏá ʜᴏᴍᴇ", cfg.deleteConfirm().title());
        assertEquals(11, cfg.deleteConfirm().cancel().slot());
        assertEquals(Material.RED_STAINED_GLASS_PANE, cfg.deleteConfirm().cancel().material());
        assertEquals(13, cfg.deleteConfirm().info().slot());
        assertEquals(Material.BLUE_BED, cfg.deleteConfirm().info().material());
        assertEquals(15, cfg.deleteConfirm().confirm().slot());
        assertEquals(Material.LIME_STAINED_GLASS_PANE, cfg.deleteConfirm().confirm().material());
    }

    @Test
    void parsesCustomYamlAndNormalizesAccentTags() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("main.home-slots", List.of(12, 13, 14, 15, 16, 30, 31, 32, 33, 34));
        yaml.set("main.items.home-set.material", "minecraft:cyan_bed");
        yaml.set("delete-confirm.items.cancel.slot", 11);

        HomeGuiConfig cfg = HomeGuiConfig.load(yaml);
        assertEquals(List.of(11, 12, 13, 14, 15, 29, 30, 31, 32, 33), cfg.main().homeSlots());
        assertEquals(Material.CYAN_BED, cfg.main().homeSet().material());
        assertEquals(10, cfg.deleteConfirm().cancel().slot());
        assertEquals("<#9CC0D9>ʜᴏᴍᴇ {NAME}", HomeGuiConfig.replaceAccent("<accent_color>ʜᴏᴍᴇ {NAME}"));
    }
}
