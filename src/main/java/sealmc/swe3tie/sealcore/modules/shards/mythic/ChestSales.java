package sealmc.swe3tie.sealcore.modules.shards.mythic;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.modules.economy.*;
import sealmc.swe3tie.sealcore.modules.economy.util.ContainerHelper;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

final class ChestSales {
    private final MythicTools tools;
    private final ToolListener listener;
    private final SealCore core;
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();

    ChestSales(MythicTools tools, ToolListener listener) {
        this.tools = tools;
        this.listener = listener;
        this.core = tools.module.core();
    }

    void start(Player p, Block block, String uuid) {
        if (!(core.modules().find("economy") instanceof EconomyModule economy) || !economy.isActive()
            || economy.currency() == null || !economy.currency().supportsOnlineDeposit("money") || economy.priceService().allWorthItems().isEmpty()) {
            core.lang().send(p, MythicTools.LANG + "unavailable");
            return;
        }
        UUID id = p.getUniqueId();
        if (!pending.add(id)) return;
        var location = block.getLocation();
        var material = block.getType();
        try {
            var store = economy.progressStore();
            store.load(id).whenComplete((progress, error) -> {
                if (!tools.active()) {
                    pending.remove(id);
                    return;
                }
                var task = core.scheduler().entity(p, () -> {
                    try {
                        if (!tools.active() || !p.isOnline()) return;
                        if (error != null || !economy.isActive() || economy.progressStore() != store) {
                            core.lang().send(p, MythicTools.LANG + "failed");
                            return;
                        }
                        if (p.getWorld() != location.getWorld() || p.getLocation().distanceSquared(location) > 64
                            || !Bukkit.isOwnedByCurrentRegion(location, 1) || !location.isChunkLoaded()
                            || block.getType() != material) return;
                        sell(p, block, uuid, economy, progress);
                    } catch (RuntimeException ex) {
                        failed(p, ex);
                    } finally {
                        pending.remove(id);
                    }
                }, () -> pending.remove(id));
                if (!task.isScheduled()) pending.remove(id);
            });
        } catch (RuntimeException ex) {
            pending.remove(id);
            failed(p, ex);
        }
    }

    private void failed(Player p, RuntimeException ex) {
        core.getLogger().log(Level.WARNING, "Chest sale for " + p.getUniqueId(), ex);
        core.lang().send(p, MythicTools.LANG + "failed");
    }

    private boolean accessible(Player p, Block b, ItemStack axe) {
        if (!(b.getState(false) instanceof Chest chest) || chest.isLocked() || chest.getLootTable() != null
            || b.getRelative(BlockFace.UP).getType().isOccluding()) return false;
        var click = new PlayerInteractEvent(p, Action.RIGHT_CLICK_BLOCK, axe.clone(), b, BlockFace.UP, EquipmentSlot.HAND);
        return listener.allowed(click) && click.useInteractedBlock() != Event.Result.DENY
            && click.useItemInHand() != Event.Result.DENY && listener.allowed(new BlockBreakEvent(b, p));
    }

    private static List<Block> halves(Inventory inventory) {
        if (inventory instanceof DoubleChestInventory pair) {
            return List.of(pair.getLeftSide().getLocation().getBlock(), pair.getRightSide().getLocation().getBlock());
        }
        return List.of(inventory.getLocation().getBlock());
    }

