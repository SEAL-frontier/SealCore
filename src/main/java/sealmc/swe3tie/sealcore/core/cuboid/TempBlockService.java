package sealmc.swe3tie.sealcore.core.cuboid;

import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tracks player-placed blocks inside {@code PVP} and {@code KOTH} cuboids so players can break
 * their own placed blocks while keeping arena terrain protected.
 * <p>
 * Inside {@code KOTH} (plus a 1-block horizontal margin), solid blocks also enforce anti-blocking
 * rules (no stacking 2+ solid blocks vertically, headroom kept clear, per-player cap auto-expiring
 * the oldest block, and faster decay with crack animation stages {@code 0..9}).
 */
public final class TempBlockService {

    private static final double DAMAGE_VIEW_RADIUS_SQ = 48.0D * 48.0D;
    private static final long TICK_INTERVAL_TICKS = 10L;
    private static final int DEFAULT_LIGHT_LEVEL = 14;

    private static BlockData createLightBlockData() {
        BlockData data = Material.LIGHT.createBlockData();
        if (data instanceof org.bukkit.block.data.Levelled levelled) {
            levelled.setLevel(DEFAULT_LIGHT_LEVEL);
        }
        return data;
    }

    private static void restoreLightOrOriginal(@NotNull Block block, @Nullable BlockData originalData) {
        if (originalData != null && originalData.getMaterial() == Material.LIGHT) {
            block.setBlockData(originalData.clone(), false);
        } else {
            block.setBlockData(createLightBlockData(), false);
        }
    }

    public record BlockKey(@NotNull UUID worldId, int x, int y, int z) {
    }

    private static final class TrackedBlock {
        final BlockKey key;
        final String worldName;
        final int sourceId;
        @Nullable final UUID ownerId;
        final boolean solid;
        final boolean kothZone;
        @Nullable final BlockData originalData;
        final long placedAtMs;
        final long durationMs;
        volatile int lastStage = -1;

        TrackedBlock(
            @NotNull BlockKey key,
            @NotNull String worldName,
            int sourceId,
            @Nullable UUID ownerId,
            boolean solid,
            boolean kothZone,
            @Nullable BlockData originalData,
            long placedAtMs,
            long durationMs
        ) {
            this.key = key;
            this.worldName = worldName;
            this.sourceId = sourceId;
            this.ownerId = ownerId;
            this.solid = solid;
            this.kothZone = kothZone;
            this.originalData = originalData;
            this.placedAtMs = placedAtMs;
            this.durationMs = Math.max(1_000L, durationMs);
        }
    }

    private final SealCore core;
    private final Map<BlockKey, TrackedBlock> tracked = new ConcurrentHashMap<>();
    private final AtomicInteger sourceIdGen = new AtomicInteger(1_000_000_000);
    private SealTask tickTask;

    public TempBlockService(@NotNull SealCore core) {
        this.core = core;
    }

    public void start() {
        this.stop();
        this.tickTask = this.core.scheduler().globalTimer(this::tick, TICK_INTERVAL_TICKS, TICK_INTERVAL_TICKS);
    }

    public void stop() {
        if (this.tickTask != null) {
            this.tickTask.cancel();
            this.tickTask = null;
        }
        List<TrackedBlock> remaining = new ArrayList<>(this.tracked.values());
        this.tracked.clear();
        for (TrackedBlock entry : remaining) {
            World world = Bukkit.getWorld(entry.worldName);
            if (world == null) continue;
            Location loc = new Location(world, entry.key.x(), entry.key.y(), entry.key.z());
            this.broadcastDamage(loc, 0.0f, entry.sourceId);
            if (!world.isChunkLoaded(entry.key.x() >> 4, entry.key.z() >> 4)) continue;
            try {
                Block block = world.getBlockAt(entry.key.x(), entry.key.y(), entry.key.z());
                if (!block.getType().isAir()) {
                    restoreLightOrOriginal(block, entry.originalData);
                }
            } catch (RuntimeException ignored) {
                // On Folia shutdown, region ownership may not belong to the disabling thread
            }
        }
    }

