package sealmc.swe3tie.sealcore.modules.shards.mythic;

import org.bukkit.Bukkit;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.*;

import java.util.HashSet;
import java.util.Set;

public final class ToolInventories implements Listener {
    private final MythicTools tools;

    public ToolInventories(MythicTools tools) {
        this.tools = tools;
    }

    public void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) schedule(player, false);
    }

    private void schedule(Player player, boolean refreshHands) {
        tools.module.core().scheduler().entity(player, () -> {
            if (!tools.active() || !player.isOnline()) return;
            var inv = player.getInventory();
            Set<String> seen = new HashSet<>();
            boolean remove = tools.module.config().getBoolean("mythic-tools.remove-player-duplicates");
            for (int slot = 0; slot < inv.getSize(); slot++) {
                var stack = inv.getItem(slot);
                if (!tools.isMythicTool(stack)) continue;
                if (remove && !seen.add(tools.identify(stack))) {
                    inv.setItem(slot, null);
                    continue;
                }
                check(player, stack, refreshHands || (slot != inv.getHeldItemSlot() && slot != 40));
            }
            var top = player.getOpenInventory().getTopInventory();
            if (top.equals(player.getEnderChest()) || physical(top)) scanContainer(top, player);
        });
    }

    private static boolean physical(Inventory inv) {
        if (inv instanceof DoubleChestInventory pair) return physical(pair.getLeftSide()) && physical(pair.getRightSide());
        var location = inv.getLocation();
        if (location == null || !Bukkit.isOwnedByCurrentRegion(location)) return false;
        return inv.getHolder(false) instanceof Container container && container.isPlaced();
    }

    private void scanContainer(Inventory inv, Player player) {
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (tools.isMythicTool(stack)) check(player, stack, true);
        }
    }

    private void check(Player player, ItemStack stack, boolean refresh) {
        var type = tools.type(stack);
        tools.identify(stack);
        if (tools.spent(stack, type)) tools.destroy(player, stack, type);
        else if (refresh) tools.updateItemLore(stack);
    }

    @EventHandler public void join(PlayerJoinEvent e) { schedule(e.getPlayer(), true); }
    @EventHandler(ignoreCancelled = true)
    public void held(PlayerItemHeldEvent e) { schedule(e.getPlayer(), true); }

    @EventHandler(ignoreCancelled = true)
    public void open(InventoryOpenEvent e) {
        if (e.getPlayer() instanceof Player p) schedule(p, true);
    }

    @EventHandler(ignoreCancelled = true)
    public void click(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p) schedule(p, true);
    }

    @EventHandler(ignoreCancelled = true)
    public void pickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p) || !tools.isMythicTool(e.getItem().getItemStack())) return;
        if (expirePickup(e.getItem(), p)) e.setCancelled(true);
        else schedule(p, true);
    }

    @EventHandler(ignoreCancelled = true)
    public void pickup(InventoryPickupItemEvent e) {
        if (expirePickup(e.getItem(), null)) e.setCancelled(true);
    }

    private boolean expirePickup(org.bukkit.entity.Item drop, Player player) {
        ItemStack item = drop.getItemStack();
        var type = tools.type(item);
        if (type == null) return false;
        if (!tools.spent(item, type)) {
            tools.identify(item);
            tools.updateItemLore(item);
            drop.setItemStack(item);
            return false;
        }
        drop.remove();
        if (player != null) tools.feedback(player, type.timed ? "expired" : "exhausted", org.bukkit.Sound.ENTITY_ITEM_BREAK);
        return true;
    }

    @EventHandler(ignoreCancelled = true)
    public void move(InventoryMoveItemEvent e) {
        var item = e.getItem();
        var type = tools.type(item);
        if (type == null) return;
        // A cancelled move restores the source after this event. Inspect the live block next tick.
        boolean spent = tools.spent(item, type);
        if (spent) e.setCancelled(true);
        Inventory inv = spent ? e.getSource() : e.getDestination();
        if (!physical(inv)) return;
        var location = inv.getLocation();
        tools.module.core().scheduler().at(location, () -> {
            if (tools.active() && location.isChunkLoaded() && location.getBlock().getState(false) instanceof Container c) {
                var current = c.getInventory();
                if (physical(current)) scanContainer(current, null);
            }
        });
    }
}
