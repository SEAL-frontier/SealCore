package sealmc.swe3tie.sealcore.modules.stats;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Handles virtual sign input (with timed {@link AsyncChatEvent} fallback) for searching players
 * in the leaderboard detail GUI.
 */
public final class StatsInputService implements Listener {

    private static final String OWNER_ID = "stats";

    private static final class PendingChatInput {
        final StatsSection section;
        volatile SealTask timeoutTask;

        PendingChatInput(@NotNull StatsSection section) {
            this.section = section;
        }
    }

    private final StatsModule module;
    private final SealCore core;
    private final ConcurrentMap<UUID, PendingChatInput> pendingChat = new ConcurrentHashMap<>();

    public StatsInputService(@NotNull StatsModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void startSearch(@NotNull Player player, @NotNull StatsSection section) {
        if (!this.module.isActive()) return;
        UUID playerId = player.getUniqueId();
        this.clearPlayer(playerId);

        StatsConfig cfg = this.module.statsConfig();
        player.closeInventory();

        if (cfg.input().preferVirtualSign() && this.core.virtualSign().open(
            OWNER_ID,
            player,
            cfg.input().searchLines(),
            cfg.inputTimeoutSeconds(),
            raw -> this.handleSearchInput(player, section, raw, false),
            () -> {
                if (!this.module.isActive() || !player.isOnline()) return;
                this.core.lang().send(player, "stats.search-timeout");
                LeaderboardDetailGui.open(player, section, this.module);
            }
        )) {
            return;
        }

        PendingChatInput session = new PendingChatInput(section);
        this.pendingChat.put(playerId, session);
        this.core.lang().send(player, "stats.search-prompt");
        session.timeoutTask = this.core.scheduler().entityLater(player, () -> {
            if (!this.pendingChat.remove(playerId, session)) return;
            if (!this.module.isActive() || !player.isOnline()) return;
            this.core.lang().send(player, "stats.search-timeout");
            LeaderboardDetailGui.open(player, section, this.module);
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
            this.handleSearchInput(player, session.section, text, true);
        });
    }

    private void handleSearchInput(
        @NotNull Player player,
        @NotNull StatsSection section,
        @NotNull String rawInput,
        boolean isChatFallback
    ) {
        if (!this.module.isActive() || !player.isOnline()) return;
        String trimmed = rawInput.trim();
        String cancelKw = this.module.statsConfig().chatCancelKeyword();
        if (isChatFallback && trimmed.equalsIgnoreCase(cancelKw)) {
            this.core.lang().send(player, "stats.search-cancelled");
            LeaderboardDetailGui.open(player, section, this.module);
            return;
        }

        String nextQuery = trimmed;
        if (trimmed.isEmpty() || (isChatFallback && trimmed.equalsIgnoreCase("clear"))) {
            nextQuery = "";
            this.core.lang().send(player, "stats.search-cleared");
        }

        StatsService.ViewState view = this.module.service().viewState(player.getUniqueId());
        view.setSection(section);
        view.setSearchQuery(nextQuery);
        view.setPage(1);
        LeaderboardDetailGui.open(player, section, this.module);
    }

    public void clearPlayer(@NotNull UUID playerId) {
        PendingChatInput removed = this.pendingChat.remove(playerId);
        if (removed != null && removed.timeoutTask != null) {
            removed.timeoutTask.cancel();
        }
        this.core.virtualSign().clearPlayer(OWNER_ID, playerId);
    }

    public void clearAll() {
        for (PendingChatInput session : this.pendingChat.values()) {
            if (session.timeoutTask != null) {
                session.timeoutTask.cancel();
            }
        }
        this.pendingChat.clear();
        this.core.virtualSign().clearByOwner(OWNER_ID);
    }
}