    /**
     * Checks whether placing {@code material} at {@code block} inside/near a {@code KOTH} cuboid
     * violates anti-blocking rules (no vertical stacking into walls, must keep 2 blocks headroom above).
     * Walk-through utility blocks like {@code COBWEB} or non-solid blocks always pass.
     */
    public boolean canPlaceInKoth(@NotNull Block block, @NotNull Material material) {
        if (!isBlockingSolid(material)) {
            return true;
        }
        UUID worldId = block.getWorld().getUID();
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();

        boolean stackedBelow = this.isTrackedSolid(worldId, x, y - 1, z);
        boolean stackedAbove = this.isTrackedSolid(worldId, x, y + 1, z);
        boolean headroom1Clear = !isBlockingSolid(block.getWorld().getBlockAt(x, y + 1, z).getType());
        boolean headroom2Clear = !isBlockingSolid(block.getWorld().getBlockAt(x, y + 2, z).getType());

        return isKothPlacementAllowed(true, stackedBelow, stackedAbove, headroom1Clear && headroom2Clear);
    }

    /** Pure anti-wall / headroom predicate so rules can be unit-tested without Bukkit. */
    public static boolean isKothPlacementAllowed(
        boolean blockingSolid,
        boolean stackedOnTempSolidBelow,
        boolean stackedUnderTempSolidAbove,
        boolean hasTwoBlockHeadroomAbove
    ) {
        if (!blockingSolid) return true;
        if (stackedOnTempSolidBelow || stackedUnderTempSolidAbove) return false;
        return hasTwoBlockHeadroomAbove;
    }

    /** Returns {@code true} for solid blocks that physically obstruct player movement (excludes cobwebs and light blocks). */
    public static boolean isBlockingSolid(@NotNull Material material) {
        if (material == Material.COBWEB || material == Material.LIGHT || material.isAir()) return false;
        return material.isSolid();
    }

    /** Tracks a player-placed block for decay and player breaking. */
    public void track(@NotNull Block block) {
        this.track(block, null, block.getType(), false, null);
    }

    /** Tracks a player-placed block with owner, KoTH-zone cap/decay semantics, and optional replaced BlockData. */
    public void track(
        @NotNull Block block,
        @Nullable UUID ownerId,
        @NotNull Material placedType,
        boolean kothZone,
        @Nullable BlockData originalData
    ) {
        long durationSeconds = kothZone
            ? this.core.settings().koth().tempBlockSeconds()
            : this.core.settings().pvpTempBlockSeconds();
        long durationMs = Math.max(1L, durationSeconds) * 1_000L;
        boolean solid = isBlockingSolid(placedType);

        if (kothZone && ownerId != null) {
            this.enforcePerPlayerCap(ownerId, this.core.settings().koth().maxBlocksPerPlayer());
        }

        BlockKey key = keyOf(block);
        int sourceId = this.sourceIdGen.incrementAndGet();
        TrackedBlock previous = this.tracked.put(
            key,
            new TrackedBlock(key, block.getWorld().getName(), sourceId, ownerId, solid, kothZone, originalData, System.currentTimeMillis(), durationMs)
        );
        if (previous != null) {
            this.broadcastDamage(block.getLocation(), 0.0f, previous.sourceId);
        }
    }

    /** Auto-breaks the oldest active KoTH blocks owned by {@code ownerId} so a player never exceeds {@code maxBlocks}. */
    private void enforcePerPlayerCap(@NotNull UUID ownerId, int maxBlocks) {
        int cap = Math.max(1, maxBlocks);
        List<TrackedBlock> owned = new ArrayList<>();
        for (TrackedBlock entry : this.tracked.values()) {
            if (entry.kothZone && ownerId.equals(entry.ownerId)) {
                owned.add(entry);
            }
        }
        int excess = owned.size() - (cap - 1);
        if (excess <= 0) return;

        owned.sort(Comparator.comparingLong(e -> e.placedAtMs));
        for (int i = 0; i < excess; i++) {
            TrackedBlock oldest = owned.get(i);
            if (this.tracked.remove(oldest.key, oldest)) {
                this.breakEntry(oldest);
            }
        }
    }

