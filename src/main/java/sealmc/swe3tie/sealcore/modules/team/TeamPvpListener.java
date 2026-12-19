package sealmc.swe3tie.sealcore.modules.team;

import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.combat.DamagerResolver;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;

import java.util.Collection;
import java.util.Set;

/**
 * Cancels teammate-vs-teammate PvP damage, combustion, and harmful potion/cloud effects at
 * {@code LOW} priority when the team has PvP disabled, running before combat-tagging listeners
 * so accidental friendly hits never trigger combat tags.
 */
public final class TeamPvpListener implements Listener {

    private static final Set<PotionEffectType> HARMFUL_EFFECTS = Set.of(
        PotionEffectType.POISON,
        PotionEffectType.INSTANT_DAMAGE,
        PotionEffectType.WITHER,
        PotionEffectType.SLOWNESS,
        PotionEffectType.WEAKNESS,
        PotionEffectType.MINING_FATIGUE,
        PotionEffectType.BLINDNESS,
        PotionEffectType.DARKNESS,
        PotionEffectType.NAUSEA,
        PotionEffectType.HUNGER,
        PotionEffectType.LEVITATION,
        PotionEffectType.OOZING,
        PotionEffectType.INFESTED,
        PotionEffectType.WEAVING,
        PotionEffectType.WIND_CHARGED
    );

    private final TeamModule module;

    public TeamPvpListener(@NotNull TeamModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityDamageByEntity(@NotNull EntityDamageByEntityEvent event) {
        if (!this.module.isActive()) return;
        if (!(event.getEntity() instanceof Player victim)) return;
        if (this.isFriendlyBlocked(event.getDamager(), victim)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityCombustByEntity(@NotNull EntityCombustByEntityEvent event) {
        if (!this.module.isActive()) return;
        if (!(event.getEntity() instanceof Player victim)) return;
        if (this.isFriendlyBlocked(event.getCombuster(), victim)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPotionSplash(@NotNull PotionSplashEvent event) {
        if (!this.module.isActive()) return;
        ThrownPotion potion = event.getPotion();
        if (!hasHarmfulEffect(potion.getEffects())) return;
        Player attacker = DamagerResolver.resolve(potion);
        if (attacker == null) return;
        for (LivingEntity entity : event.getAffectedEntities()) {
            if (entity instanceof Player victim && this.isSameTeamPvpOff(attacker, victim)) {
                event.setIntensity(victim, 0.0);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onAreaEffectCloudApply(@NotNull AreaEffectCloudApplyEvent event) {
        if (!this.module.isActive()) return;
        AreaEffectCloud cloud = event.getEntity();
        if (!hasHarmfulEffect(cloud.getCustomEffects())) {
            var base = cloud.getBasePotionType();
            if (base == null || !hasHarmfulEffect(base.getPotionEffects())) {
                return;
            }
        }
        Player attacker = DamagerResolver.resolve(cloud);
        if (attacker == null) return;
        event.getAffectedEntities().removeIf(entity ->
            entity instanceof Player victim && this.isSameTeamPvpOff(attacker, victim));
    }

    private boolean isFriendlyBlocked(@Nullable Entity damager, @NotNull Player victim) {
        Player attacker = DamagerResolver.resolve(damager);
        return attacker != null && this.isSameTeamPvpOff(attacker, victim);
    }

    private boolean isSameTeamPvpOff(@NotNull Player attacker, @NotNull Player victim) {
        if (attacker.getUniqueId().equals(victim.getUniqueId())) return false;
        TeamRecord victimTeam = this.module.store().teamOf(victim.getUniqueId());
        if (victimTeam == null || victimTeam.pvpEnabled()) return false;
        TeamRecord attackerTeam = this.module.store().teamOf(attacker.getUniqueId());
        return attackerTeam != null && victimTeam.id().equals(attackerTeam.id());
    }

    private static boolean hasHarmfulEffect(@NotNull Collection<PotionEffect> effects) {
        for (PotionEffect effect : effects) {
            if (effect != null && HARMFUL_EFFECTS.contains(effect.getType())) {
                return true;
            }
        }
        return false;
    }
}
