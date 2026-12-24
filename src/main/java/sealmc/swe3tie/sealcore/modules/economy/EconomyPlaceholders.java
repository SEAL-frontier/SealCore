package sealmc.swe3tie.sealcore.modules.economy;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Pure resolver for {@code %sealcore_economy_<params>%} PlaceholderAPI tokens.
 * Kept free of Bukkit singletons so every placeholder syntax can be unit tested directly.
 */
public final class EconomyPlaceholders {

    private EconomyPlaceholders() {
    }

    /** Supplies read-only, non-blocking snapshots for placeholder evaluation. */
    public interface Context {
        boolean hasPlayer();
        boolean isOnline();
        boolean currencyExists(@NotNull String key);
        double balance(@NotNull String key);
        @NotNull String currencyDisplayName(@NotNull String key);
        @NotNull String formatCurrency(@NotNull String key, double amount);
        @NotNull String formatCurrencyCompact(@NotNull String key, double amount);
        @NotNull Optional<List<CurrencyService.LeaderboardEntry>> leaderboard(@NotNull String key);
        @Nullable Map<SellCategory, Double> cachedSellProgress();
        int cachedSellHistoryCount();
        double handWorthUnit();
        double handWorthStack();
        int shopCategoryCount();
        int pricedItemCount();
        @NotNull SellProgress.BarConfig progressBarConfig();
    }

    @Nullable
    public static String resolve(@NotNull Context ctx, @NotNull String rawParams) {
        String params = rawParams.trim().toLowerCase(Locale.ROOT);
        if (params.isEmpty()) return null;

        // Global metadata placeholders (no player required)
        if (params.equals("shop_categories")) {
            return Integer.toString(ctx.shopCategoryCount());
        }
        if (params.equals("priced_items")) {
            return Integer.toString(ctx.pricedItemCount());
        }

        // Currency display names: currency_name_<currency>
        if (params.startsWith("currency_name_")) {
            String key = params.substring("currency_name_".length());
            return ctx.currencyExists(key) ? ctx.currencyDisplayName(key) : null;
        }

        // Leaderboards: top_[<currency>_]<pos>_<name|balance|balance_compact|balance_formatted|balance_raw>
        if (params.startsWith("top_")) {
            return resolveLeaderboard(ctx, params.substring("top_".length()));
        }

        if (!ctx.hasPlayer()) return null;

        // Legacy/shorthand money balance aliases
        if (params.equals("balance") || params.equals("money")) {
            return onlineBalance(ctx, "money", Format.STANDARD);
        }
        if (params.equals("balance_compact") || params.equals("balance_formatted") || params.equals("money_formatted")) {
            return onlineBalance(ctx, "money", Format.COMPACT);
        }
        if (params.equals("balance_raw") || params.equals("money_raw")) {
            return onlineBalance(ctx, "money", Format.RAW);
        }

        // Multi-currency balances: balance_<currency>[_compact|_formatted|_raw|_display|_display_compact|_display_formatted]
        if (params.startsWith("balance_")) {
            return resolveBalance(ctx, params.substring("balance_".length()));
        }

        // Held item worth
        switch (params) {
            case "worth", "worth_hand" -> {
                return ctx.isOnline() ? MoneyFormat.formatStandard(ctx.handWorthUnit()) : null;
            }
            case "worth_compact", "worth_hand_compact" -> {
                return ctx.isOnline() ? MoneyFormat.formatCompact(ctx.handWorthUnit()) : null;
            }
            case "worth_raw", "worth_hand_raw" -> {
                return ctx.isOnline() ? formatRaw(ctx.handWorthUnit()) : null;
            }
            case "worth_stack", "worth_hand_stack" -> {
                return ctx.isOnline() ? MoneyFormat.formatStandard(ctx.handWorthStack()) : null;
            }
            case "worth_stack_compact", "worth_hand_stack_compact" -> {
                return ctx.isOnline() ? MoneyFormat.formatCompact(ctx.handWorthStack()) : null;
            }
            case "worth_stack_raw", "worth_hand_stack_raw" -> {
                return ctx.isOnline() ? formatRaw(ctx.handWorthStack()) : null;
            }
            default -> {
            }
        }

        // Sell progression, multipliers & history
        if (params.startsWith("sell_")) {
            return resolveSell(ctx, params.substring("sell_".length()));
        }

        return null;
    }

