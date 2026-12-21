package sealmc.swe3tie.sealcore.modules.economy;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.ui.GuiSupport;
import sealmc.swe3tie.sealcore.modules.economy.gui.SellGuiConfig;
import sealmc.swe3tie.sealcore.modules.economy.gui.SellHistoryGui;
import sealmc.swe3tie.sealcore.modules.economy.gui.SellInventoryHolder;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Manages {@code /sell} GUI screens, pagination, and inventory interactions. */
public final class SellGuiController implements Listener {

    private final EconomyModule module;
    private final SellTransactionService transactions;
    private volatile ProgressStore progressStore;

    SellGuiController(@NotNull EconomyModule module, @NotNull SellTransactionService transactions) {
        this.module = module;
        this.transactions = transactions;
    }

    public void setProgressStore(@NotNull ProgressStore progressStore) {
        this.progressStore = progressStore;
        this.transactions.setProgressStore(progressStore);
    }

    public void setSellHistoryStore(@NotNull SellHistoryStore sellHistoryStore) {
        this.transactions.setSellHistoryStore(sellHistoryStore);
    }

    public void closeAll() {
        GuiSupport.closeAll(this.module.core(), SellInventoryHolder.class, holder -> {
            if (holder.isSellGui()) {
                Inventory top = holder.player().getOpenInventory().getTopInventory();
                List<ItemStack> items = new ArrayList<>();
                for (int slot : holder.sellSlots()) {
                    ItemStack stack = top.getItem(slot);
                    if (stack != null && !stack.isEmpty() && !stack.getType().isAir()) {
                        top.setItem(slot, null);
                        items.add(stack);
                    }
                }
                if (!items.isEmpty()) {
                    this.transactions.returnItems(holder.player(), items);
                }
            }
            holder.suppressClose();
        });
        GuiSupport.closeAll(this.module.core(), SellHistoryGui.Holder.class);
    }

    public void openHistory(@NotNull Player player) {
        SellHistoryGui.open(player, this.module);
    }

    public void openMultiplierGui(@NotNull Player player) {
        SellGuiConfig gui = this.module.guiConfig();
        SellInventoryHolder holder = SellInventoryHolder.createMultiplier(player);
        Inventory inventory = Bukkit.createInventory(holder, gui.multiplierSize(),
            this.module.core().lang().parse(gui.multiplierTitle(), player));
        holder.setInventory(inventory);
        this.placeMultiplierCategoryButtons(player, inventory, gui, Map.of());
        player.openInventory(inventory);
        ProgressStore store = this.progressStore;
        if (store != null) {
            store.load(player.getUniqueId()).whenComplete((progress, error) -> this.module.core().scheduler().entity(player, () -> {
                if (error != null || player.getOpenInventory().getTopInventory() != inventory) return;
                this.placeMultiplierCategoryButtons(player, inventory, gui, progress);
            }));
        }
    }

    private void placeMultiplierCategoryButtons(@NotNull Player player, @NotNull Inventory inventory,
                                                @NotNull SellGuiConfig gui,
                                                @NotNull Map<SellCategory, Double> progress) {
        SellProgress.BarConfig barConfig = gui.progressBar();
        for (SellCategory category : SellCategory.values()) {
            double paid = progress.getOrDefault(category, 0D);
            SellGuiConfig.CategoryButton button = gui.categoryButton(category);
            int slot = 9 + category.ordinal();
            inventory.setItem(slot, button.item().createItem(player, this.module.core().lang(),
                SellProgress.placeholders(category, paid, button.item().name(), barConfig)));
        }
    }

    public void openSellGui(@NotNull Player player) {
        SellGuiConfig gui = this.module.guiConfig();
        SellInventoryHolder holder = new SellInventoryHolder(player, gui);
        Inventory inventory = Bukkit.createInventory(holder, gui.size(), this.buildTitle(player, 0D));
        holder.setInventory(inventory);
        this.placeCategoryButtons(player, inventory, gui, Map.of());
        player.openInventory(inventory);
        ProgressStore store = this.progressStore;
        if (store != null) {
            store.load(player.getUniqueId()).whenComplete((progress, error) -> this.module.core().scheduler().entity(player, () -> {
                if (error != null || player.getOpenInventory().getTopInventory() != inventory) return;
                this.placeCategoryButtons(player, inventory, gui, progress);
                this.updateSellGui(player, inventory, holder);
            }));
        }
        this.updateSellGui(player, inventory, holder);
    }

