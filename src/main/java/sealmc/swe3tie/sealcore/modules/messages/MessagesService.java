package sealmc.swe3tie.sealcore.modules.messages;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Coordinates private messaging and reply tracking for {@link MessagesModule}.
 */
public final class MessagesService {

    private final MessagesModule module;
    private final SealCore core;
    private final ConcurrentMap<UUID, UUID> lastReplyTarget = new ConcurrentHashMap<>();

    public MessagesService(@NotNull MessagesModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void sendPrivateMessage(@NotNull CommandSender sender, @NotNull Player target, @NotNull String message) {
        if (sender instanceof Player senderPlayer && senderPlayer.getUniqueId().equals(target.getUniqueId())) {
            this.core.lang().send(sender, "messages.cannot-self");
            return;
        }

        Component formatted = MessageFormatter.formatPrivateMessage(
            this.module.messagesConfig(),
            sender.getName(),
            target.getName(),
            message
        );
        sender.sendMessage(formatted);
        target.sendMessage(formatted);

        if (sender instanceof Player senderPlayer) {
            this.lastReplyTarget.put(senderPlayer.getUniqueId(), target.getUniqueId());
            this.lastReplyTarget.put(target.getUniqueId(), senderPlayer.getUniqueId());
        }
    }

    public void reply(@NotNull Player sender, @NotNull String message) {
        UUID targetId = this.lastReplyTarget.get(sender.getUniqueId());
        if (targetId == null) {
            this.core.lang().send(sender, "messages.no-reply-target");
            return;
        }

        Player target = Bukkit.getPlayer(targetId);
        if (target == null || !target.isOnline()) {
            this.core.lang().send(sender, "messages.reply-offline");
            return;
        }

        this.sendPrivateMessage(sender, target, message);
    }

    public void handleQuit(@NotNull UUID playerId) {
        this.lastReplyTarget.remove(playerId);
        this.lastReplyTarget.values().removeIf(targetId -> targetId.equals(playerId));
    }

    public void clearAll() {
        this.lastReplyTarget.clear();
    }
}
