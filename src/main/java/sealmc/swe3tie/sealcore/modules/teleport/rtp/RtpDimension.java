package sealmc.swe3tie.sealcore.modules.teleport.rtp;

import org.bukkit.World;
import org.jetbrains.annotations.NotNull;

/**
 * Dimensions supported by the {@code /rtp} GUI and random location finder.
 */
public enum RtpDimension {
    OVERWORLD("overworld", "Overworld", World.Environment.NORMAL),
    NETHER("nether", "Nether", World.Environment.NETHER),
    THE_END("the-end", "The End", World.Environment.THE_END);

    private final String key;
    private final String displayName;
    private final World.Environment environment;

    RtpDimension(@NotNull String key, @NotNull String displayName, @NotNull World.Environment environment) {
        this.key = key;
        this.displayName = displayName;
        this.environment = environment;
    }

    @NotNull
    public String key() {
        return this.key;
    }

    @NotNull
    public String displayName() {
        return this.displayName;
    }

    @NotNull
    public World.Environment environment() {
        return this.environment;
    }
}
