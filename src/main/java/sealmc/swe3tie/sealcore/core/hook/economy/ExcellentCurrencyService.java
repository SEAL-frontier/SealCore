package sealmc.swe3tie.sealcore.core.hook.economy;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import su.nightexpress.excellenteconomy.api.ExcellentEconomyAPI;
import su.nightexpress.excellenteconomy.api.currency.ExcellentCurrency;
import su.nightexpress.excellenteconomy.api.currency.operation.OperationContext;
import su.nightexpress.excellenteconomy.api.currency.operation.OperationResult;
import sealmc.swe3tie.sealcore.core.config.CoreSettings.EconomySettings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * {@link CurrencyService} backed by ExcellentEconomy. This is the only class that touches
 * ExcellentEconomy types, so it must only be loaded when that plugin is installed.
 */
public final class ExcellentCurrencyService implements CurrencyService {

    private final ExcellentEconomyAPI api;
    private final Map<String, String> currencyIds;
    private final String defaultKey;
    private final ConcurrentMap<UUID, CompletableFuture<Void>> playerLocks;
    private final Logger logger;

    private ExcellentCurrencyService(
        @NotNull ExcellentEconomyAPI api,
        @NotNull EconomySettings settings,
        @NotNull ConcurrentMap<UUID, CompletableFuture<Void>> playerLocks,
        @NotNull Logger logger
    ) {
        this.api = api;
        this.currencyIds = new LinkedHashMap<>(settings.currencies());
        this.defaultKey = this.currencyIds.containsKey(settings.defaultCurrency())
            ? settings.defaultCurrency()
            : this.currencyIds.keySet().stream().findFirst().orElse(settings.defaultCurrency());
        this.playerLocks = playerLocks;
        this.logger = logger;
    }

    /** @return the service, or {@code null} if ExcellentEconomy has not registered its API. */
    @Nullable
    public static ExcellentCurrencyService create(@NotNull EconomySettings settings) {
        return create(settings, new ConcurrentHashMap<>(), Bukkit.getLogger());
    }

    /** @return the service sharing {@code playerLocks} across reloads so in-flight ops stay serialized. */
    @Nullable
    public static ExcellentCurrencyService create(
        @NotNull EconomySettings settings,
        @NotNull ConcurrentMap<UUID, CompletableFuture<Void>> playerLocks,
        @NotNull Logger logger
    ) {
        ExcellentEconomyAPI api = Bukkit.getServicesManager().load(ExcellentEconomyAPI.class);
        return api == null ? null : new ExcellentCurrencyService(api, settings, playerLocks, logger);
    }

    @Nullable
    private ExcellentCurrency currency(@NotNull String key) {
        String id = this.currencyIds.get(key.toLowerCase(Locale.ROOT));
        return id == null ? null : this.api.getCurrency(id);
    }

    @NotNull
    private static OperationContext context(@NotNull String reason) {
        return OperationContext.custom("SealCore:" + reason).silent();
    }

    @Override
    public @NotNull Set<String> keys() {
        return Collections.unmodifiableSet(this.currencyIds.keySet());
    }

    @Override
    public @NotNull String defaultKey() {
        return this.defaultKey;
    }

    @Override
    public boolean exists(@NotNull String key) {
        return this.currency(key) != null;
    }

    @Override
    public @NotNull String displayName(@NotNull String key) {
        ExcellentCurrency currency = this.currency(key);
        return currency == null ? key : currency.getName();
    }

    @Override
    public @NotNull String format(@NotNull String key, double amount) {
        ExcellentCurrency currency = this.currency(key);
        return currency == null ? String.valueOf(amount) : currency.format(amount);
    }

    @Override
    public @NotNull String formatCompact(@NotNull String key, double amount) {
        ExcellentCurrency currency = this.currency(key);
        return currency == null ? String.valueOf(amount) : currency.formatCompact(amount);
    }

    @Override
    public double balance(@NotNull Player player, @NotNull String key) {
        ExcellentCurrency currency = this.currency(key);
        return currency == null ? 0D : this.api.getBalance(player, currency);
    }

    @Override
    public @NotNull CompletableFuture<Double> balance(@NotNull UUID playerId, @NotNull String key) {
        ExcellentCurrency currency = this.currency(key);
        return currency == null ? CompletableFuture.completedFuture(0D) : this.api.getBalanceAsync(playerId, currency);
    }

    @Override
    public boolean supportsOnlineDeposit(String key) {
        return Bukkit.getServicesManager().load(ExcellentEconomyAPI.class) == api && exists(key);
    }

    @Override
    public boolean depositOnline(Player player, String key, double amount, String reason) {
        ExcellentCurrency currency = currency(key);
        if (currency == null || !isValidPositiveFinite(amount) || currency.floorIfNeeded(amount) != amount
            || Bukkit.getServicesManager().load(ExcellentEconomyAPI.class) != api) return false;
        UUID id = player.getUniqueId();
        var gate = new CompletableFuture<Void>();
        if (playerLocks.putIfAbsent(id, gate) != null) return false;
        try {
            double before = api.getBalance(player, currency);
            double expected = before + amount;
            if (!Double.isFinite(expected) || expected <= before || currency.limitIfNeeded(expected) != expected) {
                return false;
            }
            try {
                if (api.deposit(player, currency, amount, context(reason))) return true;
            } catch (RuntimeException error) {
                logger.log(Level.WARNING, "Checking online balance after deposit exception for " + id, error);
            }
            // A provider callback can fail after the cached balance was already credited.
            return api.getBalance(player, currency) == expected;
        } finally {
            gate.complete(null);
            playerLocks.remove(id, gate);
        }
    }

