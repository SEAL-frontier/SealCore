package sealmc.swe3tie.sealcore.modules.combat;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Pure state tracking active combat expiration and last attacker per player. Thread-safe. */
public final class CombatService {

    private record CombatState(long expiryMillis, @Nullable UUID lastAttacker) {
    }

    private final ConcurrentMap<UUID, CombatState> states = new ConcurrentHashMap<>();

    public void enterCombat(@NotNull UUID a, @NotNull UUID b, long durationMs) {
        long now = System.currentTimeMillis();
        this.enterCombat(a, b, durationMs, now);
    }

    public void enterCombat(@NotNull UUID attacker, @NotNull UUID victim, long durationMs, long nowMillis) {
        long newExpiry = nowMillis + Math.max(0L, durationMs);
        this.states.compute(attacker, (id, existing) ->
            new CombatState(newExpiry, existing != null && nowMillis < existing.expiryMillis() ? existing.lastAttacker() : null));
        this.states.put(victim, new CombatState(newExpiry, attacker));
    }

    @Nullable
    public UUID lastAttacker(@NotNull UUID uuid) {
        CombatState state = this.states.get(uuid);
        return state == null ? null : state.lastAttacker();
    }

    public void enterCombat(@NotNull UUID uuid, long durationMs, long nowMillis) {
        long newExpiry = nowMillis + Math.max(0L, durationMs);
        this.states.compute(uuid, (id, existing) ->
            new CombatState(newExpiry, existing != null && nowMillis < existing.expiryMillis() ? existing.lastAttacker() : null));
    }

    public boolean isInCombat(@NotNull UUID uuid) {
        return this.isInCombat(uuid, System.currentTimeMillis());
    }

    public boolean isInCombat(@NotNull UUID uuid, long nowMillis) {
        CombatState state = this.states.get(uuid);
        if (state == null) return false;
        if (nowMillis >= state.expiryMillis()) {
            this.states.remove(uuid, state);
            return false;
        }
        return true;
    }

    public long timeLeftMillis(@NotNull UUID uuid) {
        return this.timeLeftMillis(uuid, System.currentTimeMillis());
    }

    public long timeLeftMillis(@NotNull UUID uuid, long nowMillis) {
        CombatState state = this.states.get(uuid);
        if (state == null) return 0L;
        long left = state.expiryMillis() - nowMillis;
        if (left <= 0L) {
            this.states.remove(uuid, state);
            return 0L;
        }
        return left;
    }

    public int timeLeftSeconds(@NotNull UUID uuid) {
        return this.timeLeftSeconds(uuid, System.currentTimeMillis());
    }

    public int timeLeftSeconds(@NotNull UUID uuid, long nowMillis) {
        long left = this.timeLeftMillis(uuid, nowMillis);
        if (left <= 0L) return 0;
        return (int) Math.ceil(left / 1000.0);
    }

    public boolean endCombat(@NotNull UUID uuid, @NotNull CombatEndReason reason) {
        return this.states.remove(uuid) != null;
    }

    @NotNull
    public Set<UUID> activeCombatants() {
        return Set.copyOf(this.states.keySet());
    }

    public void clear() {
        this.states.clear();
    }
}
