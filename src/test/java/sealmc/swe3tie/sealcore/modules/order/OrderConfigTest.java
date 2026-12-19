package sealmc.swe3tie.sealcore.modules.order;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderConfigTest {

    @Test
    void loadsBundledConfigDefaults() throws IOException {
        Path path = Path.of("src/main/resources/modules/order/config.yml");
        YamlConfiguration yaml;
        try (var reader = new InputStreamReader(Files.newInputStream(path), StandardCharsets.UTF_8)) {
            yaml = YamlConfiguration.loadConfiguration(reader);
        }

        OrderConfig cfg = OrderConfig.load(yaml);
        assertEquals("money", cfg.currency());
        assertEquals(168L, cfg.expireHours());
        assertEquals(5, cfg.defaultLimit());
        assertEquals(26, cfg.maxLimit());
        assertEquals(1, cfg.minAmount());
        assertEquals(100_000, cfg.maxAmount());
        assertEquals(1.0D, cfg.minPrice());
        assertEquals(1_000_000_000.0D, cfg.maxPrice());
        assertEquals(30L, cfg.inputTimeoutSeconds());
        assertEquals("cancel", cfg.chatCancelKeyword());
        assertTrue(cfg.input().preferVirtualSign());
        assertEquals(List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tìm Kiếm"), cfg.input().searchLines());
        assertEquals(List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Số lượng"), cfg.input().amountLines());
        assertEquals(List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Giá Mỗi Item"), cfg.input().priceLines());
        assertEquals("Đã hết hạn", cfg.timeFormat().expiredLabel());
        assertTrue(cfg.illegalItems().contains("BEDROCK"));
        assertTrue(cfg.illegalItems().contains("COMMAND_BLOCK"));
        assertTrue(cfg.illegalItems().contains("SPAWNER"));
        assertEquals("order", cfg.command().name());
        assertEquals(List.of("donhang"), cfg.command().aliases());
        assertEquals("sealcore.order", cfg.command().permission());
        assertEquals("sealcore.order.create", cfg.command().createPermission());
    }
}
