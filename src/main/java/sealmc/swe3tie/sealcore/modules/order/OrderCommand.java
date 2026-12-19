package sealmc.swe3tie.sealcore.modules.order;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;

/**
 * Registers {@code /order} (alias {@code /donhang}) with optional {@code <player>} search filter.
 */
public final class OrderCommand {

    private static final String USAGE = "/order [player]";
    private final OrderModule module;

    public OrderCommand(@NotNull OrderModule module) {
        this.module = module;
    }

    public void register() {
        OrderConfig.CommandSettings cmd = this.module.orderConfig().command();

        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(cmd.name())
            .executes(ctx -> this.executeOpen(ctx, null))
            .then(Commands.argument("player", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    String prefix = builder.getRemainingLowerCase();
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        if (online.getName().toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) {
                            builder.suggest(online.getName());
                        }
                    }
                    return builder.buildFuture();
                })
                .executes(ctx -> this.executeOpen(ctx, StringArgumentType.getString(ctx, "player")))
                .then(Commands.argument("extra", StringArgumentType.greedyString())
                    .executes(ctx -> {
                        CommandUsage.send(this.module.core().lang(), ctx.getSource().getSender(), USAGE);
                        return 0;
                    })));

        this.module.core().commands().register(
            this.module::isActive,
            root,
            "Open the player buy orders marketplace",
            cmd.aliases(),
            cmd.permission()
        );
    }

    private int executeOpen(@NotNull CommandContext<CommandSourceStack> ctx, String playerFilter) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        OrderService.ViewState view = this.module.service().viewState(player.getUniqueId());
        if (playerFilter != null && !playerFilter.isBlank()) {
            view.setSearchQuery(playerFilter);
            view.setPage(1);
        } else if (!view.searchQuery().isEmpty()) {
            view.setSearchQuery("");
            view.setPage(1);
        }
        OrderMainGui.open(player, this.module);
        return 1;
    }
}
