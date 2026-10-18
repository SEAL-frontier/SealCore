package sealmc.swe3tie.sealcore.modules.combat;

import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LightningStrike;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.projectiles.ProjectileSource;
import org.jetbrains.annotations.Nullable;

/** Resolves any damager entity back to the originating {@link Player}, if any. */
public final class DamagerResolver {

    private DamagerResolver() {
    }

    @Nullable
    public static Player resolve(@Nullable Entity damager) {
        if (damager == null) return null;
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player player) {
                return player;
            }
        }
        if (damager instanceof TNTPrimed tnt) {
            Entity source = tnt.getSource();
            if (source instanceof Player player) {
                return player;
            }
        }
        if (damager instanceof AreaEffectCloud cloud) {
            ProjectileSource source = cloud.getSource();
            if (source instanceof Player player) {
                return player;
            }
        }
        if (damager instanceof LightningStrike lightning) {
            Player player = lightning.getCausingPlayer();
            if (player != null) {
                return player;
            }
        }
        return null;
    }
}
