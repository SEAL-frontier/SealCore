package sealmc.swe3tie.sealcore.modules.rtp;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.teleport.WarmupService;

import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

/**
 * Coordinates live world/border checks, eager background spot caching, shared 5s warmup,
 * and Folia-safe async RTP teleports.
 */
public final class RtpService {

    private static final int[][] CHUNK_OFFSETS_OVERWORLD = {
        {3, 3},
        {11, 3},
        {3, 11},
        {11, 11}
    };

    private static final int[][] CHUNK_OFFSETS_SPARSE = {
        {2, 2}, {10, 2},
        {6, 6}, {14, 6},
        {2, 10}, {10, 10},
        {6, 14}, {14, 14}
    };

    private final RtpModule module;
    private final SealCore core;
    private final RtpSpotCache cache = new RtpSpotCache();
    private final AtomicLong cacheEpoch = new AtomicLong();
    private final Map<RtpDimension, AtomicInteger> inFlightProbes = new EnumMap<>(RtpDimension.class);
    private final Set<UUID> pendingTeleports = ConcurrentHashMap.newKeySet();

    public RtpService(@NotNull RtpModule module) {
        this.module = module;
        this.core = module.core();
        for (RtpDimension dim : RtpDimension.values()) {
            this.inFlightProbes.put(dim, new AtomicInteger());
        }
    }

    @Nullable
    public World resolveWorld(@NotNull RtpDimension dim) {
        RtpConfig cfg = this.module.rtpConfig();
        RtpConfig.DimensionConfig dimCfg = cfg.dimension(dim);
        if (!dimCfg.enabled()) return null;

        if (dim == RtpDimension.THE_END && !Bukkit.getAllowEnd()) return null;
        if (dim == RtpDimension.NETHER && !Bukkit.getAllowNether()) return null;

        if (dimCfg.worldName().isBlank()) return null;
        return Bukkit.getWorld(dimCfg.worldName());
    }

    public boolean isAccessible(@NotNull RtpDimension dim) {
        return this.resolveWorld(dim) != null;
    }

    @NotNull
    public RtpCoordinates.BorderBounds liveBounds(@NotNull World world) {
        WorldBorder border = world.getWorldBorder();
        Location center = border.getCenter();
        return new RtpCoordinates.BorderBounds(center.getX(), center.getZ(), border.getSize() / 2.0);
    }

    public boolean isInsideLiveBorder(@NotNull World world, int x, int z) {
        RtpConfig cfg = this.module.rtpConfig();
        double bx = x + 0.5;
        double bz = z + 0.5;
        if (!this.liveBounds(world).isInside(bx, bz, cfg.borderMargin(), cfg.maxRadius())) {
            return false;
        }
        return world.getWorldBorder().isInside(new Location(world, bx, 64.0, bz));
    }

    public void tickRefill() {
        if (!this.module.isActive()) return;
        RtpConfig cfg = this.module.rtpConfig();
        this.cache.purgeExpiredCooldowns(cfg.cooldownSeconds(), System.currentTimeMillis());
        int targetSize = cfg.cache().sizePerDimension();
        if (targetSize <= 0) return;
        int maxInFlight = cfg.cache().maxInFlightPerDimension();
        long epoch = this.cacheEpoch.get();

        for (RtpDimension dim : RtpDimension.values()) {
            World world = this.resolveWorld(dim);
            if (world == null) continue;
            AtomicInteger counter = this.inFlightProbes.get(dim);
            if (counter == null) continue;

            while (true) {
                int inFlight = counter.get();
                if (inFlight >= maxInFlight) break;
                if (this.cache.size(dim) + inFlight >= targetSize) break;
                if (!counter.compareAndSet(inFlight, inFlight + 1)) continue;

                this.probeForCacheAsync(dim, world, counter, epoch, 0, cfg.maxAttempts());
            }
        }
    }

