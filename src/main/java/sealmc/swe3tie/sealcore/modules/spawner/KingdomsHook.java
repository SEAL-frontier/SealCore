package sealmc.swe3tie.sealcore.modules.spawner;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Method;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Optional reflection-based soft-hook into KingdomsX claim protection.
 * <p>
 * Keeps SealCore completely free of a hard KingdomsX compile/runtime dependency while preventing
 * untrusted players from opening, stacking, or breaking spawners inside claimed kingdom land.
 */
public final class KingdomsHook {

    private final Logger logger;
    private volatile boolean initialized;
    private volatile boolean available;
    private volatile boolean warned;

    private Method getLandMethod;
    private Method landIsClaimedMethod;
    private Method landGetKingdomIdMethod;
    private Method getKingdomPlayerMethod;
    private Method kpGetKingdomIdMethod;
    private Method kpIsAdminMethod;
    private Method landGetKingdomMethod;
    private Method kingdomHasPermissionMethod;
    private Object permInteract;
    private Object permBuild;

    public KingdomsHook(@NotNull Logger logger) {
        this.logger = logger;
    }

    public boolean isAvailable() {
        this.ensureInitialized();
        return this.available && Bukkit.getPluginManager().isPluginEnabled("Kingdoms");
    }

    /** Returns {@code true} if {@code player} is allowed to break/stack a spawner at {@code location}. */
    public boolean canBuild(@NotNull Player player, @NotNull Location location) {
        return this.checkAccess(player, location, true);
    }

    /** Returns {@code true} if {@code player} is allowed to open a spawner GUI at {@code location}. */
    public boolean canInteract(@NotNull Player player, @NotNull Location location) {
        return this.checkAccess(player, location, false);
    }

    private boolean checkAccess(@NotNull Player player, @NotNull Location location, boolean requireBuild) {
        if (player.hasPermission("sealcore.admin")) return true;
        if (!this.isAvailable()) return true;

        try {
            Object land = this.getLandMethod.invoke(null, location);
            if (land == null) return true;
            if (this.landIsClaimedMethod != null && !Boolean.TRUE.equals(this.landIsClaimedMethod.invoke(land))) {
                return true;
            }
            Object landKingdomId = this.landGetKingdomIdMethod.invoke(land);
            if (landKingdomId == null) return true;

            Object kp = this.getKingdomPlayerMethod.invoke(null, player);
            if (kp == null) return false;
            if (this.kpIsAdminMethod != null && Boolean.TRUE.equals(this.kpIsAdminMethod.invoke(kp))) {
                return true;
            }

            Object playerKingdomId = this.kpGetKingdomIdMethod.invoke(kp);
            if (playerKingdomId != null && playerKingdomId.equals(landKingdomId)) {
                return true;
            }

            // Fall back to KingdomsX relationship permission check (e.g. allied/trusted build/interact)
            if (this.landGetKingdomMethod != null && this.kingdomHasPermissionMethod != null) {
                Object perm = requireBuild ? this.permBuild : this.permInteract;
                Object kingdom = this.landGetKingdomMethod.invoke(land);
                if (kingdom != null && perm != null) {
                    Object allowed = this.kingdomHasPermissionMethod.invoke(kingdom, kp, perm);
                    if (allowed instanceof Boolean bool) {
                        return bool;
                    }
                }
            }
            return false;
        } catch (Throwable t) {
            if (!this.warned) {
                this.warned = true;
                this.logger.log(Level.WARNING, "KingdomsX protection check failed; falling back to Bukkit events only", t);
            }
            return true;
        }
    }

    private void ensureInitialized() {
        if (this.initialized) return;
        synchronized (this) {
            if (this.initialized) return;
            this.initialized = true;
            if (!Bukkit.getPluginManager().isPluginEnabled("Kingdoms")) {
                this.available = false;
                return;
            }
            try {
                Class<?> landClass = Class.forName("org.kingdoms.constants.land.Land");
                Class<?> kpClass = Class.forName("org.kingdoms.constants.player.KingdomPlayer");
                this.getLandMethod = landClass.getMethod("getLand", Location.class);
                this.landGetKingdomIdMethod = landClass.getMethod("getKingdomId");
                try {
                    this.landIsClaimedMethod = landClass.getMethod("isClaimed");
                } catch (NoSuchMethodException ignored) {
                    this.landIsClaimedMethod = null;
                }
                this.getKingdomPlayerMethod = kpClass.getMethod("getKingdomPlayer", OfflinePlayer.class);
                this.kpGetKingdomIdMethod = kpClass.getMethod("getKingdomId");
                try {
                    this.kpIsAdminMethod = kpClass.getMethod("isAdmin");
                } catch (NoSuchMethodException ignored) {
                    this.kpIsAdminMethod = null;
                }

                // Optional relationship permission lookup
                try {
                    Class<?> kingdomClass = Class.forName("org.kingdoms.constants.group.Kingdom");
                    Class<?> permClass = Class.forName("org.kingdoms.constants.group.model.relationships.KingdomRelation$StandardPermission");
                    this.landGetKingdomMethod = landClass.getMethod("getKingdom");
                    this.kingdomHasPermissionMethod = kingdomClass.getMethod("hasPermission", kpClass, permClass);
                    this.permBuild = resolveEnumConstant(permClass, "BUILD");
                    this.permInteract = resolveEnumConstant(permClass, "INTERACT");
                } catch (Throwable ignored) {
                    this.landGetKingdomMethod = null;
                    this.kingdomHasPermissionMethod = null;
                }

                this.available = true;
                this.logger.info("Hooked into KingdomsX for spawner claim protection.");
            } catch (Throwable t) {
                this.available = false;
                this.logger.log(Level.WARNING, "KingdomsX detected but API could not be hooked reflectively", t);
            }
        }
    }

    private static Object resolveEnumConstant(@NotNull Class<?> enumClass, @NotNull String name) {
        Object[] constants = enumClass.getEnumConstants();
        if (constants == null) return null;
        for (Object c : constants) {
            if (c instanceof Enum<?> e && e.name().equalsIgnoreCase(name)) {
                return e;
            }
        }
        return null;
    }
}
