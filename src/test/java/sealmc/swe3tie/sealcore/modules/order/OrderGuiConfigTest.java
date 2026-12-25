package sealmc.swe3tie.sealcore.modules.order;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderGuiConfigTest {

    private static YamlConfiguration loadYaml(String relativePath) throws IOException {
        Path path = Path.of("src/main/resources/modules/order/gui/" + relativePath);
        try (var reader = new InputStreamReader(Files.newInputStream(path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

    @Test
    void loadsBundledGuiConfigAccurately() throws IOException {
        OrderGuiConfig gui = OrderGuiConfig.load(
            loadYaml("main.yml"),
            loadYaml("deliver.yml"),
            loadYaml("your-orders.yml"),
            loadYaml("new-order.yml"),
            loadYaml("pick-item.yml"),
            loadYaml("pick-enchant.yml"),
            loadYaml("edit-order.yml"),
            loadYaml("cancel-confirm.yml"),
            loadYaml("claim-order.yml")
        );

        // Main 6-row GUI
        assertEquals(6, gui.main().rows());
        assertEquals(45, gui.main().orderSlots());
        assertEquals(46, gui.main().previousPage().slot());
        assertEquals(48, gui.main().sort().slot());
        assertEquals(Material.CAULDRON, gui.main().sort().material());
        assertEquals(49, gui.main().filter().slot());
        assertEquals(Material.HOPPER, gui.main().filter().material());
        assertEquals(50, gui.main().refresh().slot());
        assertEquals(Material.MAP, gui.main().refresh().material());
        assertEquals(51, gui.main().search().slot());
        assertEquals(Material.OAK_SIGN, gui.main().search().material());
        assertEquals(52, gui.main().yourOrders().slot());
        assertEquals(Material.CHEST, gui.main().yourOrders().material());
        assertEquals(54, gui.main().nextPage().slot());
        assertEquals("Giá cao nhất mỗi món", gui.main().sort().labels().get(OrderSort.HIGHEST_PRICE_PER_ITEM));
        assertEquals("Khác", gui.main().filter().labels().get(OrderCategory.OTHER));

        // Deliver 4-row GUI
        assertEquals(4, gui.deliver().rows());
        assertFalse(gui.deliver().title().isBlank());

        // Your Orders 3-row GUI
        assertEquals(3, gui.yourOrders().rows());
        assertEquals(27, gui.yourOrders().orderSlots());
        assertEquals(27, gui.yourOrders().newOrder().slot());
        assertEquals(Material.MAP, gui.yourOrders().newOrder().material());

        // New Order 3-row GUI
        assertEquals(3, gui.newOrder().rows());
        assertEquals(11, gui.newOrder().cancel().slot());
        assertEquals(13, gui.newOrder().pickItem().slot());
        assertEquals(Material.STONE, gui.newOrder().pickItem().defaultMaterial());
        assertEquals(14, gui.newOrder().amount().slot());
        assertEquals(15, gui.newOrder().price().slot());
        assertEquals(17, gui.newOrder().confirm().slot());

        // Pick Item 6-row GUI
        assertEquals(6, gui.pickItem().rows());
        assertEquals(45, gui.pickItem().itemSlots());
        assertEquals(46, gui.pickItem().previousPage().slot());
        assertEquals(49, gui.pickItem().filter().slot());
        assertEquals(50, gui.pickItem().sort().slot());
        assertEquals("A → Z", gui.pickItem().sort().labels().get(OrderItemSort.NAME_ASC));
        assertEquals(51, gui.pickItem().search().slot());
        assertEquals(54, gui.pickItem().nextPage().slot());

        // Pick Enchant 6-row GUI
        assertEquals(6, gui.pickEnchant().rows());
        assertEquals(1, gui.pickEnchant().previewSlot());
        assertEquals(List.of(2, 10, 11), gui.pickEnchant().borderSlots());
        assertEquals(41, gui.pickEnchant().enchantSlots().size());
        assertTrue(gui.pickEnchant().enchantSlots().contains(3));
        assertTrue(gui.pickEnchant().enchantSlots().contains(45));
        assertTrue(gui.pickEnchant().title().contains("{PAGE}/{MAX_PAGE}"));
        assertEquals(46, gui.pickEnchant().previousPage().slot());
        assertEquals(47, gui.pickEnchant().cancel().slot());
        assertEquals(53, gui.pickEnchant().confirmSlot());
        assertEquals(54, gui.pickEnchant().nextPage().slot());

        // Edit Order 3-row GUI
        assertEquals(3, gui.editOrder().rows());
        assertEquals(11, gui.editOrder().previewSlot());
        assertEquals(List.of(1, 2, 3, 10, 12, 19, 20, 21), gui.editOrder().borderSlots());
        assertEquals(15, gui.editOrder().cancelOrder().slot());
        assertEquals(16, gui.editOrder().claimOrder().slot());
        assertEquals(Material.DISPENSER, gui.editOrder().claimOrder().material());

        // Cancel Confirm 3-row GUI
        assertEquals(3, gui.cancelConfirm().rows());
        assertEquals(12, gui.cancelConfirm().cancel().slot());
        assertEquals(14, gui.cancelConfirm().previewSlot());
        assertEquals(16, gui.cancelConfirm().confirm().slot());

        // Claim Order 6-row GUI
        assertEquals(6, gui.claimOrder().rows());
        assertEquals(45, gui.claimOrder().itemSlots());
        assertEquals(46, gui.claimOrder().previousPage().slot());
        assertEquals(50, gui.claimOrder().orderSlot());
        assertEquals(53, gui.claimOrder().dropAll().slot());
        assertEquals(Material.DISPENSER, gui.claimOrder().dropAll().material());
        assertEquals(54, gui.claimOrder().nextPage().slot());
    }
}
