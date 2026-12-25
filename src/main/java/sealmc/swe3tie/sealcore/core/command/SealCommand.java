package sealmc.swe3tie.sealcore.core.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.cuboid.CuboidCommand;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.modules.shards.mythic.ToolCommand;
import sealmc.swe3tie.sealcore.modules.spawner.SpawnerCommand;
import sealmc.swe3tie.sealcore.modules.teleport.TeleportModule;
import sealmc.swe3tie.sealcore.modules.teleport.warp.WarpSubmodule;

import java.util.List;
import java.util.Locale;

/** {@code /sealcore reload | module <list|enable|disable|reload> [id] | version | debug}. */
public final class SealCommand {

    private static final String BASE = "sealcore.command";
    private static final String ADMIN = "sealcore.admin";

    private final SealCore core;

    public SealCommand(@NotNull SealCore core) {
        this.core = core;
    }

    private static boolean isAdmin(@NotNull CommandSender sender) {
        return sender.isOp() || sender.hasPermission(ADMIN);
    }

    private static boolean canViewHelp(@NotNull CommandSender sender) {
        return isAdmin(sender)
            || sender.hasPermission(BASE)
            || sender.hasPermission(BASE + ".reload")
            || sender.hasPermission(BASE + ".debug")
            || sender.hasPermission(BASE + ".module")
            || sender.hasPermission(BASE + ".mythic_tools")
            || sender.hasPermission(BASE + ".spawner")
            || sender.hasPermission(BASE + ".cuboid")
            || sender.hasPermission(BASE + ".koth")
            || sender.hasPermission(BASE + ".warp");
    }

    public void register(@NotNull CommandService commands) {
        CuboidCommand cuboid = new CuboidCommand(this.core);
        this.core.getServer().getPluginManager().registerEvents(cuboid, this.core);
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("sealcore")
            .executes(ctx -> this.executeRoot(ctx.getSource().getSender()))
            .then(Commands.literal("version")
                .executes(ctx -> this.version(ctx.getSource().getSender())))
            .then(Commands.literal("reload")
                .requires(s -> isAdmin(s.getSender()) || s.getSender().hasPermission(BASE + ".reload"))
                .executes(ctx -> this.reload(ctx.getSource().getSender())))
            .then(Commands.literal("debug")
                .requires(s -> isAdmin(s.getSender()) || s.getSender().hasPermission(BASE + ".debug"))
                .executes(ctx -> this.debug(ctx.getSource().getSender())))
            .then(cuboid.node())
            .then(new ToolCommand(this.core).node())
            .then(new SpawnerCommand(this.core).node())
            .then(this.kothNode())
            .then(this.moduleNode())
            .then(this.warpNode());

        commands.register(() -> true, root, "SealCore administration", List.of("sc"), null);
    }

    private LiteralArgumentBuilder<CommandSourceStack> kothNode() {
        return Commands.literal("koth")
            .requires(s -> isAdmin(s.getSender()) || s.getSender().hasPermission(BASE + ".koth"))
            .executes(ctx -> {
                CommandUsage.send(this.core.lang(), ctx.getSource().getSender(), "/sealcore koth <start|stop|time <HH:mm|reset>>");
                return 0;
            })
            .then(Commands.literal("start").executes(ctx -> {
                CommandSender sender = ctx.getSource().getSender();
                if (!this.core.koth().hasAnyKothCuboid()) {
                    this.core.lang().send(sender, "core.koth.admin-no-cuboid");
                    return 0;
                }
                if (this.core.koth().isEventActive()) {
                    this.core.lang().send(sender, "core.koth.admin-already-active");
                    return 0;
                }
                this.core.koth().startEvent();
                this.core.lang().send(sender, "core.koth.admin-started");
                return 1;
            }))
            .then(Commands.literal("stop").executes(ctx -> {
                CommandSender sender = ctx.getSource().getSender();
                if (!this.core.koth().isEventActive()) {
                    this.core.lang().send(sender, "core.koth.admin-not-active");
                    return 0;
                }
                this.core.koth().stopEvent(true);
                this.core.lang().send(sender, "core.koth.admin-stopped");
                return 1;
            }))
            .then(Commands.literal("time")
                .executes(ctx -> this.showKothTime(ctx.getSource().getSender()))
                .then(Commands.argument("value", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String rem = builder.getRemainingLowerCase();
                        for (String suggestion : List.of("reset", "21:00")) {
                            if (suggestion.startsWith(rem)) builder.suggest(suggestion);
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> this.setKothTime(
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "value")
                    ))));
    }

