package sealmc.swe3tie.sealcore.modules.misc;

import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MiscModuleTest {

    @Test
    void miscConfigDefaultsAndCommandSpecs() {
        MiscConfig cfg = MiscConfig.load(null);

        assertEquals("discord", cfg.discordCommand().name());
        assertEquals("sealcore.discord.use", cfg.discordCommand().permission());
        assertEquals("https://dsc.gg/sgcityvn", cfg.discord().url());

        assertEquals("huongdan", cfg.guideCommand().name());
        assertTrue(cfg.guideCommand().aliases().contains("guide"));
        assertEquals("sealcore.guide.use", cfg.guideCommand().permission());

        assertEquals("rank", cfg.rankCommand().name());
        assertEquals("sealcore.rank.use", cfg.rankCommand().permission());
        assertEquals("coins", cfg.rank().currency());
        assertEquals(30.0, cfg.rank().findPackage("plus").price());
        assertEquals(80.0, cfg.rank().findPackage("spark").price());
        assertEquals(150.0, cfg.rank().findPackage("prime").price());
    }

    @Test
    void rankOwnershipAndHeadLabelRespectHierarchy() {
        MiscConfig.RankConfig rank = MiscConfig.load(null).rank();
        RankGuiConfig.HeadItem head = RankGuiConfig.load(null).main().head();
        MiscConfig.RankPackage plus = rank.findPackage("plus");
        MiscConfig.RankPackage spark = rank.findPackage("spark");
        MiscConfig.RankPackage prime = rank.findPackage("prime");
        MiscConfig.RankPackage media = rank.findPackage("media");

        assertNotNull(plus);
        assertNotNull(spark);
        assertNotNull(prime);
        assertNotNull(media);
        assertTrue(plus.purchasable());
        assertTrue(spark.purchasable());
        assertTrue(prime.purchasable());
        assertFalse(media.purchasable());

        Set<String> noPerms = Set.of();
        assertFalse(plus.isOwnedOrHigher(noPerms::contains));
        assertEquals("<#a7a7a7>ᴋʜôɴɢ", head.resolveRankLabel(noPerms::contains));

        Set<String> plusOnly = Set.of("sealcore.plus");
        assertTrue(plus.isOwnedOrHigher(plusOnly::contains));
        assertFalse(spark.isOwnedOrHigher(plusOnly::contains));
        assertFalse(prime.isOwnedOrHigher(plusOnly::contains));
        assertEquals("<#9CC0D9>ᴘʟᴜѕ", head.resolveRankLabel(plusOnly::contains));

        Set<String> sparkPerms = Set.of("sealcore.spark");
        assertTrue(plus.isOwnedOrHigher(sparkPerms::contains));
        assertTrue(spark.isOwnedOrHigher(sparkPerms::contains));
        assertFalse(prime.isOwnedOrHigher(sparkPerms::contains));
        assertEquals("<#fcaed6>ѕᴘᴀʀᴋ", head.resolveRankLabel(sparkPerms::contains));

        Set<String> primePerms = Set.of("sealcore.prime");
        assertTrue(plus.isOwnedOrHigher(primePerms::contains));
        assertTrue(spark.isOwnedOrHigher(primePerms::contains));
        assertTrue(prime.isOwnedOrHigher(primePerms::contains));
        assertEquals("<#b491ff>ᴘʀɪᴍᴇ", head.resolveRankLabel(primePerms::contains));
    }

    @Test
    void consoleCommandFormatsPlayerPlaceholders() {
        assertEquals(
            "lp user Steve parent add plus",
            MiscConfig.formatConsoleCommand("lp user %player% parent add plus", "Steve")
        );
        assertEquals(
            "lp user Alex parent add prime",
            MiscConfig.formatConsoleCommand("lp user {PLAYER} parent add prime", "Alex")
        );
        assertEquals(
            "lp user Steve 550e8400-e29b-41d4-a716-446655440000",
            MiscConfig.formatConsoleCommand("lp user %player% %uuid%", "Steve", "550e8400-e29b-41d4-a716-446655440000")
        );
    }

    @Test
    void guideGuiDefaultsMatchExactMaterialsSlotsAndCommands() {
        GuideGuiConfig cfg = GuideGuiConfig.load(null);
        assertEquals(27, cfg.size());
        assertEquals("<!italic><dark_gray>ᴛʜôɴɢ ᴛɪɴ ѕᴇʀᴠᴇʀ", cfg.title());
        assertEquals(7, cfg.items().size());

        assertEquals(Material.LANTERN, cfg.items().get(10).material());
        assertEquals("lenh", cfg.items().get(10).leftCommand());

        assertEquals(Material.DIAMOND, cfg.items().get(11).material());
        assertEquals("sell", cfg.items().get(11).leftCommand());
        assertEquals("ah", cfg.items().get(11).rightCommand());

        assertEquals(Material.KNOWLEDGE_BOOK, cfg.items().get(12).material());
        assertEquals("rules", cfg.items().get(12).leftCommand());

        assertEquals(Material.LANTERN, cfg.items().get(13).material());
        assertEquals("discord", cfg.items().get(13).leftCommand());

        assertEquals(Material.AMETHYST_SHARD, cfg.items().get(14).material());
        assertEquals("warp afk", cfg.items().get(14).leftCommand());

        assertEquals(Material.COMPARATOR, cfg.items().get(15).material());
        assertEquals("caidat", cfg.items().get(15).leftCommand());

        assertEquals(Material.PALE_OAK_SAPLING, cfg.items().get(16).material());
        assertEquals("rtp", cfg.items().get(16).leftCommand());

        String heartLine = cfg.items().get(14).lore().get(3);
        String plainHeart = PlainTextComponentSerializer.plainText().serialize(MiniMessage.miniMessage().deserialize(heartLine));
        assertTrue(plainHeart.endsWith("<3"));
    }

    @Test
    void rankGuiDefaultsMatchBalancedFourRowLayout() {
        RankGuiConfig cfg = RankGuiConfig.load(null);

        assertEquals(36, cfg.main().size());
        assertEquals("<dark_gray>ʀᴀɴᴋ", cfg.main().title());
        assertEquals(13, cfg.main().head().slot());

        RankGuiConfig.RankItem plus = cfg.main().ranks().get("plus");
        assertEquals(19, plus.slot());
        assertEquals(Material.LEATHER_HELMET, plus.material());
        assertEquals("#9CC0D9", plus.colorHex());
        assertNull(plus.priceOverride());
        List<String> plusBuyLore = plus.combinedLore(false);
        assertEquals("<#9CC0D9>Nhấp để mua", plusBuyLore.getLast());
        List<String> plusOwnedLore = plus.combinedLore(true);
        assertEquals("<#fc5454>Bạn đã có rank này rồi", plusOwnedLore.getLast());

        RankGuiConfig.RankItem spark = cfg.main().ranks().get("spark");
        assertEquals(21, spark.slot());
        assertEquals("#fcaed6", spark.colorHex());
        assertNull(spark.priceOverride());

        RankGuiConfig.RankItem prime = cfg.main().ranks().get("prime");
        assertEquals(23, prime.slot());
        assertEquals("#b491ff", prime.colorHex());
        assertNull(prime.priceOverride());

        RankGuiConfig.RankItem media = cfg.main().ranks().get("media");
        assertEquals(25, media.slot());
        assertEquals("#f91954", media.colorHex());

        assertEquals(27, cfg.confirm().size());
        assertEquals("<dark_gray>ᴍᴜᴀ ᴘʟᴜѕ", cfg.confirm().titleFor("plus"));
        assertEquals("<dark_gray>ᴍᴜᴀ ѕᴘᴀʀᴋ", cfg.confirm().titleFor("spark"));
        assertEquals("<dark_gray>ᴍᴜᴀ ᴘʀɪᴍᴇ", cfg.confirm().titleFor("prime"));
        assertEquals(11, cfg.confirm().cancel().slot());
        assertEquals(13, cfg.confirm().previewSlot());
        assertEquals(15, cfg.confirm().confirm().slot());
    }

    @Test
    void hexColorParserHandlesValidAndInvalidInputs() {
        Color fallback = Color.fromRGB(0x112233);
        assertEquals(Color.fromRGB(0x9cc0d9), MiscGuiHelper.parseHexColor("#9cc0d9", fallback));
        assertEquals(Color.fromRGB(0xb491ff), MiscGuiHelper.parseHexColor("b491ff", fallback));
        assertEquals(fallback, MiscGuiHelper.parseHexColor("not-hex", fallback));
        assertEquals(fallback, MiscGuiHelper.parseHexColor(null, fallback));
    }

    @Test
    void bundledMiscYamlFilesLoadWithoutError() throws Exception {
        MiscConfig miscCfg = MiscConfig.load(loadResourceYaml("modules/misc/config.yml"));
        GuideGuiConfig guideCfg = GuideGuiConfig.load(loadResourceYaml("modules/misc/gui/guide-gui.yml"));
        RankGuiConfig rankCfg = RankGuiConfig.load(loadResourceYaml("modules/misc/gui/rank-gui.yml"));

        assertEquals(30.0, miscCfg.rank().findPackage("plus").price());
        assertEquals(80.0, miscCfg.rank().findPackage("spark").price());
        assertEquals(150.0, miscCfg.rank().findPackage("prime").price());
        assertEquals(7, guideCfg.items().size());
        assertEquals(36, rankCfg.main().size());
        assertEquals(13, rankCfg.main().head().slot());
        assertEquals(19, rankCfg.main().ranks().get("plus").slot());
        assertEquals(21, rankCfg.main().ranks().get("spark").slot());
        assertEquals(23, rankCfg.main().ranks().get("prime").slot());
        assertEquals(25, rankCfg.main().ranks().get("media").slot());
        assertNull(rankCfg.main().ranks().get("media").priceOverride());
    }

    private static YamlConfiguration loadResourceYaml(String path) throws Exception {
        try (InputStream in = MiscModuleTest.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(in, "Missing bundled resource: " + path);
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return yaml;
        }
    }
}
