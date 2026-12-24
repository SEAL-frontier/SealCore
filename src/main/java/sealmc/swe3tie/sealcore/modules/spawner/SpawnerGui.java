package sealmc.swe3tie.sealcore.modules.spawner;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.ui.GuiItems;
import sealmc.swe3tie.sealcore.core.ui.GuiStyle;
import sealmc.swe3tie.sealcore.core.ui.GuiSupport;
import sealmc.swe3tie.sealcore.modules.economy.EconomyModule;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.HashMap;
import java.util.Map;

/**
 * 6-row take-only Spawner storage GUI.
 * <p>
 * Preserves blank pages after Drop All / Sell All until the viewer navigates Next/Previous or
 * reopens the GUI, at which point empty pages collapse so the next non-empty page shifts down.
 */
public final class SpawnerGui {

    private SpawnerGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final SpawnerPos pos;
        private final SpawnerType type;
        private int pageIndex;
        private int viewMaxPage;
        private Inventory inventory;

        public Holder(@NotNull Player viewer, @NotNull SpawnerPos pos, @NotNull SpawnerType type, int pageIndex, int viewMaxPage) {
            this.viewer = viewer;
            this.pos = pos;
            this.type = type;
            this.pageIndex = Math.max(0, pageIndex);
            this.viewMaxPage = Math.max(1, viewMaxPage);
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public SpawnerPos pos() {
            return this.pos;
        }

        @NotNull
        public SpawnerType type() {
            return this.type;
        }

        public int pageIndex() {
            return this.pageIndex;
        }

        public int viewMaxPage() {
            return this.viewMaxPage;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("SpawnerGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    /** Opens a spawner GUI (collapses empty pages on initial open). */
    public static void open(@NotNull Player viewer, @NotNull SpawnerData data, @NotNull SpawnerModule module) {
        data.collapseEmptyPages();
        int maxPage = data.displayMaxPage();
        openAtPage(viewer, data, 0, maxPage, module);
    }

    private static void openAtPage(
        @NotNull Player viewer,
        @NotNull SpawnerData data,
        int pageIndex,
        int viewMaxPage,
        @NotNull SpawnerModule module
    ) {
        if (!module.isActive() || !viewer.isOnline()) return;

        SpawnerGuiConfig guiCfg = module.guiConfig();
        SpawnerConfig cfg = module.spawnerConfig();
        LangService lang = module.core().lang();

        int effectiveMax = Math.max(Math.max(1, viewMaxPage), Math.max(data.displayMaxPage(), pageIndex + 1));
        int clampedPage = Math.clamp(pageIndex, 0, effectiveMax - 1);

        String typeLabel = cfg.mobLabel(data.type());
        String stackAmount = MoneyFormat.formatStandard(data.stackCount());
        Component title = lang.parse(
            GuiStyle.replaceAccent(guiCfg.title()),
            viewer,
            Placeholder.unparsed("amount", stackAmount),
            Placeholder.unparsed("type", typeLabel),
            Placeholder.unparsed("page", Integer.toString(clampedPage + 1)),
            Placeholder.unparsed("max_page", Integer.toString(effectiveMax))
        );

        Holder holder = new Holder(viewer, data.pos(), data.type(), clampedPage, effectiveMax);
        Inventory inv = Bukkit.createInventory(holder, guiCfg.size(), title);
        holder.setInventory(inv);
        populate(inv, holder, data, module);
        viewer.openInventory(inv);

        // Warm player's sell progress cache once so Slot 52 shows the exact multiplied payout.
        EconomyModule economy = module.service().findActiveEconomy();
        if (economy != null && economy.progressStore() != null && economy.progressStore().cached(viewer.getUniqueId()) == null) {
            economy.progressStore().load(viewer.getUniqueId()).thenRun(() ->
                module.core().scheduler().entity(viewer, () -> {
                    if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder() == holder) {
                        SpawnerData current = module.store().get(data.pos());
                        if (current != null) {
                            populate(inv, holder, current, module);
                        }
                    }
                })
            );
        }
    }

    private static void populate(
        @NotNull Inventory inv,
        @NotNull Holder holder,
        @NotNull SpawnerData data,
        @NotNull SpawnerModule module
    ) {
        SpawnerGuiConfig guiCfg = module.guiConfig();
        SpawnerConfig cfg = module.spawnerConfig();
        LangService lang = module.core().lang();
        Player viewer = holder.viewer();
        int pageIndex = holder.pageIndex();
        int effectiveMax = Math.max(holder.viewMaxPage(), Math.max(data.displayMaxPage(), pageIndex + 1));
        holder.viewMaxPage = effectiveMax;

        // Slots 1..45: mob drop stacks for this page
        int[] contents = data.pageContents(pageIndex);
        for (int i = 0; i < guiCfg.itemSlots() && i < contents.length; i++) {
            int amt = contents[i];
            if (amt > 0) {
                inv.setItem(i, new ItemStack(data.type().dropMaterial(), amt));
            } else {
                inv.setItem(i, null);
            }
        }

        // Clear bottom control row before populating
        for (int i = guiCfg.itemSlots(); i < inv.getSize(); i++) {
            inv.setItem(i, null);
        }

        // Slot 46: previous page (only if there is a previous page)
        if (pageIndex > 0) {
            inv.setItem(guiCfg.previousPage().zeroBasedSlot(), guiCfg.previousPage().createItem(viewer, lang));
        }

        // Slot 50: spawner info (mob head if vanilla has one, else SPAWNER)
        TagResolver[] infoResolvers = {
            Placeholder.unparsed("amount", MoneyFormat.formatStandard(data.stackCount())),
            Placeholder.unparsed("type", cfg.mobLabel(data.type())),
            Placeholder.unparsed("item_amount", MoneyFormat.formatStandard(data.totalItems())),
            Placeholder.unparsed("item_name", cfg.dropLabel(data.type())),
            Placeholder.unparsed("filled_percent", Integer.toString(data.filledPercent(cfg.pagesPerSpawner())))
        };
        inv.setItem(guiCfg.info().zeroBasedSlot(), GuiItems.build(
            viewer,
            lang,
            data.type().iconMaterial(),
            guiCfg.info().name(),
            guiCfg.info().lore(),
            infoResolvers
        ));

        // Slot 52: sell all on current page
        double sellPreview = module.service().estimatePageSellValue(viewer, data, pageIndex);
        inv.setItem(guiCfg.sellAll().zeroBasedSlot(), guiCfg.sellAll().createItem(
            viewer,
            lang,
            Placeholder.unparsed("money_formatted", MoneyFormat.formatCompact(sellPreview)),
            Placeholder.unparsed("money", MoneyFormat.formatStandard(sellPreview))
        ));

        // Slot 53: drop all on current page
        inv.setItem(guiCfg.dropAll().zeroBasedSlot(), guiCfg.dropAll().createItem(viewer, lang));

        // Slot 54: next page (only if there is a next page)
        if (pageIndex + 1 < effectiveMax) {
            inv.setItem(guiCfg.nextPage().zeroBasedSlot(), guiCfg.nextPage().createItem(viewer, lang));
        }
    }

    public static void handleClick(@NotNull InventoryClickEvent event, @NotNull Holder holder, @NotNull SpawnerModule module) {
        Player viewer = holder.viewer();
        SpawnerData data = module.store().get(holder.pos());
        if (data == null) {
            event.setCancelled(true);
            viewer.closeInventory();
            return;
        }

        SpawnerGuiConfig guiCfg = module.guiConfig();
        int rawSlot = event.getRawSlot();
        int topSize = holder.getInventory().getSize();

        // Allow players to organize their own inventory freely, but block shift-clicking items INTO the spawner.
        if (rawSlot >= topSize || rawSlot < 0) {
            if (event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
                || event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);

        // Take-only container slots (1..45)
        if (rawSlot < guiCfg.itemSlots()) {
            handleTakeSlot(event, viewer, data, holder, rawSlot, module);
            return;
        }

        // Control buttons
        if (rawSlot == guiCfg.previousPage().zeroBasedSlot() && holder.pageIndex() > 0) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            boolean currentEmpty = data.pageItemCount(holder.pageIndex()) == 0;
            data.collapseEmptyPages();
            int nextMax = data.displayMaxPage();
            int targetPage = currentEmpty
                ? Math.min(holder.pageIndex() - 1, nextMax - 1)
                : Math.clamp(holder.pageIndex() - 1, 0, nextMax - 1);
            openAtPage(viewer, data, Math.max(0, targetPage), nextMax, module);
            return;
        }

        if (rawSlot == guiCfg.nextPage().zeroBasedSlot() && holder.pageIndex() + 1 < holder.viewMaxPage()) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            boolean currentEmpty = data.pageItemCount(holder.pageIndex()) == 0;
            data.collapseEmptyPages();
            int nextMax = data.displayMaxPage();
            // When current page is blank (e.g. after Drop All on page 1), collapsing shifts old page 2 into current index.
            int targetPage = currentEmpty
                ? Math.clamp(holder.pageIndex(), 0, nextMax - 1)
                : Math.clamp(holder.pageIndex() + 1, 0, nextMax - 1);
            openAtPage(viewer, data, targetPage, nextMax, module);
            return;
        }

        if (rawSlot == guiCfg.sellAll().zeroBasedSlot()) {
            module.service().sellCurrentPage(viewer, data, holder.pageIndex());
            return;
        }

        if (rawSlot == guiCfg.dropAll().zeroBasedSlot()) {
            module.service().dropCurrentPage(viewer, data, holder.pageIndex());
        }
    }

    private static void handleTakeSlot(
        @NotNull InventoryClickEvent event,
        @NotNull Player viewer,
        @NotNull SpawnerData data,
        @NotNull Holder holder,
        int slot,
        @NotNull SpawnerModule module
    ) {
        int pageIndex = holder.pageIndex();
        int available = data.pageContents(pageIndex)[slot];
        if (available <= 0) return;

        ItemStack dropPrototype = new ItemStack(data.type().dropMaterial(), 1);
        ClickType click = event.getClick();
        int changed = 0;

        if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
            int maxAdd = fitAmount(viewer, dropPrototype, available);
            if (maxAdd > 0) {
                int taken = data.takeFromSlot(pageIndex, slot, maxAdd);
                if (taken > 0) {
                    ItemStack toGive = new ItemStack(data.type().dropMaterial(), taken);
                    HashMap<Integer, ItemStack> overflow = viewer.getInventory().addItem(toGive);
                    for (ItemStack left : overflow.values()) {
                        viewer.getWorld().dropItem(viewer.getLocation(), left);
                    }
                    changed = taken;
                }
            }
        } else if (click == ClickType.LEFT || click == ClickType.RIGHT) {
            ItemStack cursor = event.getCursor();
            boolean cursorEmpty = cursor == null || cursor.isEmpty() || cursor.getType().isAir();
            boolean cursorMatches = !cursorEmpty && cursor.getType() == data.type().dropMaterial() && !cursor.hasItemMeta();
            if (!cursorEmpty && !cursorMatches) return;

            int maxStack = dropPrototype.getMaxStackSize();
            int cursorSpace = cursorEmpty ? maxStack : Math.max(0, maxStack - cursor.getAmount());
            if (cursorSpace <= 0) return;

            int want = click == ClickType.RIGHT ? (available + 1) / 2 : available;
            int take = Math.min(want, cursorSpace);
            int taken = data.takeFromSlot(pageIndex, slot, take);
            if (taken > 0) {
                if (cursorEmpty) {
                    event.getView().setCursor(new ItemStack(data.type().dropMaterial(), taken));
                } else {
                    ItemStack updated = cursor.clone();
                    updated.setAmount(cursor.getAmount() + taken);
                    event.getView().setCursor(updated);
                }
                changed = taken;
            }
        } else if (click == ClickType.NUMBER_KEY) {
            int hotbar = event.getHotbarButton();
            if (hotbar < 0 || hotbar > 8) return;
            ItemStack existing = viewer.getInventory().getItem(hotbar);
            if (existing != null && !existing.isEmpty() && !existing.getType().isAir()) return;
            int taken = data.takeFromSlot(pageIndex, slot, available);
            if (taken > 0) {
                viewer.getInventory().setItem(hotbar, new ItemStack(data.type().dropMaterial(), taken));
                changed = taken;
            }
        } else if (click == ClickType.SWAP_OFFHAND) {
            ItemStack offhand = viewer.getInventory().getItemInOffHand();
            if (!offhand.isEmpty() && !offhand.getType().isAir()) return;
            int taken = data.takeFromSlot(pageIndex, slot, available);
            if (taken > 0) {
                viewer.getInventory().setItemInOffHand(new ItemStack(data.type().dropMaterial(), taken));
                changed = taken;
            }
        }

        if (changed > 0) {
            module.store().saveAsync(data);
            refreshViewers(module, holder.pos());
        }
    }

