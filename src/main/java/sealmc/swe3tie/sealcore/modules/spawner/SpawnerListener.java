package sealmc.swe3tie.sealcore.modules.spawner;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.util.InventoryUtil;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Handles all world, protection, stacking, breaking, natural-spawner-disabling, and GUI events
 * for the {@code spawner} module.
 */
public final class SpawnerListener implements Listener {

    private final SpawnerModule module;

    public SpawnerListener(@NotNull SpawnerModule module) {
        this.module = module;
    }

    /** Disable mob spawning from ALL spawners (natural and SealCore-placed). */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onSpawnerSpawn(@NotNull SpawnerSpawnEvent event) {
        if (!this.module.isActive()) return;
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(@NotNull BlockPlaceEvent event) {
        if (!this.module.isActive() || !event.canBuild()) return;
        Block block = event.getBlockPlaced();
        if (block.getType() != Material.SPAWNER) return;

        Player player = event.getPlayer();
        if (!this.module.kingdoms().canBuild(player, block.getLocation())) {
            event.setCancelled(true);
            this.module.core().lang().send(player, "spawner.protected");
            return;
        }

        ItemStack hand = event.getItemInHand();
        SpawnerType type = SpawnerItems.readType(hand);
        if (type == null) return;

        SpawnerConfig cfg = this.module.spawnerConfig();
        int placeCount = 1;
        if (player.isSneaking() && player.getGameMode() != GameMode.CREATIVE) {
            placeCount = Math.max(1, Math.min(hand.getAmount(), cfg.maxStack()));
        }

        if (block.getState() instanceof CreatureSpawner state) {
            state.setSpawnedType(type.entityType());
            if (!state.update(false, false)) {
                event.setCancelled(true);
                return;
            }
        }

        if (placeCount > 1) {
            int extra = placeCount - 1;
            int remaining = hand.getAmount() - extra;
            if (remaining <= 0) {
                hand.setAmount(0);
            } else {
                hand.setAmount(remaining);
            }
        }

        SpawnerPos pos = toPos(block);
        SpawnerData data = new SpawnerData(pos, type, placeCount, Map.of());
        this.module.store().putAndSave(data);

        this.module.core().lang().sendActionBar(player, "spawner.placed",
            Placeholder.unparsed("amount", Integer.toString(placeCount)),
            Placeholder.unparsed("type", cfg.mobLabel(type)));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(@NotNull PlayerInteractEvent event) {
        if (!this.module.isActive()) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.SPAWNER) return;

        SpawnerPos pos = toPos(block);
        SpawnerData data = this.module.store().get(pos);
        // Natural / untracked spawners cannot open GUI or be stacked.
        if (data == null) return;

        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        SpawnerType handType = SpawnerItems.readType(hand);

        // Clicking a matching placed spawner while holding spawners stacks them (+1 normal, all that fit on shift).
        if (handType != null && handType == data.type()) {
            event.setCancelled(true);
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setUseItemInHand(Event.Result.DENY);

            if (!this.module.kingdoms().canBuild(player, block.getLocation())) {
                this.module.core().lang().send(player, "spawner.protected");
                return;
            }

            SpawnerConfig cfg = this.module.spawnerConfig();
            int want = player.isSneaking() ? hand.getAmount() : 1;
            int added = data.addStack(want, cfg.maxStack());
            if (added <= 0) {
                this.module.core().lang().sendActionBar(player, "spawner.stack-full",
                    Placeholder.unparsed("max", Integer.toString(cfg.maxStack())));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                return;
            }

            if (player.getGameMode() != GameMode.CREATIVE) {
                hand.setAmount(Math.max(0, hand.getAmount() - added));
            }
            this.module.store().saveAsync(data);
            SpawnerGui.refreshViewers(this.module, pos);
            player.playSound(player.getLocation(), Sound.BLOCK_IRON_PLACE, 0.7f, 1.15f);
            this.module.core().lang().sendActionBar(player, "spawner.stacked",
                Placeholder.unparsed("added", Integer.toString(added)),
                Placeholder.unparsed("amount", Integer.toString(data.stackCount())),
                Placeholder.unparsed("type", cfg.mobLabel(data.type())));
            return;
        }

        // Allow sneaking with another placeable block (e.g. hopper/chest) to place against the spawner.
        if (player.isSneaking() && !hand.isEmpty() && hand.getType().isBlock()) {
            return;
        }

        event.setCancelled(true);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);

        if (!this.module.kingdoms().canInteract(player, block.getLocation())) {
            this.module.core().lang().send(player, "spawner.protected");
            return;
        }

        player.playSound(player.getLocation(), Sound.BLOCK_IRON_DOOR_OPEN, 0.5f, 1.1f);
        SpawnerGui.open(player, data, this.module);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        if (!this.module.isActive()) return;
        Block block = event.getBlock();
        if (block.getType() != Material.SPAWNER) return;

        event.setDropItems(false);
        event.setExpToDrop(0);

        SpawnerPos pos = toPos(block);
        SpawnerData data = this.module.store().get(pos);
        // Natural / untracked spawners break cleanly and drop nothing even with Silk Touch.
        if (data == null) return;

        Player player = event.getPlayer();
        if (!this.module.kingdoms().canBuild(player, block.getLocation())) {
            event.setCancelled(true);
            this.module.core().lang().send(player, "spawner.protected");
            return;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();
        boolean hasSilkTouch = tool != null && tool.containsEnchantment(Enchantment.SILK_TOUCH);
        SpawnerConfig cfg = this.module.spawnerConfig();
        int requested = (hasSilkTouch && player.isSneaking()) ? cfg.shiftBreakAmount() : 1;

        int removed = data.removeStack(requested);
        if (hasSilkTouch && removed > 0 && player.getGameMode() != GameMode.CREATIVE) {
            List<ItemStack> drops = new ArrayList<>();
            int left = removed;
            while (left > 0) {
                int stackAmt = Math.min(64, left);
                drops.add(SpawnerItems.create(data.type(), stackAmt, cfg, this.module.core().lang()));
                left -= stackAmt;
            }
            InventoryUtil.giveOrDropAll(player, drops);
        }

        if (data.stackCount() > 0) {
            event.setCancelled(true);
            this.module.store().saveAsync(data);
            SpawnerGui.refreshViewers(this.module, pos);
            this.module.core().lang().sendActionBar(player, "spawner.broken-partial",
                Placeholder.unparsed("removed", Integer.toString(removed)),
                Placeholder.unparsed("amount", Integer.toString(data.stackCount())),
                Placeholder.unparsed("type", cfg.mobLabel(data.type())));
        } else {
            // Last spawner removed: delete block entry (remaining stored items are lost).
            this.module.store().removeAndDelete(pos);
            SpawnerGui.closeAllFor(this.module, pos);
            this.module.core().lang().sendActionBar(player, "spawner.broken-all",
                Placeholder.unparsed("removed", Integer.toString(removed)),
                Placeholder.unparsed("type", cfg.mobLabel(data.type())));
        }
    }

    /** Prevent non-player destruction from entity explosions (TNT, Creeper, Wither, etc.). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(@NotNull EntityExplodeEvent event) {
        if (!this.module.isActive()) return;
        this.stripProtectedSpawners(event.blockList());
    }

    /** Prevent non-player destruction from block explosions (beds, respawn anchors, etc.). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(@NotNull BlockExplodeEvent event) {
        if (!this.module.isActive()) return;
        this.stripProtectedSpawners(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(@NotNull BlockPistonExtendEvent event) {
        if (!this.module.isActive()) return;
        for (Block block : event.getBlocks()) {
            if (block.getType() == Material.SPAWNER && this.module.store().get(toPos(block)) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(@NotNull BlockPistonRetractEvent event) {
        if (!this.module.isActive()) return;
        for (Block block : event.getBlocks()) {
            if (block.getType() == Material.SPAWNER && this.module.store().get(toPos(block)) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(@NotNull EntityChangeBlockEvent event) {
        if (!this.module.isActive()) return;
        Block block = event.getBlock();
        if (block.getType() == Material.SPAWNER && this.module.store().get(toPos(block)) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof SpawnerGui.Holder holder)) return;
        if (!this.module.isActive()) {
            event.setCancelled(true);
            return;
        }
        SpawnerGui.handleClick(event, holder, this.module);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof SpawnerGui.Holder)) return;
        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= 0 && rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private void stripProtectedSpawners(@NotNull List<Block> blocks) {
        Iterator<Block> it = blocks.iterator();
        while (it.hasNext()) {
            Block block = it.next();
            if (block.getType() == Material.SPAWNER && this.module.store().get(toPos(block)) != null) {
                it.remove();
            }
        }
    }

    @NotNull
    private static SpawnerPos toPos(@NotNull Block block) {
        return new SpawnerPos(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }
}