    public void teleport(@NotNull Player player, @NotNull RtpDimension dim) {
        if (!this.module.isActive()) return;

        WarmupService warmup = this.core.warmup();
        if (warmup.isInCombatBlocked(player)) {
            warmup.sendCombatBlocked(player);
            return;
        }

        World world = this.resolveWorld(dim);
        if (world == null) {
            this.sendErrorWithSound(player, "rtp.world-locked", Placeholder.unparsed("world", dim.displayName()));
            return;
        }

        RtpConfig cfg = this.module.rtpConfig();
        UUID uuid = player.getUniqueId();
        boolean bypassCooldown = player.isOp()
            || player.hasPermission("sealcore.admin")
            || player.hasPermission(cfg.bypassPermission());
        if (!bypassCooldown && cfg.cooldownSeconds() > 0L) {
            long remaining = this.cache.remainingCooldownSeconds(uuid, cfg.cooldownSeconds(), System.currentTimeMillis());
            if (remaining > 0L) {
                this.sendErrorWithSound(player, "rtp.cooldown", Placeholder.unparsed("seconds", String.valueOf(remaining)));
                return;
            }
        }

        if (warmup.isWarmingUp(uuid) || !this.pendingTeleports.add(uuid)) {
            this.sendErrorWithSound(player, "core.warmup.already-teleporting");
            return;
        }

        CompletableFuture<RtpSpotCache.CachedSpot> preparedSpot = new CompletableFuture<>();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicBoolean spotReclaimed = new AtomicBoolean(false);

        Runnable onStartPrepare = () -> this.resolveSpotForTeleport(
            dim,
            world,
            preparedSpot,
            cancelled,
            spotReclaimed,
            Math.max(0, cfg.cache().sizePerDimension())
        );

        Runnable onCancel = () -> {
            cancelled.set(true);
            this.pendingTeleports.remove(uuid);
            RtpSpotCache.CachedSpot unused = preparedSpot.getNow(null);
            if (unused != null && spotReclaimed.compareAndSet(false, true)) {
                this.cache.offer(dim, unused, this.module.rtpConfig().cache().sizePerDimension());
            }
        };

        boolean started = warmup.begin(
            "rtp",
            player,
            onStartPrepare,
            completedPlayer -> this.completeAfterWarmup(completedPlayer, dim, world, preparedSpot, cancelled, bypassCooldown, true),
            onCancel
        );
        if (!started) {
            cancelled.set(true);
            this.pendingTeleports.remove(uuid);
        }
    }

    public void onPlayerQuit(@NotNull UUID playerId) {
        this.pendingTeleports.remove(playerId);
    }

    public void clearSpotCache() {
        this.cacheEpoch.incrementAndGet();
        this.cache.clearSpots();
    }

    public void clearAll() {
        this.cacheEpoch.incrementAndGet();
        this.cache.clear();
        this.pendingTeleports.clear();
    }

    private void resolveSpotForTeleport(
        @NotNull RtpDimension dim,
        @NotNull World world,
        @NotNull CompletableFuture<RtpSpotCache.CachedSpot> target,
        @NotNull AtomicBoolean cancelled,
        @NotNull AtomicBoolean spotReclaimed,
        int remainingCacheBudget
    ) {
        if (cancelled.get() || !this.module.isActive()) {
            target.complete(null);
            return;
        }

        RtpConfig cfg = this.module.rtpConfig();
        if (remainingCacheBudget > 0) {
            long ttlMs = cfg.cache().ttlSeconds() * 1000L;
            long nowMs = System.currentTimeMillis();
            RtpSpotCache.CachedSpot spot = this.cache.pollValid(
                dim,
                world.getName(),
                candidate -> this.isInsideLiveBorder(world, candidate.x(), candidate.z()),
                ttlMs,
                nowMs
            );

            if (spot != null) {
                this.verifyCachedSpotAsync(dim, world, spot, target, cancelled, spotReclaimed, remainingCacheBudget - 1);
                return;
            }
        }

        this.liveSearchAsync(dim, world, target, cancelled, spotReclaimed, 0, cfg.maxAttempts());
    }

