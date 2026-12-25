package sealmc.swe3tie.sealcore.modules.shards;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import sealmc.swe3tie.sealcore.SealCore;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/** Independent online rank reward; pending deposits survive lifecycle resets. */
final class PassiveShardService implements Listener {
    private final ShardsModule module;
    private final SealCore core;
    private final Map<UUID, AfkSession> sessions = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();
    private long generation;

    PassiveShardService(ShardsModule module) {
        this.module = module;
        this.core = module.core();
    }

    @EventHandler
    public synchronized void onQuit(PlayerQuitEvent event) {
        this.sessions.remove(event.getPlayer().getUniqueId());
    }

    void tickOnlinePlayers() {
        long current;
        synchronized (this) {
            if (!this.module.isActive()) return;
            current = this.generation;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            this.core.scheduler().entity(player, () -> tick(player, current));
        }
    }

    private synchronized void tick(Player player, long current) {
        if (current != this.generation || !this.module.isActive() || !player.isOnline()) return;
        UUID id = player.getUniqueId();
        ShardsConfig settings = this.module.shardSettings();
        long interval = settings.passiveIntervalSeconds(player::hasPermission);
        if (interval == 0) {
            this.sessions.remove(id);
            return;
        }
        long now = System.nanoTime();
        // AFK and passive rewards intentionally use independent timers; AFK's actionbar stays primary.
        AfkSession session = this.sessions.computeIfAbsent(id, ignored -> new AfkSession(now, interval));
        session.updateInterval(now, interval);
        if (this.pending.contains(id) || !session.beginReward(now)) return;
        var currency = this.core.hooks().currency();
        if (currency == null) {
            session.finishReward(now);
            return;
        }
        this.pending.add(id);
        try {
            currency.deposit(id, settings.currency(), 1D, "shards:passive").whenComplete((ok, error) -> {
                synchronized (this) {
                    session.finishReward(System.nanoTime());
                    this.pending.remove(id);
                }
                if (error != null || !Boolean.TRUE.equals(ok)) {
                    this.core.getLogger().log(Level.WARNING, "Passive shard deposit failed for " + id, error);
                    return;
                }
                if (current != this.generation || !this.module.isActive()) return;
                this.core.scheduler().entity(player, () -> {
                    if (this.module.isActive() && player.isOnline()
                        && !this.core.cuboids().contains(sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Type.AFK, player.getLocation())) {
                        this.core.lang().sendActionBar(player, "shards.afk.reward");
                    }
                });
            });
        } catch (RuntimeException error) {
            session.finishReward(System.nanoTime());
            this.pending.remove(id);
            this.core.getLogger().log(Level.WARNING, "Passive shard deposit threw for " + id, error);
        }
    }

    synchronized void clear() {
        this.generation++;
        this.sessions.clear();
    }
}
