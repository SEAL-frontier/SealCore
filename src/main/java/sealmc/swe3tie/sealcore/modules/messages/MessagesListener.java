package sealmc.swe3tie.sealcore.modules.messages;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Formats public chat messages via Paper's {@link AsyncChatEvent} and cleans up reply state on quit.
 */
public final class MessagesListener implements Listener {

    private final MessagesModule module;
    private final PlayerGroupResolver groupResolver;

    public MessagesListener(@NotNull MessagesModule module) {
        this.module = module;
        this.groupResolver = new PlayerGroupResolver(module.core());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAsyncChat(@NotNull AsyncChatEvent event) {
        if (!this.module.isActive()) return;
        MessagesConfig cfg = this.module.messagesConfig();
        if (!cfg.chat().enabled()) return;

        Player player = event.getPlayer();
        String plainMessage = PlainTextComponentSerializer.plainText().serialize(event.message());
        String rawPrefix = this.groupResolver.resolvePrefix(player, cfg.chat());
        String group = this.groupResolver.resolveGroup(player, cfg.chat());

        Component rendered = MessageFormatter.formatChat(cfg, rawPrefix, player.getName(), group, plainMessage);
        event.renderer((source, sourceDisplayName, message, viewer) -> rendered);
    }

    @EventHandler
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        this.module.service().handleQuit(event.getPlayer().getUniqueId());
    }
}
