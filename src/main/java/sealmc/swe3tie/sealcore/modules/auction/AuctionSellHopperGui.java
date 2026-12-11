package sealmc.swe3tie.sealcore.modules.auction;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.auction.AuctionGuiConfig.SellHopperConfig;

/**
 * 5-slot {@link InventoryType#HOPPER} GUI for staging an item to sell before entering its price.
 * Supports Shift+Click from player inventory and cursor placement on Slots 2, 3, and 4 (0-based 1, 2, 3).
 */
public final class AuctionSellHopperGui {

    private AuctionSellHopperGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final SellHopperConfig config;
        private Inventory inventory;
        private boolean returnOnClose = true;
        private boolean transitioningToPriceInput = false;

        public Holder(@NotNull Player viewer, @NotNull SellHopperConfig config) {
            this.viewer = viewer;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public SellHopperConfig config() {
            return this.config;
        }

        public void suppressCloseReturn() {
            this.returnOnClose = false;
        }

        public void markTransitioningToPriceInput() {
            this.returnOnClose = false;
            this.transitioningToPriceInput = true;
        }

        public boolean shouldReturnOnClose() {
            return this.returnOnClose;
        }

        public boolean isTransitioningToPriceInput() {
            return this.transitioningToPriceInput;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("AuctionSellHopperGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player player, @NotNull AuctionModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        SellHopperConfig cfg = module.guiConfig().sellHopper();
        Component title = module.core().lang().parse(cfg.title(), player);

        Holder holder = new Holder(player, cfg);
        Inventory inv = Bukkit.createInventory(holder, InventoryType.HOPPER, title);
        holder.setInventory(inv);
        refreshDisplay(inv, player, cfg, module);
        player.openInventory(inv);
    }

    public static void refreshDisplay(
        @NotNull Inventory inv,
        @NotNull Player player,
        @NotNull SellHopperConfig cfg,
        @NotNull AuctionModule module
    ) {
        inv.clear();
        LangService lang = module.core().lang();

        inv.setItem(cfg.cancel().zeroBasedSlot(), cfg.cancel().createItem(player, lang));

        ItemStack staged = module.sellSessions().peekStaged(player.getUniqueId());
        if (!AuctionItemHelper.isEmpty(staged)) {
            inv.setItem(
                cfg.zeroBasedItemSlot(),
                AuctionItemHelper.buildItemAppendLore(staged, player, lang, cfg.stagedLore())
            );
        } else {
            inv.setItem(cfg.zeroBasedItemSlot(), cfg.placeholder().createItem(player, lang));
        }

        inv.setItem(cfg.confirm().zeroBasedSlot(), cfg.confirm().createItem(player, lang));
    }

    public static boolean isStagingTargetSlot(int zeroBasedSlot) {
        return zeroBasedSlot >= 1 && zeroBasedSlot <= 3;
    }

    public static void handleTopClick(@NotNull Holder holder, int rawSlot, @NotNull Player player,
                                      @NotNull org.bukkit.event.inventory.InventoryClickEvent event,
                                      @NotNull AuctionModule module) {
        SellHopperConfig cfg = holder.config();

        if (rawSlot == cfg.cancel().zeroBasedSlot()) {
            holder.suppressCloseReturn();
            module.sellSessions().returnStagedIfPresent(player, module);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
            AuctionYourItemsGui.open(player, module);
            return;
        }

        if (rawSlot == cfg.confirm().zeroBasedSlot()) {
            if (!module.sellSessions().hasStaged(player.getUniqueId())) {
                module.service().sendError(player, "auction.no-item-selected");
                return;
            }
            holder.markTransitioningToPriceInput();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            module.inputs().startPricePrompt(player);
            return;
        }

        if (isStagingTargetSlot(rawSlot)) {
            ItemStack cursor = event.getCursor();
            if (!AuctionItemHelper.isEmpty(cursor)) {
                ItemStack toStage = cursor.clone();
                player.setItemOnCursor(null);
                module.sellSessions().stage(player, toStage, module);
                refreshDisplay(holder.getInventory(), player, cfg, module);
                return;
            }
            if (rawSlot == cfg.zeroBasedItemSlot() && module.sellSessions().hasStaged(player.getUniqueId())) {
                module.sellSessions().returnStagedIfPresent(player, module);
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.1f);
                refreshDisplay(holder.getInventory(), player, cfg, module);
            }
        }
    }

    public static void closeAll(@NotNull AuctionModule module) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder holder) {
                holder.suppressCloseReturn();
                module.sellSessions().returnStagedIfPresent(player, null);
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
