package sealmc.swe3tie.sealcore.modules.misc;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.List;
import java.util.Map;

/**
 * 27-slot {@code /rank} selection GUI displaying player info head and rank packages.
 */
public final class RankGui {

    public static final class Holder implements InventoryHolder {
        private final Player player;
        private final MiscConfig miscConfig;
        private final RankGuiConfig.MainConfig guiConfig;
        private Inventory inventory;

        public Holder(
            @NotNull Player player,
            @NotNull MiscConfig miscConfig,
            @NotNull RankGuiConfig.MainConfig guiConfig
        ) {
            this.player = player;
            this.miscConfig = miscConfig;
            this.guiConfig = guiConfig;
        }

        @NotNull
        public Player player() {
            return this.player;
        }

        @NotNull
        public MiscConfig miscConfig() {
            return this.miscConfig;
        }

        @NotNull
        public RankGuiConfig.MainConfig guiConfig() {
            return this.guiConfig;
        }

        void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("RankGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    private RankGui() {
    }

    public static void open(@NotNull Player player, @NotNull MiscModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        SealCore core = module.core();
        LangService lang = core.lang();
        MiscConfig miscCfg = module.miscConfig();
        RankGuiConfig.MainConfig guiCfg = module.rankGuiConfig().main();

        Component title = lang.parse(MiscGuiHelper.ensureNonItalic(guiCfg.title()), player);
        Holder holder = new Holder(player, miscCfg, guiCfg);
        Inventory inv = Bukkit.createInventory(holder, guiCfg.size(), title);
        holder.setInventory(inv);

        String currencyKey = miscCfg.rank().currency();
        CurrencyService currency = core.hooks().currency();
        double balance = (currency != null && currency.exists(currencyKey))
            ? currency.balance(player, currencyKey)
            : 0.0;
        String formattedBalance = MoneyFormat.formatCompact(balance);
        String currencyLabel = (currency != null && currency.exists(currencyKey))
            ? currency.displayName(currencyKey)
            : currencyKey;

        // Player head summary item
        RankGuiConfig.HeadItem head = guiCfg.head();
        if (head.slot() >= 0 && head.slot() < inv.getSize()) {
            String currentRank = head.resolveRankLabel(player::hasPermission);
            List<String> headLore = head.resolveLore(player::hasPermission, guiCfg.ranks());
            inv.setItem(head.slot(), MiscGuiHelper.buildItem(
                Material.PLAYER_HEAD,
                null,
                false,
                true,
                head.name(),
                headLore,
                player,
                lang,
                Map.of(
                    "PLAYER", player.getName(),
                    "RANK", currentRank,
                    "BALANCE", formattedBalance,
                    "CURRENCY", currencyLabel
                )
            ));
        }

        // Rank package items
        for (RankGuiConfig.RankItem itemCfg : guiCfg.ranks().values()) {
            MiscConfig.RankPackage pkg = miscCfg.rank().findPackage(itemCfg.packageId());
            if (pkg == null || itemCfg.slot() < 0 || itemCfg.slot() >= inv.getSize()) {
                continue;
            }
            boolean owned = pkg.isOwnedOrHigher(player::hasPermission);
            double price = pkg.price();
            List<String> lore = itemCfg.combinedLore(owned);
            inv.setItem(itemCfg.slot(), MiscGuiHelper.buildItem(
                itemCfg.material(),
                itemCfg.colorHex(),
                true,
                false,
                itemCfg.name(),
                lore,
                player,
                lang,
                Map.of(
                    "PLAYER", player.getName(),
                    "RANK", pkg.displayName(),
                    "PRICE", MoneyFormat.formatCompact(price),
                    "BALANCE", formattedBalance,
                    "CURRENCY", currencyLabel
                )
            ));
        }

        player.openInventory(inv);
    }

    public static void closeAll(@NotNull SealCore core) {
        MiscGuiHelper.closeAll(core, Holder.class);
    }
}
