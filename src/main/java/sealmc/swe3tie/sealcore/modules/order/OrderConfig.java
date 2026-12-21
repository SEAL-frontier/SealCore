package sealmc.swe3tie.sealcore.modules.order;

import sealmc.swe3tie.sealcore.core.text.DurationFormat;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Immutable parsed configuration for {@code modules/order/config.yml}.
 */
public record OrderConfig(
    @NotNull String currency,
    long expireHours,
    int defaultLimit,
    int maxLimit,
    int minAmount,
    int maxAmount,
    double minPrice,
    double maxPrice,
    long inputTimeoutSeconds,
    @NotNull String chatCancelKeyword,
    @NotNull InputConfig input,
    @NotNull TimeFormatConfig timeFormat,
    @NotNull Set<String> illegalItems,
    @NotNull CommandSettings command
) {

    public static final String LIMIT_PERMISSION_PREFIX = "sealcore.order.limit.";
    public static final int HARD_MAX_LIMIT = 27;

    public static final Set<String> DEFAULT_ILLEGAL_ITEMS = Set.of(
        "BEDROCK",
        "BARRIER",
        "COMMAND_BLOCK",
        "CHAIN_COMMAND_BLOCK",
        "REPEATING_COMMAND_BLOCK",
        "COMMAND_BLOCK_MINECART",
        "STRUCTURE_BLOCK",
        "STRUCTURE_VOID",
        "JIGSAW",
        "LIGHT",
        "DEBUG_STICK",
        "KNOWLEDGE_BOOK",
        "SPAWNER",
        "TRIAL_SPAWNER",
        "VAULT",
        "REINFORCED_DEEPSLATE",
        "BUDDING_AMETHYST",
        "END_PORTAL_FRAME",
        "PETRIFIED_OAK_SLAB",
        "FARMLAND",
        "DIRT_PATH",
        "FROGSPAWN",
        "END_PORTAL",
        "NETHER_PORTAL",
        "END_GATEWAY",
        "PLAYER_HEAD",
        "SUSPICIOUS_SAND",
        "SUSPICIOUS_GRAVEL",
        "CHORUS_PLANT",
        "TEST_BLOCK",
        "TEST_INSTANCE_BLOCK"
    );

    public OrderConfig {
        illegalItems = Set.copyOf(illegalItems);
    }

    public record InputConfig(
        boolean preferVirtualSign,
        @NotNull List<String> searchLines,
        @NotNull List<String> amountLines,
        @NotNull List<String> priceLines
    ) {
        public static final InputConfig DEFAULT = new InputConfig(
            true,
            List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tìm Kiếm"),
            List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Số lượng"),
            List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Giá Mỗi Item")
        );

        public InputConfig {
            searchLines = normalizeSignLines(searchLines, List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Tìm Kiếm"));
            amountLines = normalizeSignLines(amountLines, List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Số lượng"));
            priceLines = normalizeSignLines(priceLines, List.of("", "↑↑↑↑↑↑↑↑↑↑↑↑", "Giá Mỗi Item"));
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
        @NotNull String minutesSeconds,
        @NotNull String expiredLabel
    ) {
        public static final TimeFormatConfig DEFAULT = new TimeFormatConfig(
            "{DAYS} ngày, {HOURS} tiếng",
            "{HOURS} tiếng, {MINUTES} phút",
            "{MINUTES} phút {SECONDS} giây",
            "Đã hết hạn"
        );

        /** Adapts this config record to the shared formatter without leaking module types into {@code core}. */
        @NotNull
        public DurationFormat.Templates toTemplates() {
            return new DurationFormat.Templates(this.daysHours, this.hoursMinutes, this.minutesSeconds, this.expiredLabel);
        }
    }

    public record CommandSettings(
        @NotNull String name,
        @NotNull List<String> aliases,
        @NotNull String permission,
        @NotNull String createPermission
    ) {
        public CommandSettings {
            aliases = List.copyOf(aliases);
        }
    }

    public long expireMillis() {
        return Math.max(1L, this.expireHours) * 3_600_000L;
    }

    @NotNull
    public static OrderConfig load(@Nullable ConfigurationSection root) {
        if (root == null) {
            return new OrderConfig(
                "money",
                168L,
                5,
                HARD_MAX_LIMIT,
                1,
                100_000,
                1.0D,
                1_000_000_000.0D,
                30L,
                "cancel",
                InputConfig.DEFAULT,
                TimeFormatConfig.DEFAULT,
                DEFAULT_ILLEGAL_ITEMS,
                new CommandSettings("order", List.of("donhang"), "sealcore.order", "sealcore.order.create")
            );
        }

        String currency = root.getString("currency", "money");
        if (currency == null || currency.isBlank()) currency = "money";

        long expireHours = Math.max(1L, root.getLong("expire-hours", 168L));
        int maxLimit = Math.max(1, Math.min(HARD_MAX_LIMIT, root.getInt("max-limit", HARD_MAX_LIMIT)));
        int defaultLimit = Math.max(1, Math.min(maxLimit, root.getInt("default-limit", 5)));

        int minAmount = Math.max(1, root.getInt("min-amount", 1));
        int maxAmount = Math.max(minAmount, root.getInt("max-amount", 100_000));

        double rawMinPrice = root.getDouble("min-price", 1.0D);
        double minPrice = Double.isFinite(rawMinPrice) && rawMinPrice >= 0.01D ? rawMinPrice : 1.0D;
        double rawMaxPrice = root.getDouble("max-price", 1_000_000_000.0D);
        double maxPrice = Double.isFinite(rawMaxPrice) && rawMaxPrice >= minPrice
            ? rawMaxPrice
            : Math.max(minPrice, 1_000_000_000.0D);

        long timeoutSeconds = Math.max(5L, root.getLong("input-timeout-seconds", 30L));
        String cancelKeyword = root.getString("chat-cancel-keyword", "cancel");
        if (cancelKeyword == null || cancelKeyword.isBlank()) cancelKeyword = "cancel";

        ConfigurationSection inputSec = root.getConfigurationSection("input");
        boolean preferSign = inputSec == null || inputSec.getBoolean("prefer-virtual-sign", true);
        List<String> searchLines = inputSec != null && inputSec.isList("search-lines")
            ? inputSec.getStringList("search-lines")
            : InputConfig.DEFAULT.searchLines();
        List<String> amountLines = inputSec != null && inputSec.isList("amount-lines")
            ? inputSec.getStringList("amount-lines")
            : InputConfig.DEFAULT.amountLines();
        List<String> priceLines = inputSec != null && inputSec.isList("price-lines")
            ? inputSec.getStringList("price-lines")
            : InputConfig.DEFAULT.priceLines();
        InputConfig inputConfig = new InputConfig(preferSign, searchLines, amountLines, priceLines);

        ConfigurationSection timeSec = root.getConfigurationSection("time-format");
        TimeFormatConfig timeFormat = timeSec == null
            ? TimeFormatConfig.DEFAULT
            : new TimeFormatConfig(
                nonBlank(timeSec.getString("days-hours"), TimeFormatConfig.DEFAULT.daysHours()),
                nonBlank(timeSec.getString("hours-minutes"), TimeFormatConfig.DEFAULT.hoursMinutes()),
                nonBlank(timeSec.getString("minutes-seconds"), TimeFormatConfig.DEFAULT.minutesSeconds()),
                nonBlank(timeSec.getString("expired-label"), TimeFormatConfig.DEFAULT.expiredLabel())
            );

        Set<String> illegalItems = new LinkedHashSet<>();
        if (root.isList("illegal-items")) {
            for (String entry : root.getStringList("illegal-items")) {
                if (entry != null && !entry.isBlank()) {
                    illegalItems.add(entry.trim().toUpperCase(Locale.ROOT));
                }
            }
        } else {
            illegalItems.addAll(DEFAULT_ILLEGAL_ITEMS);
        }

        ConfigurationSection cmdSec = root.getConfigurationSection("commands.order");
        String cmdName = cmdSec != null ? nonBlank(cmdSec.getString("name"), "order") : "order";
        List<String> aliases = cmdSec != null && cmdSec.isList("aliases")
            ? cmdSec.getStringList("aliases")
            : List.of("donhang");
        String permission = cmdSec != null ? nonBlank(cmdSec.getString("permission"), "sealcore.order") : "sealcore.order";
        String createPermission = cmdSec != null ? nonBlank(cmdSec.getString("create-permission"), "sealcore.order.create") : "sealcore.order.create";

        return new OrderConfig(
            currency,
            expireHours,
            defaultLimit,
            maxLimit,
            minAmount,
            maxAmount,
            minPrice,
            maxPrice,
            timeoutSeconds,
            cancelKeyword,
            inputConfig,
            timeFormat,
            illegalItems,
            new CommandSettings(cmdName, aliases, permission, createPermission)
        );
    }

    @NotNull
    private static String nonBlank(@Nullable String value, @NotNull String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
