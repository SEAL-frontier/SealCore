package sealmc.swe3tie.sealcore.modules.auction;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuctionConfigTest {

    @Test
    void loadsBundledConfigDefaults() throws IOException {
        Path path = Path.of("src/main/resources/modules/auction/config.yml");
        YamlConfiguration yaml;
        try (var reader = new InputStreamReader(Files.newInputStream(path), StandardCharsets.UTF_8)) {
            yaml = YamlConfiguration.loadConfiguration(reader);
        }

        AuctionConfig cfg = AuctionConfig.load(yaml);
        assertEquals("money", cfg.currency());
        assertEquals(72L, cfg.expireHours());
        assertEquals(5, cfg.defaultLimit());
        assertEquals(17, cfg.maxLimit());
        assertEquals(1.0D, cfg.minPrice());
        assertEquals(1_000_000_000.0D, cfg.maxPrice());
        assertEquals(30L, cfg.inputTimeoutSeconds());
        assertEquals("cancel", cfg.chatCancelKeyword());
        assertTrue(cfg.input().preferVirtualSign());
        assertEquals(List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tìm Kiếm"), cfg.input().searchLines());
        assertEquals(List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Giá Bán"), cfg.input().priceLines());
        assertNotNull(cfg.command());
        assertEquals("ah", cfg.command().name());
        assertEquals(List.of("auction"), cfg.command().aliases());
        assertEquals("sealcore.auction", cfg.command().permission());
        assertEquals("sealcore.auction.sell", cfg.command().sellPermission());
    }
}
