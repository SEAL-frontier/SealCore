package sealmc.swe3tie.sealcore.modules.combat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.core.storage.StorageService;

import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Combat module managing PvP combat tags, command blocking, kill rewards and death notices.
 */
public final class CombatModule extends SealModule {

    private final CombatService service = new CombatService();
    private final List<Consumer<Player>> combatEnterListeners = new CopyOnWriteArrayList<>();
    private volatile CombatListener listener;
    private volatile KillRewardStore rewardStore;
    private volatile CombatConfig config = CombatConfig.load(null);

    public CombatModule(@NotNull SealCore core) {
        super(core, "combat");
    }

    @Override
    protected void onEnable() throws Exception {
        this.core.storage().migrate("combat", List.of(
            new StorageService.Migration(1, (connection, storage) -> {
                String table = storage.table("combat_kill_cooldown");
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " ("
                        + "killer_uuid VARCHAR(36) NOT NULL, "
                        + "victim_uuid VARCHAR(36) NOT NULL, "
                        + "last_reward_at BIGINT NOT NULL, "
                        + "PRIMARY KEY (killer_uuid, victim_uuid))");
                }
            })
        ));

        this.rewardStore = new KillRewardStore(this.core.storage());
        this.config = CombatConfig.load(this.config());

        this.listener = new CombatListener(this);
        this.listen(this.listener);
        this.track(this.core.scheduler().globalTimer(this::tickActionBars, 20L, 20L));

        this.registerPlaceholders(this::resolvePlaceholder);
    }

    @Override
    protected void onDisable() {
        CombatListener activeListener = this.listener;
        if (activeListener != null) {
            activeListener.clearSurrenders();
            this.listener = null;
        }
        this.service.clear();
        this.combatEnterListeners.clear();
        KillRewardStore store = this.rewardStore;
        if (store != null) {
            store.clear();
        }
        this.rewardStore = null;
    }

    @Override
    protected void onReload() {
        this.config = CombatConfig.load(this.config());
    }

    /** Triggers combat between two players and notifies registered hooks. */
    public void enterCombat(@NotNull Player attacker, @NotNull Player victim) {
        long durationMs = this.config.combatSeconds() * 1000L;
        UUID attackerId = attacker.getUniqueId();
        UUID victimId = victim.getUniqueId();

        boolean attackerWasIn = this.service.isInCombat(attackerId);
        boolean victimWasIn = this.service.isInCombat(victimId);

        this.service.enterCombat(attackerId, victimId, durationMs);

        if (!attackerWasIn) {
            this.sendCombatActionBar(attacker, this.config.combatSeconds());
        }
        if (!victimWasIn) {
            this.sendCombatActionBar(victim, this.config.combatSeconds());
        }

        for (Consumer<Player> listener : this.combatEnterListeners) {
            if (!attackerWasIn) {
                this.dispatchEnterListener(listener, attacker);
            }
            if (!victimWasIn) {
                this.dispatchEnterListener(listener, victim);
            }
        }
    }

    private void dispatchEnterListener(@NotNull Consumer<Player> listener, @NotNull Player player) {
        Runnable task = () -> {
            try {
                listener.accept(player);
            } catch (Throwable t) {
                this.core.getLogger().log(Level.WARNING, "Combat enter listener threw for " + player.getName(), t);
            }
        };
        if (this.core.scheduler().owns(player)) {
            task.run();
        } else {
            this.core.scheduler().entity(player, task);
        }
    }

    private void tickActionBars() {
        for (UUID uuid : this.service.activeCombatants()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                int left = this.service.timeLeftSeconds(uuid);
                if (left > 0) {
                    this.sendCombatActionBar(player, left);
                } else if (!this.service.isInCombat(uuid)) {
                    // timeLeftSeconds already CAS-expired the tag; avoid unconditional endCombat
                    // so a concurrent refresh cannot be wiped.
                    this.core.scheduler().entity(player, () -> {
                        if (player.isOnline()) player.sendActionBar(Component.empty());
                    });
                }
            } else {
                this.service.endCombat(uuid, CombatEndReason.QUIT);
            }
        }
    }

    private void sendCombatActionBar(@NotNull Player player, int seconds) {
        this.core.scheduler().entity(player, () -> {
            if (!player.isOnline()) return;
            this.core.lang().sendActionBar(
                player,
                "combat.actionbar",
                Placeholder.unparsed("time_left", String.valueOf(seconds))
            );
        });
    }

    public boolean isInCombat(@NotNull UUID playerId) {
        return this.service.isInCombat(playerId);
    }

    public int timeLeftSeconds(@NotNull UUID playerId) {
        return this.service.timeLeftSeconds(playerId);
    }

    public boolean endCombat(@NotNull UUID playerId, @NotNull CombatEndReason reason) {
        return this.service.endCombat(playerId, reason);
    }

    @Nullable
    public UUID lastAttacker(@NotNull UUID playerId) {
        return this.service.lastAttacker(playerId);
    }

    public void addCombatEnterListener(@NotNull Consumer<Player> listener) {
        this.combatEnterListeners.add(listener);
    }

    public void removeCombatEnterListener(@NotNull Consumer<Player> listener) {
        this.combatEnterListeners.remove(listener);
    }

    @NotNull
    public CombatService combat() {
        return this.service;
    }

    @NotNull
    public KillRewardStore rewards() {
        KillRewardStore store = this.rewardStore;
        if (store == null) throw new IllegalStateException("KillRewardStore not loaded");
        return store;
    }

    @NotNull
    public CombatConfig combatConfig() {
        return this.config;
    }

    @Nullable
    public CurrencyService currency() {
        return this.core.hooks().currency();
    }

    @Nullable
    private String resolvePlaceholder(@Nullable OfflinePlayer player, @NotNull String params) {
        if (player == null) return null;
        UUID uuid = player.getUniqueId();
        return switch (params) {
            case "in_combat" -> String.valueOf(this.service.isInCombat(uuid));
            case "time_left" -> String.valueOf(this.service.timeLeftSeconds(uuid));
            default -> null;
        };
    }
}
