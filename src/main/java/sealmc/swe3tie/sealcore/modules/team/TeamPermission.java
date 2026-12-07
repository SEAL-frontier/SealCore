package sealmc.swe3tie.sealcore.modules.team;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Locale;

/**
 * Toggleable per-member permissions inside a team, mapped 1:1 to slots 11–16 (0-based 10–15) of
 * {@link TeamEditMemberGui}.
 */
public enum TeamPermission {
    INVITE(1 << 0, 10, "invite"),
    KICK(1 << 1, 11, "kick"),
    MANAGE_PERMS(1 << 2, 12, "manage-perms"),
    USE_HOME(1 << 3, 13, "use-home"),
    TOGGLE_PVP(1 << 4, 14, "toggle-pvp"),
    TEAM_CHAT(1 << 5, 15, "team-chat");

    private final int bit;
    private final int defaultSlot;
    private final String configKey;

    TeamPermission(int bit, int defaultSlot, @NotNull String configKey) {
        this.bit = bit;
        this.defaultSlot = defaultSlot;
        this.configKey = configKey;
    }

    public int bit() {
        return this.bit;
    }

    public int defaultSlot() {
        return this.defaultSlot;
    }

    @NotNull
    public String configKey() {
        return this.configKey;
    }

    public boolean isSet(int mask) {
        return (mask & this.bit) != 0;
    }

    public static boolean has(int mask, @NotNull TeamPermission permission) {
        return (mask & permission.bit) != 0;
    }

    public static int toggle(int mask, @NotNull TeamPermission permission) {
        return mask ^ permission.bit;
    }

    public static int allMask() {
        int mask = 0;
        for (TeamPermission p : values()) {
            mask |= p.bit;
        }
        return mask;
    }

    public static int bitmask(@NotNull Collection<TeamPermission> permissions) {
        int mask = 0;
        for (TeamPermission p : permissions) {
            mask |= p.bit;
        }
        return mask;
    }

    @Nullable
    public static TeamPermission fromKey(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String clean = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        try {
            return valueOf(clean);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
