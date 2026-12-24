package sealmc.swe3tie.sealcore.modules.spawner;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpawnerConfigTest {

    private static YamlConfiguration loadYaml(String relativePath) throws IOException {
        Path path = Path.of("src/main/resources/modules/spawner/" + relativePath);
        try (var reader = new InputStreamReader(Files.newInputStream(path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

    @Test
    void loadsBundledSpawnerConfig() throws IOException {
        SpawnerConfig cfg = SpawnerConfig.load(loadYaml("config.yml"));
        assertEquals(192, cfg.maxStack());
        assertEquals(3, cfg.pagesPerSpawner());
        assertEquals(2, cfg.itemsPerCycle());
        assertEquals(30, cfg.cycleSeconds());
        assertEquals(16, cfg.activationRadius());
        assertEquals(64, cfg.shiftBreakAmount());
        assertEquals("Zombie", cfg.mobLabel(SpawnerType.ZOMBIE));
        assertEquals("Thịt thối", cfg.dropLabel(SpawnerType.ZOMBIE));
    }

    @Test
    void loadsBundledGuiConfigMatchingSpec() throws IOException {
        SpawnerGuiConfig gui = SpawnerGuiConfig.load(loadYaml("gui/main.yml"));
        assertEquals(6, gui.rows());
        assertEquals("<dark_gray>{AMOUNT} {TYPE} ѕᴘᴀᴡɴᴇʀ — {PAGE}/{MAX_PAGE}", gui.title());
        assertEquals(45, gui.itemSlots());
        assertEquals(46, gui.previousPage().slot());
        assertEquals(Material.ARROW, gui.previousPage().material());
        assertEquals("<#9CC0D9>ᴛʀᴀɴɢ ᴛʀướᴄ", gui.previousPage().name());
        assertEquals(50, gui.info().slot());
        assertEquals(52, gui.sellAll().slot());
        assertEquals(Material.GOLD_INGOT, gui.sellAll().material());
        assertEquals(53, gui.dropAll().slot());
        assertEquals(Material.DROPPER, gui.dropAll().material());
        assertEquals(54, gui.nextPage().slot());
        assertEquals(Material.ARROW, gui.nextPage().material());
        assertEquals("<#9CC0D9>ᴛʀᴀɴɢ ѕᴀᴜ", gui.nextPage().name());
    }
}
