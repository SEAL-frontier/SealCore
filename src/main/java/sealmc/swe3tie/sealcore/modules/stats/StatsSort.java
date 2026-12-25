package sealmc.swe3tie.sealcore.modules.stats;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Sort direction for leaderboard detail views.
 */
public enum StatsSort {
    DESC("Cao nhất"),
    ASC("Thấp nhất");

    private final String defaultLabel;

    StatsSort(@NotNull String defaultLabel) {
        this.defaultLabel = defaultLabel;
    }

    @NotNull
    public String key() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    @NotNull
    public String defaultLabel() {
        return this.defaultLabel;
    }

    @NotNull
    public StatsSort next() {
        StatsSort[] values = values();
        return values[(this.ordinal() + 1) % values.length];
    }

    @NotNull
    public StatsSort previous() {
        StatsSort[] values = values();
        return values[(this.ordinal() - 1 + values.length) % values.length];
    }
}
