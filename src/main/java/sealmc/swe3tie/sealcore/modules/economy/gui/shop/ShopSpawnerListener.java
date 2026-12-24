package sealmc.swe3tie.sealcore.modules.economy.gui.shop;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Vanilla spawner blocks. The shop marker also supports survival placement when NBT is ignored. */
public final class ShopSpawnerListener implements Listener {
    private static final NamespacedKey SPAWNER_ID = new NamespacedKey("sealcore", "shop_spawner");

    static @Nullable EntityType typeOf(@NotNull String id) {
        return switch (id) {
            case "pig_spawner" -> EntityType.PIG;
            case "cow_spawner" -> EntityType.COW;
            case "skeleton_spawner" -> EntityType.SKELETON;
            case "creeper_spawner" -> EntityType.CREEPER;
            case "blaze_spawner" -> EntityType.BLAZE;
            case "zombie_spawner" -> EntityType.ZOMBIE;
            case "iron_golem_spawner" -> EntityType.IRON_GOLEM;
            default -> null;
        };
    }

    static @NotNull ItemStack create(@NotNull String id, int amount) {
        EntityType type = typeOf(id);
        ItemStack item = new ItemStack(Material.SPAWNER, amount);
        if (type == null || !(item.getItemMeta() instanceof BlockStateMeta meta)
            || !(meta.getBlockState() instanceof CreatureSpawner state)) {
            throw new IllegalArgumentException("Unsupported shop spawner: " + id);
        }
        state.setSpawnedType(type);
        meta.setBlockState(state);
        meta.getPersistentDataContainer().set(SPAWNER_ID, PersistentDataType.STRING, id);
        if (!item.setItemMeta(meta)) throw new IllegalStateException("Cannot set spawner metadata: " + id);
        return item;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(@NotNull BlockPlaceEvent event) {
        if (!event.canBuild() || event.getBlockPlaced().getType() != Material.SPAWNER) return;
        String id = event.getItemInHand().getPersistentDataContainer().get(SPAWNER_ID, PersistentDataType.STRING);
        if (id == null) return;
        EntityType type = typeOf(id);
        if (type == null || !(event.getBlockPlaced().getState() instanceof CreatureSpawner state)) return;
        if (state.getSpawnedType() == type) return;
        state.setSpawnedType(type);
        if (!state.update(false, false)) event.setCancelled(true);
    }
}
