package sealmc.swe3tie.sealcore.modules.auction;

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

class AuctionGuiConfigTest {

    private static YamlConfiguration loadYaml(String relativePath) throws IOException {
        Path path = Path.of("src/main/resources/modules/auction/gui/" + relativePath);
        try (var reader = new InputStreamReader(Files.newInputStream(path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

    @Test
    void loadsBundledGuiConfigAccurately() throws IOException {
        AuctionGuiConfig gui = AuctionGuiConfig.load(
            loadYaml("main.yml"),
            loadYaml("confirm-buy.yml"),
            loadYaml("confirm-sell.yml"),
            loadYaml("your-items.yml"),
            loadYaml("sell-hopper.yml"),
            loadYaml("history.yml")
        );

        // Main /ah 6-row GUI
        assertEquals(6, gui.main().rows());
        assertEquals(45, gui.main().listingSlots());
        assertEquals(46, gui.main().previousPage().slot());
        assertEquals(48, gui.main().sort().slot());
        assertEquals(Material.CAULDRON, gui.main().sort().material());
        assertEquals(49, gui.main().filter().slot());
        assertEquals(Material.HOPPER, gui.main().filter().material());
        assertEquals(50, gui.main().refresh().slot());
        assertEquals(Material.ANVIL, gui.main().refresh().material());
        assertEquals(51, gui.main().search().slot());
        assertEquals(Material.OAK_SIGN, gui.main().search().material());
        assertEquals(52, gui.main().yourItems().slot());
        assertEquals(Material.CHEST, gui.main().yourItems().material());
        assertEquals(54, gui.main().nextPage().slot());
        assertEquals("Khác", gui.main().filter().labels().get(AuctionCategory.OTHER));

        // Confirm Buy 3-row GUI
        assertEquals(3, gui.confirmBuy().rows());
        assertEquals(12, gui.confirmBuy().cancel().slot());
        assertEquals(14, gui.confirmBuy().previewSlot());
        assertEquals(16, gui.confirmBuy().confirm().slot());

        // Confirm Sell 3-row GUI
        assertEquals(3, gui.confirmSell().rows());
        assertEquals(12, gui.confirmSell().cancel().slot());
        assertEquals(14, gui.confirmSell().previewSlot());
        assertEquals(16, gui.confirmSell().confirm().slot());
        assertTrue(gui.confirmSell().previewExtraLore().stream().anyMatch(s -> s.contains("{PRICE_FORMATTED}")));
        assertTrue(gui.confirmSell().previewExtraLore().stream().anyMatch(s -> s.contains("{EXPIRE_HOURS}")));

        // Your Items 3-row GUI
        assertEquals(3, gui.yourItems().rows());
        assertEquals(26, gui.yourItems().listingSlots());
        assertEquals(Material.MAP, gui.yourItems().sellItem().material());
        assertEquals(27, gui.yourItems().historyButton().slot());
        assertEquals(Material.WRITTEN_BOOK, gui.yourItems().historyButton().material());

        // Sell Hopper 5-slot GUI
        assertEquals(1, gui.sellHopper().cancel().slot());
        assertEquals(3, gui.sellHopper().itemSlot());
        assertEquals(Material.ITEM_FRAME, gui.sellHopper().placeholder().material());
        assertEquals(5, gui.sellHopper().confirm().slot());

        // History 6-row GUI
        assertEquals(6, gui.history().rows());
        assertEquals(45, gui.history().itemSlots());
        assertEquals(
            "<white>Bạn đã mua <#9CC0D9>{AMOUNT} {ITEM_NAME} <white>của <#9CC0D9>{SELLER} <white>với giá <green>${PRICE_FORMATTED}",
            gui.history().boughtLore().getFirst()
        );
        assertEquals(
            "<#9CC0D9>{BUYER} <white>đã mua <#9CC0D9>{AMOUNT} {ITEM_NAME} <white>của bạn với giá <green>${PRICE_FORMATTED}",
            gui.history().soldLore().getFirst()
        );
        assertEquals(46, gui.history().previousPage().slot());
        assertEquals(50, gui.history().refresh().slot());
        assertEquals(Material.WRITTEN_BOOK, gui.history().refresh().material());
        assertEquals(54, gui.history().nextPage().slot());
    }
}