    /** Removes a tracked block when broken by a player; returns {@code true} if it was player-placed. */
    public boolean removeIfTracked(@NotNull Block block) {
        TrackedBlock removed = this.tracked.remove(keyOf(block));
        if (removed == null) return false;
        Location loc = block.getLocation();
        this.broadcastDamage(loc, 0.0f, removed.sourceId);
        BlockData original = removed.originalData != null ? removed.originalData.clone() : null;
        this.core.scheduler().atLater(loc, () -> {
            if (block.getType().isAir()) {
                restoreLightOrOriginal(block, original);
            }
        }, 1L);
        return true;
    }

    public boolean isTracked(@NotNull Block block) {
        return this.tracked.containsKey(keyOf(block));
    }

    private boolean isTrackedSolid(@NotNull UUID worldId, int x, int y, int z) {
        TrackedBlock entry = this.tracked.get(new BlockKey(worldId, x, y, z));
        return entry != null && entry.solid;
    }

    private void tick() {
        if (!this.core.isEnabled() || this.tracked.isEmpty()) return;
        long now = System.currentTimeMillis();

        for (TrackedBlock entry : new ArrayList<>(this.tracked.values())) {
            World world = Bukkit.getWorld(entry.worldName);
            if (world == null) {
                this.tracked.remove(entry.key, entry);
                continue;
            }
            long elapsed = Math.max(0L, now - entry.placedAtMs);
            if (elapsed >= entry.durationMs) {
                if (this.tracked.remove(entry.key, entry)) {
                    this.breakEntry(entry);
                }
                continue;
            }

            int stage = computeBreakStage(elapsed, entry.durationMs);
            if (stage > entry.lastStage) {
                entry.lastStage = stage;
                Location loc = new Location(world, entry.key.x(), entry.key.y(), entry.key.z());
                float progress = stageProgress(stage);
                this.broadcastDamage(loc, progress, entry.sourceId);
            }
        }
    }

    private void breakEntry(@NotNull TrackedBlock entry) {
        World world = Bukkit.getWorld(entry.worldName);
        if (world == null) return;
        Location loc = new Location(world, entry.key.x(), entry.key.y(), entry.key.z());
        this.broadcastDamage(loc, 0.0f, entry.sourceId);
        this.core.scheduler().at(loc, () -> {
            if (!world.isChunkLoaded(entry.key.x() >> 4, entry.key.z() >> 4)) return;
            Block block = world.getBlockAt(entry.key.x(), entry.key.y(), entry.key.z());
            Material type = block.getType();
            if (type.isAir()) return;
            world.playEffect(loc, Effect.STEP_SOUND, type);
            restoreLightOrOriginal(block, entry.originalData);
        });
    }

    private void broadcastDamage(@NotNull Location loc, float progress, int sourceId) {
        World world = loc.getWorld();
        if (world == null) return;
        double cx = loc.getBlockX() + 0.5D;
        double cy = loc.getBlockY() + 0.5D;
        double cz = loc.getBlockZ() + 0.5D;
        for (Player player : world.getPlayers()) {
            if (!player.isOnline()) continue;
            this.core.scheduler().entity(player, () -> {
                if (!player.isOnline() || !player.getWorld().equals(world)) return;
                Location pLoc = player.getLocation();
                double dx = pLoc.getX() - cx;
                double dy = pLoc.getY() - cy;
                double dz = pLoc.getZ() - cz;
                if ((dx * dx + dy * dy + dz * dz) <= DAMAGE_VIEW_RADIUS_SQ) {
                    player.sendBlockDamage(loc, progress, sourceId);
                }
            });
        }
    }

    /** Maps elapsed decay time into Minecraft crack stage {@code 0..9}. Pure and unit-testable. */
    public static int computeBreakStage(long elapsedMs, long durationMs) {
        if (durationMs <= 0L || elapsedMs <= 0L) return 0;
        double fraction = Math.min(0.9999D, (double) elapsedMs / (double) durationMs);
        return Math.clamp((int) Math.floor(fraction * 10.0D), 0, 9);
    }

    /** Converts crack stage {@code 0..9} to Paper {@code sendBlockDamage} progress in {@code (0, 1]}. */
    public static float stageProgress(int stage) {
        int clamped = Math.clamp(stage, 0, 9);
        return (clamped + 1) / 10.0f;
    }

    @NotNull
    private static BlockKey keyOf(@NotNull Block block) {
        return new BlockKey(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }
}
