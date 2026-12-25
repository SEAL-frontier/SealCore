package sealmc.swe3tie.sealcore.core.cuboid;

import io.papermc.paper.event.entity.EntityMoveEvent;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;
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

/** Silent, event-level spawn and AFK protection. Players can still move, use commands and open plugin menus. */
public final class SpawnProtectionListener implements Listener {
    private final CuboidStore areas;
    @Nullable
    private final TempBlockService tempBlocks;
    @Nullable
    private final LangService lang;

    public SpawnProtectionListener(CuboidStore areas) {
        this(areas, null, null);
    }

    public SpawnProtectionListener(CuboidStore areas, @Nullable TempBlockService tempBlocks) {
        this(areas, tempBlocks, null);
    }

    public SpawnProtectionListener(CuboidStore areas, @Nullable TempBlockService tempBlocks, @Nullable LangService lang) {
        this.areas = areas;
        this.tempBlocks = tempBlocks;
        this.lang = lang;
    }

    private boolean frozen(Block block) {
        return this.areas.isProtected(block);
    }

    private boolean frozen(org.bukkit.Location at) {
        return this.areas.isProtected(at);
    }

    private boolean allowsPvp(org.bukkit.Location at) {
        return this.areas.allowsPvp(at);
    }

    private Player resolvePlayerAttacker(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    private boolean isAllowedPvpDamage(EntityDamageEvent e) {
        if (!(e instanceof EntityDamageByEntityEvent byEntity)) return false;
        if (!(e.getEntity() instanceof Player victim)) return false;
        Player attacker = resolvePlayerAttacker(byEntity.getDamager());
        if (attacker == null || attacker.equals(victim)) return false;
        return allowsPvp(attacker.getLocation()) && allowsPvp(victim.getLocation());
    }

    private static boolean isReplaceable(Material type) {
        return type.isAir()
            || type == Material.LIGHT
            || type == Material.WATER
            || type == Material.LAVA
            || type == Material.SHORT_GRASS
            || type == Material.TALL_GRASS
            || type == Material.FERN
            || type == Material.LARGE_FERN
            || type == Material.DEAD_BUSH
            || type == Material.SNOW
            || type == Material.VINE
            || type == Material.GLOW_LICHEN
            || type == Material.FIRE
            || type == Material.SOUL_FIRE;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block block = e.getBlock();
        if (this.tempBlocks != null && this.tempBlocks.removeIfTracked(block)) {
            return;
        }
        if (frozen(block)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Block block = e.getBlock();
        String worldName = block.getWorld().getName();
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();
        boolean nearKoth = this.areas.isNearKoth(worldName, x, y, z, 1);

        if (this.tempBlocks != null && (allowsPvp(block.getLocation()) || nearKoth)) {
            if (e instanceof BlockMultiPlaceEvent multi) {
                boolean allValid = multi.getReplacedBlockStates().stream()
                    .allMatch(state -> {
                        Block b = state.getBlock();
                        boolean okZone = allowsPvp(b.getLocation()) || this.areas.isNearKoth(b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), 1);
                        return okZone && isReplaceable(state.getType());
                    });
                if (!allValid) {
                    e.setCancelled(true);
                    return;
                }
                if (nearKoth && !this.tempBlocks.canPlaceInKoth(block, block.getType())) {
                    e.setCancelled(true);
                    if (this.lang != null) this.lang.sendActionBar(e.getPlayer(), "core.koth.block-blocked");
                    return;
                }
                for (var state : multi.getReplacedBlockStates()) {
                    Block b = state.getBlock();
                    boolean inKoth = this.areas.isNearKoth(b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), 1);
                    this.tempBlocks.track(b, e.getPlayer().getUniqueId(), b.getType(), inKoth, state.getBlockData());
                }
                return;
            }
            if (nearKoth && !this.tempBlocks.canPlaceInKoth(block, block.getType())) {
                e.setCancelled(true);
                if (this.lang != null) this.lang.sendActionBar(e.getPlayer(), "core.koth.block-blocked");
                return;
            }
            if (isReplaceable(e.getBlockReplacedState().getType())) {
                this.tempBlocks.track(block, e.getPlayer().getUniqueId(), block.getType(), nearKoth,
                    e.getBlockReplacedState().getBlockData());
                return;
            }
        }
        if (frozen(block) || e instanceof BlockMultiPlaceEvent multi
            && multi.getReplacedBlockStates().stream().anyMatch(state -> frozen(state.getBlock()))) e.setCancelled(true);
    }

    private static boolean isFunctionalBlock(Block block) {
        var data = block.getBlockData();
        if (data instanceof org.bukkit.block.data.Openable
            || data instanceof org.bukkit.block.data.Powerable
            || data instanceof org.bukkit.block.data.type.Switch
            || data instanceof org.bukkit.block.data.type.Sign
            || data instanceof org.bukkit.block.data.type.WallSign
            || data instanceof org.bukkit.block.data.type.HangingSign
            || data instanceof org.bukkit.block.data.type.WallHangingSign
            || data instanceof org.bukkit.block.data.type.Bed
            || data instanceof org.bukkit.block.data.type.RespawnAnchor
            || data instanceof org.bukkit.block.data.type.NoteBlock
            || data instanceof org.bukkit.block.data.type.Jukebox
            || data instanceof org.bukkit.block.data.type.Lectern
            || data instanceof org.bukkit.block.data.type.Furnace
            || data instanceof org.bukkit.block.data.type.BrewingStand
            || data instanceof org.bukkit.block.data.type.Dispenser
            || data instanceof org.bukkit.block.data.type.Hopper
            || data instanceof org.bukkit.block.data.type.Chest
            || data instanceof org.bukkit.block.data.type.EnderChest
            || data instanceof org.bukkit.block.data.type.Barrel
            || data instanceof org.bukkit.block.data.type.Crafter) {
            return true;
        }
        Material type = block.getType();
        return type == Material.ANVIL || type == Material.CHIPPED_ANVIL || type == Material.DAMAGED_ANVIL
            || type == Material.CRAFTING_TABLE || type == Material.ENCHANTING_TABLE
            || type == Material.GRINDSTONE || type == Material.STONECUTTER
            || type == Material.LOOM || type == Material.CARTOGRAPHY_TABLE
            || type == Material.SMITHING_TABLE || type == Material.BEACON
            || type == Material.SHULKER_BOX || type.name().endsWith("_SHULKER_BOX");
    }

