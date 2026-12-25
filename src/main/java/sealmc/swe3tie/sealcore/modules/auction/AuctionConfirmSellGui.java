package sealmc.swe3tie.sealcore.modules.auction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.ui.GuiSupport;
import sealmc.swe3tie.sealcore.modules.auction.AuctionGuiConfig.ConfirmSellConfig;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

/**
 * 3-row confirmation GUI before listing a staged item on {@code /ah}.
 * Closing with ESC returns the staged item safely and optionally reopens {@link AuctionYourItemsGui}.
 */
public final class AuctionConfirmSellGui {

    public enum ReturnTarget {
        CLOSE,
        YOUR_ITEMS
    }

    private AuctionConfirmSellGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final double price;
        private final ReturnTarget returnTarget;
        private final ConfirmSellConfig config;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(
            @NotNull Player viewer,
            double price,
            @NotNull ReturnTarget returnTarget,
            @NotNull ConfirmSellConfig config
        ) {
            this.viewer = viewer;
            this.price = price;
            this.returnTarget = returnTarget;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        public double price() {
            return this.price;
        }

        @NotNull
        public ReturnTarget returnTarget() {
            return this.returnTarget;
        }

        @NotNull
        public ConfirmSellConfig config() {
            return this.config;
        }

        public void suppressCloseReturn() {
            this.returnOnClose = false;
        }

        public boolean shouldReturnOnClose() {
            return this.returnOnClose;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("AuctionConfirmSellGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(
        @NotNull Player viewer,
        double price,
        @NotNull ReturnTarget returnTarget,
        @NotNull AuctionModule module
    ) {
        if (!module.isActive() || !viewer.isOnline()) return;

        ItemStack staged = module.sellSessions().peekStaged(viewer.getUniqueId());
        if (AuctionItemHelper.isEmpty(staged)) {
            module.service().sendError(viewer, "auction.no-item-selected");
            return;
        }

        ConfirmSellConfig cfg = module.guiConfig().confirmSell();
        LangService lang = module.core().lang();
        Component title = lang.parse(cfg.title(), viewer);

        Holder holder = new Holder(viewer, price, returnTarget, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        String priceFormatted = MoneyFormat.formatCompact(price);
        TagResolver[] resolvers = {
            Placeholder.unparsed("price_formatted", priceFormatted),
            Placeholder.unparsed("price", MoneyFormat.formatStandard(price)),
            Placeholder.unparsed("expire_hours", Long.toString(module.auctionConfig().expireHours()))
        };

        inv.setItem(cfg.cancel().zeroBasedSlot(), cfg.cancel().createItem(viewer, lang, resolvers));
        inv.setItem(cfg.zeroBasedPreviewSlot(), AuctionItemHelper.buildItemAppendLore(
            staged,
            viewer,
            lang,
            cfg.previewExtraLore(),
            resolvers
        ));
        inv.setItem(cfg.confirm().zeroBasedSlot(), cfg.confirm().createItem(viewer, lang, resolvers));

        viewer.openInventory(inv);
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull AuctionModule module) {
        Player player = holder.viewer();
        ConfirmSellConfig cfg = holder.config();

        if (rawSlot == cfg.cancel().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            module.sellSessions().returnStagedIfPresent(player, module);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
            finish(player, holder.returnTarget(), module);
            return;
        }
        if (rawSlot == cfg.confirm().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            ItemStack staged = module.sellSessions().consumeStaged(player.getUniqueId());
            if (AuctionItemHelper.isEmpty(staged)) {
                module.service().sendError(player, "auction.no-item-selected");
                finish(player, holder.returnTarget(), module);
                return;
            }
            boolean listed = module.service().listItem(player, staged, holder.price());
            if (!listed) {
                boolean overflowed = AuctionItemHelper.giveOrDrop(player, staged);
                if (overflowed) {
                    module.core().lang().send(player, "auction.inventory-full-dropped");
                }
            }
            finish(player, holder.returnTarget(), module);
        }
    }

    private static void finish(@NotNull Player player, @NotNull ReturnTarget returnTarget, @NotNull AuctionModule module) {
        if (returnTarget == ReturnTarget.YOUR_ITEMS && module.isActive() && player.isOnline()) {
            AuctionYourItemsGui.open(player, module);
        } else {
            player.closeInventory();
        }
    }

    public static void closeAll(@NotNull AuctionModule module) {
        GuiSupport.closeAll(module.core(), Holder.class, Holder::suppressCloseReturn);
    }
}
