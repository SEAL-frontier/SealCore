package sealmc.swe3tie.sealcore.modules.stats;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;

import java.util.Locale;
import java.util.UUID;

/**
 * Registers {@code /stats [player]} and {@code /leaderboard} (aliases {@code /lb}, {@code /bxh},
 * {@code /bangxephang}) with optional {@code [section]} argument.
 */
public final class StatsCommand {

    private static final String STATS_USAGE = "/stats [player]";
    private static final String LB_USAGE = "/leaderboard [section]";
    private final StatsModule module;

    public StatsCommand(@NotNull StatsModule module) {
        this.module = module;
    }

    public void register() {
        StatsConfig cfg = this.module.statsConfig();
        StatsConfig.CommandSettings statsCmd = cfg.statsCommand();
        StatsConfig.CommandSettings lbCmd = cfg.leaderboardCommand();
        StatsConfig.CommandSettings baltopCmd = cfg.baltopCommand();

        LiteralArgumentBuilder<CommandSourceStack> statsRoot = Commands.literal(statsCmd.name())
            .executes(this::executeStatsSelf)
            .then(Commands.argument("player", StringArgumentType.word())
                .requires(source -> statsCmd.othersPermission().isEmpty()
                    || source.getSender().hasPermission(statsCmd.othersPermission()))
                .suggests((ctx, builder) -> {
                    String rem = builder.getRemainingLowerCase();
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        if (online.getName().toLowerCase(Locale.ROOT).startsWith(rem)) {
                            builder.suggest(online.getName());
                        }
                    }
                    return builder.buildFuture();
                })
                .executes(this::executeStatsOther)
                .then(Commands.argument("extra", StringArgumentType.greedyString())
                    .executes(ctx -> {
                        CommandUsage.send(this.module.core().lang(), ctx.getSource().getSender(), STATS_USAGE);
                        return 0;
                    })));

        this.module.core().commands().register(
            this.module::isActive,
            statsRoot,
            "Open player statistics GUI",
            statsCmd.aliases(),
            statsCmd.permission()
        );

        LiteralArgumentBuilder<CommandSourceStack> lbRoot = Commands.literal(lbCmd.name())
            .executes(this::executeLeaderboardMain)
            .then(Commands.argument("section", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    String rem = builder.getRemainingLowerCase();
                    for (StatsSection section : StatsSection.values()) {
                        if (section.id().startsWith(rem)) {
                            builder.suggest(section.id());
                        }
                    }
                    return builder.buildFuture();
                })
                .executes(this::executeLeaderboardSection)
                .then(Commands.argument("extra", StringArgumentType.greedyString())
                    .executes(ctx -> {
                        CommandUsage.send(this.module.core().lang(), ctx.getSource().getSender(), LB_USAGE);
                        return 0;
                    })));

        this.module.core().commands().register(
            this.module::isActive,
            lbRoot,
            "Open leaderboard GUI",
            lbCmd.aliases(),
            lbCmd.permission()
        );

        LiteralArgumentBuilder<CommandSourceStack> baltopRoot = Commands.literal(baltopCmd.name())
            .executes(this::executeBaltop);

        this.module.core().commands().register(
            this.module::isActive,
            baltopRoot,
            "Open money leaderboard GUI",
            baltopCmd.aliases(),
            baltopCmd.permission()
        );
    }

    private int executeStatsSelf(@NotNull CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player viewer)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.openStatsFor(viewer, viewer.getUniqueId(), viewer.getName());
        return 1;
    }

    private int executeStatsOther(@NotNull CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player viewer)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        String targetName = StringArgumentType.getString(ctx, "player");
        Player onlineTarget = Bukkit.getPlayerExact(targetName);
        if (onlineTarget != null) {
            this.openStatsFor(viewer, onlineTarget.getUniqueId(), onlineTarget.getName());
            return 1;
        }

        if (!targetName.matches("^[A-Za-z0-9_]{3,16}$")) {
            this.module.service().sendError(viewer, "core.player-not-found", Placeholder.unparsed("player", targetName));
            return 0;
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(targetName);
        if (offline == null || (!offline.hasPlayedBefore() && !offline.isOnline())) {
            this.module.service().sendError(viewer, "core.player-not-found", Placeholder.unparsed("player", targetName));
            return 0;
        }
        String finalName = offline.getName() != null ? offline.getName() : targetName;
        this.openStatsFor(viewer, offline.getUniqueId(), finalName);
        return 1;
    }

    private void openStatsFor(@NotNull Player viewer, @NotNull UUID targetUuid, @NotNull String targetName) {
        this.module.service().loadSnapshot(targetUuid, targetName).whenComplete((snapshot, err) -> {
            this.module.core().scheduler().entity(viewer, () -> {
                if (!this.module.isActive() || !viewer.isOnline() || viewer.isDead()) return;
                if (err != null || snapshot == null) {
                    this.module.service().sendError(viewer, "stats.load-failed");
                    return;
                }
                StatsGui.open(viewer, snapshot, null, this.module);
            });
        });
    }

    private int executeBaltop(@NotNull CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player viewer)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        LeaderboardDetailGui.open(viewer, StatsSection.MONEY, this.module);
        return 1;
    }

    private int executeLeaderboardMain(@NotNull CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player viewer)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        LeaderboardMainGui.open(viewer, this.module);
        return 1;
    }

    private int executeLeaderboardSection(@NotNull CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player viewer)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        String token = StringArgumentType.getString(ctx, "section");
        StatsSection section = StatsSection.fromToken(token);
        if (section == null) {
            this.module.service().sendError(viewer, "stats.invalid-section", Placeholder.unparsed("section", token));
            return 0;
        }
        LeaderboardDetailGui.open(viewer, section, this.module);
        return 1;
    }
}
