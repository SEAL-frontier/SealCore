package sealmc.swe3tie.sealcore.modules.combat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.permission.RankPerks;
import sealmc.swe3tie.sealcore.core.combat.DamagerResolver;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** Handles combat tagging on damage, command blocking, death messages and kill rewards. */
public final class CombatListener implements Listener {

    /** Victim -> killer for players who combat-logged; consumed by {@link #onPlayerDeath}. */
    private final Map<UUID, UUID> surrenders = new ConcurrentHashMap<>();

    private final CombatModule module;
    private final SealCore core;

    public CombatListener(@NotNull CombatModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void clearSurrenders() {
        this.surrenders.clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        if (this.surrenders.containsKey(victim.getUniqueId())) return;

        Player attacker = DamagerResolver.resolve(event.getDamager());
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) return;

        this.module.enterCombat(attacker, victim);
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        UUID victimId = victim.getUniqueId();
        // Read the attacker first: ending the combat below drops the tracking entry.
        UUID trackedAttackerId = this.module.lastAttacker(victimId);

        UUID surrenderKillerId = this.surrenders.remove(victimId);
        if (surrenderKillerId != null) {
            Player killer = Bukkit.getPlayer(surrenderKillerId);
            if (killer == null || killer.getUniqueId().equals(victimId)) {
                this.endFight(victim, null);
                return;
            }
            event.deathMessage(this.core.lang().componentOrNull(
                "combat.death.surrender",
                null,
                Placeholder.unparsed("player", victim.getName()),
                Placeholder.unparsed("killer", killer.getName())
            ));
            this.endFight(victim, killer);
            this.handleKillReward(killer, victim);
            return;
        }

        Player killer = victim.getKiller();
        if (killer == null) {
            EntityDamageEvent lastDamage = victim.getLastDamageCause();
            if (lastDamage instanceof EntityDamageByEntityEvent edbe) {
                Player resolved = DamagerResolver.resolve(edbe.getDamager());
                if (resolved != null && resolved.isOnline()) {
                    killer = resolved;
                }
            }
        }
        // Only credit a remembered attacker while the victim is still tagged: a stale entry from an
        // old fight must not turn a fall or mob death into a PvP kill.
        if (killer == null && trackedAttackerId != null && this.module.isInCombat(victimId)) {
            killer = Bukkit.getPlayer(trackedAttackerId);
        }
        if (killer == null || killer.getUniqueId().equals(victimId)) {
            this.endFight(victim, null);
            return;
        }

        event.deathMessage(this.core.lang().componentOrNull(
            "combat.death.pvp",
            null,
            Placeholder.unparsed("player", victim.getName()),
            Placeholder.unparsed("killer", killer.getName())
        ));
        this.endFight(victim, killer);
        this.handleKillReward(killer, victim);
    }

    /**
     * Combat logging: if the leaver is still in combat, they are killed by their last attacker, so
     * loot drops, kill credit, statistics and the death screen all behave exactly like a real kill.
     * The kill is applied before the player leaves, otherwise the damage would be discarded.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        try {
            this.module.rewards().evict(uuid);
        } catch (IllegalStateException ignored) {
        }
        if (!this.module.isInCombat(uuid)) return;

        // Read the attacker before clearing the combat state, which drops the tracking entry.
        UUID killerId = this.module.lastAttacker(uuid);
        CombatConfig config = this.module.combatConfig();
        this.module.endCombat(uuid, CombatEndReason.QUIT);

        if (!config.punishQuit()) return;
        if (player.isOp() || player.hasPermission("sealcore.admin")
            || player.hasPermission(config.bypassPermission())) {
            return;
        }
        if (player.isDead() || player.getHealth() <= 0.0) return;

        Player killer = killerId == null ? null : Bukkit.getPlayer(killerId);
        if (killer != null && killer.getUniqueId().equals(uuid)) killer = null;

        this.strikeLightning(player, killer, config.quitLightning());

        if (killer == null) {
            // Nobody to credit: a plain environmental death with the vanilla message.
            player.setHealth(0.0);
            return;
        }

        // Register the surrender first: the death event fires from inside damage()/setHealth(0) and
        // rewrites the death message and pays the reward for victims listed here.
        this.surrenders.put(uuid, killerId);
        try {
            if (this.core.scheduler().owns(killer)) {
                // Clear the post-hit invulnerability window so the hit always lands at full strength.
                player.setNoDamageTicks(0);
                DamageSource source = DamageSource.builder(DamageType.PLAYER_ATTACK)
                    .withCausingEntity(killer)
                    .withDirectEntity(killer)
                    .build();
                player.damage(player.getHealth() + player.getAbsorptionAmount(), source);
            }

            // On Folia when killer is in a different region, or if another plugin cancelled damage(),
            // finish the kill directly on the quitting player's region thread; onPlayerDeath still
            // attributes the surrender and rewards via this.surrenders.
            if (!player.isDead() && player.getHealth() > 0.0) {
                player.setHealth(0.0);
            }
        } finally {
            if (this.surrenders.remove(uuid) != null) {
                // No death event ever ran (the player was already being removed or cancelled), so
                // credit the kill directly once.
                this.endFight(player, killer);
                this.handleKillReward(killer, player);
                this.core.getLogger().warning("Combat log by " + player.getName()
                    + " raised no death event; kill credited to " + killer.getName() + " directly.");
            }
        }
    }

    /**
     * A death ends the fight for both sides, so the killer is released from combat as well.
     * The tick task only refreshes combatants that are still tagged, so the leftover countdown has
     * to be cleared here or it would stay frozen on the killer's screen.
     */
    private void endFight(@NotNull Player victim, @Nullable Player killer) {
        UUID victimId = victim.getUniqueId();
        this.module.endCombat(victimId, CombatEndReason.DEATH);
        this.clearActionBar(victim);

        if (killer == null) return;
        UUID killerId = killer.getUniqueId();
        if (killerId.equals(victimId)) return;
        this.module.endCombat(killerId, CombatEndReason.KILL);
        this.clearActionBar(killer);
    }

