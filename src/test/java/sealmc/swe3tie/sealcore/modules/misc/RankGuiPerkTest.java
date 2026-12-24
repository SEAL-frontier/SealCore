package sealmc.swe3tie.sealcore.modules.misc;

import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RankGuiPerkTest {
    @Test
    void bundledRankDescriptionsReflectImplementedShardAndRtpPerks() throws Exception {
        var mainYaml = new org.bukkit.configuration.file.YamlConfiguration();
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream("/modules/misc/gui/rank-main.yml"))) {
            mainYaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        var items = mainYaml.getConfigurationSection("items");
        assertNotNull(items);
        List<String> noRankLore = items.getStringList("player-head.lore");
        assertTrue(noRankLore.stream().anyMatch(s -> s.contains("Thời gian chờ rtp 30 giây")));
        assertTrue(noRankLore.stream().anyMatch(s -> s.contains("Nhận 1 shard mỗi 60 giây tại warp AFK")));
        assertTrue(noRankLore.stream().anyMatch(s -> s.contains("Nhận 10 shards mỗi mạng giết")));
        assertTrue(items.getStringList("plus.lore").stream().anyMatch(s -> s.contains("45 giây tại warp AFK")));
        assertTrue(items.getStringList("plus.lore").stream().anyMatch(s -> s.contains("60 giây ở mọi nơi")));
        for (String rank : new String[]{"plus", "spark", "prime"}) {
            assertTrue(items.getStringList(rank + ".lore").stream().anyMatch(s -> s.contains("Miễn thời gian chờ rtp")));
            assertTrue(items.getStringList(rank + ".lore").stream().anyMatch(s -> s.contains("shards mỗi mạng giết")));
        }
    }

    @Test
    void playerHeadLoreMatchesCurrentOwnedRank() throws Exception {
        var mainYaml = new org.bukkit.configuration.file.YamlConfiguration();
        var confirmYaml = new org.bukkit.configuration.file.YamlConfiguration();
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream("/modules/misc/gui/rank-main.yml"))) {
            mainYaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream("/modules/misc/gui/rank-confirm.yml"))) {
            confirmYaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        RankGuiConfig.MainConfig main = RankGuiConfig.load(mainYaml, confirmYaml).main();
        RankGuiConfig.HeadItem head = main.head();

        List<String> noneLore = head.resolveLore(p -> false, main.ranks());
        assertEquals(head.lore(), noneLore);

        List<String> plusLore = head.resolveLore("sealcore.plus"::equals, main.ranks());
        assertTrue(plusLore.getFirst().contains("{BALANCE}"));
        assertTrue(plusLore.stream().anyMatch(s -> s.contains("Tối đa 6 vị trí home")));
        assertTrue(plusLore.stream().anyMatch(s -> s.contains("Nhận 15 shards mỗi mạng giết")));
        assertTrue(plusLore.stream().noneMatch(s -> s.contains("Xem trước tên")));
        assertTrue(plusLore.stream().noneMatch(s -> s.contains("Nhấp để mua")));

        List<String> sparkLore = head.resolveLore("sealcore.spark"::equals, main.ranks());
        assertTrue(sparkLore.getFirst().contains("{BALANCE}"));
        assertTrue(sparkLore.stream().anyMatch(s -> s.contains("Tối đa 8 vị trí home")));
        assertTrue(sparkLore.stream().anyMatch(s -> s.contains("Nhận 20 shards mỗi mạng giết")));

        List<String> mediaLore = head.resolveLore("sealcore.media"::equals, main.ranks());
        assertEquals("<#f91954>ᴍᴇᴅɪᴀ", head.resolveRankLabel("sealcore.media"::equals));
        assertEquals(sparkLore, mediaLore);
        assertTrue(mediaLore.stream().noneMatch(s -> s.contains("Yêu cầu")));

        List<String> primeLore = head.resolveLore(Set.of("sealcore.plus", "sealcore.spark", "sealcore.prime")::contains, main.ranks());
        assertTrue(primeLore.getFirst().contains("{BALANCE}"));
        assertTrue(primeLore.stream().anyMatch(s -> s.contains("Tối đa 10 vị trí home")));
        assertTrue(primeLore.stream().anyMatch(s -> s.contains("Nhận 25 shards mỗi mạng giết")));
    }
}
