package sealmc.swe3tie.sealcore.modules.combat;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.sound.SoundCategory;
import com.github.retrooper.packetevents.protocol.sound.Sounds;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSoundEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Client-side-only lightning bolt and thunder, sent to a chosen set of viewers through PacketEvents.
 * <p>
 * Nothing is spawned server-side, so there is no fire, no damage and no effect on the surrounding
 * world; players who were not selected never see it.
 */
public final class FakeLightning {

    /** Ticks the client keeps the bolt entity before it is despawned. */
    public static final long DESTROY_DELAY_TICKS = 10L;

    /** Vanilla allocates entity ids upwards from 1, so a high descending counter never collides. */
    private static final AtomicInteger NEXT_ENTITY_ID = new AtomicInteger(Integer.MAX_VALUE - 10_000);

    private FakeLightning() {
    }

    /**
     * Sends the bolt and thunder to {@code viewers} and schedules the despawn through {@code later}.
     *
     * @param soon schedules a task a few ticks from now (the caller supplies its platform scheduler)
     */
    public static void strike(@NotNull Location location, @NotNull Collection<Player> viewers,
                              @NotNull Consumer<Runnable> soon) {
        if (viewers.isEmpty()) return;

        int entityId = NEXT_ENTITY_ID.getAndDecrement();
        Vector3d position = new Vector3d(location.getX(), location.getY(), location.getZ());

        for (Player viewer : viewers) {
            if (viewer == null || !viewer.isOnline()) continue;

            // A fresh wrapper per viewer: wrappers carry an output buffer once serialised.
            send(viewer, new WrapperPlayServerSpawnEntity(
                entityId,
                Optional.of(UUID.randomUUID()),
                EntityTypes.LIGHTNING_BOLT,
                position,
                0F, 0F, 0F,
                0,
                Optional.empty()
            ));
            send(viewer, new WrapperPlayServerSoundEffect(
                Sounds.ENTITY_LIGHTNING_BOLT_THUNDER,
                SoundCategory.WEATHER,
                position,
                1.0F, 1.0F
            ));
        }

        soon.accept(() -> {
            for (Player viewer : viewers) {
                if (viewer == null || !viewer.isOnline()) continue;
                try {
                    send(viewer, new WrapperPlayServerDestroyEntities(entityId));
                } catch (LinkageError | RuntimeException ignored) {
                    // Ignore disconnect or PacketEvents teardown during delayed destroy.
                }
            }
        });
    }

    private static void send(@NotNull Player viewer, @NotNull PacketWrapper<?> packet) {
        PacketEvents.getAPI().getPlayerManager().sendPacket(viewer, packet);
    }
}
