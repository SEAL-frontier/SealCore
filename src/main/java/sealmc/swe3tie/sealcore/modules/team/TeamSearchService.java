package sealmc.swe3tie.sealcore.modules.team;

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
 * Handles member search queries via shared {@code core.virtualSign()} when PacketEvents is present,
 * falling back to a timed chat prompt otherwise.
 */
public final class TeamSearchService implements Listener {

    private static final class PendingChatSearch {
        volatile SealTask timeoutTask;
    }

    private final TeamModule module;
    private final SealCore core;
    private final ConcurrentMap<UUID, PendingChatSearch> pendingChat = new ConcurrentHashMap<>();

    public TeamSearchService(@NotNull TeamModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void startSearch(@NotNull Player player) {
        if (!this.module.isActive()) return;
        UUID playerId = player.getUniqueId();
        this.clearPlayer(playerId);

        TeamConfig.SearchConfig cfg = this.module.teamConfig().search();
        player.closeInventory();

        if (cfg.preferVirtualSign() && this.core.virtualSign().open(
            "team",
            player,
            cfg.signLines(),
            cfg.timeoutSeconds(),
            rawInput -> this.applySearchInput(player, rawInput, false),
            () -> {
                if (!this.module.isActive() || !player.isOnline()) return;
                this.core.lang().send(player, "team.search-timeout");
                TeamGui.open(player, this.module);
            }
        )) {
            return;
        }

        PendingChatSearch session = new PendingChatSearch();
        this.pendingChat.put(playerId, session);
        this.core.lang().send(player, "team.search-prompt");

        session.timeoutTask = this.core.scheduler().entityLater(player, () -> {
            if (!this.pendingChat.remove(playerId, session)) return;
            if (!this.module.isActive() || !player.isOnline()) return;
            this.core.lang().send(player, "team.search-timeout");
            TeamGui.open(player, this.module);
        }, null, cfg.timeoutSeconds() * 20L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(@NotNull AsyncChatEvent event) {
        Player player = event.getPlayer();
        PendingChatSearch session = this.pendingChat.remove(player.getUniqueId());
        if (session == null) return;

        event.setCancelled(true);
        if (session.timeoutTask != null) {
            session.timeoutTask.cancel();
        }

        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        this.core.scheduler().entity(player, () -> {
            if (!this.module.isActive() || !player.isOnline()) return;
            this.applySearchInput(player, text, true);
        });
    }

    private void applySearchInput(@NotNull Player player, @NotNull String rawInput, boolean isChatFallback) {
        if (!this.module.isActive() || !player.isOnline()) return;
        String trimmed = rawInput.trim();
        if (isChatFallback && trimmed.equalsIgnoreCase("cancel")) {
            this.core.lang().send(player, "team.search-cancelled");
            TeamGui.open(player, this.module);
            return;
        }

        String nextQuery = trimmed;
        if (trimmed.isEmpty() || (isChatFallback && trimmed.equalsIgnoreCase("clear"))) {
            nextQuery = "";
            this.core.lang().send(player, "team.search-cleared");
        }

        TeamGui.ViewState view = TeamGui.viewState(player.getUniqueId());
        view.setSearchQuery(nextQuery);
        view.setPage(1);
        TeamGui.open(player, this.module);
    }

    public void clearPlayer(@NotNull UUID playerId) {
        PendingChatSearch removed = this.pendingChat.remove(playerId);
        if (removed != null && removed.timeoutTask != null) {
            removed.timeoutTask.cancel();
        }
        this.core.virtualSign().clearPlayer("team", playerId);
    }

    public void clearAll() {
        for (PendingChatSearch session : this.pendingChat.values()) {
            if (session.timeoutTask != null) {
                session.timeoutTask.cancel();
            }
        }
        this.pendingChat.clear();
        this.core.virtualSign().clearByOwner("team");
    }
}
