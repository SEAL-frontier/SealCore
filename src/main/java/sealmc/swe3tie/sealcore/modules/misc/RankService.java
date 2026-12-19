package sealmc.swe3tie.sealcore.modules.misc;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.regex.Pattern;

/**
 * Handles rank purchase validation, atomic currency withdrawal, console rank grant dispatch, and
 * server-wide broadcast notifications.
 */
public final class RankService {

    private static final Pattern SAFE_PLAYER_NAME = Pattern.compile("^[A-Za-z0-9_]{3,16}$");

    private final MiscModule module;
    private final SealCore core;
    private final Set<UUID> pendingPurchases = ConcurrentHashMap.newKeySet();

    public RankService(@NotNull MiscModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void purchase(@NotNull Player player, @NotNull MiscConfig.RankPackage pkg, double price) {
        if (!this.module.isActive() || !player.isOnline()) return;

        if (!pkg.purchasable() || !Double.isFinite(price) || price <= 0D) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }

        if (pkg.isOwnedOrHigher(player::hasPermission)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            String key = pkg.higherPermissions().isEmpty()
                ? "misc.rank.already-owned"
                : "misc.rank.already-owned-or-higher";
            this.core.lang().send(player, key);
            player.closeInventory();
            return;
        }

        CurrencyService currency = this.core.hooks().currency();
        String currencyKey = this.module.miscConfig().rank().currency();
        if (currency == null || !currency.exists(currencyKey)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            this.core.lang().send(player, "misc.rank.system-disabled");
            return;
        }

        String playerName = player.getName();
        if (!pkg.consoleCommand().isEmpty() && !SAFE_PLAYER_NAME.matcher(playerName).matches()) {
            this.core.getLogger().warning("Rejected rank command dispatch for unsafe player name: " + playerName);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            this.core.lang().send(player, "misc.rank.transaction-failed");
            return;
        }

        double currentBalance = currency.balance(player, currencyKey);
        if (currentBalance < price) {
            this.notifyInsufficientCoins(player);
            return;
        }

        UUID playerId = player.getUniqueId();
        if (!this.pendingPurchases.add(playerId)) {
            return;
        }

        String uuidStr = playerId.toString();
        currency.withdraw(playerId, currencyKey, price, "rank:" + pkg.id()).whenComplete((withdrawn, err) -> {
            if (err != null) {
                this.pendingPurchases.remove(playerId);
                this.core.getLogger().log(Level.WARNING, "Failed to withdraw currency for rank " + pkg.id() + " (" + playerName + ")", err);
                this.core.scheduler().entity(player, () -> {
                    if (player.isOnline()) {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        this.core.lang().send(player, "misc.rank.transaction-failed");
                    }
                });
                return;
            }
            if (!Boolean.TRUE.equals(withdrawn)) {
                this.pendingPurchases.remove(playerId);
                this.core.scheduler().entity(player, () -> {
                    if (player.isOnline()) {
                        this.notifyInsufficientCoins(player);
                    }
                });
                return;
            }

            if (pkg.consoleCommand().isEmpty()) {
                this.pendingPurchases.remove(playerId);
                this.finishPurchaseSuccess(player, playerName, pkg.displayName());
                return;
            }

            String consoleCmd = MiscConfig.formatConsoleCommand(pkg.consoleCommand(), playerName, uuidStr);
            this.core.scheduler().global(() -> {
                boolean dispatched = false;
                try {
                    dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), consoleCmd);
                } catch (RuntimeException e) {
                    this.core.getLogger().log(Level.SEVERE, "Rank console command threw for " + pkg.id() + " (" + playerName + "): " + consoleCmd, e);
                }
                this.pendingPurchases.remove(playerId);
                if (!dispatched) {
                    this.core.getLogger().log(Level.SEVERE, "Rank console command returned false for " + pkg.id() + " (" + playerName + "): " + consoleCmd + "; refunding " + price);
                    currency.deposit(playerId, currencyKey, price, "rank:refund:" + pkg.id()).whenComplete((ok, refErr) -> {
                        if (refErr != null || !Boolean.TRUE.equals(ok)) {
                            this.core.getLogger().log(Level.SEVERE, "CRITICAL: Failed to refund " + price + " (" + currencyKey + ") to " + playerId + " after failed rank grant " + pkg.id(), refErr);
                        }
                    });
                    this.core.scheduler().entity(player, () -> {
                        if (player.isOnline()) {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            this.core.lang().send(player, "misc.rank.transaction-failed");
                        }
                    });
                    return;
                }
                this.finishPurchaseSuccess(player, playerName, pkg.displayName());
            });
        });
    }

    private void finishPurchaseSuccess(@NotNull Player player, @NotNull String playerName, @NotNull String rankDisplayName) {
        this.core.scheduler().entity(player, () -> {
            if (!player.isOnline()) return;
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof RankBuyConfirmGui.Holder holder) {
                holder.suppressCloseReturn();
                player.closeInventory();
            }
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            this.core.lang().send(
                player,
                "misc.rank.buy-success",
                Placeholder.parsed("rank", rankDisplayName)
            );
        });
        this.broadcastPurchase(playerName, rankDisplayName);
    }

    private void notifyInsufficientCoins(@NotNull Player player) {
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        this.core.lang().send(player, "misc.rank.insufficient-coins");
        this.core.lang().sendActionBar(player, "misc.rank.insufficient-coins-actionbar");
    }

    private void broadcastPurchase(@NotNull String playerName, @NotNull String rankDisplayName) {
        this.core.scheduler().global(() -> {
            for (Player online : Bukkit.getOnlinePlayers()) {
                this.core.scheduler().entity(online, () -> {
                    if (!online.isOnline()) return;
                    this.core.lang().send(
                        online,
                        "misc.rank.buy-broadcast",
                        Placeholder.unparsed("player", playerName),
                        Placeholder.parsed("rank", rankDisplayName)
                    );
                });
            }
            this.core.lang().send(
                Bukkit.getConsoleSender(),
                "misc.rank.buy-broadcast",
                Placeholder.unparsed("player", playerName),
                Placeholder.parsed("rank", rankDisplayName)
            );
        });
    }

    public void clearAll() {
        this.pendingPurchases.clear();
    }
}
