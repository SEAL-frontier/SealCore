package sealmc.swe3tie.sealcore.modules.order;

import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.modules.economy.EconomyModule;
import sealmc.swe3tie.sealcore.modules.economy.ItemPriceService;
import sealmc.swe3tie.sealcore.modules.economy.SellCategory;

import java.sql.SQLException;
import java.util.Set;
import java.util.UUID;

/**
 * Player Buy-Orders module ({@code /order}, {@code /donhang}, optional {@code /order <player>})
 * with escrow funding, exact vanilla/enchanted item matching, Shulker Box unpacking,
 * item &amp; enchantment pickers, and custom in-place claiming/dropping.
 */
public final class OrderModule extends SealModule {

    private final YamlFile mainGuiFile = this.resolveFile("gui/main.yml");
    private final YamlFile deliverGuiFile = this.resolveFile("gui/deliver.yml");
    private final YamlFile yourOrdersGuiFile = this.resolveFile("gui/your-orders.yml");
    private final YamlFile newOrderGuiFile = this.resolveFile("gui/new-order.yml");
    private final YamlFile pickItemGuiFile = this.resolveFile("gui/pick-item.yml");
    private final YamlFile pickEnchantGuiFile = this.resolveFile("gui/pick-enchant.yml");
    private final YamlFile editOrderGuiFile = this.resolveFile("gui/edit-order.yml");
    private final YamlFile cancelConfirmGuiFile = this.resolveFile("gui/cancel-confirm.yml");
    private final YamlFile claimOrderGuiFile = this.resolveFile("gui/claim-order.yml");
    private final OrderStore store = new OrderStore(this.core.storage(), this.core.getLogger());
    private final OrderCatalog catalog = new OrderCatalog();
    private final OrderInputService inputs = new OrderInputService(this);
    private final OrderService service = new OrderService(this);
    private final OrderCommand command = new OrderCommand(this);
    private final ItemPriceService fallbackPriceService = new ItemPriceService();
    private volatile OrderConfig orderConfig = OrderConfig.load(null);
    private volatile OrderGuiConfig guiConfig = OrderGuiConfig.load(null);

    public OrderModule(@NotNull SealCore core) {
        super(core, "order");
    }

    @Override
    public @NotNull Set<Hook> requiredHooks() {
        return Set.of(Hook.ECONOMY);
    }

    @Override
    protected void onRegisterCommands() {
        this.orderConfig = OrderConfig.load(this.config());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        try {
            OrderSchema.migrate(this.core.storage());
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to migrate order SQL tables", e);
        }
        this.store.loadAllSync();
        this.loadConfigs();

        this.listen(new OrderGuiListener(this));
        this.listen(new OrderPlayerListener(this));
        this.listen(this.inputs);
        this.registerPlaceholders(this::resolvePlaceholder);
    }

    @Override
    protected void onReload() throws ConfigException {
        this.loadConfigs();
    }

    @Override
    protected void onDisable() {
        OrderDeliverGui.flushAndCloseAll(this);
        OrderClaimGui.closeAll(this.core);
        OrderCancelConfirmGui.closeAll(this.core);
        OrderEditGui.closeAll(this.core);
        OrderPickEnchantGui.closeAll(this.core);
        OrderPickItemGui.closeAll(this.core);
        OrderNewGui.closeAll(this.core);
        OrderYourOrdersGui.closeAll(this.core);
        OrderMainGui.closeAll(this.core);
        this.inputs.clearAll();
        this.service.clearAllRuntimeState();
        this.store.flushSync(5L);
        this.store.clearCache();
    }

    private void loadConfigs() throws ConfigException {
        this.orderConfig = OrderConfig.load(this.config());
        this.guiConfig = OrderGuiConfig.load(
            this.mainGuiFile.load(),
            this.deliverGuiFile.load(),
            this.yourOrdersGuiFile.load(),
            this.newOrderGuiFile.load(),
            this.pickItemGuiFile.load(),
            this.pickEnchantGuiFile.load(),
            this.editOrderGuiFile.load(),
            this.cancelConfirmGuiFile.load(),
            this.claimOrderGuiFile.load()
        );
        this.reloadFallbackPricesIfNeeded();
        this.catalog.rebuild(this);
    }

    private void reloadFallbackPricesIfNeeded() {
        if (this.findEnabledEconomyPriceService() != null) return;
        try {
            var pricesYaml = this.core.config().moduleCustomFile("economy", "prices.yml").load();
            this.fallbackPriceService.load(pricesYaml.getConfigurationSection("prices"));
        } catch (ConfigException ignored) {
            // Optional fallback when economy prices.yml is absent or disabled
        }
    }

    @Nullable
    private ItemPriceService findEnabledEconomyPriceService() {
        var mod = this.core.modules().find("economy");
        if (mod instanceof EconomyModule economy && economy.isActive()) {
            return economy.priceService();
        }
        return null;
    }

    @NotNull
    public OrderCategory resolveCategory(@NotNull Material material) {
        return this.resolveCategory(new ItemStack(material));
    }

    @NotNull
    public OrderCategory resolveCategory(@NotNull ItemStack item) {
        if (item.getType() == Material.ENCHANTED_BOOK) {
            return OrderCategory.BOOKS;
        }
        ItemPriceService activePrices = this.findEnabledEconomyPriceService();
        ItemPriceService source = activePrices != null ? activePrices : this.fallbackPriceService;
        SellCategory cat = source.category(item);
        return OrderCategory.fromSellCategory(cat);
    }

    @NotNull
    public OrderStore store() {
        return this.store;
    }

    @NotNull
    public OrderCatalog catalog() {
        return this.catalog;
    }

    @NotNull
    public OrderInputService inputs() {
        return this.inputs;
    }

    @NotNull
    public OrderService service() {
        return this.service;
    }

    @NotNull
    public OrderConfig orderConfig() {
        return this.orderConfig;
    }

    @NotNull
    public OrderGuiConfig guiConfig() {
        return this.guiConfig;
    }

    @Nullable
    private String resolvePlaceholder(@Nullable OfflinePlayer player, @NotNull String params) {
        long now = System.currentTimeMillis();
        if (params.equals("active")) {
            long count = this.store.allOrders().stream().filter(o -> o.isActivePublic(now)).count();
            return Long.toString(count);
        }
        if (player == null) return null;
        UUID playerId = player.getUniqueId();
        return switch (params) {
            case "player_count" -> Integer.toString(this.store.countOrdersByOwner(playerId));
            case "player_limit" -> {
                var online = player.getPlayer();
                yield Integer.toString(online != null ? this.service.resolveLimit(online) : this.orderConfig.defaultLimit());
            }
            case "player_unclaimed" -> Integer.toString(this.store.countUnclaimedStacksByOwner(playerId));
            default -> null;
        };
    }
}
