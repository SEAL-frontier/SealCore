package sealmc.swe3tie.sealcore.core.teleport;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.CoreSettings;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;
import sealmc.swe3tie.sealcore.modules.combat.CombatModule;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Shared teleport warmup service available across all modules ({@code teleport}, {@code rtp}, {@code home}, etc.).
 * <p>
 * Runs per-entity region timers (Folia-safe), renders countdown actionbars, and cancels pending
 * teleports when a player moves blocks, takes damage, enters combat, or quits.
 */
public final class WarmupService implements Listener {

    public enum CancelReason {
        MOVED,
        DAMAGED,
        COMBAT,
        QUIT,
        RETIRED,
        DISABLED
    }

    private static final class WarmupSession {
        final String ownerId;
        final UUID playerId;
        final UUID worldId;
        final int startX;
        final int startY;
        final int startZ;
        final AtomicInteger remainingSeconds;
        final Consumer<Player> onComplete;
        final Runnable onCancel;
        final AtomicBoolean finished = new AtomicBoolean(false);
        volatile SealTask timerTask;

        WarmupSession(
            @NotNull String ownerId,
            @NotNull UUID playerId,
            @NotNull UUID worldId,
            int startX,
            int startY,
            int startZ,
            int seconds,
            @NotNull Consumer<Player> onComplete,
            @Nullable Runnable onCancel
        ) {
            this.ownerId = ownerId;
            this.playerId = playerId;
            this.worldId = worldId;
            this.startX = startX;
            this.startY = startY;
            this.startZ = startZ;
            this.remainingSeconds = new AtomicInteger(seconds);
            this.onComplete = onComplete;
            this.onCancel = onCancel;
        }
    }

    private final SealCore core;
    private final Map<UUID, WarmupSession> active = new ConcurrentHashMap<>();

    public WarmupService(@NotNull SealCore core) {
        this.core = core;
    }

    public void install() {
        this.core.getServer().getPluginManager().registerEvents(this, this.core);
    }

    public boolean isWarmingUp(@NotNull UUID playerId) {
        return this.active.containsKey(playerId);
    }

    public boolean isInCombatBlocked(@NotNull Player player) {
        if (this.core.modules().find("combat") instanceof CombatModule combat && combat.isActive()) {
            if (combat.isInCombat(player.getUniqueId())
                && !player.isOp()
                && !player.hasPermission("sealcore.admin")
                && !player.hasPermission(combat.combatConfig().bypassPermission())) {
                return true;
            }
        }
        return false;
    }

    public void sendCombatBlocked(@NotNull Player player) {
        if (!(this.core.modules().find("combat") instanceof CombatModule combat) || !combat.isActive()) {
            return;
        }
        int timeLeft = combat.timeLeftSeconds(player.getUniqueId());
        this.runOnEntity(player, () -> {
            this.core.lang().send(player, "combat.blocked.chat",
                Placeholder.unparsed("time_left", String.valueOf(timeLeft)));
            this.core.lang().sendActionBar(player, "combat.blocked.actionbar",
                Placeholder.unparsed("time_left", String.valueOf(timeLeft)));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        });
    }

    public boolean begin(@NotNull String ownerId, @NotNull Player player, @NotNull Consumer<Player> onComplete) {
        return this.begin(ownerId, player, null, onComplete, null);
    }

