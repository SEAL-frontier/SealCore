package sealmc.swe3tie.sealcore.core.ui;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUpdateSign;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenSignEditor;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Isolated PacketEvents bridge for client-side virtual sign input.
 * Never loaded unless {@code Hook.PACKETEVENTS} is available.
 */
final class VirtualSignPacketBridge extends PacketListenerAbstract implements VirtualSignService.SignBridge {

    private static final class PendingSign {
        final String ownerId;
        final UUID worldId;
        final int x;
        final int y;
        final int z;
        final Consumer<String> onInput;
        final Runnable onTimeout;
        final AtomicBoolean completed = new AtomicBoolean(false);
        volatile SealTask timeoutTask;

        PendingSign(
            @NotNull String ownerId,
            @NotNull UUID worldId,
            int x,
            int y,
            int z,
            @NotNull Consumer<String> onInput,
            @NotNull Runnable onTimeout
        ) {
            this.ownerId = ownerId;
            this.worldId = worldId;
            this.x = x;
            this.y = y;
            this.z = z;
            this.onInput = onInput;
            this.onTimeout = onTimeout;
        }

        void cancelTimeout() {
            SealTask task = this.timeoutTask;
            if (task != null) {
                task.cancel();
            }
        }
    }

    private final SealCore core;
    private final ConcurrentMap<UUID, PendingSign> pending = new ConcurrentHashMap<>();
    private final Listener quitListener = new Listener() {
        @EventHandler(priority = EventPriority.MONITOR)
        public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
            clearPlayerSilently(event.getPlayer().getUniqueId());
        }
    };

    VirtualSignPacketBridge(@NotNull SealCore core) {
        super(PacketListenerPriority.NORMAL);
        this.core = core;
    }

    @Override
    public void register() {
        PacketEvents.getAPI().getEventManager().registerListener(this);
        this.core.getServer().getPluginManager().registerEvents(this.quitListener, this.core);
    }

    @Override
    public void unregister() {
        try {
            PacketEvents.getAPI().getEventManager().unregisterListener(this);
        } catch (RuntimeException | LinkageError ignored) {
            // PacketEvents may already be shutting down.
        }
        HandlerList.unregisterAll(this.quitListener);
        this.clearAll();
    }

    @Override
    public void open(
        @NotNull String ownerId,
        @NotNull Player player,
        @NotNull List<String> lines,
        long timeoutSeconds,
        @NotNull Consumer<String> onInput,
        @NotNull Runnable onTimeout
    ) {
        UUID playerId = player.getUniqueId();
        PendingSign previous = this.pending.remove(playerId);
        if (previous != null) {
            previous.completed.set(true);
            previous.cancelTimeout();
            this.scheduleRestoreFakeSign(player, previous);
            this.runTimeoutQuietly(previous);
        }

        Location base = player.getLocation();
        World world = base.getWorld();
        if (world == null) {
            onTimeout.run();
            return;
        }
        int bx = base.getBlockX();
        int candidateY = base.getBlockY() - 3;
        if (candidateY < world.getMinHeight()) {
            candidateY = Math.min(world.getMaxHeight() - 1, base.getBlockY() + 3);
        }
        int by = Math.clamp(candidateY, world.getMinHeight(), world.getMaxHeight() - 1);
        int bz = base.getBlockZ();
        Location signLoc = new Location(world, bx, by, bz);

        PendingSign session = new PendingSign(ownerId, world.getUID(), bx, by, bz, onInput, onTimeout);
        this.pending.put(playerId, session);

        try {
            BlockData signData = Material.OAK_SIGN.createBlockData();
            player.sendBlockChange(signLoc, signData);
            if (signData.createBlockState() instanceof Sign signState) {
                SignSide front = signState.getSide(Side.FRONT);
                for (int i = 0; i < 4; i++) {
                    String text = i < lines.size() && lines.get(i) != null ? lines.get(i) : "";
                    front.line(i, Component.text(text));
                }
                player.sendBlockUpdate(signLoc, signState);
            }

            WrapperPlayServerOpenSignEditor openPacket = new WrapperPlayServerOpenSignEditor(new Vector3i(bx, by, bz), true);
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, openPacket);
        } catch (RuntimeException | LinkageError e) {
            if (this.pending.remove(playerId, session)) {
                session.completed.set(true);
                this.scheduleRestoreFakeSign(player, session);
            }
            this.core.getLogger().log(Level.WARNING, "Failed to open virtual sign for " + player.getName(), e);
            throw e;
        }

        long delayTicks = Math.max(20L, Math.min(timeoutSeconds, 3600L) * 20L);
        SealTask task = this.core.scheduler().entityLater(player, () -> {
            if (!session.completed.compareAndSet(false, true)) return;
            if (!this.pending.remove(playerId, session)) return;
            this.scheduleRestoreFakeSign(player, session);
            session.onTimeout.run();
        }, () -> {
            session.completed.set(true);
            this.pending.remove(playerId, session);
        }, delayTicks);
        session.timeoutTask = task;
        if (session.completed.get()) {
            task.cancel();
        } else if (task == SealTask.NONE) {
            session.completed.set(true);
            this.pending.remove(playerId, session);
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.UPDATE_SIGN) return;

        UUID playerId = event.getUser() != null ? event.getUser().getUUID() : null;
        if (playerId == null && event.getPlayer() instanceof Player p) {
            playerId = p.getUniqueId();
        }
        if (playerId == null) return;

        PendingSign session = this.pending.get(playerId);
        if (session == null) return;

        WrapperPlayClientUpdateSign wrapper = new WrapperPlayClientUpdateSign(event);
        Vector3i pos = wrapper.getBlockPosition();
        if (pos.getX() != session.x || pos.getY() != session.y || pos.getZ() != session.z) {
            return;
        }

        if (!session.completed.compareAndSet(false, true)) return;
        if (!this.pending.remove(playerId, session)) return;
        event.setCancelled(true);
        session.cancelTimeout();

        String[] textLines = wrapper.getTextLines();
        String input = textLines != null && textLines.length > 0 && textLines[0] != null ? textLines[0] : "";
        Player online = Bukkit.getPlayer(playerId);
        if (online == null || !online.isOnline() || !this.core.isEnabled()) return;

        this.core.scheduler().entity(online, () -> {
            if (!online.isOnline()) return;
            if (!online.getWorld().getUID().equals(session.worldId)) return;
            this.scheduleRestoreFakeSign(online, session);
            session.onInput.accept(input);
        });
    }

    @Override
    public void clearPlayer(@NotNull UUID playerId) {
        this.clearPlayerSilently(playerId);
    }

    @Override
    public void clearPlayer(@NotNull String ownerId, @NotNull UUID playerId) {
        PendingSign current = this.pending.get(playerId);
        if (current == null || !current.ownerId.equals(ownerId)) return;
        if (!this.pending.remove(playerId, current)) return;
        current.completed.set(true);
        current.cancelTimeout();
        Player online = Bukkit.getPlayer(playerId);
        if (online != null && online.isOnline()) {
            this.scheduleRestoreFakeSign(online, current);
        }
    }

    @Override
    public void clearByOwner(@NotNull String ownerId) {
        List<PendingSign> removed = new ArrayList<>();
        List<UUID> owners = new ArrayList<>();
        for (var entry : this.pending.entrySet()) {
            PendingSign session = entry.getValue();
            if (session.ownerId.equals(ownerId) && this.pending.remove(entry.getKey(), session)) {
                session.completed.set(true);
                session.cancelTimeout();
                owners.add(entry.getKey());
                removed.add(session);
            }
        }
        for (int i = 0; i < removed.size(); i++) {
            Player online = Bukkit.getPlayer(owners.get(i));
            if (online != null && online.isOnline()) {
                this.scheduleRestoreFakeSign(online, removed.get(i));
            }
        }
    }

    @Override
    public void clearAll() {
        List<UUID> playerIds = new ArrayList<>(this.pending.keySet());
        for (UUID playerId : playerIds) {
            this.clearPlayerSilently(playerId);
        }
    }

    private void clearPlayerSilently(@NotNull UUID playerId) {
        PendingSign removed = this.pending.remove(playerId);
        if (removed == null) return;
        removed.completed.set(true);
        removed.cancelTimeout();
        Player online = Bukkit.getPlayer(playerId);
        if (online != null && online.isOnline()) {
            this.scheduleRestoreFakeSign(online, removed);
        }
    }

    private void scheduleRestoreFakeSign(@NotNull Player player, @NotNull PendingSign session) {
        if (!this.core.isEnabled() || !player.isOnline()) return;
        World world = Bukkit.getWorld(session.worldId);
        if (world == null) return;
        Location loc = new Location(world, session.x, session.y, session.z);
        this.core.scheduler().at(loc, () -> {
            if (!world.isChunkLoaded(session.x >> 4, session.z >> 4)) return;
            BlockData realData = world.getBlockData(loc);
            if (!this.core.isEnabled()) return;
            this.core.scheduler().entity(player, () -> {
                if (player.isOnline() && player.getWorld().getUID().equals(session.worldId)) {
                    player.sendBlockChange(loc, realData);
                }
            });
        });
    }

    private void runTimeoutQuietly(@NotNull PendingSign session) {
        if (!this.core.isEnabled()) return;
        try {
            session.onTimeout.run();
        } catch (Throwable t) {
            this.core.getLogger().log(Level.WARNING, "Virtual sign cancel callback threw for owner " + session.ownerId, t);
        }
    }
}
