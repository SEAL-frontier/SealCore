package sealmc.swe3tie.sealcore.modules.shards;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Type;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

final class AfkService implements Listener {
    private final ShardsModule module;
    private final SealCore core;
    private final Map<UUID, AfkSession> sessions = new ConcurrentHashMap<>();
    // Deliberately retained across exits/reloads: a pending deposit must never overlap a new session.
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();

    AfkService(ShardsModule module) {
        this.module = module;
        this.core = module.core();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        update(event.getPlayer(), event.getPlayer().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.hasChangedBlock()) update(event.getPlayer(), event.getTo());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        update(event.getPlayer(), event.getTo());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        this.sessions.remove(event.getPlayer().getUniqueId());
    }

    void tickOnlinePlayers() {
        if (!this.module.isActive()) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            this.core.scheduler().entity(player, () -> tick(player));
        }
    }

    private AfkSession update(Player player, Location location) {
        UUID id = player.getUniqueId();
        if (!this.module.isActive() || !player.isOnline() || player.isDead() || player.getGameMode() == GameMode.SPECTATOR
            || !this.core.cuboids().contains(Type.AFK, location)) {
            if (this.sessions.remove(id) != null) player.sendActionBar(Component.empty());
            return null;
        }
        var currency = this.core.hooks().currency();
        ShardsConfig settings = this.module.shardSettings();
        if (currency == null || !currency.exists(settings.currency())) {
            this.sessions.remove(id);
            return null;
        }
        long interval = settings.intervalSeconds(player::hasPermission);
        long now = System.nanoTime();
        AfkSession session = this.sessions.get(id);
        if (session == null) {
            session = new AfkSession(now, interval);
            this.sessions.put(id, session);
            player.showTitle(Title.title(this.core.lang().component("shards.afk.title", player),
                this.core.lang().component("shards.afk.subtitle", player, Placeholder.component("time", time(player, interval))),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))));
        } else {
            session.updateInterval(now, interval);
        }
        return session;
    }

    private void tick(Player player) {
        AfkSession session = update(player, player.getLocation());
        if (session == null) return;
        UUID id = player.getUniqueId();
        if (this.pending.contains(id)) return;
        long now = System.nanoTime();
        if (!session.beginReward(now)) {
            long left = session.secondsLeft(now);
            if (left > 0) this.core.lang().sendActionBar(player, "shards.afk.countdown", Placeholder.component("time_left", time(player, left)));
            return;
        }
        if (!this.pending.add(id)) return;
        var currency = this.core.hooks().currency();
        if (currency == null) {
            session.finishReward(now);
            this.pending.remove(id);
            return;
        }
        try {
            currency.deposit(id, this.module.shardSettings().currency(), 1D, "shards:afk").whenComplete((ok, error) -> {
                session.finishReward(System.nanoTime());
                this.pending.remove(id);
                if (error != null || !Boolean.TRUE.equals(ok)) {
                    this.core.getLogger().log(Level.WARNING, "AFK shard deposit failed for " + id, error);
                    return;
                }
                if (!this.module.isActive() || this.sessions.get(id) != session) return;
                this.core.scheduler().entity(player, () -> {
                    if (this.module.isActive() && player.isOnline() && this.sessions.get(id) == session
                        && this.core.cuboids().contains(Type.AFK, player.getLocation())) {
                        this.core.lang().sendActionBar(player, "shards.afk.reward");
                    }
                });
            });
        } catch (RuntimeException e) {
            session.finishReward(System.nanoTime());
            this.pending.remove(id);
            this.core.getLogger().log(Level.WARNING, "AFK shard deposit threw for " + id, e);
        }
    }

    private Component time(Player player, long seconds) {
        String key = seconds % 60 == 0 ? "shards.time.minutes" : seconds < 60 ? "shards.time.seconds" : "shards.time.minutes-seconds";
        return this.core.lang().component(key, player, Placeholder.unparsed("minutes", Long.toString(seconds / 60)),
            Placeholder.unparsed("seconds", Long.toString(seconds % 60)));
    }

    boolean isInAfk(UUID playerId) {
        return this.sessions.containsKey(playerId);
    }

    long secondsLeft(UUID playerId) {
        AfkSession session = this.sessions.get(playerId);
        return session == null ? 0L : Math.max(0L, session.secondsLeft(System.nanoTime()));
    }

    void clear() {
        this.sessions.clear();
    }
}