    private int showKothTime(CommandSender sender) {
        var override = this.core.koth().timeOverride();
        String zone = this.core.settings().koth().zoneId().getId();
        if (override != null) {
            this.core.lang().send(sender, "core.koth.admin-time-current",
                Placeholder.unparsed("time", override.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))),
                Placeholder.unparsed("zone", zone));
        } else {
            String schedule = this.core.settings().koth().scheduleTimes().stream()
                .map(t -> t.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")))
                .collect(java.util.stream.Collectors.joining(", "));
            this.core.lang().send(sender, "core.koth.admin-time-default",
                Placeholder.unparsed("time", schedule.isEmpty() ? "-" : schedule),
                Placeholder.unparsed("zone", zone));
        }
        return 1;
    }

    private int setKothTime(CommandSender sender, String raw) {
        if (raw.equalsIgnoreCase("reset") || raw.equalsIgnoreCase("clear")) {
            this.core.koth().setTimeOverride(null);
            this.core.lang().send(sender, "core.koth.admin-time-reset");
            return 1;
        }
        List<java.time.LocalTime> parsed = sealmc.swe3tie.sealcore.core.cuboid.KothSchedule.parseTimes(List.of(raw));
        if (parsed.isEmpty()) {
            this.core.lang().send(sender, "core.koth.admin-time-invalid", Placeholder.unparsed("time", raw));
            return 0;
        }
        java.time.LocalTime time = parsed.getFirst();
        this.core.koth().setTimeOverride(time);
        this.core.lang().send(sender, "core.koth.admin-time-set",
            Placeholder.unparsed("time", time.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))),
            Placeholder.unparsed("zone", this.core.settings().koth().zoneId().getId()));
        return 1;
    }

    private LiteralArgumentBuilder<CommandSourceStack> moduleNode() {
        return Commands.literal("module")
            .requires(s -> isAdmin(s.getSender()) || s.getSender().hasPermission(BASE + ".module"))
            .executes(ctx -> {
                CommandUsage.send(this.core.lang(), ctx.getSource().getSender(), "/sealcore module <list|enable|disable|reload> [id]");
                return 0;
            })
            .then(Commands.literal("list").executes(ctx -> this.listModules(ctx.getSource().getSender())))
            .then(this.moduleAction("enable", this::enableModule))
            .then(this.moduleAction("disable", this::disableModule))
            .then(this.moduleAction("reload", this::reloadModule));
    }

    private LiteralArgumentBuilder<CommandSourceStack> warpNode() {
        return Commands.literal("warp")
            .requires(s -> isAdmin(s.getSender()) || s.getSender().hasPermission(BASE + ".warp"))
            .executes(ctx -> {
                CommandUsage.send(this.core.lang(), ctx.getSource().getSender(), "/sealcore warp <set|remove> <warp_name> [alias]");
                return 0;
            })
            .then(Commands.literal("set")
                .executes(ctx -> {
                    CommandUsage.send(this.core.lang(), ctx.getSource().getSender(), "/sealcore warp set <warp_name> [alias]");
                    return 0;
                })
                .then(Commands.argument("warp_name", StringArgumentType.word())
                    .executes(ctx -> this.setWarp(
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "warp_name"),
                        null
                    ))
                    .then(Commands.argument("alias", StringArgumentType.word())
                        .executes(ctx -> this.setWarp(
                            ctx.getSource().getSender(),
                            StringArgumentType.getString(ctx, "warp_name"),
                            StringArgumentType.getString(ctx, "alias")
                        )))))
            .then(Commands.literal("remove")
                .executes(ctx -> {
                    CommandUsage.send(this.core.lang(), ctx.getSource().getSender(), "/sealcore warp remove <warp_name>");
                    return 0;
                })
                .then(Commands.argument("warp_name", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        WarpSubmodule warp = this.activeWarpSubmodule();
                        if (warp != null) {
                            String rem = builder.getRemainingLowerCase();
                            warp.store().names().stream()
                                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(rem))
                                .forEach(builder::suggest);
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> this.removeWarp(
                        ctx.getSource().getSender(),
                        StringArgumentType.getString(ctx, "warp_name")
                    ))));
    }

    private WarpSubmodule activeWarpSubmodule() {
        if (!(this.core.modules().find("teleport") instanceof TeleportModule tp) || !tp.isActive()) {
            return null;
        }
        WarpSubmodule warp = tp.warp();
        return warp.isEnabled() ? warp : null;
    }

    private int setWarp(CommandSender sender, String warpName, String alias) {
        if (!(sender instanceof Player player)) {
            this.core.lang().send(sender, "core.players-only");
            return 0;
        }
        WarpSubmodule warp = this.activeWarpSubmodule();
        if (warp == null) {
            this.core.lang().send(player, "core.module-disabled");
            return 0;
        }
        return warp.service().setWarp(player, warpName, alias) ? 1 : 0;
    }

    private int removeWarp(CommandSender sender, String warpName) {
        WarpSubmodule warp = this.activeWarpSubmodule();
        if (warp == null) {
            this.core.lang().send(sender, "core.module-disabled");
            return 0;
        }
        return warp.service().removeWarp(sender, warpName) ? 1 : 0;
    }

    private LiteralArgumentBuilder<CommandSourceStack> moduleAction(String name, ModuleAction action) {
        return Commands.literal(name)
            .executes(ctx -> {
                CommandUsage.send(this.core.lang(), ctx.getSource().getSender(), "/sealcore module " + name + " <id>");
                return 0;
            })
            .then(Commands.argument("module", StringArgumentType.word())
            .suggests((ctx, builder) -> {
                String prefix = builder.getRemainingLowerCase();
                this.core.modules().all().forEach(m -> {
                    if (m.id().toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) builder.suggest(m.id());
                });
                return builder.buildFuture();
            })
            .executes(ctx -> {
                CommandSender sender = ctx.getSource().getSender();
                String id = StringArgumentType.getString(ctx, "module");
                SealModule module = this.core.modules().find(id);
                if (module == null) {
                    this.core.lang().send(sender, "core.module.unknown", Placeholder.unparsed("module", id));
                    return 0;
                }
                return action.run(sender, module) ? 1 : 0;
            }));
    }

    @FunctionalInterface
    private interface ModuleAction {
        boolean run(CommandSender sender, SealModule module);
    }

    private int executeRoot(CommandSender sender) {
        if (canViewHelp(sender)) {
            return this.help(sender);
        }
        return this.version(sender);
    }

    private int help(CommandSender sender) {
        this.core.lang().send(sender, "core.help", Placeholder.unparsed("version", this.core.getPluginMeta().getVersion()));
        return 1;
    }

    private int version(CommandSender sender) {
        this.core.lang().send(sender, "core.version",
            Placeholder.unparsed("version", this.core.getPluginMeta().getVersion()),
            Placeholder.unparsed("server", Bukkit.getName() + " " + Bukkit.getMinecraftVersion()));
        return 1;
    }

    private int reload(CommandSender sender) {
        long start = System.nanoTime();
        try {
            this.core.reload();
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
            var moduleErrors = this.core.modules().lastSyncErrors();
            if (moduleErrors.isEmpty()) {
                this.core.lang().send(sender, "core.reload.success",
                    Placeholder.unparsed("time", String.valueOf(elapsedMs)));
                return 1;
            }
            this.core.lang().send(sender, "core.reload.partial",
                Placeholder.unparsed("time", String.valueOf(elapsedMs)));
            moduleErrors.forEach((id, error) -> this.core.lang().send(sender, "core.module.failed",
                Placeholder.unparsed("module", id),
                Placeholder.unparsed("error", error)));
            return 0;
        } catch (ConfigException | RuntimeException | LinkageError e) {
            this.core.lang().send(sender, "core.reload.failed", Placeholder.unparsed("error", String.valueOf(e.getMessage())));
            this.core.getLogger().warning("Reload failed: " + e.getMessage());
            return 0;
        }
    }

    private int listModules(CommandSender sender) {
        var modules = this.core.modules().all();
        this.core.lang().send(sender, "core.module.list-header", Placeholder.unparsed("count", String.valueOf(modules.size())));
        for (SealModule module : modules) {
            this.core.lang().send(sender, "core.module.list-entry",
                Placeholder.unparsed("module", module.id()),
                Placeholder.parsed("state", module.state().tag() + module.state().name()));
        }
        return 1;
    }

    private boolean enableModule(CommandSender sender, SealModule module) {
        String error = this.core.modules().enable(module);
        if (error == null) {
            this.core.lang().send(sender, "core.module.enabled", Placeholder.unparsed("module", module.id()));
            return true;
        }
        this.core.lang().send(sender, "core.module.failed",
            Placeholder.unparsed("module", module.id()), Placeholder.unparsed("error", error));
        return false;
    }

    private boolean disableModule(CommandSender sender, SealModule module) {
        this.core.modules().disable(module);
        this.core.lang().send(sender, "core.module.disabled", Placeholder.unparsed("module", module.id()));
        return true;
    }

    private boolean reloadModule(CommandSender sender, SealModule module) {
        String error = this.core.modules().reload(module);
        if (error == null) {
            this.core.lang().send(sender, "core.module.reloaded", Placeholder.unparsed("module", module.id()));
            return true;
        }
        this.core.lang().send(sender, "core.module.failed",
            Placeholder.unparsed("module", module.id()), Placeholder.unparsed("error", error));
        return false;
    }

    private int debug(CommandSender sender) {
        this.core.lang().send(sender, "core.debug.header",
            Placeholder.unparsed("version", this.core.getPluginMeta().getVersion()),
            Placeholder.unparsed("server", Bukkit.getName() + " " + Bukkit.getMinecraftVersion()));
        for (Hook hook : Hook.values()) {
            boolean available = this.core.hooks().isAvailable(hook);
            this.core.lang().send(sender, "core.debug.hook",
                Placeholder.unparsed("hook", hook.pluginName()),
                Placeholder.component("status", this.core.lang().component(available ? "core.debug.hook-on" : "core.debug.hook-off", sender)));
        }
        boolean running = this.core.storage().isRunning();
        this.core.lang().send(sender, "core.debug.storage",
            Placeholder.unparsed("dialect", this.core.storage().dialect().name()),
            Placeholder.component("status", this.core.lang().component(running ? "core.debug.storage-running" : "core.debug.storage-stopped", sender)));
        this.core.lang().send(sender, "core.debug.language",
            Placeholder.unparsed("lang", this.core.settings().lang()));
        for (SealModule module : this.core.modules().all()) {
            String error = this.core.modules().lastError(module.id());
            this.core.lang().send(sender, "core.debug.module",
                Placeholder.unparsed("module", module.id()),
                Placeholder.parsed("state", module.state().tag() + module.state().name()),
                Placeholder.component("error", error == null
                    ? net.kyori.adventure.text.Component.empty()
                    : this.core.lang().component("core.debug.module-error", sender, Placeholder.unparsed("error", error))));
        }
        return 1;
    }
}
