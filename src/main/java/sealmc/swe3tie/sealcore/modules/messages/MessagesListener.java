package sealmc.swe3tie.sealcore.modules.messages;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Formats public chat messages via Paper's {@link AsyncChatEvent} using cached player metadata,
 * and cleans up reply/cache state on quit.
 */
public final class MessagesListener implements Listener {

    private final MessagesModule module;
    private final PlayerGroupResolver groupResolver;

    public MessagesListener(@NotNull MessagesModule module) {
        this.module = module;
        this.groupResolver = new PlayerGroupResolver(module.core());
    }

    public void refreshOnlineCaches() {
        if (!this.module.isActive()) return;
        MessagesConfig.ChatConfig chat = this.module.messagesConfig().chat();
        for (Player player : Bukkit.getOnlinePlayers()) {
            this.module.core().scheduler().entity(player, () -> {
                if (this.module.isActive() && player.isOnline()) {
                    this.groupResolver.refresh(player, chat);
                }
            });
        }
    }

    public void clearCache() {
        this.groupResolver.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        if (!this.module.isActive()) return;
        Player player = event.getPlayer();
        this.groupResolver.refresh(player, this.module.messagesConfig().chat());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAsyncChat(@NotNull AsyncChatEvent event) {
        if (!this.module.isActive()) return;
        MessagesConfig cfg = this.module.messagesConfig();
        if (!cfg.chat().enabled()) return;

        Player player = event.getPlayer();
        String plainMessage = PlainTextComponentSerializer.plainText().serialize(event.message());
        PlayerGroupResolver.MetaSnapshot meta = this.groupResolver.snapshot(player.getUniqueId(), cfg.chat());

        Component rendered = MessageFormatter.formatChat(cfg, meta.prefix(), player.getName(), meta.group(), plainMessage);
        event.renderer((source, sourceDisplayName, message, viewer) -> rendered);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        this.groupResolver.evict(event.getPlayer().getUniqueId());
        this.module.service().handleQuit(event.getPlayer().getUniqueId());
    }
}
