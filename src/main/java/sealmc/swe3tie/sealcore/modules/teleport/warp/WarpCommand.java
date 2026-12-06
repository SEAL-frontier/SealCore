package sealmc.swe3tie.sealcore.modules.teleport.warp;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Registers {@code /warp <warp>} and persisted {@code /<alias>} shortcut commands,
 * plus runtime fallback for aliases created after startup.
 */
public final class WarpCommand implements Listener {

    private final WarpSubmodule submodule;
    private final Set<String> startupRegisteredAliases = new HashSet<>();

    public WarpCommand(@NotNull WarpSubmodule submodule) {
        this.submodule = submodule;
    }

    public void register() {
        WarpConfig.CommandConfig cmd = this.submodule.config().command();
        SealCore core = this.submodule.parent().core();
        BooleanSupplier active = () -> this.submodule.parent().isActive() && this.submodule.isEnabled();

        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(cmd.name())
            .executes(ctx -> this.executeList(ctx.getSource().getSender()))
            .then(Commands.argument("warp", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    String rem = builder.getRemainingLowerCase();
                    this.submodule.store().names().stream()
                        .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(rem))
                        .forEach(builder::suggest);
                    return builder.buildFuture();
                })
                .executes(ctx -> {
                    String warpName = StringArgumentType.getString(ctx, "warp");
                    return this.executeWarp(ctx.getSource().getSender(), warpName);
                }));

        core.commands().register(active, root, "Teleport to a warp", cmd.aliases(), cmd.permission());

        for (String alias : this.submodule.store().aliases()) {
            this.startupRegisteredAliases.add(alias);
            LiteralArgumentBuilder<CommandSourceStack> aliasNode = Commands.literal(alias)
                .executes(ctx -> this.executeAlias(ctx.getSource().getSender(), alias));
            core.commands().register(
                () -> active.getAsBoolean() && this.submodule.store().findByAlias(alias) != null,
                aliasNode,
                "Teleport to warp",
                List.of(),
                cmd.permission()
            );
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerCommandPreprocess(@NotNull PlayerCommandPreprocessEvent event) {
        if (!this.submodule.parent().isActive() || !this.submodule.isEnabled()) return;

        String raw = event.getMessage();
        if (raw.length() <= 1 || raw.charAt(0) != '/') return;
        int space = raw.indexOf(' ', 1);
        String token = (space < 0 ? raw.substring(1) : raw.substring(1, space)).toLowerCase(Locale.ROOT);
        if (token.isEmpty() || this.startupRegisteredAliases.contains(token)) return;

        WarpStore.WarpEntry warp = this.submodule.store().findByAlias(token);
        if (warp == null) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        String permission = this.submodule.config().command().permission();
        if (!permission.isEmpty() && !player.hasPermission(permission)) {
            this.submodule.parent().core().lang().send(player, "core.no-permission");
            return;
        }
        this.submodule.service().teleportByAlias(player, token);
    }

    private int executeList(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.submodule.parent().core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.submodule.service().listWarps(player);
        return 1;
    }

    private int executeWarp(@NotNull CommandSender sender, @NotNull String warpName) {
        if (!(sender instanceof Player player)) {
            this.submodule.parent().core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.submodule.service().teleportToWarp(player, warpName);
        return 1;
    }

    private int executeAlias(@NotNull CommandSender sender, @NotNull String alias) {
        if (!(sender instanceof Player player)) {
            this.submodule.parent().core().lang().send(sender, "core.players-only");
            return 0;
        }
        this.submodule.service().teleportByAlias(player, alias);
        return 1;
    }
}
