package sealmc.swe3tie.sealcore.core.cuboid;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Point;
import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Type;
import sealmc.swe3tie.sealcore.core.cuboid.KothSchedule.KothSettings;
import sealmc.swe3tie.sealcore.core.cuboid.KothSchedule.Trigger;
import sealmc.swe3tie.sealcore.core.cuboid.KothSchedule.TriggerType;
import sealmc.swe3tie.sealcore.core.cuboid.KothTracker.EventKind;
import sealmc.swe3tie.sealcore.core.cuboid.KothTracker.Occupant;
import sealmc.swe3tie.sealcore.core.cuboid.KothTracker.TickResult;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Folia-safe runtime coordinator for scheduled {@link Type#KOTH} events.
 * <p>
 * Runs daily at fixed times from {@code config.yml} ({@code koth.schedule}), broadcasts upcoming
 * start announcements ({@code koth.announce-minutes}), tracks hill occupancy strictly via player
 * events (zero cross-region {@code getLocation()} calls), shows a colored BossBar and dust
 * perimeter particles while active, and pays winner rewards on capture.
 */
public final class KothService implements Listener {

    private static final long CELEBRATION_MILLIS = 10_000L;

    private record HillColor(@NotNull BossBar.Color barColor, @NotNull Color dustColor, @NotNull String hex) {
    }

    private static final HillColor[] PALETTE = {
        new HillColor(BossBar.Color.BLUE, Color.fromRGB(0x55, 0xAA, 0xFF), "<#55AAFF>"),
        new HillColor(BossBar.Color.GREEN, Color.fromRGB(0x55, 0xFF, 0x55), "<#55FF55>"),
        new HillColor(BossBar.Color.PURPLE, Color.fromRGB(0xB8, 0x6B, 0xFF), "<#B86BFF>"),
        new HillColor(BossBar.Color.PINK, Color.fromRGB(0xFF, 0x77, 0xCC), "<#FF77CC>"),
        new HillColor(BossBar.Color.YELLOW, Color.fromRGB(0xFF, 0xE0, 0x55), "<#FFE055>"),
        new HillColor(BossBar.Color.WHITE, Color.fromRGB(0x9C, 0xC0, 0xD9), "<#9CC0D9>")
    };

    private static final HillColor NEUTRAL_COLOR = new HillColor(BossBar.Color.WHITE, Color.WHITE, "<gray>");
    private static final HillColor CONTESTED_COLOR = new HillColor(BossBar.Color.RED, Color.fromRGB(0xFF, 0x44, 0x44), "<red>");
    private static final HillColor GRACE_COLOR = new HillColor(BossBar.Color.YELLOW, Color.fromRGB(0xFF, 0xD9, 0x3D), "<yellow>");

    private static final class WorldHill {
        final String worldName;
        KothTracker tracker;
        final BossBar bossBar = BossBar.bossBar(Component.empty(), 0.0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
        final Map<UUID, String> occupants = new ConcurrentHashMap<>();
        final Set<UUID> viewers = ConcurrentHashMap.newKeySet();
        volatile Cuboid lastBounds;
        volatile long celebrationUntilMs;

        WorldHill(@NotNull String worldName, @NotNull Cuboid bounds, @NotNull KothSettings settings) {
            this.worldName = worldName;
            this.lastBounds = bounds;
            this.tracker = new KothTracker(settings.captureSeconds(), settings.graceSeconds());
        }
    }

    private final SealCore core;
    private final Map<String, WorldHill> hills = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerHillWorld = new ConcurrentHashMap<>();
    private final Set<String> firedTriggers = ConcurrentHashMap.newKeySet();
    private volatile boolean eventActive;
    private volatile long eventEndsAtMs;
    @Nullable
    private volatile LocalTime timeOverride;
    private SealTask tickTask;

    public KothService(@NotNull SealCore core) {
        this.core = core;
    }

    public void start() {
        this.stop();
        this.core.getServer().getPluginManager().registerEvents(this, this.core);
        this.tickTask = this.core.scheduler().globalTimer(this::tickAll, 20L, 20L);
    }

    public void stop() {
        if (this.tickTask != null) {
            this.tickTask.cancel();
            this.tickTask = null;
        }
        this.eventActive = false;
        this.eventEndsAtMs = 0L;
        this.timeOverride = null;
        for (WorldHill hill : this.hills.values()) {
            this.hideBarAll(hill);
        }
        this.hills.clear();
        this.playerHillWorld.clear();
        this.firedTriggers.clear();
    }

    public boolean isEventActive() {
        return this.eventActive;
    }

    @Nullable
    public LocalTime timeOverride() {
        return this.timeOverride;
    }

    /** Sets a runtime KoTH schedule override ({@code null} reverts to {@code config.yml}). */
    public void setTimeOverride(@Nullable LocalTime override) {
        this.timeOverride = override;
        this.firedTriggers.clear();
    }

    public boolean hasAnyKothCuboid() {
        for (Cuboid cuboid : this.core.cuboids().all()) {
            if (cuboid.type() == Type.KOTH) return true;
        }
        return false;
    }

    public void onSettingsReloaded() {
        this.onCuboidsReloaded();
    }

    public void onCuboidsReloaded() {
        KothSettings settings = this.core.settings().koth();
        Set<String> activeWorlds = new HashSet<>();
        for (Cuboid cuboid : this.core.cuboids().all()) {
            if (cuboid.type() == Type.KOTH) {
                activeWorlds.add(cuboid.world());
                WorldHill hill = this.hills.get(cuboid.world());
                if (hill != null && !cuboid.equals(hill.lastBounds)) {
                    hill.lastBounds = cuboid;
                    hill.tracker = new KothTracker(settings.captureSeconds(), settings.graceSeconds());
                    hill.occupants.clear();
                }
            }
        }
        for (String worldName : new ArrayList<>(this.hills.keySet())) {
            if (!activeWorlds.contains(worldName)) {
                WorldHill removed = this.hills.remove(worldName);
                if (removed != null) {
                    this.hideBarAll(removed);
                }
            }
        }
        if (activeWorlds.isEmpty() && this.eventActive) {
            this.eventActive = false;
            this.eventEndsAtMs = 0L;
        }
    }

    /** Starts a KoTH event immediately (used by schedule and {@code /sealcore koth start}). */
    public boolean startEvent() {
        if (!this.hasAnyKothCuboid()) return false;
        KothSettings settings = this.core.settings().koth();
        long now = System.currentTimeMillis();

        this.eventActive = true;
        this.eventEndsAtMs = settings.maxDurationMinutes() > 0
            ? now + settings.maxDurationMinutes() * 60_000L
            : 0L;

        for (Cuboid cuboid : this.core.cuboids().all()) {
            if (cuboid.type() != Type.KOTH) continue;
            WorldHill hill = this.hills.computeIfAbsent(cuboid.world(), w -> new WorldHill(w, cuboid, settings));
            hill.lastBounds = cuboid;
            hill.tracker = new KothTracker(settings.captureSeconds(), settings.graceSeconds());
            hill.celebrationUntilMs = 0L;
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            this.core.lang().send(player, "core.koth.event-started",
                Placeholder.unparsed("seconds", Integer.toString(settings.captureSeconds())));
            this.core.scheduler().entity(player, () -> {
                if (player.isOnline()) {
                    player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.2f);
                }
            });
        }
        return true;
    }

    /** Stops the active KoTH event without a winner (used by max duration and {@code /sealcore koth stop}). */
    public void stopEvent(boolean broadcast) {
        if (!this.eventActive) return;
        this.eventActive = false;
        this.eventEndsAtMs = 0L;
        this.timeOverride = null;
        for (WorldHill hill : this.hills.values()) {
            hill.tracker.reset();
            hill.celebrationUntilMs = 0L;
            this.hideBarAll(hill);
        }
        if (broadcast) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                this.core.lang().send(player, "core.koth.event-ended");
            }
        }
    }

    private void tickAll() {
        if (!this.core.isEnabled()) return;
        KothSettings settings = this.core.settings().koth();
        long nowMs = System.currentTimeMillis();

        // Keep firedTriggers bounded across day rollovers
        ZonedDateTime zonedNow = ZonedDateTime.now(settings.zoneId());
        if (this.firedTriggers.size() > 256) {
            String todayPrefix = zonedNow.toLocalDate().toString();
            String tomorrowPrefix = zonedNow.toLocalDate().plusDays(1).toString();
            this.firedTriggers.removeIf(k -> !k.startsWith(todayPrefix) && !k.startsWith(tomorrowPrefix));
        }

        // Poll scheduled announcements & fixed daily starts (or active runtime override)
        LocalTime override = this.timeOverride;
        KothSettings effectiveSettings = override == null
            ? settings
            : new KothSettings(
                true,
                settings.zoneId(),
                List.of(override),
                settings.announceMinutes(),
                settings.captureSeconds(),
                settings.graceSeconds(),
                settings.maxDurationMinutes(),
                settings.tempBlockSeconds(),
                settings.maxBlocksPerPlayer(),
                settings.moneyReward(),
                settings.shardsReward(),
                settings.rewardCommands()
            );
        Trigger trigger = KothSchedule.pollTrigger(effectiveSettings, zonedNow, this.firedTriggers);
        if (trigger != null) {
            if (trigger.type() == TriggerType.UPCOMING && this.hasAnyKothCuboid() && !this.eventActive) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    this.core.lang().send(player, "core.koth.upcoming",
                        Placeholder.unparsed("minutes", Integer.toString(trigger.minutesBefore())),
                        Placeholder.unparsed("time", trigger.formattedTime()));
                }
            } else if (trigger.type() == TriggerType.START && !this.eventActive) {
                this.startEvent();
            }
        }

        // Check max duration timeout
        if (this.eventActive && this.eventEndsAtMs > 0L && nowMs >= this.eventEndsAtMs) {
            this.stopEvent(true);
            return;
        }

        Map<String, Cuboid> activeKoths = new HashMap<>();
        for (Cuboid cuboid : this.core.cuboids().all()) {
            if (cuboid.type() == Type.KOTH) {
                activeKoths.put(cuboid.world(), cuboid);
            }
        }

        // Remove hills that no longer exist
        for (String existing : new ArrayList<>(this.hills.keySet())) {
            if (!activeKoths.containsKey(existing)) {
                WorldHill removed = this.hills.remove(existing);
                if (removed != null) {
                    this.hideBarAll(removed);
                }
            }
        }

        if (!this.eventActive) {
            // Keep brief captured celebration BossBar visible for 10 seconds after winning
            for (WorldHill hill : this.hills.values()) {
                if (hill.celebrationUntilMs > 0L && nowMs >= hill.celebrationUntilMs) {
                    hill.celebrationUntilMs = 0L;
                    this.hideBarAll(hill);
                }
            }
            return;
        }

        for (Map.Entry<String, Cuboid> entry : activeKoths.entrySet()) {
            String worldName = entry.getKey();
            Cuboid bounds = entry.getValue();
            WorldHill hill = this.hills.computeIfAbsent(worldName, w -> new WorldHill(w, bounds, settings));
            if (!bounds.equals(hill.lastBounds)) {
                hill.lastBounds = bounds;
                hill.tracker = new KothTracker(settings.captureSeconds(), settings.graceSeconds());
                hill.occupants.clear();
            }

            List<Occupant> occupants = new ArrayList<>();
            for (Map.Entry<UUID, String> occ : hill.occupants.entrySet()) {
                Player online = Bukkit.getPlayer(occ.getKey());
                if (online == null || !online.isOnline() || online.isDead() || online.getGameMode() == GameMode.SPECTATOR) {
                    hill.occupants.remove(occ.getKey());
                    this.playerHillWorld.remove(occ.getKey(), worldName);
                    continue;
                }
                occupants.add(new Occupant(occ.getKey(), occ.getValue()));
            }

            TickResult result = hill.tracker.tick(occupants);
            this.updateBossBar(hill, result);
            this.syncViewers(hill, worldName);
            this.emitEvents(worldName, result, hill, nowMs, settings);
            this.spawnHillParticles(bounds, result);
        }
    }

    private void updateBossBar(@NotNull WorldHill hill, @NotNull TickResult result) {
        HillColor color = colorFor(result);
        String nameText = result.activePlayerName() != null ? result.activePlayerName() : "";

        Component title = switch (result.state()) {
            case IDLE -> this.core.lang().component("core.koth.bar.idle", null);
            case CAPTURED -> this.core.lang().component("core.koth.bar.captured", null,
                Placeholder.parsed("color", color.hex()),
                Placeholder.unparsed("player", nameText));
            case CAPTURING -> this.core.lang().component("core.koth.bar.capturing", null,
                Placeholder.parsed("color", color.hex()),
                Placeholder.unparsed("player", nameText),
                Placeholder.unparsed("seconds", Integer.toString(result.remainingSeconds())));
            case CONTESTED -> this.core.lang().component("core.koth.bar.contested", null,
                Placeholder.unparsed("count", Integer.toString(result.occupantCount())));
            case GRACE -> this.core.lang().component("core.koth.bar.grace", null,
                Placeholder.unparsed("player", nameText),
                Placeholder.unparsed("seconds", Integer.toString(result.graceRemainingSeconds())));
        };

        hill.bossBar.name(title);
        hill.bossBar.color(color.barColor());
        hill.bossBar.progress(result.progressFraction());
    }

    private void syncViewers(@NotNull WorldHill hill, @NotNull String worldName) {
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            this.hideBarAll(hill);
            return;
        }
        Set<UUID> inWorld = new HashSet<>();
        for (Player player : world.getPlayers()) {
            if (!player.isOnline()) continue;
            UUID id = player.getUniqueId();
            inWorld.add(id);
            if (hill.viewers.add(id)) {
                player.showBossBar(hill.bossBar);
            }
        }
        for (UUID viewerId : new ArrayList<>(hill.viewers)) {
            if (!inWorld.contains(viewerId)) {
                hill.viewers.remove(viewerId);
                Player player = Bukkit.getPlayer(viewerId);
                if (player != null) {
                    player.hideBossBar(hill.bossBar);
                }
            }
        }
    }

    private void emitEvents(
        @NotNull String worldName,
        @NotNull TickResult result,
        @NotNull WorldHill hill,
        long nowMs,
        @NotNull KothSettings settings
    ) {
        if (result.event() == EventKind.NONE) return;
        World world = Bukkit.getWorld(worldName);
        if (world == null) return;

        HillColor color = colorFor(result);
        String nameText = result.activePlayerName() != null ? result.activePlayerName() : "";

        switch (result.event()) {
            case CAPTURE_STARTED -> {
                for (Player p : world.getPlayers()) {
                    this.core.lang().send(p, "core.koth.started",
                        Placeholder.parsed("color", color.hex()),
                        Placeholder.unparsed("player", nameText),
                        Placeholder.unparsed("seconds", Integer.toString(result.remainingSeconds())));
                }
            }
            case CONTESTED_STARTED -> {
                for (Player p : world.getPlayers()) {
                    this.core.lang().send(p, "core.koth.contested",
                        Placeholder.unparsed("count", Integer.toString(result.occupantCount())));
                }
            }
            case CAPTURE_RESET -> {
                for (Player p : world.getPlayers()) {
                    this.core.lang().send(p, "core.koth.reset");
                }
            }
            case CAPTURED -> {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    this.core.lang().send(p, "core.koth.captured",
                        Placeholder.parsed("color", color.hex()),
                        Placeholder.unparsed("player", nameText));
                    this.core.scheduler().entity(p, () -> {
                        if (p.isOnline()) {
                            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
                        }
                    });
                }
                if (result.ownerId() != null) {
                    this.grantRewards(result.ownerId(), nameText, settings);
                }
                // End this KoTH round and leave the winner's BossBar visible briefly.
                this.eventActive = false;
                this.eventEndsAtMs = 0L;
                for (WorldHill other : this.hills.values()) {
                    if (other != hill) {
                        other.tracker.reset();
                        other.celebrationUntilMs = 0L;
                        this.hideBarAll(other);
                    }
                }
                hill.celebrationUntilMs = nowMs + CELEBRATION_MILLIS;
            }
            default -> {
                // GRACE_STARTED and CAPTURE_RESUMED are shown cleanly on the BossBar
            }
        }
    }

    private void grantRewards(@NotNull UUID winnerId, @NotNull String winnerName, @NotNull KothSettings settings) {
        CurrencyService currency = this.core.hooks().currency();
        double money = settings.moneyReward();
        double shards = settings.shardsReward();

        if (currency != null) {
            if (money > 0D && currency.exists("money")) {
                currency.deposit(winnerId, "money", money, "koth-reward").whenComplete((ok, err) -> {
                    if (err != null || !Boolean.TRUE.equals(ok)) {
                        this.core.getLogger().log(Level.WARNING, "Failed to grant KoTH money reward to " + winnerName, err);
                    }
                });
            }
            if (shards > 0D && currency.exists("shards")) {
                currency.deposit(winnerId, "shards", shards, "koth-reward").whenComplete((ok, err) -> {
                    if (err != null || !Boolean.TRUE.equals(ok)) {
                        this.core.getLogger().log(Level.WARNING, "Failed to grant KoTH shards reward to " + winnerName, err);
                    }
                });
            }
        }

        if (!settings.rewardCommands().isEmpty()) {
            this.core.scheduler().global(() -> {
                for (String rawCmd : settings.rewardCommands()) {
                    if (rawCmd == null || rawCmd.isBlank()) continue;
                    String cmd = rawCmd.replace("{PLAYER}", winnerName);
                    if (cmd.startsWith("/")) cmd = cmd.substring(1);
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                }
            });
        }

        Player winner = Bukkit.getPlayer(winnerId);
        if (winner != null && winner.isOnline() && (money > 0D || shards > 0D)) {
            String key;
            if (money > 0D && shards > 0D) key = "core.koth.reward";
            else if (money > 0D) key = "core.koth.reward-money";
            else key = "core.koth.reward-shards";

            this.core.scheduler().entity(winner, () -> {
                if (winner.isOnline()) {
                    this.core.lang().send(winner, key,
                        Placeholder.unparsed("money", MoneyFormat.formatCompact(money)),
                        Placeholder.unparsed("shards", MoneyFormat.formatCompact(shards)));
                }
            });
        }
    }

    private void spawnHillParticles(@NotNull Cuboid bounds, @NotNull TickResult result) {
        Point min = bounds.min();
        Point max = bounds.max();
        if (min == null || max == null) return;
        World world = Bukkit.getWorld(bounds.world());
        if (world == null) return;

        int midX = (min.x() + max.x()) / 2;
        int midZ = (min.z() + max.z()) / 2;
        int baseY = min.y();
        Location anchor = new Location(world, midX + 0.5, baseY + 1.0, midZ + 0.5);
        HillColor color = colorFor(result);
        Particle.DustOptions dust = new Particle.DustOptions(color.dustColor(), 1.4f);

        int spanX = Math.max(1, max.x() - min.x() + 1);
        int spanZ = Math.max(1, max.z() - min.z() + 1);
        int step = Math.max(1, Math.max(spanX, spanZ) / 16);

        this.core.scheduler().at(anchor, () -> {
            if (!world.isChunkLoaded(midX >> 4, midZ >> 4)) return;
            double y = baseY + 1.1;
            for (int x = min.x(); x <= max.x() + 1; x += step) {
                world.spawnParticle(Particle.DUST, x, y, min.z(), 1, 0, 0, 0, 0, dust);
                world.spawnParticle(Particle.DUST, x, y, max.z() + 1, 1, 0, 0, 0, 0, dust);
            }
            for (int z = min.z(); z <= max.z() + 1; z += step) {
                world.spawnParticle(Particle.DUST, min.x(), y, z, 1, 0, 0, 0, 0, dust);
                world.spawnParticle(Particle.DUST, max.x() + 1, y, z, 1, 0, 0, 0, 0, dust);
            }
        });
    }

    private void hideBarAll(@NotNull WorldHill hill) {
        for (UUID viewerId : new ArrayList<>(hill.viewers)) {
            hill.viewers.remove(viewerId);
            Player player = Bukkit.getPlayer(viewerId);
            if (player != null) {
                player.hideBossBar(hill.bossBar);
            }
        }
    }

    private void updatePresence(@NotNull Player player, @Nullable Location location) {
        UUID id = player.getUniqueId();
        String prevWorld = this.playerHillWorld.get(id);

        boolean eligible = location != null
            && location.getWorld() != null
            && player.isOnline()
            && !player.isDead()
            && player.getGameMode() != GameMode.SPECTATOR;

        String nextWorld = null;
        if (eligible) {
            String w = location.getWorld().getName();
            if (this.core.cuboids().contains(Type.KOTH, w, location.getBlockX(), location.getBlockY(), location.getBlockZ())) {
                nextWorld = w;
            }
        }

        if (prevWorld != null && !prevWorld.equals(nextWorld)) {
            WorldHill oldHill = this.hills.get(prevWorld);
            if (oldHill != null) {
                oldHill.occupants.remove(id);
            }
            this.playerHillWorld.remove(id, prevWorld);
        }

        if (nextWorld != null) {
            Cuboid bounds = this.core.cuboids().get(nextWorld, Type.KOTH);
            if (bounds != null) {
                KothSettings settings = this.core.settings().koth();
                WorldHill hill = this.hills.computeIfAbsent(nextWorld, w -> new WorldHill(w, bounds, settings));
                hill.occupants.put(id, player.getName());
                this.playerHillWorld.put(id, nextWorld);
            }
        }
    }

    private void removePlayer(@NotNull Player player) {
        UUID id = player.getUniqueId();
        String world = this.playerHillWorld.remove(id);
        if (world != null) {
            WorldHill hill = this.hills.get(world);
            if (hill != null) {
                hill.occupants.remove(id);
            }
        }
        for (WorldHill hill : this.hills.values()) {
            if (hill.viewers.remove(id)) {
                player.hideBossBar(hill.bossBar);
            }
        }
    }

    @NotNull
    private static HillColor colorFor(@NotNull TickResult result) {
        return switch (result.state()) {
            case IDLE -> NEUTRAL_COLOR;
            case CONTESTED -> CONTESTED_COLOR;
            case GRACE -> GRACE_COLOR;
            case CAPTURING, CAPTURED -> result.activePlayerId() != null ? playerColor(result.activePlayerId()) : NEUTRAL_COLOR;
        };
    }

    @NotNull
    public static HillColor playerColor(@NotNull UUID playerId) {
        int idx = Math.floorMod(playerId.hashCode(), PALETTE.length);
        return PALETTE[idx];
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(@NotNull PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) return;
        this.updatePresence(event.getPlayer(), event.getTo());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(@NotNull PlayerTeleportEvent event) {
        this.updatePresence(event.getPlayer(), event.getTo());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(@NotNull PlayerRespawnEvent event) {
        this.updatePresence(event.getPlayer(), event.getRespawnLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(@NotNull PlayerChangedWorldEvent event) {
        this.updatePresence(event.getPlayer(), event.getPlayer().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameMode(@NotNull PlayerGameModeChangeEvent event) {
        if (event.getNewGameMode() == GameMode.SPECTATOR) {
            this.updatePresence(event.getPlayer(), null);
        } else {
            this.updatePresence(event.getPlayer(), event.getPlayer().getLocation());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(@NotNull PlayerDeathEvent event) {
        this.updatePresence(event.getEntity(), null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        this.removePlayer(event.getPlayer());
    }
}
