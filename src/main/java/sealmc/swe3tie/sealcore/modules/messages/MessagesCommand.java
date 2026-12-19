package sealmc.swe3tie.sealcore.modules.messages;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Registers Brigadier commands {@code /msg} (with {@code /w}, {@code /whisper}, {@code /tell}
 * aliases) and {@code /r} ({@code /reply}).
 */
public final class MessagesCommand {

    private final MessagesModule module;

    public MessagesCommand(@NotNull MessagesModule module) {
        this.module = module;
    }

    public void register() {
        MessagesConfig cfg = this.module.messagesConfig();
        SealCore core = this.module.core();

        // /msg <player> <message>
        MessagesConfig.CommandSpec msgCmd = cfg.msgCommand();
        String msgUsage = "/" + msgCmd.name() + " <player> <message>";
        LiteralArgumentBuilder<CommandSourceStack> msgRoot = Commands.literal(msgCmd.name())
            .executes(ctx -> {
                CommandUsage.send(core.lang(), ctx.getSource().getSender(), msgUsage);
                return 0;
            })
            .then(Commands.argument("player", StringArgumentType.word())
                .suggests((ctx, builder) -> this.suggestOnlinePlayers(ctx.getSource().getSender(), builder))
                .executes(ctx -> {
                    CommandUsage.send(core.lang(), ctx.getSource().getSender(), msgUsage);
                    return 0;
                })
                .then(Commands.argument("message", StringArgumentType.greedyString())
                    .executes(ctx -> this.executeMsg(
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "player"),
                        StringArgumentType.getString(ctx, "message")
                    ))));
        core.commands().register(
            this.module::isActive,
            msgRoot,
            "Send a private message to a player",
            msgCmd.aliases(),
            msgCmd.permission()
        );

        // /r <message>
        MessagesConfig.CommandSpec replyCmd = cfg.replyCommand();
        String replyUsage = "/" + replyCmd.name() + " <message>";
        LiteralArgumentBuilder<CommandSourceStack> replyRoot = Commands.literal(replyCmd.name())
            .executes(ctx -> {
                CommandUsage.send(core.lang(), ctx.getSource().getSender(), replyUsage);
                return 0;
            })
            .then(Commands.argument("message", StringArgumentType.greedyString())
                .executes(ctx -> this.executeReply(
                    ctx.getSource().getSender(),
                    StringArgumentType.getString(ctx, "message")
                )));
        core.commands().register(
            this.module::isActive,
            replyRoot,
            "Reply to the last player who messaged you",
            replyCmd.aliases(),
            replyCmd.permission()
        );
    }

    private int executeMsg(@NotNull CommandSender sender, @NotNull String targetName, @NotNull String message) {
        if (message.isBlank()) {
            CommandUsage.send(this.module.core().lang(), sender, "/" + this.module.messagesConfig().msgCommand().name() + " <player> <message>");
            return 0;
        }
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null || !target.isOnline()) {
            this.module.core().lang().send(
                sender,
                "core.player-not-found",
                Placeholder.unparsed("player", targetName)
            );
            return 0;
        }
        this.module.service().sendPrivateMessage(sender, target, message);
        return 1;
    }

    private int executeReply(@NotNull CommandSender sender, @NotNull String message) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        if (message.isBlank()) {
            CommandUsage.send(this.module.core().lang(), sender, "/" + this.module.messagesConfig().replyCommand().name() + " <message>");
            return 0;
        }
        this.module.service().reply(player, message);
        return 1;
    }

    @NotNull
    private CompletableFuture<Suggestions> suggestOnlinePlayers(
        @NotNull CommandSender sender,
        @NotNull SuggestionsBuilder builder
    ) {
        String prefix = builder.getRemaining().toLowerCase(Locale.ROOT);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (sender instanceof Player self && self.getUniqueId().equals(online.getUniqueId())) {
                continue;
            }
            String name = online.getName();
            if (name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                builder.suggest(name);
            }
        }
        return builder.buildFuture();
    }
}