    private enum Format {
        STANDARD, COMPACT, RAW, DISPLAY, DISPLAY_COMPACT
    }

    @Nullable
    private static String onlineBalance(@NotNull Context ctx, @NotNull String currencyKey, @NotNull Format format) {
        if (!ctx.isOnline() || !ctx.currencyExists(currencyKey)) return null;
        return formatAmount(ctx, currencyKey, ctx.balance(currencyKey), format);
    }

    @Nullable
    private static String resolveBalance(@NotNull Context ctx, @NotNull String rest) {
        Format format = Format.STANDARD;
        String key = rest;
        if (rest.endsWith("_display_compact")) {
            format = Format.DISPLAY_COMPACT;
            key = rest.substring(0, rest.length() - "_display_compact".length());
        } else if (rest.endsWith("_display_formatted")) {
            format = Format.DISPLAY_COMPACT;
            key = rest.substring(0, rest.length() - "_display_formatted".length());
        } else if (rest.endsWith("_display")) {
            format = Format.DISPLAY;
            key = rest.substring(0, rest.length() - "_display".length());
        } else if (rest.endsWith("_compact")) {
            format = Format.COMPACT;
            key = rest.substring(0, rest.length() - "_compact".length());
        } else if (rest.endsWith("_formatted")) {
            format = Format.COMPACT;
            key = rest.substring(0, rest.length() - "_formatted".length());
        } else if (rest.endsWith("_raw")) {
            format = Format.RAW;
            key = rest.substring(0, rest.length() - "_raw".length());
        }
        if (key.isEmpty()) return null;
        return onlineBalance(ctx, key, format);
    }

    @Nullable
    private static String resolveLeaderboard(@NotNull Context ctx, @NotNull String rest) {
        String field;
        String middle;
        if (rest.endsWith("_balance_compact")) {
            field = "balance_compact";
            middle = rest.substring(0, rest.length() - "_balance_compact".length());
        } else if (rest.endsWith("_balance_formatted")) {
            field = "balance_compact";
            middle = rest.substring(0, rest.length() - "_balance_formatted".length());
        } else if (rest.endsWith("_balance_raw")) {
            field = "balance_raw";
            middle = rest.substring(0, rest.length() - "_balance_raw".length());
        } else if (rest.endsWith("_balance")) {
            field = "balance";
            middle = rest.substring(0, rest.length() - "_balance".length());
        } else if (rest.endsWith("_name")) {
            field = "name";
            middle = rest.substring(0, rest.length() - "_name".length());
        } else {
            return null;
        }
        if (middle.isEmpty()) return null;

        String currencyKey = "money";
        String posText = middle;
        if (!isDigits(middle)) {
            int lastUnderscore = middle.lastIndexOf('_');
            if (lastUnderscore <= 0 || lastUnderscore == middle.length() - 1) return null;
            currencyKey = middle.substring(0, lastUnderscore);
            posText = middle.substring(lastUnderscore + 1);
            if (!isDigits(posText)) return null;
        }

        int pos;
        try {
            pos = Integer.parseInt(posText);
        } catch (NumberFormatException ignored) {
            return null;
        }
        if (pos < 1 || !ctx.currencyExists(currencyKey)) return null;

        Optional<List<CurrencyService.LeaderboardEntry>> board = ctx.leaderboard(currencyKey);
        if (board.isEmpty()) return "";
        List<CurrencyService.LeaderboardEntry> entries = board.get();
        CurrencyService.LeaderboardEntry match = null;
        for (CurrencyService.LeaderboardEntry entry : entries) {
            if (entry.position() == pos) {
                match = entry;
                break;
            }
        }
        if (match == null && pos <= entries.size()) {
            match = entries.get(pos - 1);
        }
        if (match == null) return "";

        return switch (field) {
            case "name" -> match.name();
            case "balance" -> MoneyFormat.formatStandard(match.balance());
            case "balance_compact" -> MoneyFormat.formatCompact(match.balance());
            case "balance_raw" -> formatRaw(match.balance());
            default -> null;
        };
    }

