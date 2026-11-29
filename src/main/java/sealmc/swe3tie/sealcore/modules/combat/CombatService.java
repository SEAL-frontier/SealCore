package sealmc.swe3tie.sealcore.modules.combat;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Pure state tracking active combat expiration per player. Thread-safe. */
public final class CombatService {

    private final ConcurrentMap<UUID, Long> expiryMillis = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, UUID> lastAttackers = new ConcurrentHashMap<>();

    public void enterCombat(@NotNull UUID a, @NotNull UUID b, long durationMs) {
        long now = System.currentTimeMillis();
        this.enterCombat(a, b, durationMs, now);
    }

    public void enterCombat(@NotNull UUID attacker, @NotNull UUID victim, long durationMs, long nowMillis) {
        this.enterCombat(attacker, durationMs, nowMillis);
        this.enterCombat(victim, durationMs, nowMillis);
        this.lastAttackers.put(victim, attacker);
    }

    @Nullable
    public UUID lastAttacker(@NotNull UUID uuid) {
        return this.lastAttackers.get(uuid);
    }

    public void enterCombat(@NotNull UUID uuid, long durationMs, long nowMillis) {
        long newExpiry = nowMillis + Math.max(0, durationMs);
        this.expiryMillis.put(uuid, newExpiry);
    }

    public boolean isInCombat(@NotNull UUID uuid) {
        return this.isInCombat(uuid, System.currentTimeMillis());
    }

    public boolean isInCombat(@NotNull UUID uuid, long nowMillis) {
        Long expiry = this.expiryMillis.get(uuid);
        if (expiry == null) return false;
        if (nowMillis >= expiry) {
            this.expire(uuid, expiry);
            return false;
        }
        return true;
    }

    public long timeLeftMillis(@NotNull UUID uuid) {
        return this.timeLeftMillis(uuid, System.currentTimeMillis());
    }

    public long timeLeftMillis(@NotNull UUID uuid, long nowMillis) {
        Long expiry = this.expiryMillis.get(uuid);
        if (expiry == null) return 0L;
        long left = expiry - nowMillis;
        if (left <= 0) {
            this.expire(uuid, expiry);
            return 0L;
        }
        return left;
    }

    public int timeLeftSeconds(@NotNull UUID uuid) {
        return this.timeLeftSeconds(uuid, System.currentTimeMillis());
    }

    public int timeLeftSeconds(@NotNull UUID uuid, long nowMillis) {
        long left = this.timeLeftMillis(uuid, nowMillis);
        if (left <= 0) return 0;
        return (int) Math.ceil(left / 1000.0);
    }

    /** Expiry must drop the attacker too, or a death long after the fight would still be credited to them. */
    private void expire(@NotNull UUID uuid, long expiry) {
        if (this.expiryMillis.remove(uuid, expiry)) {
            this.lastAttackers.remove(uuid);
        }
    }

    public boolean endCombat(@NotNull UUID uuid, @NotNull CombatEndReason reason) {
        this.lastAttackers.remove(uuid);
        return this.expiryMillis.remove(uuid) != null;
    }

    @NotNull
    public Set<UUID> activeCombatants() {
        return Set.copyOf(this.expiryMillis.keySet());
    }

    public void clear() {
        this.expiryMillis.clear();
        this.lastAttackers.clear();
    }
}
