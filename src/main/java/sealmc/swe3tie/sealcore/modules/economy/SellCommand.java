package sealmc.swe3tie.sealcore.modules.economy;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.hook.Hook;

import java.util.List;

/** {@code /sell} command entry point; GUI lifecycle lives in {@link SellGuiController}. */
public final class SellCommand {

    private final EconomyModule module;
    private final SellGuiController guiController;

    public SellCommand(@NotNull EconomyModule module) {
        this.module = module;
        this.guiController = new SellGuiController(module, new SellTransactionService(module));
    }

    SellGuiController guiController() {
        return this.guiController;
    }

    public void setProgressStore(@NotNull ProgressStore progressStore) {
        this.guiController.setProgressStore(progressStore);
    }

    public void setSellHistoryStore(@NotNull SellHistoryStore sellHistoryStore) {
        this.guiController.setSellHistoryStore(sellHistoryStore);
    }

    public void register() {
        var section = this.module.config().getConfigurationSection("commands.sell");
        String name = section != null ? section.getString("name", "sell") : "sell";
        List<String> aliases = section != null ? section.getStringList("aliases") : List.of();
        String permission = section != null ? section.getString("permission", "sealcore.economy.sell") : "sealcore.economy.sell";

        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(name)
            .executes(ctx -> this.openGui(ctx.getSource().getSender()))
            .then(Commands.literal("multiplier")
                .executes(ctx -> this.openMultiplier(ctx.getSource().getSender())))
            .then(Commands.literal("history")
                .executes(ctx -> this.openHistory(ctx.getSource().getSender())))
            .then(Commands.argument("subcommand_alias", StringArgumentType.word())
                .suggests((ctx, builder) -> builder.buildFuture())
                .executes(ctx -> {
                    String sub = ctx.getArgument("subcommand_alias", String.class);
                    if ("multi".equalsIgnoreCase(sub) || "multiplier".equalsIgnoreCase(sub)) {
                        return this.openMultiplier(ctx.getSource().getSender());
                    }
                    if ("history".equalsIgnoreCase(sub)) {
                        return this.openHistory(ctx.getSource().getSender());
                    }
                    return 0;
                }));

        this.module.core().commands().register(this.module::isActive, root, "Open sell menu", aliases, permission);
    }

    public void closeAll() {
        this.guiController.closeAll();
    }

    private int openGui(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        if (this.module.currency() == null) {
            this.module.core().lang().send(player, "core.hook-missing", Placeholder.unparsed("hook", Hook.ECONOMY.pluginName()));
            return 0;
        }
        this.guiController.openSellGui(player);
        return 1;
    }

    private int openMultiplier(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.guiController.openMultiplierGui(player);
        return 1;
    }

    private int openHistory(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.guiController.openHistory(player);
        return 1;
    }
}
