package sealmc.swe3tie.sealcore.modules.economy;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.modules.shards.mythic.MythicTools;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.core.storage.StorageService;
import sealmc.swe3tie.sealcore.modules.economy.gui.GuiConfigHelper;
import sealmc.swe3tie.sealcore.modules.economy.gui.PaginationConfig;
import sealmc.swe3tie.sealcore.modules.economy.gui.SellGuiConfig;
import sealmc.swe3tie.sealcore.modules.economy.gui.SellHistoryGuiConfig;
import sealmc.swe3tie.sealcore.modules.economy.gui.WorthGuiConfig;
import sealmc.swe3tie.sealcore.modules.economy.gui.shop.ShopAmountGuiConfig;
import sealmc.swe3tie.sealcore.modules.economy.gui.shop.ShopCategoryGuiConfig;
import sealmc.swe3tie.sealcore.modules.economy.gui.shop.ShopMainGuiConfig;
import sealmc.swe3tie.sealcore.modules.economy.gui.shop.ShopSpawnerListener;
import sealmc.swe3tie.sealcore.modules.economy.packet.WorthInventoryListener;
import sealmc.swe3tie.sealcore.modules.economy.packet.WorthLoreConfig;
import sealmc.swe3tie.sealcore.modules.economy.packet.WorthPacketListener;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Economy module integrating with ExcellentEconomy.
 * Features: {@code /balance [player]} (alias {@code /bal}), {@code /pay <player> <amount>}, and {@code /sell}.
 */
public final class EconomyModule extends SealModule {

    private static final List<String> BUNDLED_SHOP_CATEGORIES = List.of("end", "nether", "gear", "food", "shards");

    private final ItemPriceService priceService = new ItemPriceService(new org.bukkit.NamespacedKey(core, MythicTools.ID_KEY));
    private final YamlFile pricesFile = this.resolveFile("prices.yml", List.of("prices"));
    private final YamlFile sellGuiFile = this.resolveGuiFile("sell-gui.yml");
    private final YamlFile multiplierGuiFile = this.resolveGuiFile("sell-multiplier.yml");
    private final YamlFile sellHistoryGuiFile = this.resolveGuiFile("sell-history.yml");
    private final YamlFile worthGuiFile = this.resolveGuiFile("worth-gui.yml");
    private final YamlFile shopMainGuiFile = this.resolveGuiFile("shop-main.yml");
    private final YamlFile shopAmountGuiFile = this.resolveGuiFile("shop-amount.yml");
    private final BalanceCommand balanceCommand = new BalanceCommand(this);
    private final PayCommand payCommand = new PayCommand(this);
    private final SellCommand sellCommand = new SellCommand(this);
    private final WorthCommand worthCommand = new WorthCommand(this);
    private final ShopCommand shopCommand = new ShopCommand(this);
    private volatile ProgressStore progressStore;
    private volatile SellHistoryStore sellHistoryStore;
    private volatile SellGuiConfig guiConfig;
    private volatile SellHistoryGuiConfig sellHistoryGuiConfig;
    private volatile WorthGuiConfig worthGuiConfig;
    private volatile ShopMainGuiConfig shopMainGuiConfig;
    private volatile ShopCategoryGuiConfig shopCategoryGuiConfig;
    private volatile ShopAmountGuiConfig shopAmountGuiConfig;
    private volatile WorthLoreConfig worthLoreConfig = WorthLoreConfig.load(null);
    private volatile PaginationConfig paginationConfig = PaginationConfig.DEFAULT;
    private WorthPacketListener packetListener;

    public EconomyModule(@NotNull SealCore core) {
        super(core, "economy");
    }

    @Override
    public @NotNull Set<Hook> requiredHooks() {
        return Set.of(Hook.ECONOMY);
    }

    @Override
    protected void onRegisterCommands() {
        this.balanceCommand.register();
        this.payCommand.register();
        this.sellCommand.register();
        this.worthCommand.register();
        this.shopCommand.register();
    }

