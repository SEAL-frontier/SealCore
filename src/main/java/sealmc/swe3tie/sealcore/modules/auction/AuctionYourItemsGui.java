package sealmc.swe3tie.sealcore.modules.auction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionListing;
import sealmc.swe3tie.sealcore.modules.auction.AuctionGuiConfig.YourItemsConfig;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3-row {@code "ᴋʜᴏ đồ"} GUI showing the player's own active & expired listings,
 * a dynamic {@code MAP} sell button right after their items, and Slot 27 Transaction History.
 */
public final class AuctionYourItemsGui {

    private AuctionYourItemsGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final YourItemsConfig config;
        private final Map<Integer, String> slotListingIds = new ConcurrentHashMap<>();
        private int sellButtonSlot = -1;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(@NotNull Player viewer, @NotNull YourItemsConfig config) {
            this.viewer = viewer;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public YourItemsConfig config() {
            return this.config;
        }

        @Nullable
        public String listingIdAt(int zeroBasedSlot) {
            return this.slotListingIds.get(zeroBasedSlot);
        }

        public int sellButtonSlot() {
            return this.sellButtonSlot;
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
                throw new IllegalStateException("AuctionYourItemsGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull AuctionModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        YourItemsConfig cfg = module.guiConfig().yourItems();
        Component title = module.core().lang().parse(cfg.title(), player);

        Holder holder = new Holder(player, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        populate(inv, holder, player, module);
        player.openInventory(inv);
    }

    private static void populate(
        @NotNull Inventory inv,
        @NotNull Holder holder,
        @NotNull Player viewer,
        @NotNull AuctionModule module
    ) {
        inv.clear();
        holder.slotListingIds.clear();
        holder.sellButtonSlot = -1;

        YourItemsConfig cfg = holder.config();
        LangService lang = module.core().lang();
        List<AuctionListing> ownListings = module.store().listingsBySeller(viewer.getUniqueId());
        long now = System.currentTimeMillis();
        AuctionConfig.TimeFormatConfig timeTemplates = module.auctionConfig().timeFormat();

        int maxShown = Math.min(ownListings.size(), cfg.listingSlots());
        for (int i = 0; i < maxShown; i++) {
            AuctionListing listing = ownListings.get(i);
            boolean expired = listing.isExpired(now);
            List<String> lore = expired ? cfg.expiredLore() : cfg.activeLore();
            String expireIn = expired ? "" : AuctionTimeFormat.formatRemaining(listing.expireAt(), now, timeTemplates);

            inv.setItem(i, AuctionItemHelper.buildItemAppendLore(
                AuctionItemHelper.deserialize(listing.itemBytes()),
                viewer,
                lang,
                lore,
                Placeholder.unparsed("price_formatted", MoneyFormat.formatCompact(listing.price())),
                Placeholder.unparsed("price", MoneyFormat.formatStandard(listing.price())),
                Placeholder.unparsed("expire_in", expireIn)
            ));
            holder.slotListingIds.put(i, listing.id());
        }

        int limit = module.service().resolveLimit(viewer);
        if (ownListings.size() < limit && maxShown < cfg.listingSlots()) {
            int dynamicSlot = maxShown; // right after listed items (1-based count + 1)
            holder.sellButtonSlot = dynamicSlot;
            inv.setItem(dynamicSlot, cfg.sellItem().createItem(
                viewer,
                lang,
                Placeholder.unparsed("count", Integer.toString(ownListings.size())),
                Placeholder.unparsed("limit", Integer.toString(limit))
            ));
        }

        // Slot 27 (zero-based 26): Transaction history
        inv.setItem(cfg.historyButton().zeroBasedSlot(), cfg.historyButton().createItem(viewer, lang));
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull AuctionModule module) {
        Player player = holder.viewer();
        YourItemsConfig cfg = holder.config();

        String listingId = holder.listingIdAt(rawSlot);
        if (listingId != null) {
            if (module.service().reclaimListing(player, listingId)) {
                populate(holder.getInventory(), holder, player, module);
            }
            return;
        }

        if (rawSlot == holder.sellButtonSlot()) {
            String sellPerm = module.auctionConfig().command().sellPermission();
            if (!sellPerm.isBlank() && !player.hasPermission(sellPerm)) {
                module.service().sendError(player, "core.no-permission");
                return;
            }
            int limit = module.service().resolveLimit(player);
            if (module.store().countListingsBySeller(player.getUniqueId()) >= limit) {
                module.service().sendError(player, "auction.limit-reached",
                    Placeholder.unparsed("limit", Integer.toString(limit)));
                populate(holder.getInventory(), holder, player, module);
                return;
            }
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
            AuctionSellHopperGui.open(player, module);
            return;
        }

        if (rawSlot == cfg.historyButton().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            AuctionHistoryGui.open(player, module, 1);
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
