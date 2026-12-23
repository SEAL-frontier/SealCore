package sealmc.swe3tie.sealcore.core.cuboid;

import io.papermc.paper.event.entity.EntityMoveEvent;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.world.StructureGrowEvent;

import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Type;

/** Silent, event-level spawn freeze. Players can still move, use commands and open plugin menus. */
public final class SpawnProtectionListener implements Listener {
    private final CuboidStore areas;

    public SpawnProtectionListener(CuboidStore areas) {
        this.areas = areas;
    }

    private boolean frozen(Block block) {
        return this.areas.isSpawn(block);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (frozen(e.getBlock()) || e instanceof BlockMultiPlaceEvent multi
            && multi.getReplacedBlockStates().stream().anyMatch(state -> frozen(state.getBlock()))) e.setCancelled(true);
    }

    // Interact may arrive pre-cancelled by vanilla (including wand clicks), so always deny both uses.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        if (this.areas.contains(Type.SPAWN, e.getPlayer().getLocation())
            || e.getClickedBlock() != null && frozen(e.getClickedBlock())) {
            e.setUseInteractedBlock(Event.Result.DENY);
            e.setUseItemInHand(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) { if (frozen(e.getBlock()) || frozen(e.getBlockClicked())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) { if (frozen(e.getBlock()) || frozen(e.getBlockClicked())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHarvest(PlayerHarvestBlockEvent e) { if (frozen(e.getHarvestedBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent e) {
        if (this.areas.contains(Type.SPAWN, e.getRightClicked().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractAt(PlayerInteractAtEntityEvent e) { onEntityInteract(e); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (this.areas.contains(Type.SPAWN, e.getRightClicked().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) { if (this.areas.contains(Type.SPAWN, e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent e) { if (this.areas.contains(Type.SPAWN, e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) { if (frozen(e.getBlock()) || frozen(e.getToBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPhysics(BlockPhysicsEvent e) { if (frozen(e.getBlock()) || frozen(e.getSourceBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRedstone(BlockRedstoneEvent e) { if (frozen(e.getBlock())) e.setNewCurrent(e.getOldCurrent()); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (frozen(e.getBlock()) || frozen(e.getBlock().getRelative(e.getDirection()))
            || e.getBlocks().stream().anyMatch(b -> frozen(b) || frozen(b.getRelative(e.getDirection())))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (frozen(e.getBlock()) || frozen(e.getBlock().getRelative(e.getDirection()))
            || e.getBlocks().stream().anyMatch(b -> frozen(b) || frozen(b.getRelative(e.getDirection().getOppositeFace())))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onForm(BlockFormEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) { if (frozen(e.getBlock()) || frozen(e.getSource())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFade(BlockFadeEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLeaves(LeavesDecayEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMoisture(MoistureChangeEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent e) {
        if (frozen(e.getBlock()) || e.getBlocks().stream().anyMatch(b -> frozen(b.getBlock()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStructure(StructureGrowEvent e) {
        if (this.areas.contains(Type.SPAWN, e.getLocation()) || e.getBlocks().stream().anyMatch(b -> frozen(b.getBlock()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCook(BlockCookEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    private boolean frozenInventory(Inventory inventory) {
        // Plugin inventories have no location; do not call getHolder(), which may read a tile entity.
        var at = inventory.getLocation();
        return at != null && this.areas.contains(Type.SPAWN, at);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent e) {
        if (frozenInventory(e.getSource()) || frozenInventory(e.getDestination())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryPickup(InventoryPickupItemEvent e) {
        if (frozenInventory(e.getInventory()) || this.areas.contains(Type.SPAWN, e.getItem().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent e) {
        if (frozenInventory(e.getInventory())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent e) {
        if (frozenInventory(e.getView().getTopInventory())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent e) {
        if (frozenInventory(e.getView().getTopInventory())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSmelt(FurnaceSmeltEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFuel(FurnaceBurnEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBrew(BrewEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBrewingFuel(BrewingStandFuelEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityTeleport(EntityTeleportEvent e) {
        if (!(e.getEntity() instanceof Player) && (this.areas.contains(Type.SPAWN, e.getFrom())
            || e.getTo() != null && this.areas.contains(Type.SPAWN, e.getTo()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPortal(EntityPortalEvent e) { onEntityTeleport(e); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityBlockInteract(EntityInteractEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent e) {
        if (this.areas.contains(Type.SPAWN, e.getLocation())) e.setCancelled(true);
        else e.blockList().removeIf(this::frozen);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent e) {
        if (frozen(e.getBlock())) e.setCancelled(true);
        else e.blockList().removeIf(this::frozen);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) { if (this.areas.contains(Type.SPAWN, e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (this.areas.contains(Type.SPAWN, e.getDamager().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCombust(EntityCombustEvent e) { if (this.areas.contains(Type.SPAWN, e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpawn(EntitySpawnEvent e) {
        if (!(e.getEntity() instanceof Player) && this.areas.contains(Type.SPAWN, e.getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent e) { if (this.areas.contains(Type.SPAWN, e.getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) { if (this.areas.contains(Type.SPAWN, e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(EntityMoveEvent e) {
        if (!(e.getEntity() instanceof Player) && (this.areas.contains(Type.SPAWN, e.getFrom())
            || this.areas.contains(Type.SPAWN, e.getTo()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) { if (this.areas.contains(Type.SPAWN, e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) { if (this.areas.contains(Type.SPAWN, e.getPlayer().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) { if (this.areas.contains(Type.SPAWN, e.getItem().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent e) { if (this.areas.contains(Type.SPAWN, e.getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemDespawn(ItemDespawnEvent e) { if (this.areas.contains(Type.SPAWN, e.getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMerge(ItemMergeEvent e) {
        if (this.areas.contains(Type.SPAWN, e.getEntity().getLocation())
            || this.areas.contains(Type.SPAWN, e.getTarget().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrime(ExplosionPrimeEvent e) { if (this.areas.contains(Type.SPAWN, e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTntPrime(TNTPrimeEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNote(NotePlayEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVehicleCreate(org.bukkit.event.vehicle.VehicleCreateEvent e) {
        if (this.areas.contains(Type.SPAWN, e.getVehicle().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent e) {
        if (this.areas.contains(Type.SPAWN, e.getEntity().getLocation())
            || e.getHitBlock() != null && frozen(e.getHitBlock())
            || e.getHitEntity() != null && this.areas.contains(Type.SPAWN, e.getHitEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent e) { if (this.areas.contains(Type.SPAWN, e.getVehicle().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent e) { if (this.areas.contains(Type.SPAWN, e.getVehicle().getLocation())) e.setCancelled(true); }
}