    private void verifyCachedSpotAsync(
        @NotNull RtpDimension dim,
        @NotNull World world,
        @NotNull RtpSpotCache.CachedSpot spot,
        @NotNull CompletableFuture<RtpSpotCache.CachedSpot> target,
        @NotNull AtomicBoolean cancelled,
        @NotNull AtomicBoolean spotReclaimed,
        int remainingCacheBudget
    ) {
        RtpConfig cfg = this.module.rtpConfig();
        int cx = spot.x() >> 4;
        int cz = spot.z() >> 4;
        try {
            world.getChunkAtAsync(cx, cz, cfg.generateChunks()).whenComplete((chunk, err) -> {
                if (cancelled.get() || !this.module.isActive()) {
                    if (spotReclaimed.compareAndSet(false, true)) {
                        this.cache.offer(dim, spot, this.module.rtpConfig().cache().sizePerDimension());
                    }
                    target.complete(null);
                    return;
                }
                if (err != null || chunk == null) {
                    this.resolveSpotForTeleport(dim, world, target, cancelled, spotReclaimed, remainingCacheBudget);
                    return;
                }

                Location loc = new Location(world, spot.x() + 0.5, spot.y(), spot.z() + 0.5);
                try {
                    this.core.scheduler().at(loc, () -> {
                        if (cancelled.get() || !this.module.isActive()) {
                            if (spotReclaimed.compareAndSet(false, true)) {
                                this.cache.offer(dim, spot, this.module.rtpConfig().cache().sizePerDimension());
                            }
                            target.complete(null);
                            return;
                        }
                        if (this.isInsideLiveBorder(world, spot.x(), spot.z())
                            && RtpCoordinates.isSafeSpot(dim, worldColumn(world), spot.x(), spot.y(), spot.z())) {
                            this.completeOrReclaim(dim, spot, target, cancelled, spotReclaimed);
                            this.triggerSingleRefill(dim, world);
                        } else {
                            this.resolveSpotForTeleport(dim, world, target, cancelled, spotReclaimed, remainingCacheBudget);
                        }
                    });
                } catch (Throwable t) {
                    target.completeExceptionally(t);
                }
            });
        } catch (Throwable t) {
            target.completeExceptionally(t);
        }
    }

    private void liveSearchAsync(
        @NotNull RtpDimension dim,
        @NotNull World world,
        @NotNull CompletableFuture<RtpSpotCache.CachedSpot> target,
        @NotNull AtomicBoolean cancelled,
        @NotNull AtomicBoolean spotReclaimed,
        int attempt,
        int maxAttempts
    ) {
        if (cancelled.get() || !this.module.isActive() || attempt >= maxAttempts) {
            target.complete(null);
            return;
        }

        RtpConfig cfg = this.module.rtpConfig();
        RtpCoordinates.BlockXZ sample = this.liveBounds(world).sampleRandom(
            ThreadLocalRandom.current(),
            cfg.minRadius(),
            cfg.borderMargin(),
            cfg.maxRadius()
        );
        int cx = sample.x() >> 4;
        int cz = sample.z() >> 4;

        try {
            world.getChunkAtAsync(cx, cz, cfg.generateChunks()).whenComplete((chunk, err) -> {
                if (cancelled.get() || !this.module.isActive()) {
                    target.complete(null);
                    return;
                }
                if (err != null || chunk == null) {
                    this.liveSearchAsync(dim, world, target, cancelled, spotReclaimed, attempt + 1, maxAttempts);
                    return;
                }

                Location regionLoc = new Location(world, (cx << 4) + 8.0, 64.0, (cz << 4) + 8.0);
                try {
                    this.core.scheduler().at(regionLoc, () -> {
                        if (cancelled.get() || !this.module.isActive()) {
                            target.complete(null);
                            return;
                        }
                        RtpSpotCache.CachedSpot spot = this.findSafeSpotInChunk(dim, world, cx, cz);
                        if (spot != null) {
                            this.completeOrReclaim(dim, spot, target, cancelled, spotReclaimed);
                        } else {
                            this.liveSearchAsync(dim, world, target, cancelled, spotReclaimed, attempt + 1, maxAttempts);
                        }
                    });
                } catch (Throwable t) {
                    target.completeExceptionally(t);
                }
            });
        } catch (Throwable t) {
            target.completeExceptionally(t);
        }
    }

