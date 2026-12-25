package sealmc.swe3tie.sealcore.modules.economy;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EconomyPlaceholdersTest {

    private static final Map<String, Double> BALANCES = Map.of(
        "money", 1_234_567.89D,
        "shards", 420D,
        "coins", 150.5D,
        "common_key", 12_500D
    );

    private static final Map<String, List<CurrencyService.LeaderboardEntry>> BOARDS = Map.of(
        "money", List.of(
            new CurrencyService.LeaderboardEntry(1, "Alice", UUID.randomUUID(), 9_500_000D),
            new CurrencyService.LeaderboardEntry(2, "Bob", UUID.randomUUID(), 125_000.5D)
        ),
        "common_key", List.of(
            new CurrencyService.LeaderboardEntry(1, "Charlie", UUID.randomUUID(), 1_200D)
        )
    );

    private static EconomyPlaceholders.Context context(boolean hasPlayer, boolean isOnline,
                                                       @Nullable Map<SellCategory, Double> progress) {
        return new EconomyPlaceholders.Context() {
            @Override public boolean hasPlayer() { return hasPlayer; }
            @Override public boolean isOnline() { return isOnline; }
            @Override public boolean currencyExists(@NotNull String key) { return BALANCES.containsKey(key); }
            @Override public double balance(@NotNull String key) { return BALANCES.getOrDefault(key, 0D); }
            @Override public @NotNull String currencyDisplayName(@NotNull String key) { return key.toUpperCase(); }
            @Override public @NotNull String formatCurrency(@NotNull String key, double amount) { return key + ":" + amount; }
            @Override public @NotNull String formatCurrencyCompact(@NotNull String key, double amount) { return key + ":compact:" + amount; }
            @Override public @NotNull Optional<List<CurrencyService.LeaderboardEntry>> leaderboard(@NotNull String key) {
                return Optional.ofNullable(BOARDS.get(key));
            }
            @Override public @Nullable Map<SellCategory, Double> cachedSellProgress() { return progress; }
            @Override public int cachedSellHistoryCount() { return 14; }
            @Override public double handWorthUnit() { return 250.5D; }
            @Override public double handWorthStack() { return 16_032D; }
            @Override public int shopCategoryCount() { return 5; }
            @Override public int pricedItemCount() { return 312; }
            @Override public @NotNull SellProgress.BarConfig progressBarConfig() { return new SellProgress.BarConfig(10, "#", "-"); }
        };
    }

    @Test
    void resolvesBalanceAliasesAndMultiCurrencyKeys() {
        var ctx = context(true, true, null);
        assertEquals("1,234,567.89", EconomyPlaceholders.resolve(ctx, "balance"));
        assertEquals("1,234,567.89", EconomyPlaceholders.resolve(ctx, "money"));
        assertEquals("1.23M", EconomyPlaceholders.resolve(ctx, "balance_compact"));
        assertEquals("1.23M", EconomyPlaceholders.resolve(ctx, "balance_formatted"));
        assertEquals("1.23M", EconomyPlaceholders.resolve(ctx, "money_formatted"));
        assertEquals("1234567.89", EconomyPlaceholders.resolve(ctx, "balance_raw"));
        assertEquals("420", EconomyPlaceholders.resolve(ctx, "balance_shards"));
        assertEquals("12.5K", EconomyPlaceholders.resolve(ctx, "balance_common_key_compact"));
        assertEquals("coins:150.5", EconomyPlaceholders.resolve(ctx, "balance_coins_display"));
        assertEquals("coins:compact:150.5", EconomyPlaceholders.resolve(ctx, "balance_coins_display_compact"));
        assertEquals("SHARDS", EconomyPlaceholders.resolve(ctx, "currency_name_shards"));
        assertNull(EconomyPlaceholders.resolve(ctx, "balance_unknown"));
        assertNull(EconomyPlaceholders.resolve(context(true, false, null), "balance"));
    }

    @Test
    void resolvesLeaderboardsAndGlobalMetadataWithoutPlayer() {
        var ctx = context(false, false, null);
        assertEquals("5", EconomyPlaceholders.resolve(ctx, "shop_categories"));
        assertEquals("312", EconomyPlaceholders.resolve(ctx, "priced_items"));
        assertEquals("MONEY", EconomyPlaceholders.resolve(ctx, "currency_name_money"));
        assertEquals("Alice", EconomyPlaceholders.resolve(ctx, "top_1_name"));
        assertEquals("9,500,000", EconomyPlaceholders.resolve(ctx, "top_1_balance"));
        assertEquals("9.5M", EconomyPlaceholders.resolve(ctx, "top_1_balance_compact"));
        assertEquals("125000.5", EconomyPlaceholders.resolve(ctx, "top_2_balance_raw"));
        assertEquals("Charlie", EconomyPlaceholders.resolve(ctx, "top_common_key_1_name"));
        assertEquals("1.2K", EconomyPlaceholders.resolve(ctx, "top_common_key_1_balance_compact"));
        assertEquals("", EconomyPlaceholders.resolve(ctx, "top_99_name"));
        assertEquals("", EconomyPlaceholders.resolve(ctx, "top_shards_1_name"));
        assertNull(EconomyPlaceholders.resolve(ctx, "top_unknown_1_name"));
        assertNull(EconomyPlaceholders.resolve(ctx, "top_0_name"));
    }

    @Test
    void resolvesSellProgressMultipliersHistoryAndHandWorth() {
        Map<SellCategory, Double> progress = Map.of(
            SellCategory.CROPS, 30_000D,
            SellCategory.ORES, 100_000D
        );
        var ctx = context(true, true, progress);
        assertEquals("130,000", EconomyPlaceholders.resolve(ctx, "sell_total"));
        assertEquals("130K", EconomyPlaceholders.resolve(ctx, "sell_total_compact"));
        assertEquals("130000", EconomyPlaceholders.resolve(ctx, "sell_total_raw"));
        assertEquals("14", EconomyPlaceholders.resolve(ctx, "sell_history_count"));
        assertEquals("1.05", EconomyPlaceholders.resolve(ctx, "sell_crops_multiplier"));
        assertEquals("1.10", EconomyPlaceholders.resolve(ctx, "sell_crops_next_multiplier"));
        assertEquals("30,000", EconomyPlaceholders.resolve(ctx, "sell_crops_paid"));
        assertEquals("50K", EconomyPlaceholders.resolve(ctx, "sell_crops_target_compact"));
        assertEquals("20,000", EconomyPlaceholders.resolve(ctx, "sell_crops_remaining"));
        assertEquals("60.0", EconomyPlaceholders.resolve(ctx, "sell_crops_percent"));
        assertEquals("######----", EconomyPlaceholders.resolve(ctx, "sell_crops_bar"));
        assertEquals("Cây trồng", EconomyPlaceholders.resolve(ctx, "sell_crops_label"));
        assertEquals("1.10", EconomyPlaceholders.resolve(ctx, "sell_multiplier_max"));
        assertNotNull(EconomyPlaceholders.resolve(ctx, "sell_multiplier_avg"));
        assertTrue(EconomyPlaceholders.resolve(ctx, "sell_multiplier_avg").matches("1\\.\\d{2}"));

        assertEquals("250.5", EconomyPlaceholders.resolve(ctx, "worth"));
        assertEquals("16,032", EconomyPlaceholders.resolve(ctx, "worth_stack"));
        assertEquals("16.03K", EconomyPlaceholders.resolve(ctx, "worth_hand_stack_compact"));
        assertEquals("16032", EconomyPlaceholders.resolve(ctx, "worth_stack_raw"));
        assertNull(EconomyPlaceholders.resolve(ctx, "sell_unknown_multiplier"));
    }
}