    @Nullable
    private static String resolveSell(@NotNull Context ctx, @NotNull String rest) {
        if (rest.equals("history_count")) {
            return Integer.toString(ctx.cachedSellHistoryCount());
        }

        Map<SellCategory, Double> progress = ctx.cachedSellProgress();
        if (rest.equals("total") || rest.equals("total_compact") || rest.equals("total_raw")) {
            double total = 0D;
            if (progress != null) {
                for (double paid : progress.values()) {
                    if (Double.isFinite(paid) && paid > 0D) total += paid;
                }
            }
            return switch (rest) {
                case "total" -> MoneyFormat.formatStandard(total);
                case "total_compact" -> MoneyFormat.formatCompact(total);
                default -> formatRaw(total);
            };
        }
        if (rest.equals("multiplier_avg")) {
            double sum = 0D;
            SellCategory[] cats = SellCategory.values();
            for (SellCategory cat : cats) {
                double paid = progress != null ? progress.getOrDefault(cat, 0D) : 0D;
                sum += SellProgress.multiplier(paid);
            }
            return String.format(Locale.ROOT, "%.2f", sum / cats.length);
        }
        if (rest.equals("multiplier_max")) {
            double max = SellProgress.START_MULTIPLIER;
            for (SellCategory cat : SellCategory.values()) {
                double paid = progress != null ? progress.getOrDefault(cat, 0D) : 0D;
                max = Math.max(max, SellProgress.multiplier(paid));
            }
            return String.format(Locale.ROOT, "%.2f", max);
        }

        int split = rest.indexOf('_');
        if (split <= 0 || split == rest.length() - 1) return null;
        SellCategory category = SellCategory.fromId(rest.substring(0, split));
        if (category == null) return null;
        String field = rest.substring(split + 1);
        double paid = progress != null ? Math.max(0D, progress.getOrDefault(category, 0D)) : 0D;
        SellProgress.Threshold target = SellProgress.next(paid);
        double required = SellProgress.nextTarget(paid);
        double remaining = SellProgress.remaining(paid);

        return switch (field) {
            case "multiplier" -> String.format(Locale.ROOT, "%.2f", SellProgress.multiplier(paid));
            case "next_multiplier" -> String.format(Locale.ROOT, "%.2f", target == null ? SellProgress.MAX_MULTIPLIER : target.multiplier());
            case "paid" -> MoneyFormat.formatStandard(paid);
            case "paid_compact", "paid_formatted" -> MoneyFormat.formatCompact(paid);
            case "paid_raw" -> formatRaw(paid);
            case "target" -> MoneyFormat.formatStandard(required);
            case "target_compact", "target_formatted" -> MoneyFormat.formatCompact(required);
            case "remaining" -> MoneyFormat.formatStandard(remaining);
            case "remaining_compact", "remaining_formatted" -> MoneyFormat.formatCompact(remaining);
            case "percent", "percentage" -> SellProgress.percentageText(paid, target);
            case "bar" -> SellProgress.bar(paid, target, ctx.progressBarConfig());
            case "label" -> SellProgress.categoryLabel(category);
            default -> null;
        };
    }

    @NotNull
    private static String formatAmount(@NotNull Context ctx, @NotNull String currencyKey, double amount, @NotNull Format format) {
        return switch (format) {
            case STANDARD -> MoneyFormat.formatStandard(amount);
            case COMPACT -> MoneyFormat.formatCompact(amount);
            case RAW -> formatRaw(amount);
            case DISPLAY -> ctx.formatCurrency(currencyKey, amount);
            case DISPLAY_COMPACT -> ctx.formatCurrencyCompact(currencyKey, amount);
        };
    }

    @NotNull
    static String formatRaw(double amount) {
        if (!Double.isFinite(amount)) return "0";
        return BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static boolean isDigits(@NotNull String text) {
        if (text.isEmpty()) return false;
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isDigit(text.charAt(i))) return false;
        }
        return true;
    }
}
