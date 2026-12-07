package sealmc.swe3tie.sealcore.modules.home;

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
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

/**
 * Isolated PacketEvents bridge for client-side virtual sign editing when renaming a home.
 * Never loaded unless {@code Hook.PACKET_EVENTS} is available.
 */
public final class HomePacketSignBridge extends PacketListenerAbstract implements HomeRenameService.SignOpener {

    private static final class PendingSign {
        final UUID worldId;
        final int x;
        final int y;
        final int z;
        final Consumer<String> onInput;
        final Runnable onTimeout;
        volatile SealTask timeoutTask;

        PendingSign(
            @NotNull UUID worldId,
            int x,
            int y,
            int z,
            @NotNull Consumer<String> onInput,
            @NotNull Runnable onTimeout
        ) {
            this.worldId = worldId;
            this.x = x;
            this.y = y;
            this.z = z;
            this.onInput = onInput;
            this.onTimeout = onTimeout;
        }
    }

    private final SealCore core;
    private final ConcurrentMap<UUID, PendingSign> pending = new ConcurrentHashMap<>();

    public HomePacketSignBridge(@NotNull SealCore core) {
        super(PacketListenerPriority.NORMAL);
        this.core = core;
    }

    public void register() {
        PacketEvents.getAPI().getEventManager().registerListener(this);
    }

    @Override
    public void unregister() {
        this.clearAll();
        PacketEvents.getAPI().getEventManager().unregisterListener(this);
    }

    @Override
    public void open(
        @NotNull Player player,
        int slot,
        @NotNull List<String> lines,
        long timeoutSeconds,
        @NotNull Consumer<String> onInput,
        @NotNull Runnable onTimeout
    ) {
        UUID playerId = player.getUniqueId();
        this.clearPlayer(playerId);

        Location base = player.getLocation();
        World world = base.getWorld();
        int bx = base.getBlockX();
        int by = Math.clamp(base.getBlockY() - 3, world.getMinHeight(), world.getMaxHeight() - 1);
        int bz = base.getBlockZ();
        Location signLoc = new Location(world, bx, by, bz);

        PendingSign session = new PendingSign(world.getUID(), bx, by, bz, onInput, onTimeout);
        this.pending.put(playerId, session);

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

        session.timeoutTask = this.core.scheduler().entityLater(player, () -> {
            if (!this.pending.remove(playerId, session)) return;
            this.restoreFakeSign(player, session);
            session.onTimeout.run();
        }, null, timeoutSeconds * 20L);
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

        if (!this.pending.remove(playerId, session)) return;
        event.setCancelled(true);

        if (session.timeoutTask != null) {
            session.timeoutTask.cancel();
        }

        String[] textLines = wrapper.getTextLines();
        String input = textLines != null && textLines.length > 0 && textLines[0] != null ? textLines[0] : "";
        Player online = Bukkit.getPlayer(playerId);
        if (online == null || !online.isOnline()) return;

        this.core.scheduler().entity(online, () -> {
            this.restoreFakeSign(online, session);
            session.onInput.accept(input);
        });
    }

    @Override
    public void clearPlayer(@NotNull UUID playerId) {
        PendingSign removed = this.pending.remove(playerId);
        if (removed == null) return;
        if (removed.timeoutTask != null) {
            removed.timeoutTask.cancel();
        }
        Player online = Bukkit.getPlayer(playerId);
        if (online != null && online.isOnline()) {
            this.core.scheduler().entity(online, () -> this.restoreFakeSign(online, removed));
        }
    }

    @Override
    public void clearAll() {
        for (PendingSign session : this.pending.values()) {
            if (session.timeoutTask != null) {
                session.timeoutTask.cancel();
            }
        }
        this.pending.clear();
    }

    private void restoreFakeSign(@NotNull Player player, @NotNull PendingSign session) {
        if (!player.isOnline()) return;
        World world = Bukkit.getWorld(session.worldId);
        if (world == null || !player.getWorld().getUID().equals(session.worldId)) return;
        Location loc = new Location(world, session.x, session.y, session.z);
        player.sendBlockChange(loc, world.getBlockData(loc));
    }
}
