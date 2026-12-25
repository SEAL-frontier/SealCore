package sealmc.swe3tie.sealcore.core.cuboid;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Covers existing non-living entities, which Paper's LivingEntity move event does not report. */
public final class SpawnEntityFreeze {
    private record Frozen(Entity entity, int age, int fuse) {}
    private final SealCore core;
    private final Map<UUID, Frozen> frozen = new ConcurrentHashMap<>();
    private final Map<UUID, SealTask> tasks = new ConcurrentHashMap<>();
    private volatile boolean stopped;
    private SealTask discovery;

    public SpawnEntityFreeze(SealCore core) {
        this.core = core;
    }

    public void start() {
        this.discovery = this.core.scheduler().globalTimer(() -> {
            if (this.stopped) return;
            // Entity enumeration is a snapshot; all entity state access runs on its owning thread.
            for (var world : Bukkit.getWorlds()) {
                if (!this.core.cuboids().hasSpawn(world.getName())) continue;
                for (Entity entity : world.getEntities()) {
                    if (!(entity instanceof LivingEntity)) {
                        this.core.scheduler().entity(entity, () -> discover(entity));
                    }
                }
            }
        }, 1L, 20L);
    }

    private void discover(Entity entity) {
        if (this.stopped || !entity.isValid() || !this.core.cuboids().contains(Cuboid.Type.SPAWN, entity.getLocation())) return;
        UUID id = entity.getUniqueId();
        if (this.frozen.containsKey(id)) return;
        this.frozen.put(id, new Frozen(entity, entity.getTicksLived(),
            entity instanceof org.bukkit.entity.TNTPrimed tnt ? tnt.getFuseTicks() : -1));
        entity.setVelocity(new Vector());
        SealTask task = this.core.scheduler().entityTimer(entity, () -> tick(id), () -> forget(id), 1L, 1L);
        this.tasks.put(id, task);
        if (!task.isScheduled()) forget(id);
    }

    private void tick(UUID id) {
        Frozen state = this.frozen.get(id);
        if (state == null) return;
        Entity entity = state.entity;
        if (this.stopped || !this.core.cuboids().contains(Cuboid.Type.SPAWN, entity.getLocation())) {
            forget(id);
            return;
        }
        entity.setVelocity(new Vector());
        entity.setTicksLived(Math.max(1, state.age));
        if (entity instanceof org.bukkit.entity.TNTPrimed tnt) tnt.setFuseTicks(Math.max(2, state.fuse));
    }

    private void forget(UUID id) {
        this.frozen.remove(id);
        SealTask task = this.tasks.remove(id);
        if (task != null) task.cancel();
    }

    public void stop() {
        this.stopped = true;
        if (this.discovery != null) this.discovery.cancel();
        this.tasks.values().forEach(SealTask::cancel);
        this.tasks.clear();
        this.frozen.clear();
    }
}
