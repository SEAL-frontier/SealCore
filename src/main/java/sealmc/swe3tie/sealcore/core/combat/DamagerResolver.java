package sealmc.swe3tie.sealcore.core.combat;

import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.LightningStrike;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.projectiles.ProjectileSource;
import org.jetbrains.annotations.Nullable;

/**
 * Shared resolver mapping any damage-dealing entity back to its originating {@link Player},
 * covering direct hits, projectiles, fireworks, recursive primed TNT chains, area effect clouds,
 * lightning strikes, and player-owned tameable mobs.
 */
public final class DamagerResolver {

    private static final int MAX_DEPTH = 8;

    private DamagerResolver() {
    }

    @Nullable
    public static Player resolve(@Nullable Entity damager) {
        return resolveInternal(damager, 0);
    }

    @Nullable
    private static Player resolveInternal(@Nullable Entity damager, int depth) {
        if (damager == null || depth >= MAX_DEPTH) {
            return null;
        }
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player player) {
                return player;
            }
            if (shooter instanceof Entity entity) {
                return resolveInternal(entity, depth + 1);
            }
        }
        if (damager instanceof TNTPrimed tnt) {
            Entity source = tnt.getSource();
            if (source != null) {
                return resolveInternal(source, depth + 1);
            }
        }
        if (damager instanceof AreaEffectCloud cloud) {
            ProjectileSource source = cloud.getSource();
            if (source instanceof Player player) {
                return player;
            }
            if (source instanceof Entity entity) {
                return resolveInternal(entity, depth + 1);
            }
        }
        if (damager instanceof Firework firework) {
            ProjectileSource shooter = firework.getShooter();
            if (shooter instanceof Player player) {
                return player;
            }
            if (shooter instanceof Entity entity) {
                return resolveInternal(entity, depth + 1);
            }
        }
        if (damager instanceof Tameable tameable && tameable.isTamed() && tameable.getOwner() instanceof Player owner) {
            return owner;
        }
        if (damager instanceof LightningStrike lightning) {
            return lightning.getCausingPlayer();
        }
        return null;
    }
}
