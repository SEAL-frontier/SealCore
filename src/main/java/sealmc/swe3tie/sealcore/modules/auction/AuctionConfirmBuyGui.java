package sealmc.swe3tie.sealcore.modules.auction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionListing;
import sealmc.swe3tie.sealcore.modules.auction.AuctionGuiConfig.ConfirmBuyConfig;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

/**
 * 3-row confirmation GUI before purchasing an item on {@code /ah}.
 * Closing with ESC returns to {@link AuctionMainGui}.
 */
public final class AuctionConfirmBuyGui {

    private AuctionConfirmBuyGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final String listingId;
        private final ConfirmBuyConfig config;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(@NotNull Player viewer, @NotNull String listingId, @NotNull ConfirmBuyConfig config) {
            this.viewer = viewer;
            this.listingId = listingId;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public String listingId() {
            return this.listingId;
        }

        @NotNull
        public ConfirmBuyConfig config() {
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
                throw new IllegalStateException("AuctionConfirmBuyGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player viewer, @NotNull AuctionListing listing, @NotNull AuctionModule module) {
        if (!module.isActive() || !viewer.isOnline()) return;

        ConfirmBuyConfig cfg = module.guiConfig().confirmBuy();
        LangService lang = module.core().lang();
        Component title = lang.parse(cfg.title(), viewer);

        Holder holder = new Holder(viewer, listing.id(), cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        String priceFormatted = MoneyFormat.formatCompact(listing.price());
        TagResolver[] resolvers = {
            Placeholder.unparsed("price_formatted", priceFormatted),
            Placeholder.unparsed("price", MoneyFormat.formatStandard(listing.price())),
            Placeholder.unparsed("seller", listing.sellerName())
        };

        inv.setItem(cfg.cancel().zeroBasedSlot(), cfg.cancel().createItem(viewer, lang, resolvers));
        inv.setItem(cfg.zeroBasedPreviewSlot(), AuctionItemHelper.buildItemAppendLore(
            AuctionItemHelper.deserialize(listing.itemBytes()),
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
        ConfirmBuyConfig cfg = holder.config();

        if (rawSlot == cfg.cancel().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
            AuctionMainGui.open(player, module);
            return;
        }
        if (rawSlot == cfg.confirm().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.closeInventory();
            module.service().purchaseListing(player, holder.listingId(), success -> {
                if (module.isActive() && player.isOnline()) {
                    AuctionMainGui.open(player, module);
                }
            });
        }
    }

    public static void closeAll(@NotNull AuctionModule module) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder holder) {
                holder.suppressCloseReturn();
                module.core().scheduler().entity(player, () -> {
                    if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder h) {
                        h.suppressCloseReturn();
                        player.closeInventory();
                    }
                });
            }
        }
    }
}
