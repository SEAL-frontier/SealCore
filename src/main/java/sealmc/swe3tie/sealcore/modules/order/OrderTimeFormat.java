package sealmc.swe3tie.sealcore.modules.order;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.text.DurationFormat;
import sealmc.swe3tie.sealcore.modules.order.OrderConfig.TimeFormatConfig;

/**
 * Formats remaining order duration for {@code {TIME_LEFT}}.
 */
public final class OrderTimeFormat {

    private OrderTimeFormat() {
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