    private static int fitAmount(@NotNull Player viewer, @NotNull ItemStack sample, int maxWant) {
        int fit = 0;
        int maxStack = sample.getMaxStackSize();
        for (ItemStack item : viewer.getInventory().getStorageContents()) {
            if (item == null || item.isEmpty() || item.getType().isAir()) {
                fit += maxStack;
            } else if (item.isSimilar(sample)) {
                fit += Math.max(0, maxStack - item.getAmount());
            }
            if (fit >= maxWant) return maxWant;
        }
        return fit;
    }

    public static void refreshViewers(@NotNull SpawnerModule module, @NotNull SpawnerPos pos) {
        SpawnerData data = module.store().get(pos);
        for (Player online : Bukkit.getOnlinePlayers()) {
            Runnable task = () -> {
                if (!online.isOnline()) return;
                if (!(online.getOpenInventory().getTopInventory().getHolder() instanceof Holder holder)) return;
                if (!holder.pos().equals(pos)) return;
                if (data == null) {
                    online.closeInventory();
                    return;
                }
                populate(holder.getInventory(), holder, data, module);
            };
            if (module.core().scheduler().owns(online)) {
                task.run();
            } else {
                module.core().scheduler().entity(online, task);
            }
        }
    }

    public static void closeAllFor(@NotNull SpawnerModule module, @NotNull SpawnerPos pos) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            Runnable task = () -> {
                if (!online.isOnline()) return;
                if (!(online.getOpenInventory().getTopInventory().getHolder() instanceof Holder holder)) return;
                if (holder.pos().equals(pos)) {
                    online.closeInventory();
                }
            };
            if (module.core().scheduler().owns(online)) {
                task.run();
            } else {
                module.core().scheduler().entity(online, task);
            }
        }
    }

    public static void closeAll(@NotNull SpawnerModule module) {
        GuiSupport.closeAll(module.core(), Holder.class);
    }
}