    private void completeOrReclaim(
        @NotNull RtpDimension dim,
        @NotNull RtpSpotCache.CachedSpot spot,
        @NotNull CompletableFuture<RtpSpotCache.CachedSpot> target,
        @NotNull AtomicBoolean cancelled,
        @NotNull AtomicBoolean spotReclaimed
    ) {
        if (cancelled.get()) {
            if (spotReclaimed.compareAndSet(false, true)) {
                this.cache.offer(dim, spot, this.module.rtpConfig().cache().sizePerDimension());
            }
            target.complete(null);
            return;
        }
        target.complete(spot);
        if (cancelled.get() && spotReclaimed.compareAndSet(false, true)) {
            this.cache.offer(dim, spot, this.module.rtpConfig().cache().sizePerDimension());
        }
    }

    private void completeAfterWarmup(
        @NotNull Player player,
        @NotNull RtpDimension dim,
        @NotNull World world,
        @NotNull CompletableFuture<RtpSpotCache.CachedSpot> preparedSpot,
        @NotNull AtomicBoolean cancelled,
        boolean bypassCooldown,
        boolean allowRelocateRetry
    ) {
        UUID uuid = player.getUniqueId();
        preparedSpot.whenComplete((spot, err) -> {
            if (cancelled.get() || !this.module.isActive() || !player.isOnline()) {
                this.pendingTeleports.remove(uuid);
                return;
            }
            if (err != null || spot == null) {
                this.pendingTeleports.remove(uuid);
                if (err != null) {
                    this.core.getLogger().log(Level.WARNING, "Failed to resolve RTP destination in " + world.getName(), err);
                } else {
                    this.core.getLogger().warning("Could not find a safe RTP location in world '" + world.getName() + "'");
                }
                this.sendErrorWithSound(player, "rtp.failed");
                return;
            }

            RtpConfig cfg = this.module.rtpConfig();
            int cx = spot.x() >> 4;
            int cz = spot.z() >> 4;
            world.getChunkAtAsync(cx, cz, cfg.generateChunks()).whenComplete((chunk, chunkErr) -> {
                if (cancelled.get() || !this.module.isActive() || !player.isOnline()) {
                    this.pendingTeleports.remove(uuid);
                    return;
                }
                if (chunkErr != null || chunk == null) {
                    this.pendingTeleports.remove(uuid);
                    this.sendErrorWithSound(player, "rtp.failed");
                    return;
                }

                Location verifyLoc = new Location(world, spot.x() + 0.5, spot.y(), spot.z() + 0.5);
                try {
                    this.core.scheduler().at(verifyLoc, () -> {
                        if (cancelled.get() || !this.module.isActive() || !player.isOnline()) {
                            this.pendingTeleports.remove(uuid);
                            return;
                        }
                        WarmupService warmup = this.core.warmup();
                        if (warmup.isInCombatBlocked(player)) {
                            this.pendingTeleports.remove(uuid);
                            warmup.sendCombatBlocked(player);
                            return;
                        }
                        if (!this.isAccessible(dim)) {
                            this.pendingTeleports.remove(uuid);
                            this.sendErrorWithSound(player, "rtp.world-locked", Placeholder.unparsed("world", dim.displayName()));
                            return;
                        }
                        if (!this.isInsideLiveBorder(world, spot.x(), spot.z())
                            || !RtpCoordinates.isSafeSpot(dim, worldColumn(world), spot.x(), spot.y(), spot.z())) {
                            if (!allowRelocateRetry) {
                                this.pendingTeleports.remove(uuid);
                                this.sendErrorWithSound(player, "rtp.failed");
                                return;
                            }
                            CompletableFuture<RtpSpotCache.CachedSpot> retrySpot = new CompletableFuture<>();
                            AtomicBoolean retryReclaimed = new AtomicBoolean(false);
                            this.resolveSpotForTeleport(
                                dim,
                                world,
                                retrySpot,
                                cancelled,
                                retryReclaimed,
                                Math.max(0, this.module.rtpConfig().cache().sizePerDimension())
                            );
                            this.completeAfterWarmup(player, dim, world, retrySpot, cancelled, bypassCooldown, false);
                            return;
                        }

                        this.performTeleport(player, dim, world, spot, bypassCooldown);
                    });
                } catch (Throwable t) {
                    this.pendingTeleports.remove(uuid);
                    this.core.getLogger().log(Level.WARNING, "Failed to verify RTP spot on destination region", t);
                    this.sendErrorWithSound(player, "rtp.failed");
                }
            });
        });
    }

