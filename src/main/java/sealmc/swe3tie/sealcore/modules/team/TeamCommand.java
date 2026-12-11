package sealmc.swe3tie.sealcore.modules.team;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamMember;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;

import java.util.Locale;

/**
 * Registers Brigadier command tree for {@code /team} ({@code create}, {@code invite}, {@code join},
 * {@code kick}, {@code leave}, {@code disband}, {@code home}, {@code sethome}, {@code chat}).
 */
public final class TeamCommand {

    private final TeamModule module;

    public TeamCommand(@NotNull TeamModule module) {
        this.module = module;
    }

    public void register() {
        TeamConfig.CommandSpec cmd = this.module.teamConfig().teamCommand();
        SealCore core = this.module.core();

        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(cmd.name())
            .executes(ctx -> this.executeGui(ctx.getSource().getSender()))
            .then(Commands.literal("create")
                .requires(src -> src.getSender().hasPermission("sealcore.team.create"))
                .executes(ctx -> {
                    CommandUsage.send(core.lang(), ctx.getSource().getSender(), "/" + cmd.name() + " create <name>");
                    return 0;
                })
                .then(Commands.argument("name", StringArgumentType.word())
                    .executes(ctx -> this.executeCreate(
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "name")
                    ))))
            .then(Commands.literal("invite")
                .executes(ctx -> {
                    CommandUsage.send(core.lang(), ctx.getSource().getSender(), "/" + cmd.name() + " invite <player>");
                    return 0;
                })
                .then(Commands.argument("player", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String rem = builder.getRemainingLowerCase();
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            if (p.getName().toLowerCase(Locale.ROOT).startsWith(rem)) {
                                builder.suggest(p.getName());
                            }
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> this.executeInvite(
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "player")
                    ))))
            .then(Commands.literal("join")
                .executes(ctx -> {
                    CommandUsage.send(core.lang(), ctx.getSource().getSender(), "/" + cmd.name() + " join <team>");
                    return 0;
                })
                .then(Commands.argument("team", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        if (ctx.getSource().getSender() instanceof Player p) {
                            String rem = builder.getRemainingLowerCase();
                            for (String name : this.module.service().pendingInvitesFor(p.getUniqueId())) {
                                if (name.toLowerCase(Locale.ROOT).startsWith(rem)) {
                                    builder.suggest(name);
                                }
                            }
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> this.executeJoin(
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "team")
                    ))))
            .then(Commands.literal("kick")
                .executes(ctx -> {
                    CommandUsage.send(core.lang(), ctx.getSource().getSender(), "/" + cmd.name() + " kick <player>");
                    return 0;
                })
                .then(Commands.argument("player", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        if (ctx.getSource().getSender() instanceof Player p) {
                            TeamRecord team = this.module.store().teamOf(p.getUniqueId());
                            if (team != null) {
                                String rem = builder.getRemainingLowerCase();
                                for (TeamMember m : team.members().values()) {
                                    if (!m.playerId().equals(p.getUniqueId())
                                        && !team.isOwner(m.playerId())
                                        && m.lastKnownName().toLowerCase(Locale.ROOT).startsWith(rem)) {
                                        builder.suggest(m.lastKnownName());
                                    }
                                }
                            }
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> this.executeKick(
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "player")
                    ))))
            .then(Commands.literal("leave")
                .executes(ctx -> this.executeLeave(ctx.getSource().getSender())))
            .then(Commands.literal("disband")
                .executes(ctx -> this.executeDisband(ctx.getSource().getSender())))
            .then(Commands.literal("home")
                .executes(ctx -> this.executeHome(ctx.getSource().getSender())))
            .then(Commands.literal("sethome")
                .executes(ctx -> this.executeSetHome(ctx.getSource().getSender())))
            .then(Commands.literal("delhome")
                .executes(ctx -> this.executeDeleteHome(ctx.getSource().getSender())))
            .then(Commands.literal("chat")
                .executes(ctx -> this.executeChatToggle(ctx.getSource().getSender())));

        core.commands().register(
            this.module::isActive,
            root,
            "Manage your team",
            cmd.aliases(),
            cmd.permission()
        );
    }

    private int executeGui(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        TeamGui.open(player, this.module);
        return 1;
    }

    private int executeCreate(@NotNull CommandSender sender, @NotNull String name) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        if (!player.hasPermission("sealcore.team.create")) {
            this.module.core().lang().send(player, "core.no-permission");
            return 0;
        }
        this.module.service().createTeam(player, name);
        return 1;
    }

    private int executeInvite(@NotNull CommandSender sender, @NotNull String targetName) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null || !target.isOnline()) {
            this.module.service().sendError(
                player,
                "team.target-offline",
                net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", targetName)
            );
            return 0;
        }
        this.module.service().invite(player, target);
        return 1;
    }

    private int executeJoin(@NotNull CommandSender sender, @NotNull String teamName) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.module.service().joinTeam(player, teamName);
        return 1;
    }

    private int executeKick(@NotNull CommandSender sender, @NotNull String targetName) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.module.service().kickByName(player, targetName);
        return 1;
    }

    private int executeLeave(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        TeamConfirmGui.openLeave(player, false, this.module);
        return 1;
    }

    private int executeDisband(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        TeamConfirmGui.openDisband(player, false, this.module);
        return 1;
    }

    private int executeHome(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.module.service().teleportTeamHome(player);
        return 1;
    }

    private int executeSetHome(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.module.service().setTeamHome(player);
        return 1;
    }

    private int executeDeleteHome(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        TeamConfirmGui.openDeleteHome(player, TeamConfirmGui.ReturnTarget.NONE, this.module);
        return 1;
    }

    private int executeChatToggle(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.module.service().toggleTeamChat(player);
        return 1;
    }
}