    private void clearActionBar(@NotNull Player player) {
        this.core.scheduler().entity(player, () -> {
            if (player.isOnline()) player.sendActionBar(Component.empty());
        });
    }

    /** Client-side lightning at the surrendering player, visible only to them and their killer. */
    private void strikeLightning(@NotNull Player player, @Nullable Player killer, boolean enabled) {
        if (!enabled) return;
        if (!this.core.hooks().isAvailable(Hook.PACKETEVENTS)) return;

        List<Player> viewers = new ArrayList<>(1);
        if (killer != null && !killer.getUniqueId().equals(player.getUniqueId())) {
            viewers.add(killer);
        }
        if (viewers.isEmpty()) return;

        try {
            FakeLightning.strike(player.getLocation(), viewers,
                task -> this.core.scheduler().globalLater(task, FakeLightning.DESTROY_DELAY_TICKS));
        } catch (LinkageError | RuntimeException ignored) {
            // PacketEvents unavailable or mid-shutdown: the punishment itself still applies.
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!this.module.isInCombat(player.getUniqueId())) return;

        CombatConfig config = this.module.combatConfig();
        if (player.isOp() || player.hasPermission("sealcore.admin")
            || player.hasPermission(config.bypassPermission())) {
            return;
        }

        if (CombatConfig.isBlockedCommand(event.getMessage(), config.blockedCommands())) {
            event.setCancelled(true);
            int timeLeft = this.module.timeLeftSeconds(player.getUniqueId());
            this.core.lang().send(player, "combat.blocked.chat",
                Placeholder.unparsed("time_left", String.valueOf(timeLeft)));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        }
    }

    private void handleKillReward(Player killer, Player victim) {
        CurrencyService currency = this.module.currency();
        if (currency == null) {
            this.core.getLogger().warning("Combat kill reward: no CurrencyService available.");
            return;
        }

        CombatConfig config = this.module.combatConfig();
        double amount = RankPerks.resolve(killer::hasPermission).killReward(config.killRewardAmount());
        if (!Double.isFinite(amount) || !(amount > 0D)) return;

        String currencyKey = config.killRewardCurrency();
        if (!currency.exists(currencyKey)) {
            this.core.getLogger().warning("Combat kill reward: currency '" + currencyKey
                + "' does not exist in economy provider (check plugins/ExcellentEconomy/currencies/" + currencyKey + ".yml).");
            return;
        }

        long cooldownMs = config.killRewardCooldownMillis();
        UUID killerId = killer.getUniqueId();
        UUID victimId = victim.getUniqueId();
        String victimName = victim.getName();
        long now = System.currentTimeMillis();

        this.module.rewards().tryReserveReward(killerId, victimId, cooldownMs, now).thenAccept(reservation -> {
            if (!reservation.eligible()) return;

            currency.deposit(killerId, currencyKey, amount, "combat-kill").whenComplete((success, err) -> {
                if (err != null || !Boolean.TRUE.equals(success)) {
                    this.core.getLogger().log(Level.WARNING, "Combat kill reward: deposit failed for " + killer.getName(), err);
                    this.module.rewards().rollbackReservation(killerId, victimId, now, reservation.previousLastRewardAt())
                        .exceptionally(rbErr -> {
                            this.core.getLogger().log(Level.WARNING, "Failed to rollback kill reward reservation for " + killerId, rbErr);
                            return null;
                        });
                    return;
                }

                String formattedAmount = (amount == (long) amount)
                    ? String.valueOf((long) amount)
                    : String.valueOf(amount);

                TagResolver[] resolvers = new TagResolver[] {
                    Placeholder.unparsed("amount", formattedAmount),
                    Placeholder.unparsed("shards", formattedAmount),
                    Placeholder.unparsed("player", victimName)
                };

                this.core.scheduler().entity(killer, () -> {
                    if (!killer.isOnline()) return;
                    this.core.lang().send(killer, "combat.kill.rank-reward-chat", resolvers);
                    this.core.lang().sendActionBar(killer, "combat.kill.rank-reward-actionbar", resolvers);
                });
            });
        }).exceptionally(ex -> {
            this.core.getLogger().log(Level.WARNING, "Error reserving kill reward eligibility for " + killerId, ex);
            return null;
        });
    }
}