    // Interact may arrive pre-cancelled by vanilla (including wand clicks), so always deny block uses.
    // Inside PVP/KOTH cuboids, allow placing blocks and using items (food, pearls, bows, shields),
    // and only block interacting with functional arena blocks (containers, doors, switches).
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        if (allowsPvp(e.getPlayer().getLocation())) {
            Block clicked = e.getClickedBlock();
            if (clicked != null && frozen(clicked) && isFunctionalBlock(clicked)) {
                boolean placingWhileSneaking = e.getPlayer().isSneaking()
                    && e.getItem() != null && e.getItem().getType().isBlock();
                if (!placingWhileSneaking) {
                    e.setUseInteractedBlock(Event.Result.DENY);
                }
            }
            return;
        }
        if (frozen(e.getPlayer().getLocation())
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
        if (frozen(e.getRightClicked().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractAt(PlayerInteractAtEntityEvent e) { onEntityInteract(e); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (frozen(e.getRightClicked().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) { if (frozen(e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent e) { if (frozen(e.getEntity().getLocation())) e.setCancelled(true); }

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
        if (frozen(e.getLocation()) || e.getBlocks().stream().anyMatch(b -> frozen(b.getBlock()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCook(BlockCookEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    private boolean frozenInventory(Inventory inventory) {
        // Personal inventories (player inventory, 2x2 crafting, creative) report the player's location.
        // Do not call getHolder(), which may read a tile entity.
        InventoryType type = inventory.getType();
        if (type == InventoryType.CRAFTING || type == InventoryType.PLAYER || type == InventoryType.CREATIVE) {
            return false;
        }
        var at = inventory.getLocation();
        return at != null && frozen(at);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent e) {
        if (frozenInventory(e.getSource()) || frozenInventory(e.getDestination())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryPickup(InventoryPickupItemEvent e) {
        if (frozenInventory(e.getInventory()) || frozen(e.getItem().getLocation())) e.setCancelled(true);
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
        if (!(e.getEntity() instanceof Player) && (frozen(e.getFrom())
            || e.getTo() != null && frozen(e.getTo()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPortal(EntityPortalEvent e) { onEntityTeleport(e); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityBlockInteract(EntityInteractEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent e) {
        if (frozen(e.getLocation())) e.setCancelled(true);
        else e.blockList().removeIf(this::frozen);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent e) {
        if (frozen(e.getBlock())) e.setCancelled(true);
        else e.blockList().removeIf(this::frozen);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!frozen(e.getEntity().getLocation())) return;
        if (isAllowedPvpDamage(e)) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (!frozen(e.getDamager().getLocation())) return;
        if (isAllowedPvpDamage(e)) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCombust(EntityCombustEvent e) { if (frozen(e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpawn(EntitySpawnEvent e) {
        if (!(e.getEntity() instanceof Player) && frozen(e.getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent e) { if (frozen(e.getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) { if (frozen(e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(EntityMoveEvent e) {
        if (!(e.getEntity() instanceof Player) && (frozen(e.getFrom())
            || frozen(e.getTo()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) { if (frozen(e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) { if (frozen(e.getPlayer().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) { if (frozen(e.getItem().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent e) { if (frozen(e.getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemDespawn(ItemDespawnEvent e) { if (frozen(e.getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMerge(ItemMergeEvent e) {
        if (frozen(e.getEntity().getLocation())
            || frozen(e.getTarget().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrime(ExplosionPrimeEvent e) { if (frozen(e.getEntity().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTntPrime(TNTPrimeEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNote(NotePlayEvent e) { if (frozen(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVehicleCreate(org.bukkit.event.vehicle.VehicleCreateEvent e) {
        if (frozen(e.getVehicle().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent e) {
        if (e.getEntity().getShooter() instanceof Player shooter && allowsPvp(shooter.getLocation())) {
            Entity hit = e.getHitEntity();
            if (hit instanceof Player victim && allowsPvp(victim.getLocation())) return;
            if (hit == null && e.getHitBlock() != null && allowsPvp(e.getHitBlock().getLocation())) return;
        }
        if (frozen(e.getEntity().getLocation())
            || e.getHitBlock() != null && frozen(e.getHitBlock())
            || e.getHitEntity() != null && frozen(e.getHitEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPvpDeathLowest(PlayerDeathEvent e) {
        if (!this.areas.isPvp(e.getEntity().getLocation())) return;
        e.setKeepInventory(true);
        e.setKeepLevel(true);
        e.setDroppedExp(0);
        e.getDrops().clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPvpDeathHighest(PlayerDeathEvent e) {
        if (!this.areas.isPvp(e.getEntity().getLocation())) return;
        e.setKeepInventory(true);
        e.setKeepLevel(true);
        e.setDroppedExp(0);
        e.getDrops().clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent e) { if (frozen(e.getVehicle().getLocation())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent e) { if (frozen(e.getVehicle().getLocation())) e.setCancelled(true); }
}
