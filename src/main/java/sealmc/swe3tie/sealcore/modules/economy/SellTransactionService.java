package sealmc.swe3tie.sealcore.modules.economy;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.core.util.InventoryUtil;
import sealmc.swe3tie.sealcore.modules.economy.gui.SellInventoryHolder;
import sealmc.swe3tie.sealcore.modules.economy.util.ContainerHelper;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.stats.StatsModule;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Executes {@code /sell} payouts, progress updates, history writes, and rollbacks. */
final class SellTransactionService {

    private final EconomyModule module;
    private volatile ProgressStore progressStore;
    private volatile SellHistoryStore sellHistoryStore;

    SellTransactionService(@NotNull EconomyModule module) {
        this.module = module;
    }

    void setProgressStore(@NotNull ProgressStore progressStore) {
        this.progressStore = progressStore;
    }

    void setSellHistoryStore(@NotNull SellHistoryStore sellHistoryStore) {
        this.sellHistoryStore = sellHistoryStore;
    }

    private record PendingSoldItem(
        @NotNull Material material,
        @Nullable String customName,
        @Nullable String potionType,
        @NotNull SellCategory category,
        int amount,
        double basePrice
    ) {
        PendingSoldItem merge(int addAmount, double addPrice) {
            return new PendingSoldItem(this.material, this.customName, this.potionType, this.category, this.amount + addAmount, this.basePrice + addPrice);
        }
    }

    private static void recordPending(@NotNull Map<String, PendingSoldItem> map,
                                      @NotNull Material mat, @Nullable String name, @Nullable String potionType,
                                      @NotNull SellCategory cat, int amount, double price,
                                      @Nullable String enchantSignature) {
        String key = cat.id() + ":" + mat.name() + ":" + (potionType != null ? potionType : "")
            + ":" + (enchantSignature != null ? enchantSignature : "")
            + ":" + (name != null ? name : "");
        map.compute(key, (k, existing) -> existing == null
            ? new PendingSoldItem(mat, name, potionType, cat, amount, price)
            : existing.merge(amount, price));
    }

    private static @Nullable String enchantSignature(@NotNull ItemStack stack) {
        if (stack.getType() != Material.ENCHANTED_BOOK || !stack.hasItemMeta()) return null;
        if (!(stack.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta meta)) return null;
        if (meta.getStoredEnchants().isEmpty()) return null;
        java.util.TreeMap<String, Integer> sorted = new java.util.TreeMap<>();
        meta.getStoredEnchants().forEach((ench, lvl) -> sorted.put(ench.getKey().asString(), lvl));
        return sorted.toString();
    }

