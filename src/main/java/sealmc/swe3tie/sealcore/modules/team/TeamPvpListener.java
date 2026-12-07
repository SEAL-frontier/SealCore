package sealmc.swe3tie.sealcore.modules.team;

import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;

/**
 * Cancels teammate-vs-teammate PvP damage at {@code LOW} priority when the team has PvP disabled,
 * running before combat-tagging listeners so accidental friendly hits never trigger combat tags.
 */
public final class TeamPvpListener implements Listener {

    private final TeamModule module;

    public TeamPvpListener(@NotNull TeamModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityDamageByEntity(@NotNull EntityDamageByEntityEvent event) {
        if (!this.module.isActive()) return;
        if (!(event.getEntity() instanceof Player victim)) return;

        Player attacker = resolvePlayerAttacker(event.getDamager());
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) return;

        TeamRecord victimTeam = this.module.store().teamOf(victim.getUniqueId());
        if (victimTeam == null || victimTeam.pvpEnabled()) return;

        TeamRecord attackerTeam = this.module.store().teamOf(attacker.getUniqueId());
        if (attackerTeam != null && victimTeam.id().equals(attackerTeam.id())) {
            event.setCancelled(true);
        }
    }

    @Nullable
    private static Player resolvePlayerAttacker(@Nullable Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player shooter) return shooter;
        if (damager instanceof AreaEffectCloud cloud && cloud.getSource() instanceof Player source) return source;
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player source) return source;
        if (damager instanceof Firework fw && fw.getShooter() instanceof Player source) return source;
        return null;
    }
}
