package sealmc.swe3tie.sealcore.modules.auction;

import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionListing;
import sealmc.swe3tie.sealcore.modules.economy.EconomyModule;
import sealmc.swe3tie.sealcore.modules.economy.ItemPriceService;
import sealmc.swe3tie.sealcore.modules.economy.SellCategory;

import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Player-to-player Auction House module ({@code /ah}, {@code /auction}, {@code /ah sell <price>})
 * with 6-row market GUI, Confirm Buy GUI, Your Items GUI, 5-slot Hopper listing GUI, and
 * 6-row Transaction History GUI.
 */
public final class AuctionModule extends SealModule {

    private final YamlFile mainGuiFile = this.resolveFile("gui/main.yml");
    private final YamlFile confirmBuyGuiFile = this.resolveFile("gui/confirm-buy.yml");
    private final YamlFile confirmSellGuiFile = this.resolveFile("gui/confirm-sell.yml");
    private final YamlFile yourItemsGuiFile = this.resolveFile("gui/your-items.yml");
    private final YamlFile sellHopperGuiFile = this.resolveFile("gui/sell-hopper.yml");
    private final YamlFile historyGuiFile = this.resolveFile("gui/history.yml");
    private final AuctionStore store = new AuctionStore(this.core.storage(), this.core.getLogger());
    private final AuctionSellSessionService sellSessions = new AuctionSellSessionService();
    private final AuctionInputService inputs = new AuctionInputService(this);
    private final AuctionService service = new AuctionService(this);
    private final AuctionCommand command = new AuctionCommand(this);
    private final ItemPriceService fallbackPriceService = new ItemPriceService();
    private volatile AuctionConfig auctionConfig = AuctionConfig.load(null);
    private volatile AuctionGuiConfig guiConfig = AuctionGuiConfig.load(null);

    public AuctionModule(@NotNull SealCore core) {
        super(core, "auction");
    }

    @Override
    public @NotNull Set<Hook> requiredHooks() {
        return Set.of(Hook.ECONOMY);
    }

    @Override
    protected void onRegisterCommands() {
        this.auctionConfig = AuctionConfig.load(this.config());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        try {
            AuctionStore.migrate(this.core.storage());
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to migrate auction SQL tables", e);
        }
        this.store.loadAllSync();
        this.loadConfigs();

        this.listen(new AuctionPlayerListener(this));
        this.listen(this.inputs);
        this.registerPlaceholders(this::resolvePlaceholder);
    }

    @Override
    protected void onReload() throws ConfigException {
        this.loadConfigs();
    }

    @Override
    protected void onDisable() {
        AuctionHistoryGui.closeAll(this);
        AuctionConfirmSellGui.closeAll(this);
        AuctionSellHopperGui.closeAll(this);
        AuctionYourItemsGui.closeAll(this);
        AuctionConfirmBuyGui.closeAll(this);
        AuctionMainGui.closeAll(this);
        this.inputs.clearAll();
        this.sellSessions.flushAllOnline();
        this.service.clearAllRuntimeState();
        this.store.flushSync(5L);
        this.store.clearCache();
    }

    private void loadConfigs() throws ConfigException {
        this.auctionConfig = AuctionConfig.load(this.config());
        this.guiConfig = AuctionGuiConfig.load(
            this.mainGuiFile.load(),
            this.confirmBuyGuiFile.load(),
            this.confirmSellGuiFile.load(),
            this.yourItemsGuiFile.load(),
            this.sellHopperGuiFile.load(),
            this.historyGuiFile.load()
        );
        this.reloadFallbackPricesIfNeeded();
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
    public AuctionCategory resolveCategory(@NotNull ItemStack item) {
        ItemPriceService activePrices = this.findEnabledEconomyPriceService();
        ItemPriceService source = activePrices != null ? activePrices : this.fallbackPriceService;
        SellCategory cat = source.category(item);
        return AuctionCategory.fromSellCategory(cat);
    }

    @NotNull
    public AuctionStore store() {
        return this.store;
    }

    @NotNull
    public AuctionSellSessionService sellSessions() {
        return this.sellSessions;
    }

    @NotNull
    public AuctionInputService inputs() {
        return this.inputs;
    }

    @NotNull
    public AuctionService service() {
        return this.service;
    }

    @NotNull
    public AuctionConfig auctionConfig() {
        return this.auctionConfig;
    }

    @NotNull
    public AuctionGuiConfig guiConfig() {
        return this.guiConfig;
    }

    @Nullable
    private String resolvePlaceholder(@Nullable OfflinePlayer player, @NotNull String params) {
        long now = System.currentTimeMillis();
        if (params.equals("active")) {
            long count = this.store.allListings().stream().filter(l -> !l.isExpired(now)).count();
            return Long.toString(count);
        }
        if (player == null) return null;
        UUID playerId = player.getUniqueId();
        List<AuctionListing> own = this.store.listingsBySeller(playerId);
        return switch (params) {
            case "player_listed" -> Integer.toString(own.size());
            case "player_expired" -> Long.toString(own.stream().filter(l -> l.isExpired(now)).count());
            case "player_limit" -> {
                var online = player.getPlayer();
                yield Integer.toString(online != null ? this.service.resolveLimit(online) : this.auctionConfig.defaultLimit());
            }
            default -> null;
        };
    }
}
