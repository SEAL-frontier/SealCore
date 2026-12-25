package sealmc.swe3tie.sealcore.modules.stats;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatsGuiConfigTest {

    private static YamlConfiguration loadYaml(String relativePath) throws IOException {
        Path path = Path.of("src/main/resources/modules/stats/" + relativePath);
        try (var reader = new InputStreamReader(Files.newInputStream(path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

    @Test
    void loadsBundledStatsConfigAccurately() throws IOException {
        StatsConfig cfg = StatsConfig.load(loadYaml("config.yml"));
        assertEquals("money", cfg.moneyCurrency());
        assertEquals("shards", cfg.shardsCurrency());
        assertEquals("stats", cfg.statsCommand().name());
        assertEquals("leaderboard", cfg.leaderboardCommand().name());
        assertTrue(cfg.leaderboardCommand().aliases().contains("lb"));
        assertTrue(cfg.leaderboardCommand().aliases().contains("bxh"));
        assertTrue(cfg.leaderboardCommand().aliases().contains("bangxephang"));
        assertEquals("↑↑↑↑↑↑↑↑↑↑↑↑", cfg.input().searchLines().get(1));
        assertEquals("Tên Người Chơi", cfg.input().searchLines().get(2));
    }

    @Test
    void loadsBundledGuiConfigsMatchingSpec() throws IOException {
        StatsGuiConfig gui = StatsGuiConfig.load(
            loadYaml("gui/stats.yml"),
            loadYaml("gui/leaderboard.yml"),
            loadYaml("gui/leaderboard-detail.yml")
        );

        // /stats 3-row GUI
        assertEquals(3, gui.stats().rows());
        assertEquals("<dark_gray>ᴛʜốɴɢ ᴋê {PLAYER}", gui.stats().title());
        assertEquals(11, gui.stats().items().get(StatsSection.MONEY).slot());
        assertEquals(Material.EMERALD, gui.stats().items().get(StatsSection.MONEY).material());
        assertEquals(12, gui.stats().items().get(StatsSection.SHARDS).slot());
        assertEquals(Material.AMETHYST_SHARD, gui.stats().items().get(StatsSection.SHARDS).material());
        assertEquals(13, gui.stats().items().get(StatsSection.KILLS).slot());
        assertEquals(Material.DIAMOND_SWORD, gui.stats().items().get(StatsSection.KILLS).material());
        assertEquals(14, gui.stats().items().get(StatsSection.DEATHS).slot());
        assertEquals(Material.SKELETON_SKULL, gui.stats().items().get(StatsSection.DEATHS).material());
        assertEquals(15, gui.stats().items().get(StatsSection.PLAYTIME).slot());
        assertEquals(Material.CLOCK, gui.stats().items().get(StatsSection.PLAYTIME).material());
        assertEquals(16, gui.stats().items().get(StatsSection.SPENT).slot());
        assertEquals(Material.GOLD_NUGGET, gui.stats().items().get(StatsSection.SPENT).material());
        assertEquals(17, gui.stats().items().get(StatsSection.SOLD).slot());
        assertEquals(Material.IRON_NUGGET, gui.stats().items().get(StatsSection.SOLD).material());

        // /leaderboard 3-row GUI
        assertEquals(3, gui.leaderboard().rows());
        assertEquals("<dark_gray>ʙảɴɢ хếᴘ ʜạɴɢ", gui.leaderboard().title());
        assertEquals(11, gui.leaderboard().items().get(StatsSection.MONEY).slot());
        assertEquals(17, gui.leaderboard().items().get(StatsSection.SOLD).slot());

        // /leaderboard [section] 6-row GUI
        assertEquals(6, gui.detail().rows());
        assertEquals("<dark_gray>ʙảɴɢ хếᴘ ʜạɴɢ {SECTION} — {PAGE}/{MAX_PAGE}", gui.detail().title());
        assertEquals(45, gui.detail().entrySlots());
        assertEquals(46, gui.detail().previousPage().slot());
        assertEquals(Material.ARROW, gui.detail().previousPage().material());
        assertEquals(49, gui.detail().search().slot());
        assertEquals(Material.OAK_SIGN, gui.detail().search().material());
        assertEquals(50, gui.detail().self().slot());
        assertEquals(51, gui.detail().sort().slot());
        assertEquals(Material.CAULDRON, gui.detail().sort().material());
        assertEquals(54, gui.detail().nextPage().slot());
        assertEquals(Material.ARROW, gui.detail().nextPage().material());
        assertEquals("<green>$1.5K", gui.detail().formatValue(StatsSection.MONEY, 1500D));
        assertEquals("<dark_purple>2.5K⭐", gui.detail().formatValue(StatsSection.SHARDS, 2500D));
        assertEquals("<gray>42", gui.detail().formatValue(StatsSection.KILLS, 42D));
        assertEquals("<gray>1h 30m", gui.detail().formatValue(StatsSection.PLAYTIME, 5400L * 20L));
    }
}
