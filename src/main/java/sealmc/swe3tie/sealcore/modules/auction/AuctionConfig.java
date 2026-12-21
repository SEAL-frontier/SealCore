package sealmc.swe3tie.sealcore.modules.auction;

import sealmc.swe3tie.sealcore.core.text.DurationFormat;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable parsed configuration for {@code modules/auction/config.yml}.
 */
public record AuctionConfig(
    @NotNull String currency,
    long expireHours,
    int defaultLimit,
    int maxLimit,
    double minPrice,
    double maxPrice,
    long inputTimeoutSeconds,
    @NotNull String chatCancelKeyword,
    @NotNull InputConfig input,
    @NotNull TimeFormatConfig timeFormat,
    @NotNull CommandSettings command
) {

    public static final String LIMIT_PERMISSION_PREFIX = "sealcore.auction.limit.";
    public static final int HARD_MAX_LIMIT = 26;

    public record InputConfig(
        boolean preferVirtualSign,
        @NotNull List<String> searchLines,
        @NotNull List<String> priceLines
    ) {
        public InputConfig {
            searchLines = normalizeSignLines(searchLines, List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tìm Kiếm"));
            priceLines = normalizeSignLines(priceLines, List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Giá Bán"));
        }

        @NotNull
        private static List<String> normalizeSignLines(@NotNull List<String> configured, @NotNull List<String> defaults) {
            List<String> out = new ArrayList<>(3);
            for (int i = 0; i < 3; i++) {
                String line = i < configured.size() ? configured.get(i) : defaults.get(i);
                out.add(line != null ? line : "");
            }
            return List.copyOf(out);
        }
    }

    public record TimeFormatConfig(
        @NotNull String daysHours,
        @NotNull String hoursMinutes,
        @NotNull String minutesSeconds
    ) {
        public static final TimeFormatConfig DEFAULT = new TimeFormatConfig(
            "{DAYS} ngày, {HOURS} tiếng",
            "{HOURS} tiếng, {MINUTES} phút",
            "{MINUTES} phút {SECONDS} giây"
        );

        /** Adapts this config record to the shared formatter without leaking module types into {@code core}. */
        @NotNull
        public DurationFormat.Templates toTemplates() {
            return new DurationFormat.Templates(this.daysHours, this.hoursMinutes, this.minutesSeconds);
        }
    }

    public record CommandSettings(
        @NotNull String name,
        @NotNull List<String> aliases,
        @NotNull String permission,
        @NotNull String sellPermission
    ) {
        public CommandSettings {
            aliases = List.copyOf(aliases);
        }
    }

    public long expireMillis() {
        return Math.max(1L, this.expireHours) * 3_600_000L;
    }

    @NotNull
    public static AuctionConfig load(@Nullable ConfigurationSection root) {
        if (root == null) {
            return new AuctionConfig(
                "money",
                72L,
                5,
                HARD_MAX_LIMIT,
                1.0D,
                1_000_000_000.0D,
                30L,
                "cancel",
                new InputConfig(true, List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tìm Kiếm"), List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Giá Bán")),
                TimeFormatConfig.DEFAULT,
                new CommandSettings("ah", List.of("auction"), "sealcore.auction", "sealcore.auction.sell")
            );
        }

        String currency = root.getString("currency", "money");
        if (currency == null || currency.isBlank()) currency = "money";

        long expireHours = Math.max(1L, root.getLong("expire-hours", 72L));
        int maxLimit = Math.max(1, Math.min(HARD_MAX_LIMIT, root.getInt("max-limit", HARD_MAX_LIMIT)));
        int defaultLimit = Math.max(1, Math.min(maxLimit, root.getInt("default-limit", 5)));

        double minPrice = root.getDouble("min-price", 1.0D);
        if (!Double.isFinite(minPrice) || minPrice < 0.01D) minPrice = 1.0D;
        double maxPrice = root.getDouble("max-price", 1_000_000_000.0D);
        if (!Double.isFinite(maxPrice) || maxPrice < minPrice) maxPrice = Math.max(minPrice, 1_000_000_000.0D);

        long timeoutSeconds = Math.max(5L, root.getLong("input-timeout-seconds", 30L));
        String cancelKeyword = root.getString("chat-cancel-keyword", "cancel");
        if (cancelKeyword == null || cancelKeyword.isBlank()) cancelKeyword = "cancel";

        ConfigurationSection inputSec = root.getConfigurationSection("input");
        boolean preferSign = inputSec == null || inputSec.getBoolean("prefer-virtual-sign", true);
        List<String> searchLines = inputSec != null && inputSec.isList("search-lines")
            ? inputSec.getStringList("search-lines")
            : List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tìm Kiếm");
        List<String> priceLines = inputSec != null && inputSec.isList("price-lines")
            ? inputSec.getStringList("price-lines")
            : List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Giá Bán");
        InputConfig inputConfig = new InputConfig(preferSign, searchLines, priceLines);

        ConfigurationSection timeSec = root.getConfigurationSection("time-format");
        TimeFormatConfig timeFormat = timeSec == null
            ? TimeFormatConfig.DEFAULT
            : new TimeFormatConfig(
                nonNullOrDefault(timeSec.getString("days-hours"), TimeFormatConfig.DEFAULT.daysHours()),
                nonNullOrDefault(timeSec.getString("hours-minutes"), TimeFormatConfig.DEFAULT.hoursMinutes()),
                nonNullOrDefault(timeSec.getString("minutes-seconds"), TimeFormatConfig.DEFAULT.minutesSeconds())
            );

        ConfigurationSection cmdSec = root.getConfigurationSection("commands.auction");
        String cmdName = cmdSec != null ? nonNullOrDefault(cmdSec.getString("name"), "ah") : "ah";
        List<String> aliases = cmdSec != null && cmdSec.isList("aliases")
            ? cmdSec.getStringList("aliases")
            : List.of("auction");
        String permission = cmdSec != null ? nonNullOrDefault(cmdSec.getString("permission"), "sealcore.auction") : "sealcore.auction";
        String sellPerm = cmdSec != null ? nonNullOrDefault(cmdSec.getString("sell-permission"), "sealcore.auction.sell") : "sealcore.auction.sell";

        return new AuctionConfig(
            currency,
            expireHours,
            defaultLimit,
            maxLimit,
            minPrice,
            maxPrice,
            timeoutSeconds,
            cancelKeyword,
            inputConfig,
            timeFormat,
            new CommandSettings(cmdName, aliases, permission, sellPerm)
        );
    }

    @NotNull
    private static String nonNullOrDefault(@Nullable String value, @NotNull String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