    private void sell(Player p, Block b, String uuid, EconomyModule economy, Map<SellCategory, Double> progress) {
        var axe = p.getInventory().getItemInMainHand();
        if (!tools.same(axe, uuid) || !tools.usable(p, axe, ToolType.AMETHYST_SELL_AXE)) return;
        if (!(b.getState(false) instanceof Chest chest) || chest.isLocked() || chest.getLootTable() != null) return;
        var blocks = halves(chest.getInventory());
        for (Block half : blocks) if (!accessible(p, half, axe)) return;
        if (!(b.getState(false) instanceof Chest live)) return;
        var inventory = live.getInventory();
        if (!blocks.equals(halves(inventory)) || !tools.same(p.getInventory().getItemInMainHand(), uuid)) return;

        axe = p.getInventory().getItemInMainHand();
        if (!tools.active() || !economy.isActive() || !tools.usable(p, axe, ToolType.AMETHYST_SELL_AXE)) return;
        var currency = economy.currency();
        if (currency == null || !currency.supportsOnlineDeposit("money") || economy.priceService().allWorthItems().isEmpty()) {
            core.lang().send(p, MythicTools.LANG + "unavailable");
            return;
        }
        var reserved = new LinkedHashMap<Integer, ItemStack>();
        var history = new ArrayList<SellHistoryStore.RecordItem>();
        var totals = new EnumMap<SellCategory, Double>(SellCategory.class);
        int count = 0;
        double total = 0;
        long now = System.currentTimeMillis();
        var prices = economy.priceService();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack == null || stack.isEmpty() || tools.isMythicTool(stack) || ContainerHelper.isContainer(stack)) continue;
            double base = prices.getItemPrice(stack);
            var category = prices.category(stack);
            if (category == null || base <= 0 || !Double.isFinite(base)) continue;
            double paid = base * SellProgress.multiplier(progress.getOrDefault(category, 0D));
            if (paid <= 0 || !Double.isFinite(total + paid)) {
                core.lang().send(p, MythicTools.LANG + "failed");
                return;
            }
            total += paid;
            count = Math.addExact(count, stack.getAmount());
            totals.merge(category, paid, Double::sum);
            reserved.put(slot, stack.clone());
            var name = stack.getItemMeta().displayName();
            history.add(new SellHistoryStore.RecordItem(stack.getType(),
                name == null ? null : PlainTextComponentSerializer.plainText().serialize(name),
                ContainerHelper.extractPotionType(stack), category, stack.getAmount(), paid, now));
        }
        if (count > 0) {
            double payout = total;
            if (!commit(reserved, inventory::setItem, () -> currency.depositOnline(p, "money", payout, "sell-axe"))) {
                core.lang().send(p, MythicTools.LANG + "failed");
                return;
            }
            record(economy, p.getUniqueId(), totals, history);
        }
        if (count > 0 || tools.module.config().getBoolean("mythic-tools.consume-empty-sale", true)) {
            tools.consume(p, axe);
        }
        core.lang().send(p, MythicTools.LANG + "sold", Placeholder.unparsed("count", Integer.toString(count)),
            Placeholder.unparsed("money", MoneyFormat.formatStandard(total)));
        ToolListener.sound(b);
        blocks.forEach(ToolListener::outline);
    }

    // Single owning-thread critical section. Never enclose history, effects or feedback in rollback.
    static <T> boolean commit(Map<Integer, T> slots, java.util.function.BiConsumer<Integer, T> write,
                              java.util.function.BooleanSupplier credit) {
        boolean paid = false;
        try {
            for (int slot : slots.keySet()) write.accept(slot, null);
            paid = credit.getAsBoolean();
            return paid;
        } finally {
            if (!paid) slots.forEach(write);
        }
    }

    private void record(EconomyModule economy, UUID id, Map<SellCategory, Double> totals,
                        List<SellHistoryStore.RecordItem> history) {
        try {
            totals.forEach((category, value) -> economy.progressStore().add(id, category, value)
                .whenComplete((v, ex) -> logFailure(id, ex)));
            economy.sellHistoryStore().record(id, history).whenComplete((v, ex) -> logFailure(id, ex));
        } catch (RuntimeException ex) {
            logFailure(id, ex);
        }
    }

    private void logFailure(UUID id, Throwable ex) {
        if (ex != null) core.getLogger().log(Level.WARNING, "Could not record paid chest sale for " + id, ex);
    }
}