    private void placeCategoryButtons(@NotNull Player player, @NotNull Inventory inventory, @NotNull SellGuiConfig gui,
                                      @NotNull Map<SellCategory, Double> progress) {
        SellProgress.BarConfig barConfig = gui.progressBar();
        for (SellCategory category : SellCategory.values()) {
            double paid = progress.getOrDefault(category, 0D);
            SellGuiConfig.CategoryButton button = gui.categoryButton(category);
            inventory.setItem(button.slot(), button.item().createItem(player, this.module.core().lang(),
                SellProgress.placeholders(category, paid, button.item().name(), barConfig)));
        }
    }

    private void placeCategoryButtons(@NotNull Player player, @NotNull Inventory inventory, @NotNull SellGuiConfig gui) {
        this.placeCategoryButtons(player, inventory, gui, Map.of());
    }

    @SuppressWarnings("deprecation")
    private void setProgressTitle(@NotNull Player player, int page, int maxPage, @NotNull SellCategory category) {
        String title = LegacyComponentSerializer.legacySection().serialize(this.buildProgressTitle(player, category, page, maxPage));
        player.getOpenInventory().setTitle(title);
    }

    @SuppressWarnings("deprecation")
    private void updateSellGui(@NotNull Player player, @NotNull Inventory inventory, @NotNull SellInventoryHolder holder) {
        this.module.core().scheduler().entityLater(player, () -> {
            if (player.getOpenInventory().getTopInventory() != inventory) return;
            double total = this.module.priceService().calculateTotal(inventory, holder.sellSlots());
            String title = LegacyComponentSerializer.legacySection().serialize(this.buildTitle(player, total));
            player.getOpenInventory().setTitle(title);
        }, null, 1L);
    }

    private boolean isTop(@NotNull InventoryView view, int rawSlot) {
        return rawSlot >= 0 && rawSlot < view.getTopInventory().getSize();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SellHistoryGui.Holder) {
            if (event.isCancelled()) return;
            if (event.getWhoClicked() instanceof Player player) {
                SellHistoryGui.handleClick(event, player);
            }
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof SellInventoryHolder holder)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int rawSlot = event.getRawSlot();
        if (holder.isProgressGui()) {
            event.setCancelled(true);
            if (this.module.isActive() && this.isTop(event.getView(), rawSlot)) {
                this.handleProgressClick(player, holder, rawSlot);
            }
            return;
        }

