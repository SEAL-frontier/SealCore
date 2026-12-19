package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * Registers and handles {@code /tpa}, {@code /tpahere}, {@code /tpaccept}, and {@code /tpcancel}.
 */
public final class TpaCommand {

    private final TpaSubmodule submodule;

    public TpaCommand(@NotNull TpaSubmodule submodule) {
        this.submodule = submodule;
    }

    public void register() {
        TpaConfig cfg = this.submodule.config();
        SealCore core = this.submodule.parent().core();
        BooleanSupplier active = () -> this.submodule.parent().isActive() && this.submodule.isEnabled();

        registerSendCommand(core, active, cfg.tpaCommand(), TpaType.TPA, "Send a teleport request");
        registerSendCommand(core, active, cfg.tpahereCommand(), TpaType.TPAHERE, "Request a player to teleport to you");
        registerAcceptCommand(core, active, cfg.tpacceptCommand());
        registerCancelCommand(core, active, cfg.tpcancelCommand());
    }

    private void registerSendCommand(
        @NotNull SealCore core,
        @NotNull BooleanSupplier active,
        @NotNull TpaConfig.CommandConfig cmd,
        @NotNull TpaType type,
        @NotNull String description
    ) {
        String usage = "/" + cmd.name() + " <player>";
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(cmd.name())
            .executes(ctx -> {
                CommandUsage.send(core.lang(), ctx.getSource().getSender(), usage);
                return 0;
            })
            .then(Commands.argument("player", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    String rem = builder.getRemainingLowerCase();
                    CommandSender sender = ctx.getSource().getSender();
                    String selfName = sender.getName();
                    Bukkit.getOnlinePlayers().stream()
                        .filter(online -> !(sender instanceof Player viewer) || viewer.canSee(online))
                        .map(Player::getName)
                        .filter(name -> !name.equalsIgnoreCase(selfName))
                        .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(rem))
                        .forEach(builder::suggest);
                    return builder.buildFuture();
                })
                .executes(ctx -> {
                    String targetName = StringArgumentType.getString(ctx, "player");
                    return this.executeSend(ctx.getSource().getSender(), targetName, type);
                }));

        core.commands().register(active, root, description, cmd.aliases(), cmd.permission());
    }

    private void registerAcceptCommand(
        @NotNull SealCore core,
        @NotNull BooleanSupplier active,
        @NotNull TpaConfig.CommandConfig cmd
    ) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(cmd.name())
            .executes(ctx -> this.executeAccept(ctx.getSource().getSender(), null))
            .then(Commands.argument("player", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        String rem = builder.getRemainingLowerCase();
                        this.submodule.service().incomingSenders(player.getUniqueId()).stream()
                            .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(rem))
                            .forEach(builder::suggest);
                    }
                    return builder.buildFuture();
                })
                .executes(ctx -> {
                    String senderName = StringArgumentType.getString(ctx, "player");
                    return this.executeAccept(ctx.getSource().getSender(), senderName);
                }));

        core.commands().register(active, root, "Accept a teleport request", cmd.aliases(), cmd.permission());
    }

    private void registerCancelCommand(
        @NotNull SealCore core,
        @NotNull BooleanSupplier active,
        @NotNull TpaConfig.CommandConfig cmd
    ) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(cmd.name())
            .executes(ctx -> this.executeCancel(ctx.getSource().getSender(), null))
            .then(Commands.argument("player", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        String rem = builder.getRemainingLowerCase();
                        this.submodule.service().outgoingTargets(player.getUniqueId()).stream()
                            .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(rem))
                            .forEach(builder::suggest);
                    }
                    return builder.buildFuture();
                })
                .executes(ctx -> {
                    String targetName = StringArgumentType.getString(ctx, "player");
                    return this.executeCancel(ctx.getSource().getSender(), targetName);
                }));

        core.commands().register(active, root, "Cancel an outgoing teleport request", cmd.aliases(), cmd.permission());
    }

    private int executeSend(@NotNull CommandSender sender, @NotNull String targetName, @NotNull TpaType type) {
        SealCore core = this.submodule.parent().core();
        if (!(sender instanceof Player player)) {
            core.lang().send(sender, "core.players-only");
            return 0;
        }

        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null || !target.isOnline()) {
            core.lang().send(player, "core.player-not-found", Placeholder.unparsed("player", targetName));
            return 0;
        }

        if (!this.submodule.service().canPrepareSend(player, target)) {
            return 0;
        }

        TpaGui.openSend(player, target, type, this.submodule);
        return 1;
    }

    private int executeAccept(@NotNull CommandSender sender, @Nullable String senderName) {
        SealCore core = this.submodule.parent().core();
        if (!(sender instanceof Player receiver)) {
            core.lang().send(sender, "core.players-only");
            return 0;
        }

        TpaRequestStore.TpaRequest req = senderName == null || senderName.isBlank()
            ? this.submodule.service().findLatestIncoming(receiver.getUniqueId())
            : this.submodule.service().findIncomingFrom(receiver.getUniqueId(), senderName);

        if (req == null) {
            if (senderName == null || senderName.isBlank()) {
                core.lang().send(receiver, "teleport.tpa.no-request");
            } else {
                core.lang().send(receiver, "teleport.tpa.no-request-from", Placeholder.unparsed("player", senderName));
            }
            return 0;
        }

        Player requester = Bukkit.getPlayer(req.senderId());
        if (requester == null || !requester.isOnline()) {
            this.submodule.service().declineRequest(receiver, req.senderId());
            core.lang().send(receiver, "teleport.tpa.target-offline", Placeholder.unparsed("player", req.senderName()));
            return 0;
        }

        TpaGui.openAccept(receiver, requester, req.type(), this.submodule);
        return 1;
    }

    private int executeCancel(@NotNull CommandSender sender, @Nullable String targetName) {
        SealCore core = this.submodule.parent().core();
        if (!(sender instanceof Player player)) {
            core.lang().send(sender, "core.players-only");
            return 0;
        }
        this.submodule.service().cancelRequest(player, targetName);
        return 1;
    }
}