    /**
     * Starts a teleport warmup for {@code player}.
     * <p>
     * Guarantees that if {@code true} is returned, either {@code onComplete} or {@code onCancel} will
     * be invoked exactly once. If {@code false} is returned, neither callback is executed.
     */
    public boolean begin(
        @NotNull String ownerId,
        @NotNull Player player,
        @Nullable Runnable onStartPrepare,
        @NotNull Consumer<Player> onComplete,
        @Nullable Runnable onCancel
    ) {
        if (!this.core.isEnabled() || !player.isOnline()) return false;

        if (this.isInCombatBlocked(player)) {
            this.sendCombatBlocked(player);
            return false;
        }

        UUID uuid = player.getUniqueId();
        if (this.active.containsKey(uuid)) {
            this.runOnEntity(player, () -> {
                this.core.lang().send(player, "core.warmup.already-teleporting");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            });
            return false;
        }

        CoreSettings.WarmupSettings cfg = this.core.settings().warmup();
        boolean hasBypassPerm = !cfg.bypassPermission().isBlank()
            && player.hasPermission(cfg.bypassPermission());
        if (shouldBypass(cfg.seconds(), hasBypassPerm)) {
            this.runOnEntity(player, () -> {
                if (this.isInCombatBlocked(player)) {
                    runQuietly(onCancel);
                    this.sendCombatBlocked(player);
                    return;
                }
                if (onStartPrepare != null) {
                    onStartPrepare.run();
                }
                onComplete.accept(player);
            });
            return true;
        }

        if (!this.core.scheduler().owns(player)) {
            // Ensure start location snapshot and entityTimer run on the player's owning entity thread.
            SealTask scheduled = this.core.scheduler().entity(player, () -> {
                if (!this.beginOnEntityThread(ownerId, player, cfg.seconds(), onStartPrepare, onComplete, onCancel)) {
                    runQuietly(onCancel);
                }
            }, () -> runQuietly(onCancel));
            return scheduled != SealTask.NONE;
        }

        return this.beginOnEntityThread(ownerId, player, cfg.seconds(), onStartPrepare, onComplete, onCancel);
    }