        if (holder.isMultiplierGui()) {
            event.setCancelled(true);
            if (!this.module.isActive() || !this.isTop(event.getView(), rawSlot)) return;
            if (rawSlot >= 9 && rawSlot <= 17) {
                int ord = rawSlot - 9;
                if (ord >= 0 && ord < SellCategory.values().length) {
                    SellCategory clicked = SellCategory.values()[ord];
                    this.openProgressGui(player, holder, clicked, 1);
                }
            }
            return;
        }

        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }

        if (event.isCancelled()) return;

        if (!this.isTop(event.getView(), rawSlot)) {
            if (event.getClick().isKeyboardClick()) {
                event.setCancelled(true);
            } else if (event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                event.setCancelled(true);
                ItemStack clickedItem = event.getCurrentItem();
                if (clickedItem != null && !clickedItem.getType().isAir()) {
                    ItemStack remaining = this.moveIntoSellSlots(event.getView().getTopInventory(), holder, clickedItem);
                    event.setCurrentItem(remaining);
                }
            }
            this.updateSellGui(player, event.getView().getTopInventory(), holder);
            return;
        }

        SellGuiConfig gui = holder.guiConfig() != null ? holder.guiConfig() : this.module.guiConfig();
        SellCategory clicked = null;
        for (SellCategory category : SellCategory.values()) {
            if (gui.categoryButton(category).slot() == rawSlot) {
                clicked = category;
                break;
            }
        }
        if (clicked != null) {
            event.setCancelled(true);
            if (this.module.isActive()) {
                this.openProgressGui(player, holder, clicked, 1);
            }
        } else if (!holder.isSellSlot(rawSlot)) {
            event.setCancelled(true);
        } else {
            this.updateSellGui(player, event.getView().getTopInventory(), holder);
        }
    }

    @Nullable
    private ItemStack moveIntoSellSlots(@NotNull Inventory top, @NotNull SellInventoryHolder holder,
                                        @NotNull ItemStack source) {
        ItemStack remaining = source.clone();
        int maxStack = remaining.getMaxStackSize();
        for (int slot : holder.sellSlots()) {
            ItemStack existing = top.getItem(slot);
            if (existing == null || existing.getType().isAir()) continue;
            if (!existing.isSimilar(remaining) || existing.getAmount() >= maxStack) continue;
            int space = maxStack - existing.getAmount();
            int add = Math.min(space, remaining.getAmount());
            existing.setAmount(existing.getAmount() + add);
            remaining.setAmount(remaining.getAmount() - add);
            if (remaining.getAmount() <= 0) return null;
        }
        for (int slot : holder.sellSlots()) {
            ItemStack existing = top.getItem(slot);
            if (existing != null && !existing.getType().isAir()) continue;
            top.setItem(slot, remaining);
            return null;
        }
        return remaining;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SellHistoryGui.Holder) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof SellInventoryHolder holder)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (holder.isProgressGui() || holder.isMultiplierGui()) {
            event.setCancelled(true);
            return;
        }
        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize && !holder.isSellSlot(rawSlot)) {
                event.setCancelled(true);
                return;
            }
        }
        this.updateSellGui(player, event.getView().getTopInventory(), holder);
    }

    private void openProgressGui(@NotNull Player player, @NotNull SellInventoryHolder previous,
                                 @NotNull SellCategory category, int page) {
        ProgressStore store = this.progressStore;
        if (store == null) return;
        Inventory previousInventory = previous.getInventory();
        store.load(player.getUniqueId()).whenComplete((values, error) -> this.module.core().scheduler().entity(player, () -> {
            if (player.getOpenInventory().getTopInventory() != previousInventory) return;
            if (error != null) {
                this.module.core().getLogger().warning("Could not load sell progress for " + player.getUniqueId() + ": " + error.getMessage());
                return;
            }
            SellGuiConfig.ProgressConfig config = this.module.guiConfig().progress();
            int maxPage = config.pageCount();
            int safePage = Math.max(1, Math.min(page, maxPage));
            SellInventoryHolder holder = new SellInventoryHolder(player, category, safePage, previous.kind());
            Inventory inventory = Bukkit.createInventory(holder, config.size(), this.buildProgressTitle(player, category, safePage, maxPage));
            holder.setInventory(inventory);
            this.populateProgress(player, inventory, category, safePage, maxPage, values.getOrDefault(category, 0D));
            if (previous.isSellGui()) {
                List<ItemStack> pendingReturn = new ArrayList<>();
                for (int slot : previous.sellSlots()) {
                    ItemStack stack = previousInventory.getItem(slot);
                    if (stack != null && !stack.isEmpty() && !stack.getType().isAir()) {
                        previousInventory.setItem(slot, null);
                        pendingReturn.add(stack);
                    }
                }
                if (!pendingReturn.isEmpty()) {
                    this.transactions.returnItems(player, pendingReturn);
                }
            }
            previous.suppressClose();
            player.openInventory(inventory);
        }));
    }

    private void changeProgressPage(@NotNull Player player, @NotNull SellInventoryHolder holder, int page) {
        ProgressStore store = this.progressStore;
        if (store == null || !holder.isProgressGui()) return;
        store.load(player.getUniqueId()).whenComplete((values, error) -> this.module.core().scheduler().entity(player, () -> {
            Inventory inventory = holder.getInventory();
            if (error != null || player.getOpenInventory().getTopInventory() != inventory) return;
            SellGuiConfig.ProgressConfig config = this.module.guiConfig().progress();
            int safePage = Math.max(1, Math.min(page, config.pageCount()));
            holder.setPage(safePage);
            this.populateProgress(player, inventory, holder.category(), safePage, config.pageCount(),
                values.getOrDefault(holder.category(), 0D));
            this.setProgressTitle(player, safePage, config.pageCount(), holder.category());
        }));
    }

    private void populateProgress(@NotNull Player player, @NotNull Inventory inventory, @NotNull SellCategory category,
                                  int page, int maxPage, double paid) {
        SellGuiConfig.ProgressConfig config = this.module.guiConfig().progress();
        SellProgress.BarConfig barConfig = this.module.guiConfig().progressBar();
        SellGuiConfig.CategoryButton summary = this.module.guiConfig().categoryButton(category);
        SellGuiConfig.ItemDefinition summaryCfg = config.summary();
        Material summaryMat = summaryCfg.material() != Material.AIR ? summaryCfg.material() : summary.item().material();
        String summaryName = !summaryCfg.name().isBlank() ? summaryCfg.name() : summary.item().name();
        List<String> summaryLore = !summaryCfg.lore().isEmpty() ? summaryCfg.lore() : summary.item().lore();
        SellGuiConfig.ItemDefinition effectiveSummary = new SellGuiConfig.ItemDefinition("summary", summaryMat, summaryName, summaryLore);
        inventory.setItem(config.summarySlot(), effectiveSummary.createItem(player, this.module.core().lang(),
            SellProgress.placeholders(category, paid, summary.item().name(), barConfig)));

        for (int slot : config.allProgressSlots()) {
            inventory.setItem(slot, null);
        }

        List<Integer> pageSlots = config.slotsForPage(page);
        List<SellProgress.Threshold> thresholds = SellProgress.thresholds();
        int start = config.startIndex(page);
        for (int i = 0; i < pageSlots.size(); i++) {
            int index = start + i;
            if (index >= thresholds.size()) break;
            SellProgress.Threshold threshold = thresholds.get(index);
            SellGuiConfig.ItemDefinition definition = paid >= threshold.required()
                ? config.completed().item() : (SellProgress.next(paid) == threshold ? config.inProgress().item() : config.incomplete().item());
            Map<String, String> placeholders = SellProgress.thresholdPlaceholders(category, paid, threshold,
                summary.item().name(), barConfig);
            inventory.setItem(pageSlots.get(i), definition.createItem(player, this.module.core().lang(), placeholders));
        }
        boolean pagination = config.paginationEnabled();
        inventory.setItem(config.previousSlot(), (pagination && page > 1) ? config.previous().createItem(player, this.module.core().lang()) : null);
        inventory.setItem(config.nextSlot(), (pagination && page < maxPage) ? config.next().createItem(player, this.module.core().lang()) : null);
    }

    private void handleProgressClick(@NotNull Player player, @NotNull SellInventoryHolder holder, int rawSlot) {
        SellGuiConfig.ProgressConfig config = this.module.guiConfig().progress();
        if (config.paginationEnabled() && rawSlot == config.previousSlot() && holder.page() > 1) {
            this.changeProgressPage(player, holder, holder.page() - 1);
        } else if (config.paginationEnabled() && rawSlot == config.nextSlot() && holder.page() < config.pageCount()) {
            this.changeProgressPage(player, holder, holder.page() + 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof SellInventoryHolder holder)) return;
        Player player = holder.player();
        if (holder.consumeSuppressedClose()) return;
        if (holder.isProgressGui()) {
            if (event.getReason() != InventoryCloseEvent.Reason.PLAYER) return;
            if (!this.module.isActive()) return;
            if (holder.parentKind() == SellInventoryHolder.Kind.MULTIPLIER) {
                this.module.core().scheduler().entityLater(player, () -> {
                    if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                        this.openMultiplierGui(player);
                    }
                }, null, 1L);
            } else {
                this.module.core().scheduler().entityLater(player, () -> {
                    if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                        this.openSellGui(player);
                    }
                }, null, 1L);
            }
            return;
        }
        if (holder.isMultiplierGui()) {
            return;
        }
        if (event.getReason() == InventoryCloseEvent.Reason.DISCONNECT || player.isDead()) {
            if (!holder.markProcessed()) return;
            this.returnAllSlots(player, holder);
            return;
        }
        this.transactions.sellItems(player, holder);
    }

    private void returnAllSlots(@NotNull Player player, @NotNull SellInventoryHolder holder) {
        Inventory inventory = holder.getInventory();
        List<ItemStack> items = new ArrayList<>();
        for (int slot : holder.sellSlots()) {
            ItemStack stack = inventory.getItem(slot);
            if (stack == null || stack.isEmpty() || stack.getType().isAir()) continue;
            inventory.setItem(slot, null);
            items.add(stack);
        }
        this.transactions.returnItems(player, items);
    }

    private Component buildTitle(@NotNull Player player, double total) {
        String standard = MoneyFormat.formatStandard(total);
        String compact = MoneyFormat.formatCompact(total);
        return this.module.core().lang().parse(this.module.guiConfig().title(), player,
            Placeholder.parsed("currency_prefix", "<green>$"),
            Placeholder.unparsed("currency_suffix", ""),
            Placeholder.unparsed("price_formatted", compact),
            Placeholder.unparsed("price_compact", compact),
            Placeholder.unparsed("price", standard),
            Placeholder.unparsed("total", standard),
            Placeholder.unparsed("total_formatted", compact),
            Placeholder.unparsed("money", standard),
            Placeholder.unparsed("money_formatted", compact));
    }

    private Component buildProgressTitle(@NotNull Player player, @NotNull SellCategory category, int page, int maxPage) {
        SellGuiConfig.CategoryButton button = this.module.guiConfig().categoryButton(category);
        String configuredName = button != null ? button.item().name() : "";
        String sectionName = SellProgress.configuredCategoryLabel(category, configuredName);
        return this.module.core().lang().parse(this.module.guiConfig().progress().title(), player,
            Placeholder.parsed("section", "<dark_gray>" + sectionName + "</dark_gray>"),
            Placeholder.unparsed("current_page", Integer.toString(page)),
            Placeholder.unparsed("max_page", Integer.toString(maxPage)));
    }
}
