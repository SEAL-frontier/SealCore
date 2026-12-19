package sealmc.swe3tie.sealcore.modules.auction;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Handles virtual sign input (and timed {@link AsyncChatEvent} fallback) for {@code /ah} search
 * and Hopper sell price entry.
 */
public final class AuctionInputService implements Listener {

    private enum Mode {
        SEARCH,
        SELL_PRICE
    }

    private static final class PendingChatInput {
        final Mode mode;
        volatile SealTask timeoutTask;

        PendingChatInput(@NotNull Mode mode) {
            this.mode = mode;
        }
    }

    private final AuctionModule module;
    private final SealCore core;
    private final ConcurrentMap<UUID, PendingChatInput> pendingChat = new ConcurrentHashMap<>();

    public AuctionInputService(@NotNull AuctionModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void startSearch(@NotNull Player player) {
        if (!this.module.isActive()) return;
        UUID playerId = player.getUniqueId();
        this.clearPlayer(playerId);

        AuctionConfig cfg = this.module.auctionConfig();
        player.closeInventory();

        if (cfg.input().preferVirtualSign() && this.core.virtualSign().open(
            "auction",
            player,
            cfg.input().searchLines(),
            cfg.inputTimeoutSeconds(),
            raw -> this.handleSearchInput(player, raw, false),
            () -> {
                if (!this.module.isActive() || !player.isOnline()) return;
                this.core.lang().send(player, "auction.search-timeout");
                AuctionMainGui.open(player, this.module);
            }
        )) {
            return;
        }

        this.startChatFallback(player, Mode.SEARCH, cfg.input().searchLines(), "auction.search-prompt", () -> {
            if (!this.module.isActive() || !player.isOnline()) return;
            this.core.lang().send(player, "auction.search-timeout");
            AuctionMainGui.open(player, this.module);
        });
    }

    public void startPricePrompt(@NotNull Player player) {
        if (!this.module.isActive()) return;
        UUID playerId = player.getUniqueId();
        this.clearPendingOnly(playerId);

        AuctionConfig cfg = this.module.auctionConfig();
        player.closeInventory();

        if (cfg.input().preferVirtualSign() && this.core.virtualSign().open(
            "auction",
            player,
            cfg.input().priceLines(),
            cfg.inputTimeoutSeconds(),
            raw -> this.handlePriceInput(player, raw, false),
            () -> {
                this.module.sellSessions().returnStagedIfPresent(player, this.module);
                if (!this.module.isActive() || !player.isOnline()) return;
                this.core.lang().send(player, "auction.price-timeout");
                AuctionYourItemsGui.open(player, this.module);
            }
        )) {
            return;
        }

        this.startChatFallback(player, Mode.SELL_PRICE, List.of(), "auction.price-prompt", () -> {
            this.module.sellSessions().returnStagedIfPresent(player, this.module);
            if (!this.module.isActive() || !player.isOnline()) return;
            this.core.lang().send(player, "auction.price-timeout");
            AuctionYourItemsGui.open(player, this.module);
        });
    }

    private void startChatFallback(@NotNull Player player,
                                   @NotNull Mode mode,
                                   @NotNull List<String> unused,
                                   @NotNull String promptKey,
                                   @NotNull Runnable onTimeout) {
        UUID playerId = player.getUniqueId();
        AuctionConfig cfg = this.module.auctionConfig();
        PendingChatInput session = new PendingChatInput(mode);
        this.pendingChat.put(playerId, session);
        this.core.lang().send(player, promptKey);

        session.timeoutTask = this.core.scheduler().entityLater(player, () -> {
            if (!this.pendingChat.remove(playerId, session)) return;
            onTimeout.run();
        }, null, cfg.inputTimeoutSeconds() * 20L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(@NotNull AsyncChatEvent event) {
        Player player = event.getPlayer();
        PendingChatInput session = this.pendingChat.remove(player.getUniqueId());
        if (session == null) return;

        event.setCancelled(true);
        if (session.timeoutTask != null) {
            session.timeoutTask.cancel();
        }

        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        this.core.scheduler().entity(player, () -> {
            if (!this.module.isActive() || !player.isOnline()) {
                this.module.sellSessions().returnStagedIfPresent(player, this.module);
                return;
            }
            if (session.mode == Mode.SEARCH) {
                this.handleSearchInput(player, text, true);
            } else {
                this.handlePriceInput(player, text, true);
            }
        });
    }

    private void handleSearchInput(@NotNull Player player, @NotNull String rawInput, boolean isChatFallback) {
        if (!this.module.isActive() || !player.isOnline()) return;
        String trimmed = rawInput.trim();
        String cancelKw = this.module.auctionConfig().chatCancelKeyword();
        if (isChatFallback && trimmed.equalsIgnoreCase(cancelKw)) {
            this.core.lang().send(player, "auction.search-cancelled");
            AuctionMainGui.open(player, this.module);
            return;
        }

        String nextQuery = trimmed;
        if (trimmed.isEmpty() || (isChatFallback && trimmed.equalsIgnoreCase("clear"))) {
            nextQuery = "";
            this.core.lang().send(player, "auction.search-cleared");
        }

        AuctionService.ViewState view = this.module.service().viewState(player.getUniqueId());
        view.setSearchQuery(nextQuery);
        view.setPage(1);
        AuctionMainGui.open(player, this.module);
    }

    private void handlePriceInput(@NotNull Player player, @NotNull String rawInput, boolean isChatFallback) {
        if (!this.module.isActive() || !player.isOnline()) {
            this.module.sellSessions().returnStagedIfPresent(player, this.module);
            return;
        }
        String trimmed = rawInput.trim();
        String cancelKw = this.module.auctionConfig().chatCancelKeyword();
        if (isChatFallback && trimmed.equalsIgnoreCase(cancelKw)) {
            this.module.sellSessions().returnStagedIfPresent(player, this.module);
            this.core.lang().send(player, "auction.price-cancelled");
            AuctionYourItemsGui.open(player, this.module);
            return;
        }

        Double parsed = MoneyFormat.parsePositiveAmount(trimmed);
        Double validPrice = this.module.service().validatePrice(player, parsed);
        if (validPrice == null) {
            // Re-open Hopper GUI with the staged item intact so the player can try again or cancel cleanly.
            AuctionSellHopperGui.open(player, this.module);
            return;
        }

        ItemStack staged = this.module.sellSessions().consumeStaged(player.getUniqueId());
        if (AuctionItemHelper.isEmpty(staged)) {
            this.module.service().sendError(player, "auction.no-item-selected");
            AuctionSellHopperGui.open(player, this.module);
            return;
        }

        boolean listed = this.module.service().listItem(player, staged, validPrice);
        if (!listed) {
            // Limit reached during wait -> return staged item safely
            boolean overflowed = AuctionItemHelper.giveOrDrop(player, staged);
            if (overflowed) {
                this.core.lang().send(player, "auction.inventory-full-dropped");
            }
        }
        AuctionYourItemsGui.open(player, this.module);
    }

    public void clearPlayer(@NotNull UUID playerId) {
        this.clearPendingOnly(playerId);
    }

    private void clearPendingOnly(@NotNull UUID playerId) {
        PendingChatInput removed = this.pendingChat.remove(playerId);
        if (removed != null && removed.timeoutTask != null) {
            removed.timeoutTask.cancel();
        }
        this.core.virtualSign().clearPlayer("auction", playerId);
    }

    public void clearAll() {
        for (PendingChatInput session : this.pendingChat.values()) {
            if (session.timeoutTask != null) {
                session.timeoutTask.cancel();
            }
        }
        this.pendingChat.clear();
        this.core.virtualSign().clearByOwner("auction");
    }
}