    private boolean beginOnEntityThread(
        @NotNull String ownerId,
        @NotNull Player player,
        int warmupSeconds,
        @Nullable Runnable onStartPrepare,
        @NotNull Consumer<Player> onComplete,
        @Nullable Runnable onCancel
    ) {
        if (!this.core.isEnabled() || !player.isOnline()) return false;
        if (this.isInCombatBlocked(player)) {
            this.sendCombatBlocked(player);
            return false;
        }

        UUID uuid = player.getUniqueId();
        Location start = player.getLocation();
        WarmupSession session = new WarmupSession(
            ownerId,
            uuid,
            start.getWorld().getUID(),
            start.getBlockX(),
            start.getBlockY(),
            start.getBlockZ(),
            warmupSeconds,
            onComplete,
            onCancel
        );

        if (this.active.putIfAbsent(uuid, session) != null) {
            this.core.lang().send(player, "core.warmup.already-teleporting");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        if (onStartPrepare != null) {
            try {
                onStartPrepare.run();
            } catch (Throwable t) {
                this.active.remove(uuid, session);
                this.core.getLogger().log(Level.WARNING, "Warmup preparation failed for " + player.getName(), t);
                return false;
            }
        }

        this.sendCountdownActionBar(player, warmupSeconds);
        SealTask task = this.core.scheduler().entityTimer(
            player,
            () -> this.tick(player, session),
            () -> this.cancel(uuid, CancelReason.RETIRED),
            20L,
            20L
        );
        if (task == SealTask.NONE) {
            if (this.active.remove(uuid, session) && session.finished.compareAndSet(false, true)) {
                runQuietly(onCancel);
            }
            return true;
        }
        session.timerTask = task;
        if (session.finished.get()) {
            task.cancel();
        }
        return true;
    }

    private void tick(@NotNull Player player, @NotNull WarmupSession session) {
        if (session.finished.get()) {
            SealTask task = session.timerTask;
            if (task != null) task.cancel();
            return;
        }
        if (!this.core.isEnabled()) {
            this.cancel(session.playerId, CancelReason.DISABLED);
            return;
        }
        if (!player.isOnline()) {
            this.cancel(session.playerId, CancelReason.QUIT);
            return;
        }
        if (this.isInCombatBlocked(player)) {
            this.cancel(session.playerId, CancelReason.COMBAT);
            return;
        }

        int next = session.remainingSeconds.decrementAndGet();
        if (next > 0) {
            this.sendCountdownActionBar(player, next);
            return;
        }

        if (!session.finished.compareAndSet(false, true)) return;
        this.active.remove(session.playerId, session);
        SealTask task = session.timerTask;
        if (task != null) task.cancel();

        try {
            session.onComplete.accept(player);
        } catch (Throwable t) {
            this.core.getLogger().log(Level.WARNING, "Teleport warmup completion failed for " + player.getName(), t);
        }
    }

    public void cancel(@NotNull UUID playerId, @NotNull CancelReason reason) {
        WarmupSession session = this.active.get(playerId);
        if (session == null || !session.finished.compareAndSet(false, true)) {
            return;
        }
        this.active.remove(playerId, session);
        SealTask task = session.timerTask;
        if (task != null) {
            task.cancel();
        }

        runQuietly(session.onCancel);

        Player player = this.core.getServer().getPlayer(playerId);
        if (player == null || !player.isOnline()) return;

        switch (reason) {
            case MOVED -> this.runOnEntity(player, () -> {
                this.core.lang().send(player, "core.warmup.cancelled.moved");
                this.core.lang().sendActionBar(player, "core.warmup.cancelled.actionbar");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            });
            case DAMAGED -> this.runOnEntity(player, () -> {
                this.core.lang().send(player, "core.warmup.cancelled.damaged");
                this.core.lang().sendActionBar(player, "core.warmup.cancelled.actionbar");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            });
            case COMBAT -> this.sendCombatBlocked(player);
            case DISABLED -> this.runOnEntity(player, () -> player.sendActionBar(Component.empty()));
            case QUIT, RETIRED -> {
            }
        }
    }

    public void cancelByOwner(@NotNull String ownerId) {
        for (WarmupSession session : this.active.values()) {
            if (session.ownerId.equals(ownerId)) {
                this.cancel(session.playerId, CancelReason.DISABLED);
            }
        }
    }

    public void cancelAll() {
        for (UUID playerId : this.active.keySet()) {
            this.cancel(playerId, CancelReason.DISABLED);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(@NotNull PlayerMoveEvent event) {
        if (this.active.isEmpty() || !this.core.settings().warmup().cancelOnMove()) return;
        Player player = event.getPlayer();
        WarmupSession session = this.active.get(player.getUniqueId());
        if (session == null) return;

        Location to = event.getTo();
        if (to.getWorld() == null) return;
        if (hasMovedBlock(
            session.worldId,
            session.startX,
            session.startY,
            session.startZ,
            to.getWorld().getUID(),
            to.getBlockX(),
            to.getBlockY(),
            to.getBlockZ()
        )) {
            this.cancel(player.getUniqueId(), CancelReason.MOVED);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamage(@NotNull EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        WarmupSession session = this.active.get(player.getUniqueId());
        if (session == null) return;

        if (this.core.settings().warmup().cancelOnDamage()) {
            this.cancel(player.getUniqueId(), CancelReason.DAMAGED);
        } else if (this.isInCombatBlocked(player)) {
            this.cancel(player.getUniqueId(), CancelReason.COMBAT);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        this.cancel(event.getPlayer().getUniqueId(), CancelReason.QUIT);
    }

    public static boolean shouldBypass(int warmupSeconds, boolean hasBypassPermission) {
        return warmupSeconds <= 0 || hasBypassPermission;
    }

    public static boolean hasMovedBlock(
        @NotNull UUID startWorldId,
        int startX,
        int startY,
        int startZ,
        @NotNull UUID toWorldId,
        int toX,
        int toY,
        int toZ
    ) {
        return !startWorldId.equals(toWorldId)
            || startX != toX
            || startY != toY
            || startZ != toZ;
    }

    private void sendCountdownActionBar(@NotNull Player player, int seconds) {
        this.core.lang().sendActionBar(
            player,
            "core.warmup.actionbar",
            Placeholder.unparsed("seconds", String.valueOf(seconds))
        );
    }

    private void runOnEntity(@NotNull Player player, @NotNull Runnable task) {
        if (this.core.scheduler().owns(player)) {
            if (player.isOnline()) task.run();
            return;
        }
        if (!this.core.isEnabled()) return;
        this.core.scheduler().entity(player, () -> {
            if (player.isOnline()) task.run();
        });
    }

    private void runQuietly(@Nullable Runnable runnable) {
        if (runnable == null) return;
        try {
            runnable.run();
        } catch (Throwable t) {
            this.core.getLogger().log(Level.WARNING, "Warmup cancel callback threw", t);
        }
    }
}
