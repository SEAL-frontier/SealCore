package sealmc.swe3tie.sealcore.modules.spawner;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;
import sealmc.swe3tie.sealcore.core.util.InventoryUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Admin subcommand: {@code /sealcore spawner give <player> <type> [amount]}.
 */
public final class SpawnerCommand {

    public static final String PERMISSION = "sealcore.command.spawner";
    private static final String USAGE = "/sealcore spawner give <player> <type> [amount]";

    private final SealCore core;

    public SpawnerCommand(@NotNull SealCore core) {
        this.core = core;
    }

    @NotNull
    public LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("spawner")
            .requires(s -> isAuthorized(s.getSender()))
            .executes(ctx -> {
                CommandUsage.send(this.core.lang(), ctx.getSource().getSender(), USAGE);
                return 0;
            })
            .then(Commands.literal("give")
                .executes(ctx -> {
                    CommandUsage.send(this.core.lang(), ctx.getSource().getSender(), USAGE);
                    return 0;
                })
                .then(Commands.argument("player", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String rem = builder.getRemainingLowerCase();
                        for (Player online : Bukkit.getOnlinePlayers()) {
                            if (online.getName().toLowerCase(Locale.ROOT).startsWith(rem)) {
                                builder.suggest(online.getName());
                            }
                        }
                        return builder.buildFuture();
                    })
                    .then(Commands.argument("type", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            String rem = builder.getRemainingLowerCase();
                            for (SpawnerType type : SpawnerType.values()) {
                                if (type.id().startsWith(rem)) {
                                    builder.suggest(type.id());
                                }
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> this.give(ctx, 1))
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 1024))
                            .executes(ctx -> this.give(ctx, IntegerArgumentType.getInteger(ctx, "amount")))))));
    }

    private int give(@NotNull CommandContext<CommandSourceStack> ctx, int amount) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(this.core.modules().find("spawner") instanceof SpawnerModule module) || !module.isActive()) {
            this.core.lang().send(sender, "core.module-disabled");
            return 0;
        }

        String playerName = StringArgumentType.getString(ctx, "player");
        Player target = Bukkit.getPlayerExact(playerName);
        if (target == null || !target.isOnline()) {
            this.core.lang().send(sender, "core.player-not-found", Placeholder.unparsed("player", playerName));
            return 0;
        }

        String rawType = StringArgumentType.getString(ctx, "type");
        SpawnerType type = SpawnerType.fromId(rawType);
        if (type == null) {
            this.core.lang().send(sender, "spawner.invalid-type", Placeholder.unparsed("type", rawType));
            return 0;
        }

        SpawnerConfig cfg = module.spawnerConfig();
        List<ItemStack> stacks = new ArrayList<>();
        int remaining = amount;
        while (remaining > 0) {
            int batch = Math.min(64, remaining);
            stacks.add(SpawnerItems.create(type, batch, cfg, this.core.lang()));
            remaining -= batch;
        }

        this.core.scheduler().entity(target, () -> {
            if (target.isOnline()) {
                InventoryUtil.giveOrDropAll(target, stacks);
            }
        });

        this.core.lang().send(sender, "spawner.given",
            Placeholder.unparsed("amount", Integer.toString(amount)),
            Placeholder.unparsed("type", cfg.mobLabel(type)),
            Placeholder.unparsed("player", target.getName()));
        return 1;
    }

    private static boolean isAuthorized(@NotNull CommandSender sender) {
        return sender.isOp() || sender.hasPermission("sealcore.admin") || sender.hasPermission(PERMISSION);
    }
}
