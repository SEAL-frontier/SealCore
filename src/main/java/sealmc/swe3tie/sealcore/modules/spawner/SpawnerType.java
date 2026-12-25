package sealmc.swe3tie.sealcore.modules.spawner;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * The 7 supported SealCore spawner types. Each produces exactly one mob drop item.
 */
public enum SpawnerType {
    PIG("pig", EntityType.PIG, Material.PORKCHOP, Material.SPAWNER, "Heo", "Thịt heo"),
    COW("cow", EntityType.COW, Material.BEEF, Material.SPAWNER, "Bò", "Thịt bò"),
    SKELETON("skeleton", EntityType.SKELETON, Material.BONE, Material.SKELETON_SKULL, "Bộ xương", "Xương"),
    CREEPER("creeper", EntityType.CREEPER, Material.GUNPOWDER, Material.CREEPER_HEAD, "Creeper", "Thuốc súng"),
    BLAZE("blaze", EntityType.BLAZE, Material.BLAZE_ROD, Material.SPAWNER, "Quỷ lửa", "Que lửa"),
    ZOMBIE("zombie", EntityType.ZOMBIE, Material.ROTTEN_FLESH, Material.ZOMBIE_HEAD, "Zombie", "Thịt thối"),
    IRON_GOLEM("iron_golem", EntityType.IRON_GOLEM, Material.IRON_INGOT, Material.SPAWNER, "Người sắt", "Phôi sắt");

    private final String id;
    private final String shopId;
    private final EntityType entityType;
    private final Material dropMaterial;
    private final Material iconMaterial;
    private final String defaultMobLabel;
    private final String defaultDropLabel;

    SpawnerType(
        @NotNull String id,
        @NotNull EntityType entityType,
        @NotNull Material dropMaterial,
        @NotNull Material iconMaterial,
        @NotNull String defaultMobLabel,
        @NotNull String defaultDropLabel
    ) {
        this.id = id;
        this.shopId = id + "_spawner";
        this.entityType = entityType;
        this.dropMaterial = dropMaterial;
        this.iconMaterial = iconMaterial;
        this.defaultMobLabel = defaultMobLabel;
        this.defaultDropLabel = defaultDropLabel;
    }

    @NotNull
    public String id() {
        return this.id;
    }

    /** Identifier used by the shard shop PDC marker (e.g. {@code pig_spawner}). */
    @NotNull
    public String shopId() {
        return this.shopId;
    }

    @NotNull
    public EntityType entityType() {
        return this.entityType;
    }

    @NotNull
    public Material dropMaterial() {
        return this.dropMaterial;
    }

    /** Mob head material if one exists in vanilla, otherwise {@link Material#SPAWNER}. */
    @NotNull
    public Material iconMaterial() {
        return this.iconMaterial;
    }

    @NotNull
    public String defaultMobLabel() {
        return this.defaultMobLabel;
    }

    @NotNull
    public String defaultDropLabel() {
        return this.defaultDropLabel;
    }

    @Nullable
    public static SpawnerType fromId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.endsWith("_spawner")) {
            normalized = normalized.substring(0, normalized.length() - "_spawner".length());
        }
        for (SpawnerType type : values()) {
            if (type.id.equals(normalized)) {
                return type;
            }
        }
        return null;
    }

    @Nullable
    public static SpawnerType fromEntityType(@Nullable EntityType entityType) {
        if (entityType == null) return null;
        for (SpawnerType type : values()) {
            if (type.entityType == entityType) {
                return type;
            }
        }
        return null;
    }
}