    void sellItems(@NotNull Player player, @NotNull SellInventoryHolder holder) {
        if (!holder.markProcessed()) return;
        Inventory inventory = holder.getInventory();
        EnumMap<SellCategory, Double> baseTotals = new EnumMap<>(SellCategory.class);
        Map<String, PendingSoldItem> soldMap = new LinkedHashMap<>();
        List<ItemStack> plainUnsellable = new ArrayList<>();
        List<ItemStack> modifiedContainers = new ArrayList<>();
        List<ItemStack> rollbackItems = new ArrayList<>();
        for (int slot : holder.sellSlots()) {
            ItemStack stack = inventory.getItem(slot);
            if (stack == null || stack.isEmpty() || stack.getType().isAir()) continue;
            inventory.setItem(slot, null);
            int stackAmount = Math.max(1, stack.getAmount());

            if (ContainerHelper.isShulkerBox(stack)) {
                List<ItemStack> inner = ContainerHelper.getShulkerItems(stack);
                if (!inner.isEmpty()) {
                    ContainerHelper.ContainerResult result = ContainerHelper.processContainerContents(inner, this.module.priceService());
                    ItemStack returnShulker = stack.clone();
                    if (!result.totals().isEmpty() && ContainerHelper.setShulkerItems(returnShulker, result.remainingUnsellable())) {
                        result.totals().forEach((cat, amt) -> baseTotals.merge(cat, amt * stackAmount, Double::sum));
                        for (ContainerHelper.SoldContainerItem sold : result.soldItems()) {
                            recordPending(soldMap, sold.material(), sold.customName(), sold.potionType(),
                                sold.category(), sold.amount() * stackAmount, sold.basePrice() * stackAmount, null);
                        }
                        modifiedContainers.add(returnShulker);
                        rollbackItems.add(stack);
                    } else {
                        plainUnsellable.add(stack);
                    }
                    continue;
                }
            } else if (ContainerHelper.isBundle(stack)) {
                List<ItemStack> inner = ContainerHelper.getBundleItems(stack);
                if (!inner.isEmpty()) {
                    ContainerHelper.ContainerResult result = ContainerHelper.processContainerContents(inner, this.module.priceService());
                    ItemStack returnBundle = stack.clone();
                    if (!result.totals().isEmpty() && ContainerHelper.setBundleItems(returnBundle, result.remainingUnsellable())) {
                        result.totals().forEach((cat, amt) -> baseTotals.merge(cat, amt * stackAmount, Double::sum));
                        for (ContainerHelper.SoldContainerItem sold : result.soldItems()) {
                            recordPending(soldMap, sold.material(), sold.customName(), sold.potionType(),
                                sold.category(), sold.amount() * stackAmount, sold.basePrice() * stackAmount, null);
                        }
                        modifiedContainers.add(returnBundle);
                        rollbackItems.add(stack);
                    } else {
                        plainUnsellable.add(stack);
                    }
                    continue;
                }
            }

            double itemTotal = this.module.priceService().getItemPrice(stack);
            SellCategory category = this.module.priceService().category(stack);
            if (Double.isFinite(itemTotal) && itemTotal > 0D && category != null) {
                baseTotals.merge(category, itemTotal, Double::sum);
                String customName = stack.hasItemMeta() && stack.getItemMeta().hasDisplayName() && stack.getItemMeta().displayName() != null
                    ? net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(stack.getItemMeta().displayName())
                    : null;
                String potionType = ContainerHelper.extractPotionType(stack);
                recordPending(soldMap, stack.getType(), customName, potionType, category, stackAmount, itemTotal, enchantSignature(stack));
                rollbackItems.add(stack);
            } else {
                plainUnsellable.add(stack);
            }
        }
        this.returnItems(player, plainUnsellable);
        if (baseTotals.isEmpty()) return;
        if (this.module.currency() == null || this.progressStore == null) {
            this.module.core().getLogger().warning("Could not complete /sell for " + player.getName() + ": economy service or store unavailable; returning items.");
            this.returnItems(player, rollbackItems);
            return;
        }
        UUID playerId = player.getUniqueId();
        ProgressStore store = this.progressStore;
        SellHistoryStore historyStore = this.sellHistoryStore;
        CompletableFuture<Map<SellCategory, Double>> loaded = store.load(playerId);
        loaded.thenCompose(progress -> {
            EnumMap<SellCategory, Double> paidByCategory = new EnumMap<>(SellCategory.class);
            for (Map.Entry<SellCategory, Double> entry : baseTotals.entrySet()) {
                double multiplier = SellProgress.multiplier(progress.getOrDefault(entry.getKey(), 0D));
                paidByCategory.put(entry.getKey(), entry.getValue() * multiplier);
            }
            double total = paidByCategory.values().stream().mapToDouble(Double::doubleValue).sum();
            CurrencyService currency = this.module.currency();
            if (currency == null || !Double.isFinite(total) || total <= 0D) {
                return CompletableFuture.completedFuture(0D);
            }
            return currency.deposit(playerId, "money", total, "sell").thenApply(success -> {
                if (!Boolean.TRUE.equals(success)) return 0D;

                // Deposit already succeeded: never roll back items if progress/history SQL writes fail.
                if (historyStore != null && !soldMap.isEmpty()) {
                    long now = System.currentTimeMillis();
                    List<SellHistoryStore.RecordItem> historyItems = new ArrayList<>(soldMap.size());
                    for (PendingSoldItem item : soldMap.values()) {
                        double mult = SellProgress.multiplier(progress.getOrDefault(item.category(), 0D));
                        historyItems.add(new SellHistoryStore.RecordItem(
                            item.material(),
                            item.customName(),
                            item.potionType(),
                            item.category(),
                            item.amount(),
                            item.basePrice() * mult,
                            now
                        ));
                    }
                    historyStore.record(playerId, historyItems).exceptionally(ex -> {
                        this.module.core().getLogger().log(java.util.logging.Level.WARNING,
                            "Failed to record sell history for " + playerId, ex);
                        return null;
                    });
                }

                for (Map.Entry<SellCategory, Double> entry : paidByCategory.entrySet()) {
                    store.add(playerId, entry.getKey(), entry.getValue()).exceptionally(ex -> {
                        this.module.core().getLogger().log(java.util.logging.Level.WARNING,
                            "Failed to update sell progress for " + playerId + " (" + entry.getKey() + ")", ex);
                        return null;
                    });
                }
                StatsModule.recordSold(this.module.core(), playerId, player.getName(), total);
                return total;
            });
        }).whenComplete((total, error) -> {
            if (error != null || total == null || !Double.isFinite(total) || !(total > 0D)) {
                if (error != null) {
                    this.module.core().getLogger().log(java.util.logging.Level.WARNING,
                        "Failed to process /sell for " + player.getName() + "; returning items.", error);
                } else {
                    this.module.core().getLogger().warning("Deposit failed or yielded 0 for /sell by " + player.getName() + "; returning items.");
                }
                this.module.core().scheduler().entity(player,
                    () -> this.returnItems(player, rollbackItems),
                    () -> this.module.core().getLogger().severe("Player " + player.getName() + " disconnected before /sell rollback items could be returned."));
                return;
            }
            this.module.core().scheduler().entity(player, () -> {
                this.returnItems(player, modifiedContainers);
                this.sendSold(player, total);
            }, () -> this.module.core().getLogger().warning("Player " + player.getName() + " disconnected before modified /sell containers could be returned."));
        });
    }

    void returnItems(@NotNull Player player, @NotNull List<ItemStack> items) {
        InventoryUtil.giveOrDropAll(player, items);
    }

    private void sendSold(@NotNull Player player, double total) {
        String standard = MoneyFormat.formatStandard(total);
        String compact = MoneyFormat.formatCompact(total);
        var lang = this.module.core().lang();
        lang.send(player, "economy.sell.sold.chat", Placeholder.unparsed("money", standard), Placeholder.unparsed("money_formatted", compact),
            Placeholder.unparsed("total", standard), Placeholder.unparsed("total_formatted", compact));
        lang.sendActionBar(player, "economy.sell.sold.actionbar",
            Placeholder.unparsed("money", standard), Placeholder.unparsed("money_formatted", compact),
            Placeholder.unparsed("total", standard), Placeholder.unparsed("total_formatted", compact));
    }
}
