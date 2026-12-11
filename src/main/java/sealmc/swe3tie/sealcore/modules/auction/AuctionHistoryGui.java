package sealmc.swe3tie.sealcore.modules.auction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionHistoryEntry;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionHistorySummary;
import sealmc.swe3tie.sealcore.modules.auction.AuctionGuiConfig.HistoryConfig;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.List;

/**
 * 6-row {@code "ʟịᴄʜ ѕử ɢɪᴀᴏ ᴅịᴄʜ"} GUI showing bought and sold auction history plus spend/earn totals.
 */
public final class AuctionHistoryGui {

    private AuctionHistoryGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final HistoryConfig config;
        private final AuctionHistorySummary summary;
        private final int currentPage;
        private final int maxPage;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(
            @NotNull Player viewer,
            @NotNull HistoryConfig config,
            @NotNull AuctionHistorySummary summary,
            int currentPage,
            int maxPage
        ) {
            this.viewer = viewer;
            this.config = config;
            this.summary = summary;
            this.currentPage = currentPage;
            this.maxPage = maxPage;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public HistoryConfig config() {
            return this.config;
        }

        @NotNull
        public AuctionHistorySummary summary() {
            return this.summary;
        }

        public int currentPage() {
            return this.currentPage;
        }

        public int maxPage() {
            return this.maxPage;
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
                throw new IllegalStateException("AuctionHistoryGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull AuctionModule module, int requestedPage) {
        if (!module.isActive() || !player.isOnline()) return;

        module.store().loadHistory(player.getUniqueId()).whenComplete((summary, error) ->
            module.core().scheduler().entity(player, () -> {
                if (!module.isActive() || !player.isOnline()) return;
                AuctionHistorySummary resolved = (error == null && summary != null)
                    ? summary
                    : AuctionHistorySummary.EMPTY;
                openLoaded(player, module, resolved, requestedPage);
            })
        );
    }

    private static void openLoaded(
        @NotNull Player viewer,
        @NotNull AuctionModule module,
        @NotNull AuctionHistorySummary summary,
        int requestedPage
    ) {
        HistoryConfig cfg = module.guiConfig().history();
        LangService lang = module.core().lang();

        int maxPage = AuctionService.totalPages(summary.entries().size(), cfg.itemSlots());
        int page = Math.clamp(requestedPage, 1, maxPage);

        Component title = lang.parse(
            cfg.title(),
            viewer,
            Placeholder.unparsed("page", Integer.toString(page)),
            Placeholder.unparsed("max_page", Integer.toString(maxPage))
        );

        Holder holder = new Holder(viewer, cfg, summary, page, maxPage);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        populate(inv, viewer, lang, cfg, summary, page, maxPage);

        // Suppress close-return if transitioning from another HistoryGui page
        if (viewer.getOpenInventory().getTopInventory().getHolder() instanceof Holder prevHolder) {
            prevHolder.suppressCloseReturn();
        }
        viewer.openInventory(inv);
    }

    private static void populate(
        @NotNull Inventory inv,
        @NotNull Player viewer,
        @NotNull LangService lang,
        @NotNull HistoryConfig cfg,
        @NotNull AuctionHistorySummary summary,
        int page,
        int maxPage
    ) {
        inv.clear();
        List<AuctionHistoryEntry> slice = AuctionService.pageSlice(summary.entries(), page, cfg.itemSlots());

        for (int i = 0; i < slice.size(); i++) {
            AuctionHistoryEntry entry = slice.get(i);
            boolean bought = entry.wasBoughtBy(viewer.getUniqueId());
            List<String> lore = bought ? cfg.boughtLore() : cfg.soldLore();
            String itemLabel = AuctionItemHelper.formatLabel(entry.itemDisplayName(), entry.amount());

            inv.setItem(i, AuctionItemHelper.buildHistoryItem(
                entry.itemBytes(),
                entry.itemDisplayName(),
                viewer,
                lang,
                lore,
                Placeholder.unparsed("item_name", itemLabel),
                Placeholder.unparsed("seller", entry.sellerName()),
                Placeholder.unparsed("buyer", entry.buyerName()),
                Placeholder.unparsed("price_formatted", MoneyFormat.formatCompact(entry.price())),
                Placeholder.unparsed("price", MoneyFormat.formatStandard(entry.price()))
            ));
        }

        if (page > 1) {
            inv.setItem(cfg.previousPage().zeroBasedSlot(), cfg.previousPage().createItem(viewer, lang));
        }

        inv.setItem(cfg.refresh().zeroBasedSlot(), cfg.refresh().createItem(
            viewer,
            lang,
            Placeholder.unparsed("total_spent_formatted", MoneyFormat.formatCompact(summary.totalSpent())),
            Placeholder.unparsed("total_spent", MoneyFormat.formatStandard(summary.totalSpent())),
            Placeholder.unparsed("total_earned_formatted", MoneyFormat.formatCompact(summary.totalEarned())),
            Placeholder.unparsed("total_earned", MoneyFormat.formatStandard(summary.totalEarned()))
        ));

        if (page < maxPage) {
            inv.setItem(cfg.nextPage().zeroBasedSlot(), cfg.nextPage().createItem(viewer, lang));
        }
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull AuctionModule module) {
        Player player = holder.viewer();
        HistoryConfig cfg = holder.config();

        if (rawSlot == cfg.previousPage().zeroBasedSlot() && holder.currentPage() > 1) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            holder.suppressCloseReturn();
            open(player, module, holder.currentPage() - 1);
            return;
        }
        if (rawSlot == cfg.nextPage().zeroBasedSlot() && holder.currentPage() < holder.maxPage()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            holder.suppressCloseReturn();
            open(player, module, holder.currentPage() + 1);
            return;
        }
        if (rawSlot == cfg.refresh().zeroBasedSlot()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            holder.suppressCloseReturn();
            open(player, module, holder.currentPage());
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
