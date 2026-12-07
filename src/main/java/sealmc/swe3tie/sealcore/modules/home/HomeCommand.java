package sealmc.swe3tie.sealcore.modules.home;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;
import sealmc.swe3tie.sealcore.modules.team.TeamModule;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Registers Brigadier commands {@code /home}, {@code /sethome}, and {@code /delhome}.
 */
public final class HomeCommand {

    private final HomeModule module;

    public HomeCommand(@NotNull HomeModule module) {
        this.module = module;
    }

    public void register() {
        HomeConfig cfg = this.module.homeConfig();
        SealCore core = this.module.core();

        // /home [name|1-10]
        HomeConfig.CommandSpec homeCmd = cfg.homeCommand();
        LiteralArgumentBuilder<CommandSourceStack> homeRoot = Commands.literal(homeCmd.name())
            .executes(ctx -> this.executeHomeGui(ctx.getSource().getSender()))
            .then(Commands.argument("target", StringArgumentType.greedyString())
                .suggests((ctx, builder) -> this.suggestHomes(ctx.getSource().getSender(), builder))
                .executes(ctx -> this.executeHomeTeleport(
                    ctx.getSource().getSender(),
                    StringArgumentType.getString(ctx, "target")
                )));
        core.commands().register(
            this.module::isActive,
            homeRoot,
            "Open the home menu or teleport to a home",
            homeCmd.aliases(),
            homeCmd.permission()
        );

        // /sethome [name]
        HomeConfig.CommandSpec setCmd = cfg.sethomeCommand();
        LiteralArgumentBuilder<CommandSourceStack> setRoot = Commands.literal(setCmd.name())
            .executes(ctx -> this.executeSetHome(ctx.getSource().getSender(), null))
            .then(Commands.argument("name", StringArgumentType.greedyString())
                .executes(ctx -> this.executeSetHome(
                    ctx.getSource().getSender(),
                    StringArgumentType.getString(ctx, "name")
                )));
        core.commands().register(
            this.module::isActive,
            setRoot,
            "Set a personal home at your current location",
            setCmd.aliases(),
            setCmd.permission()
        );

        // /delhome <name|1-10>
        HomeConfig.CommandSpec delCmd = cfg.delhomeCommand();
        LiteralArgumentBuilder<CommandSourceStack> delRoot = Commands.literal(delCmd.name())
            .executes(ctx -> {
                CommandUsage.send(core.lang(), ctx.getSource().getSender(), "/" + delCmd.name() + " <name|1-10>");
                return 0;
            })
            .then(Commands.argument("target", StringArgumentType.greedyString())
                .suggests((ctx, builder) -> this.suggestHomes(ctx.getSource().getSender(), builder))
                .executes(ctx -> this.executeDelHome(
                    ctx.getSource().getSender(),
                    StringArgumentType.getString(ctx, "target")
                )));
        core.commands().register(
            this.module::isActive,
            delRoot,
            "Delete one of your personal homes",
            delCmd.aliases(),
            delCmd.permission()
        );
    }

    private int executeHomeGui(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        HomeGui.open(player, this.module);
        return 1;
    }

    private int executeHomeTeleport(@NotNull CommandSender sender, @NotNull String target) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.module.service().teleportByQuery(player, target);
        return 1;
    }

    private int executeSetHome(@NotNull CommandSender sender, String name) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.module.service().setHomeByCommand(player, name);
        return 1;
    }

    private int executeDelHome(@NotNull CommandSender sender, @NotNull String target) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.module.service().openDeleteByQuery(player, target);
        return 1;
    }

    @NotNull
    private CompletableFuture<Suggestions> suggestHomes(
        @NotNull CommandSender sender,
        @NotNull SuggestionsBuilder builder
    ) {
        if (!(sender instanceof Player player)) {
            return builder.buildFuture();
        }
        String rem = builder.getRemainingLowerCase();
        if (this.module.core().modules().find("team") instanceof TeamModule teamMod
            && teamMod.hasTeam(player.getUniqueId())
            && "team".startsWith(rem)) {
            builder.suggest("team");
        }
        for (HomeEntry entry : this.module.store().cachedHomes(player.getUniqueId()).values()) {
            String display = entry.displayName();
            if (display.toLowerCase(Locale.ROOT).startsWith(rem)) {
                builder.suggest(display);
            }
        }
        return builder.buildFuture();
    }
}