    @Override
    public @NotNull CompletableFuture<Boolean> deposit(@NotNull UUID playerId, @NotNull String key, double amount, @NotNull String reason) {
        if (!isValidPositiveFinite(amount)) return CompletableFuture.completedFuture(false);
        ExcellentCurrency currency = this.currency(key);
        if (currency == null) return CompletableFuture.completedFuture(false);
        double value = currency.floorIfNeeded(amount);
        if (!isValidPositiveFinite(value)) return CompletableFuture.completedFuture(false);
        return this.serialized(playerId, () ->
            this.api.depositAsync(playerId, currency, value, context(reason))
                .thenApply(res -> res != null && res.success())
        );
    }

    @Override
    public @NotNull CompletableFuture<Boolean> withdraw(@NotNull UUID playerId, @NotNull String key, double amount, @NotNull String reason) {
        if (!isValidPositiveFinite(amount)) return CompletableFuture.completedFuture(false);
        ExcellentCurrency currency = this.currency(key);
        if (currency == null) return CompletableFuture.completedFuture(false);
        double value = currency.floorIfNeeded(amount);
        if (!isValidPositiveFinite(value)) return CompletableFuture.completedFuture(false);

        return this.serialized(playerId, () ->
            this.api.getBalanceAsync(playerId, currency).thenCompose(balance -> {
                if (balance == null || !Double.isFinite(balance) || balance < value) {
                    return CompletableFuture.completedFuture(false);
                }
                return this.api.withdrawAsync(playerId, currency, value, context(reason))
                    .thenApply(res -> res != null && res.success());
            })
        );
    }

    @Override
    public @NotNull CompletableFuture<TransferResult> transfer(@NotNull UUID from, @NotNull UUID to, @NotNull String key,
                                                               double amount, @NotNull String reason) {
        if (!isValidPositiveFinite(amount)) return CompletableFuture.completedFuture(TransferResult.FAILED);
        ExcellentCurrency currency = this.currency(key);
        if (currency == null) return CompletableFuture.completedFuture(TransferResult.FAILED);
        double value = currency.floorIfNeeded(amount);
        if (!isValidPositiveFinite(value)) return CompletableFuture.completedFuture(TransferResult.FAILED);

        Supplier<CompletableFuture<TransferResult>> op = () ->
            this.api.getBalanceAsync(from, currency).thenCompose(balance -> {
                if (balance == null || !Double.isFinite(balance) || balance < value) {
                    return CompletableFuture.completedFuture(TransferResult.NOT_ENOUGH);
                }
                return this.api.withdrawAsync(from, currency, value, context(reason)).thenCompose(taken -> {
                    if (taken == null || !taken.success()) {
                        return CompletableFuture.completedFuture(TransferResult.FAILED);
                    }
                    return this.api.depositAsync(to, currency, value, context(reason)).handle((given, depositErr) -> {
                        if (depositErr == null && given != null && given.success()) {
                            return CompletableFuture.completedFuture(TransferResult.SUCCESS);
                        }
                        if (depositErr != null) {
                            this.logger.log(Level.WARNING,
                                "Deposit failed during transfer of " + value + " (" + key + ") from " + from + " to " + to + "; refunding sender",
                                depositErr);
                        }
                        // Deposit failed or threw: refund the sender and always resolve to FAILED.
                        return this.api.depositAsync(from, currency, value, context(reason + ":refund"))
                            .handle((refund, refundErr) -> {
                                if (refundErr != null || refund == null || !refund.success()) {
                                    this.logger.log(Level.SEVERE,
                                        "CRITICAL: Failed to refund " + value + " (" + key + ") to " + from
                                            + " after failed transfer to " + to, refundErr != null ? refundErr : depositErr);
                                }
                                return TransferResult.FAILED;
                            });
                    }).thenCompose(f -> f);
                });
            });

        if (from.equals(to)) {
            return this.serialized(from, op);
        }
        UUID first = from.compareTo(to) < 0 ? from : to;
        UUID second = first.equals(from) ? to : from;
        return this.serialized(first, () -> this.serialized(second, op));
    }

    public static boolean isValidPositiveFinite(double value) {
        return Double.isFinite(value) && value > 0D;
    }

    private <T> CompletableFuture<T> serialized(@NotNull UUID playerId, @NotNull Supplier<CompletableFuture<T>> action) {
        CompletableFuture<T> result = new CompletableFuture<>();
        var installed = this.playerLocks.compute(playerId, (id, previous) -> {
            CompletableFuture<Void> prev = previous != null ? previous : CompletableFuture.completedFuture(null);
            CompletableFuture<Void> tail = prev.handle((ignored, err) -> null).thenCompose(ignored -> {
                CompletableFuture<T> op;
                try {
                    op = action.get();
                    if (op == null) {
                        throw new NullPointerException("Serialized currency operation returned null future");
                    }
                } catch (Throwable t) {
                    result.completeExceptionally(t);
                    return CompletableFuture.completedFuture(null);
                }
                return op.whenComplete((val, err) -> {
                    if (err != null) {
                        result.completeExceptionally(err);
                    } else {
                        result.complete(val);
                    }
                }).handle((v, e) -> null);
            });
            return tail;
        });
        installed.whenComplete((v, e) -> this.playerLocks.remove(playerId, installed));
        return result;
    }

    @Override
    public @NotNull Optional<List<LeaderboardEntry>> leaderboard(@NotNull String key) {
        ExcellentCurrency currency = this.currency(key);
        if (currency == null) return Optional.empty();
        return this.api.topManager().map(top -> {
            List<LeaderboardEntry> out = new ArrayList<>();
            top.getTopEntries(currency).forEach(e ->
                out.add(new LeaderboardEntry(e.getPosition(), e.getName(), e.getPlayerId(), e.getBalance())));
            return Collections.unmodifiableList(out);
        });
    }
}
