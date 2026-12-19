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

/**
 * Handles rank purchase validation, atomic currency withdrawal, console rank grant dispatch, and
 * server-wide broadcast notifications.
 */
public final class RankService {

    private final MiscModule module;
    private final SealCore core;
    private final Set<UUID> pendingPurchases = ConcurrentHashMap.newKeySet();

    public RankService(@NotNull MiscModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void purchase(@NotNull Player player, @NotNull MiscConfig.RankPackage pkg, double price) {
        if (!this.module.isActive() || !player.isOnline()) return;

        if (!pkg.purchasable()) {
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

        double currentBalance = currency.balance(player, currencyKey);
        if (currentBalance < price) {
            this.notifyInsufficientCoins(player);
            return;
        }

        UUID playerId = player.getUniqueId();
        if (!this.pendingPurchases.add(playerId)) {
            return;
        }

        String playerName = player.getName();
        currency.withdraw(playerId, currencyKey, price, "rank:" + pkg.id()).whenComplete((withdrawn, err) -> {
            this.pendingPurchases.remove(playerId);
            if (err != null) {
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
                this.core.scheduler().entity(player, () -> {
                    if (player.isOnline()) {
                        this.notifyInsufficientCoins(player);
                    }
                });
                return;
            }

            if (!pkg.consoleCommand().isEmpty()) {
                String consoleCmd = MiscConfig.formatConsoleCommand(pkg.consoleCommand(), playerName);
                this.core.scheduler().global(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), consoleCmd));
            }

            this.core.scheduler().entity(player, () -> {
                if (!player.isOnline()) return;
                if (player.getOpenInventory().getTopInventory().getHolder() instanceof RankBuyConfirmGui.Holder) {
                    player.closeInventory();
                }
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
                this.core.lang().send(
                    player,
                    "misc.rank.buy-success",
                    Placeholder.parsed("rank", pkg.displayName())
                );
            });

            this.broadcastPurchase(playerName, pkg.displayName());
        });
    }

    private void notifyInsufficientCoins(@NotNull Player player) {
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        this.core.lang().send(player, "misc.rank.insufficient-coins");
        this.core.lang().sendActionBar(player, "misc.rank.insufficient-coins-actionbar");
    }

    private void broadcastPurchase(@NotNull String playerName, @NotNull String rankDisplayName) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            this.core.lang().send(
                online,
                "misc.rank.buy-broadcast",
                Placeholder.unparsed("player", playerName),
                Placeholder.parsed("rank", rankDisplayName)
            );
        }
        this.core.lang().send(
            Bukkit.getConsoleSender(),
            "misc.rank.buy-broadcast",
            Placeholder.unparsed("player", playerName),
            Placeholder.parsed("rank", rankDisplayName)
        );
    }

    public void onPlayerQuit(@NotNull UUID playerId) {
        this.pendingPurchases.remove(playerId);
    }

    public void clearAll() {
        this.pendingPurchases.clear();
    }
}
