package sealmc.swe3tie.sealcore.modules.order;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Handles virtual sign input (and timed {@link AsyncChatEvent} fallback) for {@code /order} search,
 * Pick Item search, new-order quantity, and new-order price-per-item entry.
 */
public final class OrderInputService implements Listener {

    private enum Mode {
        SEARCH,
        PICK_SEARCH,
        AMOUNT,
        PRICE
    }

    private static final class PendingChatInput {
        final Mode mode;
        volatile SealTask timeoutTask;

        PendingChatInput(@NotNull Mode mode) {
            this.mode = mode;
        }
    }

    private final OrderModule module;
    private final SealCore core;
    private final ConcurrentMap<UUID, PendingChatInput> pendingChat = new ConcurrentHashMap<>();

    public OrderInputService(@NotNull OrderModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void startSearch(@NotNull Player player) {
        this.startPrompt(player, Mode.SEARCH, this.module.orderConfig().input().searchLines(),
            "order.search-prompt", "order.search-timeout", () -> OrderMainGui.open(player, this.module));
    }

    public void startPickSearch(@NotNull Player player) {
        this.startPrompt(player, Mode.PICK_SEARCH, this.module.orderConfig().input().searchLines(),
            "order.pick-search-prompt", "order.pick-search-timeout", () -> OrderPickItemGui.open(player, this.module));
    }

    public void startAmountInput(@NotNull Player player) {
        this.startPrompt(player, Mode.AMOUNT, this.module.orderConfig().input().amountLines(),
            "order.amount-prompt", "order.amount-timeout", () -> OrderNewGui.open(player, this.module));
    }

    public void startPriceInput(@NotNull Player player) {
        this.startPrompt(player, Mode.PRICE, this.module.orderConfig().input().priceLines(),
            "order.price-prompt", "order.price-timeout", () -> OrderNewGui.open(player, this.module));
    }

    private void startPrompt(
        @NotNull Player player,
        @NotNull Mode mode,
        @NotNull java.util.List<String> signLines,
        @NotNull String promptKey,
        @NotNull String timeoutKey,
        @NotNull Runnable reopenGui
    ) {
        if (!this.module.isActive()) return;
        UUID playerId = player.getUniqueId();
        this.clearPlayer(playerId);

        OrderConfig cfg = this.module.orderConfig();
        player.closeInventory();

        if (cfg.input().preferVirtualSign() && this.core.virtualSign().open(
            "order",
            player,
            signLines,
            cfg.inputTimeoutSeconds(),
            raw -> this.handleInput(player, mode, raw, false),
            () -> {
                if (!this.module.isActive() || !player.isOnline()) return;
                this.core.lang().send(player, timeoutKey);
                reopenGui.run();
            }
        )) {
            return;
        }

        PendingChatInput session = new PendingChatInput(mode);
        this.pendingChat.put(playerId, session);
        this.core.lang().send(player, promptKey);
        session.timeoutTask = this.core.scheduler().entityLater(player, () -> {
            if (!this.pendingChat.remove(playerId, session)) return;
            if (!this.module.isActive() || !player.isOnline()) return;
            this.core.lang().send(player, timeoutKey);
            reopenGui.run();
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
            if (!this.module.isActive() || !player.isOnline()) return;
            this.handleInput(player, session.mode, text, true);
        });
    }

    private void handleInput(@NotNull Player player, @NotNull Mode mode, @NotNull String rawInput, boolean isChatFallback) {
        if (!this.module.isActive() || !player.isOnline()) return;
        String trimmed = rawInput.trim();
        String cancelKw = this.module.orderConfig().chatCancelKeyword();

        switch (mode) {
            case SEARCH -> {
                if (isChatFallback && trimmed.equalsIgnoreCase(cancelKw)) {
                    this.core.lang().send(player, "order.search-cancelled");
                    OrderMainGui.open(player, this.module);
                    return;
                }
                String query = trimmed;
                if (trimmed.isEmpty() || (isChatFallback && trimmed.equalsIgnoreCase("clear"))) {
                    query = "";
                    this.core.lang().send(player, "order.search-cleared");
                }
                OrderService.ViewState view = this.module.service().viewState(player.getUniqueId());
                view.setSearchQuery(query);
                view.setPage(1);
                OrderMainGui.open(player, this.module);
            }
            case PICK_SEARCH -> {
                if (isChatFallback && trimmed.equalsIgnoreCase(cancelKw)) {
                    this.core.lang().send(player, "order.pick-search-cancelled");
                    OrderPickItemGui.open(player, this.module);
                    return;
                }
                String query = trimmed;
                if (trimmed.isEmpty() || (isChatFallback && trimmed.equalsIgnoreCase("clear"))) {
                    query = "";
                    this.core.lang().send(player, "order.pick-search-cleared");
                }
                OrderService.PickItemState pick = this.module.service().pickItemState(player.getUniqueId());
                pick.setSearchQuery(query);
                pick.setPage(1);
                OrderPickItemGui.open(player, this.module);
            }
            case AMOUNT -> {
                if (isChatFallback && trimmed.equalsIgnoreCase(cancelKw)) {
                    this.core.lang().send(player, "order.amount-cancelled");
                    OrderNewGui.open(player, this.module);
                    return;
                }
                Integer parsed = OrderService.parsePositiveIntAmount(trimmed);
                Integer valid = this.module.service().validateAmount(player, parsed);
                if (valid != null) {
                    this.module.service().draft(player.getUniqueId()).setAmount(valid);
                }
                OrderNewGui.open(player, this.module);
            }
            case PRICE -> {
                if (isChatFallback && trimmed.equalsIgnoreCase(cancelKw)) {
                    this.core.lang().send(player, "order.price-cancelled");
                    OrderNewGui.open(player, this.module);
                    return;
                }
                Double parsed = MoneyFormat.parsePositiveAmount(trimmed);
                Double valid = this.module.service().validatePrice(player, parsed);
                if (valid != null) {
                    this.module.service().draft(player.getUniqueId()).setPricePerItem(valid);
                }
                OrderNewGui.open(player, this.module);
            }
        }
    }

    public void clearPlayer(@NotNull UUID playerId) {
        this.core.virtualSign().clearPlayer("order", playerId);
        PendingChatInput removed = this.pendingChat.remove(playerId);
        if (removed != null && removed.timeoutTask != null) {
            removed.timeoutTask.cancel();
        }
    }

    public void clearAll() {
        this.core.virtualSign().clearByOwner("order");
        for (PendingChatInput session : this.pendingChat.values()) {
            if (session.timeoutTask != null) {
                session.timeoutTask.cancel();
            }
        }
        this.pendingChat.clear();
    }
}