    private void performTeleport(
        @NotNull Player player,
        @NotNull RtpDimension dim,
        @NotNull World world,
        @NotNull RtpSpotCache.CachedSpot spot,
        boolean bypassCooldown
    ) {
        UUID uuid = player.getUniqueId();
        // Fixed 0f/0f yaw/pitch avoids reading player.getLocation() off the player's entity thread on Folia.
        Location destination = new Location(world, spot.x() + 0.5, spot.y(), spot.z() + 0.5, 0.0f, 0.0f);
        player.teleportAsync(destination).whenComplete((ok, err) -> {
            this.pendingTeleports.remove(uuid);
            if (err == null && Boolean.TRUE.equals(ok)) {
                RtpConfig cfg = this.module.rtpConfig();
                if (!bypassCooldown && cfg.cooldownSeconds() > 0L) {
                    this.cache.markCooldown(uuid, System.currentTimeMillis());
                }

                this.runOnEntity(player, () -> {
                    this.core.lang().send(player, "rtp.teleported.chat");
                    this.core.lang().sendActionBar(player, "rtp.teleported.actionbar");
                    player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                });
            } else {
                if (err != null) {
                    this.core.getLogger().log(Level.WARNING, "RTP teleportAsync failed for " + player.getName(), err);
                }
                this.sendErrorWithSound(player, "rtp.failed");
            }
        });
    }

    private void triggerSingleRefill(@NotNull RtpDimension dim, @NotNull World world) {
        RtpConfig cfg = this.module.rtpConfig();
        int targetSize = cfg.cache().sizePerDimension();
        if (targetSize <= 0 || this.cache.size(dim) >= targetSize) return;
        AtomicInteger counter = this.inFlightProbes.get(dim);
        if (counter == null) return;
        int current = counter.get();
        if (current >= cfg.cache().maxInFlightPerDimension()) return;
        if (counter.compareAndSet(current, current + 1)) {
            this.probeForCacheAsync(dim, world, counter, this.cacheEpoch.get(), 0, cfg.maxAttempts());
        }
    }

