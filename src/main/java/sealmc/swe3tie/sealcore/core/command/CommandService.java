package sealmc.swe3tie.sealcore.core.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.logging.Level;

/**
 * Registers Brigadier commands for all modules.
 * <p>
 * Paper only accepts command registration while the server fires its COMMANDS lifecycle event, which
 * happens once at startup. Modules therefore register while enabling, and {@link #install()} flushes
 * everything in that event. A command stays registered when its module is disabled at runtime; its
 * {@code requires} check hides it and rejects use until the module is enabled again.
 * Command names and aliases are read from config at startup (a restart applies changes).
 */
public final class CommandService {

    private record Entry(LiteralArgumentBuilder<CommandSourceStack> node, String description, List<String> aliases) {
    }

    private final SealCore core;
    private final List<Entry> pending = new ArrayList<>();
    private final Set<String> registered = new HashSet<>();
    private volatile boolean installed;
    private volatile boolean flushed;

    public CommandService(@NotNull SealCore core) {
        this.core = core;
    }

    /** Hooks the lifecycle event. Call once from onEnable, before modules are enabled. */
    public synchronized void install() {
        if (this.installed) return;
        this.installed = true;
        this.core.getServer().getPluginManager().registerEvents(new CommandHideListener(), this.core);
        this.core.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Commands registrar = event.registrar();
            List<Entry> snapshot;
            synchronized (CommandService.this) {
                snapshot = new ArrayList<>(this.pending);
                this.pending.clear();
                this.flushed = true;
            }
            for (Entry entry : snapshot) {
                try {
                    registrar.register(entry.node.build(), entry.description, entry.aliases);
                } catch (RuntimeException e) {
                    this.core.getLogger().log(Level.WARNING, "Failed to register command /" + entry.node.getLiteral(), e);
                }
            }
        });
    }

    /**
     * Queues a command.
     *
     * @param active     whether the owning feature is currently enabled
     * @param permission required permission, or null for everyone
     */
    public synchronized void register(@NotNull BooleanSupplier active, @NotNull LiteralArgumentBuilder<CommandSourceStack> node,
                                      @NotNull String description, @NotNull List<String> aliases, @Nullable String permission) {
        String name = node.getLiteral().toLowerCase(Locale.ROOT);
        if (!this.registered.add(name)) return; // already registered

        if (this.flushed) {
            this.registered.remove(name);
            this.core.getLogger().warning("Command /" + name + " was added after startup and needs a server restart to appear.");
            return;
        }

        List<String> cleanAliases = new ArrayList<>(aliases.size());
        for (String alias : aliases) {
            if (alias == null || alias.isBlank()) continue;
            String normalized = alias.trim().toLowerCase(Locale.ROOT);
            if (this.registered.add(normalized)) {
                cleanAliases.add(normalized);
            } else {
                this.core.getLogger().warning("Skipping colliding command alias '/" + alias + "' for /" + name);
            }
        }

        Predicate<CommandSourceStack> existing = node.getRequirement();
        node.requires(source -> active.getAsBoolean()
            && (permission == null || permission.isEmpty() || source.getSender().hasPermission(permission))
            && (existing == null || existing.test(source)));

        this.pending.add(new Entry(node, description, List.copyOf(cleanAliases)));
    }

    /** Refreshes client command trees on each online player's region thread. */
    public void refreshOnlinePlayers() {
        if (!this.core.isEnabled()) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            this.core.scheduler().entity(player, () -> {
                if (player.isOnline()) {
                    player.updateCommands();
                }
            });
        }
    }

    private final class CommandHideListener implements Listener {
        @EventHandler(priority = EventPriority.HIGHEST)
        public void onCommandSend(PlayerCommandSendEvent event) {
            Player player = event.getPlayer();
            if (player.isOp() || player.hasPermission("sealcore.admin")) return;
            event.getCommands().removeIf(cmd -> cmd.regionMatches(true, 0, "sealcore:", 0, 9));
        }

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onPlayerCommandPreprocess(PlayerCommandPreprocessEvent event) {
            Player player = event.getPlayer();
            if (player.isOp() || player.hasPermission("sealcore.admin")) return;
            String msg = event.getMessage().stripLeading();
            if (msg.length() > 9 && msg.charAt(0) == '/' && msg.regionMatches(true, 1, "sealcore:", 0, 9)) {
                event.setCancelled(true);
                core.lang().send(player, "core.no-permission");
            }
        }
    }
}
