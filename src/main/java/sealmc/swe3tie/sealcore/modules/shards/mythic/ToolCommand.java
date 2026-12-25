package sealmc.swe3tie.sealcore.modules.shards.mythic;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;
import sealmc.swe3tie.sealcore.core.util.InventoryUtil;
import sealmc.swe3tie.sealcore.modules.shards.ShardsModule;

import java.util.List;
import java.util.Locale;
import java.util.logging.Level;

public final class ToolCommand {
    private final SealCore core;

    public ToolCommand(SealCore core) {
        this.core = core;
    }

    private MythicTools active() {
        return core.modules().find("shards") instanceof ShardsModule shards && shards.isActive()
            ? shards.mythicTools() : null;
    }

    public LiteralArgumentBuilder<CommandSourceStack> node() {
        var amount = Commands.argument("amount", StringArgumentType.greedyString())
            .suggests((ctx, builder) -> {
                var type = ToolType.find(StringArgumentType.getString(ctx, "tool"));
                if (type != null) {
                    var options = type.timed ? List.of("7d", "6d23h59m", "86400") : List.of("50", "100");
                    options.stream().filter(s -> s.startsWith(builder.getRemaining())).forEach(builder::suggest);
                }
                return builder.buildFuture();
            }).executes(this::give);
        var tool = Commands.argument("tool", StringArgumentType.word())
            .suggests((ctx, builder) -> {
                for (ToolType type : ToolType.values()) {
                    if (type.id.startsWith(builder.getRemainingLowerCase())) builder.suggest(type.id);
                }
                return builder.buildFuture();
            }).executes(this::usage).then(amount);
        var player = Commands.argument("player", StringArgumentType.word())
            .suggests((ctx, builder) -> {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase(Locale.ROOT).startsWith(builder.getRemainingLowerCase())) {
                        builder.suggest(p.getName());
                    }
                }
                return builder.buildFuture();
            }).executes(this::usage).then(tool);
        return Commands.literal("mythic_tools")
            .requires(s -> s.getSender().hasPermission("sealcore.command.mythic_tools") && active() != null)
            .executes(this::usage).then(Commands.literal("give").executes(this::usage).then(player));
    }

    private int usage(CommandContext<CommandSourceStack> ctx) {
        CommandUsage.send(core.lang(), ctx.getSource().getSender(), String.join(" ", core.lang().raw(MythicTools.LANG + "usage")));
        return 0;
    }

    private int give(CommandContext<CommandSourceStack> ctx) {
        var sender = ctx.getSource().getSender();
        var tools = active();
        if (tools == null) return 0;
        Player p = Bukkit.getPlayerExact(StringArgumentType.getString(ctx, "player"));
        if (p == null) {
            core.lang().send(sender, MythicTools.LANG + "offline");
            return 0;
        }
        String id = StringArgumentType.getString(ctx, "tool");
        String amount = StringArgumentType.getString(ctx, "amount");
        Runnable offline = () -> reply(sender, "offline", id, p.getName());
        var task = core.scheduler().entity(p, () -> {
            if (!tools.active() || !p.isOnline()) {
                reply(sender, "creation-failed", id, p.getName());
                return;
            }
            try {
                InventoryUtil.giveOrDrop(p, tools.createTool(id, amount));
            } catch (IllegalArgumentException ex) {
                reply(sender, "invalid", id, p.getName());
                return;
            } catch (RuntimeException ex) {
                core.getLogger().log(Level.WARNING, "Failed to grant mythic tool", ex);
                reply(sender, "creation-failed", id, p.getName());
                return;
            }
            reply(sender, "granted", id, p.getName());
        }, offline);
        if (!task.isScheduled()) offline.run();
        return task.isScheduled() ? 1 : 0;
    }

    private void reply(CommandSender sender, String key, String id, String player) {
        Runnable send = () -> core.lang().send(sender, MythicTools.LANG + key,
            Placeholder.unparsed("tool", id), Placeholder.unparsed("player", player));
        if (sender instanceof Player p) core.scheduler().entity(p, send);
        else core.scheduler().global(send);
    }
}
