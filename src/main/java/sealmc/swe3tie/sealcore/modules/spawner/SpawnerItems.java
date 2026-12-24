package sealmc.swe3tie.sealcore.modules.spawner;

import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.ui.GuiStyle;

/**
 * Shared item builder and identifier for SealCore spawners. Uses the same {@code sealcore:shop_spawner}
 * PDC marker as {@code ShopSpawnerListener} so shop, mined, and admin-given spawners always stack.
 */
public final class SpawnerItems {

    public static final NamespacedKey SPAWNER_KEY = new NamespacedKey("sealcore", "shop_spawner");

    private SpawnerItems() {
    }

    @NotNull
    public static ItemStack create(
        @NotNull SpawnerType type,
        int amount,
        @NotNull SpawnerConfig config,
        @NotNull LangService lang
    ) {
        int clamped = Math.max(1, Math.min(64, amount));
        ItemStack stack = new ItemStack(Material.SPAWNER, clamped);
        ItemMeta rawMeta = stack.getItemMeta();
        if (rawMeta instanceof BlockStateMeta meta && meta.getBlockState() instanceof CreatureSpawner state) {
            state.setSpawnedType(type.entityType());
            meta.setBlockState(state);
            meta.getPersistentDataContainer().set(SPAWNER_KEY, PersistentDataType.STRING, type.shopId());
            String nameTemplate = GuiStyle.replaceAccent(config.spawnerItemName());
            if (!nameTemplate.isBlank()) {
                meta.displayName(lang.parse(
                    nameTemplate,
                    null,
                    Placeholder.unparsed("type", config.mobLabel(type))
                ).decoration(TextDecoration.ITALIC, false));
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** Identifies a SealCore spawner item from its PDC marker or {@link CreatureSpawner} block state. */
    @Nullable
    public static SpawnerType readType(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.SPAWNER || item.isEmpty()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        String marker = meta.getPersistentDataContainer().get(SPAWNER_KEY, PersistentDataType.STRING);
        if (marker != null) {
            return SpawnerType.fromId(marker);
        }
        if (meta instanceof BlockStateMeta blockStateMeta && blockStateMeta.getBlockState() instanceof CreatureSpawner state) {
            EntityType spawned = state.getSpawnedType();
            return SpawnerType.fromEntityType(spawned);
        }
        return null;
    }

    /** Returns {@code true} only if the item carries the SealCore spawner PDC marker (never natural vanilla items). */
    @Nullable
    public static SpawnerType readMarkedType(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.SPAWNER || item.isEmpty()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        String marker = meta.getPersistentDataContainer().get(SPAWNER_KEY, PersistentDataType.STRING);
        return marker == null ? null : SpawnerType.fromId(marker);
    }
}
