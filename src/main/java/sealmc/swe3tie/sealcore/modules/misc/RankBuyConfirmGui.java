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
 * 27-slot confirmation GUI before purchasing a rank package in {@link RankGui}.
 */
public final class RankBuyConfirmGui {

    public static final class Holder implements InventoryHolder {
        private final Player player;
        private final String packageId;
        private final RankGuiConfig.ConfirmConfig confirmConfig;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(
            @NotNull Player player,
            @NotNull String packageId,
            @NotNull RankGuiConfig.ConfirmConfig confirmConfig
        ) {
            this.player = player;
            this.packageId = packageId;
            this.confirmConfig = confirmConfig;
        }

        @NotNull
        public Player player() {
            return this.player;
        }

        @NotNull
        public String packageId() {
            return this.packageId;
        }

        @NotNull
        public RankGuiConfig.ConfirmConfig confirmConfig() {
            return this.confirmConfig;
        }

        public void suppressCloseReturn() {
            this.returnOnClose = false;
        }

        public boolean shouldReturnOnClose() {
            return this.returnOnClose;
        }

        void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("RankBuyConfirmGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    private RankBuyConfirmGui() {
    }

    public static void open(
        @NotNull Player player,
        @NotNull MiscConfig.RankPackage pkg,
        double price,
        @NotNull MiscModule module
    ) {
        if (!module.isActive() || !player.isOnline()) return;

        SealCore core = module.core();
        LangService lang = core.lang();
        MiscConfig miscCfg = module.miscConfig();
        RankGuiConfig rankGuiCfg = module.rankGuiConfig();
        RankGuiConfig.ConfirmConfig confirmCfg = rankGuiCfg.confirm();

        String currencyKey = miscCfg.rank().currency();
        CurrencyService currency = core.hooks().currency();
        double balance = (currency != null && currency.exists(currencyKey))
            ? currency.balance(player, currencyKey)
            : 0.0;
        String formattedBalance = MoneyFormat.formatCompact(balance);
        String formattedPrice = MoneyFormat.formatCompact(price) + "⛃";
        String currencyLabel = (currency != null && currency.exists(currencyKey))
            ? currency.displayName(currencyKey)
            : currencyKey;

        Map<String, String> placeholders = Map.of(
            "PLAYER", player.getName(),
            "RANK", pkg.displayName(),
            "PRICE", formattedPrice,
            "BALANCE", formattedBalance,
            "CURRENCY", currencyLabel
        );

        String titleRaw = MiscGuiHelper.applyPlaceholders(confirmCfg.titleFor(pkg.id()), placeholders);
        Component title = lang.parse(MiscGuiHelper.ensureNonItalic(titleRaw), player);
        Holder holder = new Holder(player, pkg.id(), confirmCfg);
        Inventory inv = Bukkit.createInventory(holder, confirmCfg.size(), title);
        holder.setInventory(inv);

        // Cancel button (slot 11)
        RankGuiConfig.ConfirmButton cancel = confirmCfg.cancel();
        if (cancel.slot() >= 0 && cancel.slot() < inv.getSize()) {
            inv.setItem(cancel.slot(), MiscGuiHelper.buildItem(
                cancel.material(),
                null,
                true,
                false,
                cancel.name(),
                cancel.lore(),
                player,
                lang,
                placeholders
            ));
        }

        // Preview rank helmet (slot 13)
        RankGuiConfig.RankItem rankItem = rankGuiCfg.main().ranks().get(pkg.id());
        if (confirmCfg.previewSlot() >= 0 && confirmCfg.previewSlot() < inv.getSize()) {
            Material mat = rankItem != null ? rankItem.material() : Material.LEATHER_HELMET;
            String colorHex = rankItem != null ? rankItem.colorHex() : "#9cc0d9";
            String name = rankItem != null ? rankItem.name() : pkg.displayName();
            List<String> lore = rankItem != null ? rankItem.combinedLore(false) : confirmCfg.confirm().lore();
            inv.setItem(confirmCfg.previewSlot(), MiscGuiHelper.buildItem(
                mat,
                colorHex,
                true,
                false,
                name,
                lore,
                player,
                lang,
                placeholders
            ));
        }

        // Confirm button (slot 15)
        RankGuiConfig.ConfirmButton confirm = confirmCfg.confirm();
        if (confirm.slot() >= 0 && confirm.slot() < inv.getSize()) {
            inv.setItem(confirm.slot(), MiscGuiHelper.buildItem(
                confirm.material(),
                null,
                true,
                false,
                confirm.name(),
                confirm.lore(),
                player,
                lang,
                placeholders
            ));
        }

        player.openInventory(inv);
    }

    public static void closeAll(@NotNull SealCore core) {
        MiscGuiHelper.closeAll(core, Holder.class);
    }
}
