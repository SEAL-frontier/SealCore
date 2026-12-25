package sealmc.swe3tie.sealcore.modules.auction;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

/**
 * Registers {@code /ah} (alias {@code /auction}) and {@code /ah sell <price>}.
 */
public final class AuctionCommand {

    private static final String USAGE = "/ah [sell <price>]";
    private final AuctionModule module;

    public AuctionCommand(@NotNull AuctionModule module) {
        this.module = module;
    }

    public void register() {
        AuctionConfig.CommandSettings cmd = this.module.auctionConfig().command();

        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(cmd.name())
            .executes(this::executeOpen)
            .then(Commands.literal("sell")
                .requires(source -> source.getSender().hasPermission(cmd.sellPermission()))
                .executes(ctx -> {
                    CommandUsage.send(this.module.core().lang(), ctx.getSource().getSender(), "/ah sell <price>");
                    return 0;
                })
                .then(Commands.argument("price", StringArgumentType.word())
                    .executes(this::executeSell)
                    .then(Commands.argument("extra", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            CommandUsage.send(this.module.core().lang(), ctx.getSource().getSender(), "/ah sell <price>");
                            return 0;
                        }))));

        this.module.core().commands().register(
            this.module::isActive,
            root,
            "Open the player auction house",
            cmd.aliases(),
            cmd.permission()
        );
    }

    private int executeOpen(@NotNull CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        AuctionMainGui.open(player, this.module);
        return 1;
    }

    private int executeSell(@NotNull CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }

        AuctionConfig.CommandSettings cmd = this.module.auctionConfig().command();
        if (!player.hasPermission(cmd.sellPermission())) {
            this.module.core().lang().send(player, "core.no-permission");
            return 0;
        }

        ItemStack held = player.getInventory().getItemInMainHand();
        if (AuctionItemHelper.isEmpty(held)) {
            this.module.service().sendError(player, "auction.hold-item");
            return 0;
        }

        String rawPrice = StringArgumentType.getString(ctx, "price");
        Double parsed = MoneyFormat.parsePositiveAmount(rawPrice);
        if (parsed == null) {
            CommandUsage.send(this.module.core().lang(), player, USAGE);
            return 0;
        }

        Double validPrice = this.module.service().validatePrice(player, parsed);
        if (validPrice == null) {
            return 0;
        }

        int limit = this.module.service().resolveLimit(player);
        int current = this.module.store().countListingsBySeller(player.getUniqueId());
        if (current >= limit) {
            this.module.service().sendError(player, "auction.limit-reached",
                net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("limit", Integer.toString(limit)));
            return 0;
        }

        ItemStack toSell = held.clone();
        player.getInventory().setItemInMainHand(null);
        this.module.sellSessions().stage(player, toSell, this.module);
        AuctionConfirmSellGui.open(player, validPrice, AuctionConfirmSellGui.ReturnTarget.CLOSE, this.module);
        return 1;
    }
}
