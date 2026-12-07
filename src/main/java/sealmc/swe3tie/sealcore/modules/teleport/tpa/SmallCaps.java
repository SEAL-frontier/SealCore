package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import org.jetbrains.annotations.NotNull;

/**
 * Converts ASCII letters to Unicode small caps (matching SealCore GUI typography).
 */
public final class SmallCaps {

    @NotNull
    public static String convert(@NotNull String input) {
        return sealmc.swe3tie.sealcore.core.text.SmallCaps.convert(input);
    }
}
