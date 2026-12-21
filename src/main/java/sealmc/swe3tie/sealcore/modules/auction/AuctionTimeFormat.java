package sealmc.swe3tie.sealcore.modules.auction;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.text.DurationFormat;
import sealmc.swe3tie.sealcore.modules.auction.AuctionConfig.TimeFormatConfig;

/**
 * Formats remaining auction listing duration for {@code {EXPIRE_IN}}.
 */
public final class AuctionTimeFormat {

    private AuctionTimeFormat() {
    }

    @NotNull
    public static String formatRemaining(long expireAtMillis, long nowMillis, @NotNull TimeFormatConfig templates) {
        return DurationFormat.formatRemaining(expireAtMillis, nowMillis, templates.toTemplates());
    }

    @NotNull
    public static String formatSeconds(long remainingSeconds, @NotNull TimeFormatConfig templates) {
        return DurationFormat.formatSeconds(remainingSeconds, templates.toTemplates());
    }
}