    @Override
    protected void onEnable() throws Exception {
        // Schema migrations for offline payment notifications
        this.core.storage().migrate("economy", List.of(
            new StorageService.Migration(1, (connection, storage) -> {
                String table = storage.table("economy_notifications");
                String idCol = storage.dialect() == StorageService.Dialect.MYSQL
                    ? "id BIGINT AUTO_INCREMENT PRIMARY KEY"
                    : "id INTEGER PRIMARY KEY AUTOINCREMENT";
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " ("
                        + idCol + ", "
                        + "receiver_uuid VARCHAR(36) NOT NULL, "
                        + "sender_name VARCHAR(64) NOT NULL, "
                        + "amount DOUBLE NOT NULL, "
                        + "created_at BIGINT NOT NULL)");
                }
            }),
            new StorageService.Migration(2, (connection, storage) -> {
                String table = storage.table("economy_sell_progress");
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " ("
                        + "player_uuid VARCHAR(36) NOT NULL, "
                        + "category VARCHAR(32) NOT NULL, "
                        + "paid DOUBLE NOT NULL, "
                        + "PRIMARY KEY (player_uuid, category))");
                }
            }),
            new StorageService.Migration(3, (connection, storage) -> {
                String table = storage.table("economy_sell_history");
                String idCol = storage.dialect() == StorageService.Dialect.MYSQL
                    ? "id BIGINT AUTO_INCREMENT PRIMARY KEY"
                    : "id INTEGER PRIMARY KEY AUTOINCREMENT";
                String indexClause = storage.dialect() == StorageService.Dialect.MYSQL
                    ? ", KEY idx_sell_history_player_time (player_uuid, sold_at)"
                    : "";
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " ("
                        + idCol + ", "
                        + "player_uuid VARCHAR(36) NOT NULL, "
                        + "material VARCHAR(64) NOT NULL, "
                        + "custom_name VARCHAR(128), "
                        + "potion_type VARCHAR(64), "
                        + "category VARCHAR(32), "
                        + "amount INT NOT NULL, "
                        + "total_price DOUBLE NOT NULL, "
                        + "sold_at BIGINT NOT NULL"
                        + indexClause + ")");
                    if (storage.dialect() == StorageService.Dialect.SQLITE) {
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + storage.table("idx_sell_history_player_time")
                            + " ON " + table + " (player_uuid, sold_at)");
                    }
                }
            }),
            new StorageService.Migration(4, (connection, storage) -> {
                String table = storage.table("economy_sell_history");
                boolean exists = false;
                try (java.sql.ResultSet cols = connection.getMetaData().getColumns(null, null, table, "potion_type")) {
                    exists = cols.next();
                }
                if (!exists) {
                    try (java.sql.ResultSet cols = connection.getMetaData().getColumns(null, null, table.toUpperCase(java.util.Locale.ROOT), "POTION_TYPE")) {
                        exists = cols.next();
                    }
                }
                if (!exists) {
                    try (Statement st = connection.createStatement()) {
                        st.executeUpdate("ALTER TABLE " + table + " ADD COLUMN potion_type VARCHAR(64)");
                    }
                }
            })
        ));
        this.progressStore = new ProgressStore(this.core.storage());
        this.sellHistoryStore = new SellHistoryStore(this.core.storage());
        this.sellCommand.setProgressStore(this.progressStore);
        this.sellCommand.setSellHistoryStore(this.sellHistoryStore);

        this.loadEconomyFiles();

        this.listen(new EconomyJoinListener(this));
        this.listen(this.sellCommand.guiController());
        this.listen(this.worthCommand);
        this.listen(this.shopCommand);
        this.listen(new ShopSpawnerListener());

        if (this.core.hooks().isAvailable(Hook.PACKETEVENTS)) {
            try {
                WorthInventoryListener inventoryListener = new WorthInventoryListener(this);
                this.packetListener = new WorthPacketListener(this.priceService, this.worthLoreConfig, inventoryListener);
                this.packetListener.register();
                this.listen(inventoryListener);
            } catch (LinkageError | RuntimeException e) {
                this.core.getLogger().log(java.util.logging.Level.WARNING, "Could not register PacketEvents worth listener", e);
            }
        }

        this.registerPlaceholders(this::resolvePlaceholder);
    }

    @Override
    protected void onReload() throws Exception {
        this.loadEconomyFiles();
    }

    private void loadEconomyFiles() throws ConfigException {
        // Load and parse every file into locals first so a YAML typo leaves live state untouched.
        YamlConfiguration pricesYaml = this.pricesFile.load();

        ConfigurationSection worthLoreSection = this.config().getConfigurationSection("worth-lore");
        if (worthLoreSection == null) {
            worthLoreSection = this.core.config().mainFile().config().getConfigurationSection("economy.worth-lore");
        }
        if (worthLoreSection == null) {
            worthLoreSection = this.core.config().mainFile().config().getConfigurationSection("worth-lore");
        }
        WorthLoreConfig nextWorthLore = WorthLoreConfig.load(worthLoreSection);

        ConfigurationSection paginationSection = this.config().getConfigurationSection("pagination");
        if (paginationSection == null) {
            paginationSection = this.core.config().mainFile().config().getConfigurationSection("economy.pagination");
        }
        if (paginationSection == null) {
            paginationSection = this.core.config().mainFile().config().getConfigurationSection("pagination");
        }
        PaginationConfig nextPagination = PaginationConfig.load(paginationSection);

        SellGuiConfig nextSellGui = SellGuiConfig.load(this.sellGuiFile.load(), this.multiplierGuiFile.load(), nextPagination);
        SellHistoryGuiConfig nextSellHistoryGui = SellHistoryGuiConfig.load(this.sellHistoryGuiFile.load(), nextPagination);
        WorthGuiConfig nextWorthGui = WorthGuiConfig.load(this.worthGuiFile.load(), nextPagination);

        Map<String, YamlConfiguration> categoryYamls = new java.util.LinkedHashMap<>();
        for (String id : BUNDLED_SHOP_CATEGORIES) {
            categoryYamls.put(id, this.resolveFile("shop/" + id + ".yml", List.of("items")).load());
        }

        java.nio.file.Path shopDir = this.core().getDataFolder().toPath().resolve("modules/economy/shop");
        if (java.nio.file.Files.isDirectory(shopDir)) {
            List<java.nio.file.Path> customFiles;
            try (var stream = java.nio.file.Files.list(shopDir)) {
                customFiles = stream.filter(p -> p.getFileName().toString().endsWith(".yml")).sorted().toList();
            } catch (java.io.IOException e) {
                throw new ConfigException("Could not list shop directory " + shopDir + ": " + e.getMessage(), e);
            }
            for (java.nio.file.Path p : customFiles) {
                String name = p.getFileName().toString();
                String id = name.substring(0, name.length() - 4);
                if (!categoryYamls.containsKey(id)) {
                    categoryYamls.put(id, this.resolveFile("shop/" + name).load());
                }
            }
        }

        ShopCategoryGuiConfig nextShopCategoryGui = ShopCategoryGuiConfig.loadFromMap(categoryYamls);

        Map<String, GuiConfigHelper.ItemDefinition> sectionIcons = new java.util.LinkedHashMap<>();
        for (ShopCategoryGuiConfig.CategoryData cat : nextShopCategoryGui.categories().values()) {
            if (cat.sectionItem() != null) {
                sectionIcons.put(cat.id(), cat.sectionItem());
            }
        }
        ShopMainGuiConfig nextShopMainGui = ShopMainGuiConfig.load(this.shopMainGuiFile.load(), sectionIcons);
        ShopAmountGuiConfig nextShopAmountGui = ShopAmountGuiConfig.load(this.shopAmountGuiFile.load());

        // Commit all parsed configs together once every file succeeded.
        this.priceService.load(pricesYaml.getConfigurationSection("prices"));
        this.worthLoreConfig = nextWorthLore;
        if (this.packetListener != null) {
            this.packetListener.setConfig(nextWorthLore);
        }
        this.paginationConfig = nextPagination;
        this.guiConfig = nextSellGui;
        this.sellHistoryGuiConfig = nextSellHistoryGui;
        this.worthGuiConfig = nextWorthGui;
        this.shopCategoryGuiConfig = nextShopCategoryGui;
        this.shopMainGuiConfig = nextShopMainGui;
        this.shopAmountGuiConfig = nextShopAmountGui;
    }

    private YamlFile resolveGuiFile(String filename) {
        java.nio.file.Path direct = this.core().getDataFolder().toPath().resolve("modules/economy/" + filename);
        if (java.nio.file.Files.exists(direct)) {
            return this.resolveFile(filename);
        }
        return this.resolveFile("gui/" + filename);
    }

    @Override
    protected void onDisable() {
        this.sellCommand.closeAll();
        this.worthCommand.closeAll();
        this.shopCommand.closeAll();
        if (this.packetListener != null) {
            try {
                this.packetListener.unregister();
            } catch (LinkageError | RuntimeException ignored) {
            }
            this.packetListener = null;
        }
        this.payCommand.clearCooldowns();
        ProgressStore store = this.progressStore;
        if (store != null) store.clear();
        this.progressStore = null;
        SellHistoryStore histStore = this.sellHistoryStore;
        if (histStore != null) histStore.clear();
        this.sellHistoryStore = null;
    }

    void evictPlayerCaches(@NotNull java.util.UUID playerId) {
        this.payCommand.evictCooldown(playerId);
        ProgressStore progress = this.progressStore;
        if (progress != null) progress.evict(playerId);
        SellHistoryStore history = this.sellHistoryStore;
        if (history != null) history.evict(playerId);
    }

    @NotNull
    public ProgressStore progressStore() {
        ProgressStore store = this.progressStore;
        if (store == null) throw new IllegalStateException("progress store not loaded");
        return store;
    }

    @NotNull
    public SellHistoryStore sellHistoryStore() {
        SellHistoryStore store = this.sellHistoryStore;
        if (store == null) throw new IllegalStateException("sell history store not loaded");
        return store;
    }

    @NotNull
    public SellHistoryGuiConfig sellHistoryGuiConfig() {
        SellHistoryGuiConfig current = this.sellHistoryGuiConfig;
        if (current == null) return SellHistoryGuiConfig.load(null);
        return current;
    }

    @NotNull
    public ItemPriceService priceService() {
        return this.priceService;
    }

    @NotNull
    public SellGuiConfig guiConfig() {
        SellGuiConfig current = this.guiConfig;
        if (current == null) throw new IllegalStateException("sell GUI config not loaded");
        return current;
    }

    @NotNull
    public WorthGuiConfig worthGuiConfig() {
        WorthGuiConfig current = this.worthGuiConfig;
        if (current == null) return WorthGuiConfig.load(null);
        return current;
    }

    @NotNull
    public ShopMainGuiConfig shopMainGuiConfig() {
        ShopMainGuiConfig current = this.shopMainGuiConfig;
        if (current == null) throw new IllegalStateException("shop main GUI config not loaded");
        return current;
    }

    @NotNull
    public ShopCategoryGuiConfig shopCategoryGuiConfig() {
        ShopCategoryGuiConfig current = this.shopCategoryGuiConfig;
        if (current == null) throw new IllegalStateException("shop category GUI config not loaded");
        return current;
    }

    @NotNull
    public ShopAmountGuiConfig shopAmountGuiConfig() {
        ShopAmountGuiConfig current = this.shopAmountGuiConfig;
        if (current == null) throw new IllegalStateException("shop amount GUI config not loaded");
        return current;
    }

    @NotNull
    public WorthLoreConfig worthLoreConfig() {
        return this.worthLoreConfig;
    }

    @NotNull
    public PaginationConfig paginationConfig() {
        return this.paginationConfig;
    }

    @Nullable
    public CurrencyService currency() {
        return this.core.hooks().currency();
    }

    @Nullable
    private String resolvePlaceholder(@Nullable OfflinePlayer player, @NotNull String params) {
        CurrencyService currency = this.currency();
        Player online = player != null ? player.getPlayer() : null;
        java.util.UUID playerId = player != null ? player.getUniqueId() : null;

        return EconomyPlaceholders.resolve(new EconomyPlaceholders.Context() {
            @Override
            public boolean hasPlayer() {
                return playerId != null;
            }

            @Override
            public boolean isOnline() {
                return online != null;
            }

            @Override
            public boolean currencyExists(@NotNull String key) {
                return currency != null && currency.exists(key);
            }

            @Override
            public double balance(@NotNull String key) {
                return (currency != null && online != null) ? currency.balance(online, key) : 0D;
            }

            @Override
            public @NotNull String currencyDisplayName(@NotNull String key) {
                return currency != null ? currency.displayName(key) : key;
            }

            @Override
            public @NotNull String formatCurrency(@NotNull String key, double amount) {
                return currency != null ? currency.format(key, amount) : MoneyFormat.formatStandard(amount);
            }

            @Override
            public @NotNull String formatCurrencyCompact(@NotNull String key, double amount) {
                return currency != null ? currency.formatCompact(key, amount) : MoneyFormat.formatCompact(amount);
            }

            @Override
            public @NotNull java.util.Optional<List<CurrencyService.LeaderboardEntry>> leaderboard(@NotNull String key) {
                return currency != null ? currency.leaderboard(key) : java.util.Optional.empty();
            }

            @Override
            public @Nullable Map<SellCategory, Double> cachedSellProgress() {
                ProgressStore store = EconomyModule.this.progressStore;
                if (store == null || playerId == null) return null;
                Map<SellCategory, Double> cached = store.cached(playerId);
                if (cached == null) {
                    store.load(playerId);
                }
                return cached;
            }

            @Override
            public int cachedSellHistoryCount() {
                SellHistoryStore store = EconomyModule.this.sellHistoryStore;
                if (store == null || playerId == null) return 0;
                List<SellHistoryEntry> cached = store.cached(playerId);
                if (cached == null) {
                    store.load(playerId);
                    return 0;
                }
                return cached.size();
            }

            @Override
            public double handWorthUnit() {
                if (online == null) return 0D;
                var item = online.getInventory().getItemInMainHand();
                return item.getType().isAir() ? 0D : EconomyModule.this.priceService.getUnitPrice(item);
            }

            @Override
            public double handWorthStack() {
                if (online == null) return 0D;
                var item = online.getInventory().getItemInMainHand();
                return item.getType().isAir() ? 0D : EconomyModule.this.priceService.getItemWorth(item);
            }

            @Override
            public int shopCategoryCount() {
                ShopCategoryGuiConfig cfg = EconomyModule.this.shopCategoryGuiConfig;
                return cfg != null ? cfg.categories().size() : 0;
            }

            @Override
            public int pricedItemCount() {
                return EconomyModule.this.priceService.allWorthItems().size();
            }

            @Override
            public @NotNull SellProgress.BarConfig progressBarConfig() {
                SellGuiConfig cfg = EconomyModule.this.guiConfig;
                return cfg != null ? cfg.progressBar() : SellProgress.BarConfig.DEFAULT;
            }
        }, params);
    }
}