    private void probeForCacheAsync(
        @NotNull RtpDimension dim,
        @NotNull World world,
        @NotNull AtomicInteger counter,
        long epoch,
        int attempt,
        int maxAttempts
    ) {
        RtpConfig cfg = this.module.rtpConfig();
        if (!this.module.isActive() || epoch != this.cacheEpoch.get()
            || attempt >= maxAttempts || this.cache.size(dim) >= cfg.cache().sizePerDimension()) {
            counter.decrementAndGet();
            return;
        }

        RtpCoordinates.BlockXZ sample = this.liveBounds(world).sampleRandom(
            ThreadLocalRandom.current(),
            cfg.minRadius(),
            cfg.borderMargin(),
            cfg.maxRadius()
        );
        int cx = sample.x() >> 4;
        int cz = sample.z() >> 4;

        try {
            world.getChunkAtAsync(cx, cz, cfg.generateChunks()).whenComplete((chunk, err) -> {
                if (err != null || chunk == null || !this.module.isActive() || epoch != this.cacheEpoch.get()) {
                    counter.decrementAndGet();
                    return;
                }
                Location regionLoc = new Location(world, (cx << 4) + 8.0, 64.0, (cz << 4) + 8.0);
                try {
                    this.core.scheduler().at(regionLoc, () -> {
                        boolean handedOff = false;
                        try {
                            if (!this.module.isActive() || epoch != this.cacheEpoch.get()) return;
                            RtpSpotCache.CachedSpot spot = this.findSafeSpotInChunk(dim, world, cx, cz);
                            if (spot != null) {
                                this.cache.offer(dim, spot, this.module.rtpConfig().cache().sizePerDimension());
                            } else if (attempt + 1 < maxAttempts) {
                                handedOff = true;
                                this.probeForCacheAsync(dim, world, counter, epoch, attempt + 1, maxAttempts);
                            }
                        } finally {
                            if (!handedOff) {
                                counter.decrementAndGet();
                            }
                        }
                    });
                } catch (Throwable t) {
                    counter.decrementAndGet();
                }
            });
        } catch (Throwable t) {
            counter.decrementAndGet();
        }
    }

    @Nullable
    private RtpSpotCache.CachedSpot findSafeSpotInChunk(@NotNull RtpDimension dim, @NotNull World world, int cx, int cz) {
        RtpConfig cfg = this.module.rtpConfig();
        RtpConfig.DimensionConfig dimCfg = cfg.dimension(dim);
        int minY = Math.max(world.getMinHeight() + 1, dimCfg.minY());
        int maxY = Math.min(world.getMaxHeight() - 2, dimCfg.maxY());
        if (maxY < minY) return null;

        int[][] offsets = dim == RtpDimension.OVERWORLD ? CHUNK_OFFSETS_OVERWORLD : CHUNK_OFFSETS_SPARSE;
        RtpCoordinates.BlockColumn col = worldColumn(world);
        int baseX = cx << 4;
        int baseZ = cz << 4;
        int startIdx = ThreadLocalRandom.current().nextInt(offsets.length);
        long now = System.currentTimeMillis();

        for (int i = 0; i < offsets.length; i++) {
            int[] offset = offsets[(startIdx + i) % offsets.length];
            int bx = baseX + offset[0];
            int bz = baseZ + offset[1];
            if (!this.isInsideLiveBorder(world, bx, bz)) continue;

            OptionalInt safeY = RtpCoordinates.findSafeY(dim, col, bx, bz, minY, maxY);
            if (safeY.isPresent()) {
                return new RtpSpotCache.CachedSpot(world.getName(), bx, safeY.getAsInt(), bz, now);
            }
        }
        return null;
    }

    @NotNull
    private static RtpCoordinates.BlockColumn worldColumn(@NotNull World world) {
        return new RtpCoordinates.BlockColumn() {
            @Override
            public @NotNull Material materialAt(int x, int y, int z) {
                return world.getBlockAt(x, y, z).getType();
            }

            @Override
            public int highestSolidY(int x, int z) {
                return world.getHighestBlockYAt(x, z);
            }
        };
    }

    private void sendErrorWithSound(@NotNull Player player, @NotNull String key, @NotNull TagResolver... resolvers) {
        this.runOnEntity(player, () -> {
            this.core.lang().send(player, key, resolvers);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        });
    }

    private void runOnEntity(@NotNull Player player, @NotNull Runnable task) {
        if (this.core.scheduler().owns(player)) {
            if (player.isOnline()) task.run();
            return;
        }
        this.core.scheduler().entity(player, () -> {
            if (player.isOnline()) task.run();
        });
    }
}
