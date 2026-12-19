package sealmc.swe3tie.sealcore.modules.security;

import com.destroystokyo.paper.event.server.AsyncTabCompleteEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.TabCompleteEvent;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Enforces command blocking, namespace hiding/blocking, tab-completion filtering, and custom denied
 * messages for non-admin players.
 */
public final class SecurityListener implements Listener {

    private static final long BYPASS_CACHE_TTL_MS = 10_000L;

    private record BypassEntry(boolean bypass, long expiresAtMs) {
    }

    private final SecurityModule module;
    private final SealCore core;
    private final ConcurrentMap<UUID, BypassEntry> bypassCache = new ConcurrentHashMap<>();

    public SecurityListener(@NotNull SecurityModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void clearCache() {
        this.bypassCache.clear();
    }

    private boolean computeAndCacheBypass(@NotNull Player player, @NotNull SecurityConfig cfg) {
        boolean bypass = player.isOp()
            || player.hasPermission("sealcore.admin")
            || (!cfg.bypassPermission().isEmpty() && player.hasPermission(cfg.bypassPermission()));
        this.bypassCache.put(player.getUniqueId(), new BypassEntry(bypass, System.currentTimeMillis() + BYPASS_CACHE_TTL_MS));
        return bypass;
    }

    private boolean hasCachedBypass(@NotNull Player player) {
        BypassEntry entry = this.bypassCache.get(player.getUniqueId());
        return entry != null && entry.bypass() && System.currentTimeMillis() <= entry.expiresAtMs();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        if (!this.module.isActive()) return;
        this.computeAndCacheBypass(event.getPlayer(), this.module.securityConfig());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        this.bypassCache.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerCommandSend(@NotNull PlayerCommandSendEvent event) {
        if (!this.module.isActive()) return;
        Player player = event.getPlayer();
        SecurityConfig cfg = this.module.securityConfig();
        if (this.computeAndCacheBypass(player, cfg)) return;

        if (cfg.tabComplete().hideAllCommands()) {
            event.getCommands().clear();
            return;
        }
        if (!cfg.tabComplete().hideBlockedCommands() && !cfg.blockNamespaces().enabled()) {
            return;
        }

        event.getCommands().removeIf(cfg::shouldHideRootCommand);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerCommandPreprocess(@NotNull PlayerCommandPreprocessEvent event) {
        if (!this.module.isActive()) return;
        Player player = event.getPlayer();
        SecurityConfig cfg = this.module.securityConfig();
        if (this.computeAndCacheBypass(player, cfg)) return;

        SecurityConfig.BlockResult result = cfg.evaluate(event.getMessage());
        if (!result.blocked()) return;

        event.setCancelled(true);
        this.sendDeniedFeedback(player, result, cfg);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAsyncTabComplete(@NotNull AsyncTabCompleteEvent event) {
        if (event.isCancelled() || !this.module.isActive()) return;
        if (!(event.getSender() instanceof Player player)) return;
        if (this.hasCachedBypass(player)) return;

        String buffer = event.getBuffer();
        if (!event.isCommand() && !buffer.stripLeading().startsWith("/")) return;

        SecurityConfig cfg = this.module.securityConfig();
        if (cfg.shouldCancelTabComplete(buffer)) {
            event.setCancelled(true);
            event.completions(List.of());
            return;
        }

        if (!SecurityConfig.hasArgumentContext(buffer) && (cfg.tabComplete().hideBlockedCommands() || cfg.blockNamespaces().enabled())) {
            List<AsyncTabCompleteEvent.Completion> current = event.completions();
            if (!current.isEmpty()) {
                List<AsyncTabCompleteEvent.Completion> filtered = new ArrayList<>(current.size());
                boolean modified = false;
                for (AsyncTabCompleteEvent.Completion completion : current) {
                    String candidate = stripLeadingSlash(completion.suggestion());
                    if (cfg.shouldHideRootCommand(candidate)) {
                        modified = true;
                    } else {
                        filtered.add(completion);
                    }
                }
                if (modified) {
                    event.completions(filtered);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTabComplete(@NotNull TabCompleteEvent event) {
        if (event.isCancelled() || !this.module.isActive()) return;
        if (!(event.getSender() instanceof Player player)) return;
        SecurityConfig cfg = this.module.securityConfig();
        if (this.computeAndCacheBypass(player, cfg)) return;

        String buffer = event.getBuffer();
        if (!event.isCommand() && !buffer.stripLeading().startsWith("/")) return;

        if (cfg.shouldCancelTabComplete(buffer)) {
            event.setCancelled(true);
            event.setCompletions(List.of());
            return;
        }

        if (!SecurityConfig.hasArgumentContext(buffer) && (cfg.tabComplete().hideBlockedCommands() || cfg.blockNamespaces().enabled())) {
            List<String> current = event.getCompletions();
            if (!current.isEmpty()) {
                List<String> filtered = new ArrayList<>(current.size());
                boolean modified = false;
                for (String suggestion : current) {
                    String candidate = stripLeadingSlash(suggestion);
                    if (cfg.shouldHideRootCommand(candidate)) {
                        modified = true;
                    } else {
                        filtered.add(suggestion);
                    }
                }
                if (modified) {
                    event.setCompletions(filtered);
                }
            }
        }
    }

    private void sendDeniedFeedback(
        @NotNull Player player,
        @NotNull SecurityConfig.BlockResult result,
        @NotNull SecurityConfig cfg
    ) {
        SecurityConfig.MessagesConfig messages = cfg.messages();
        TagResolver[] resolvers = new TagResolver[] {
            Placeholder.unparsed("command", result.commandToken()),
            Placeholder.unparsed("player", player.getName())
        };

        String perCommandMsg = cfg.resolvePerCommandMessage(result);
        if (perCommandMsg != null) {
            if (!messages.isDisabled(perCommandMsg) && !perCommandMsg.isEmpty()) {
                Component parsed = this.core.lang().parse(perCommandMsg, player, resolvers);
                player.sendMessage(parsed);
            }
        } else {
            String override = result.reason() == SecurityConfig.BlockReason.NAMESPACE
                ? messages.namespaceDenied()
                : messages.commandDenied();

            if (!override.isEmpty()) {
                if (!messages.isDisabled(override)) {
                    Component parsed = this.core.lang().parse(override, player, resolvers);
                    player.sendMessage(parsed);
                }
            } else {
                String langKey = result.reason() == SecurityConfig.BlockReason.NAMESPACE
                    ? "security.namespace-denied"
                    : "security.command-denied";
                this.core.lang().send(player, langKey, resolvers);
            }
        }

        this.playDeniedSound(player, messages.deniedSound());
    }

    private void playDeniedSound(@NotNull Player player, @NotNull String rawSound) {
        if (rawSound.isEmpty() || rawSound.equalsIgnoreCase("none") || rawSound.equalsIgnoreCase("off")) {
            return;
        }
        try {
            String keyStr = rawSound.trim().toLowerCase(Locale.ROOT);
            if (keyStr.indexOf('.') < 0 && keyStr.indexOf(':') < 0) {
                keyStr = keyStr.replace('_', '.');
            }
            if (keyStr.indexOf(':') < 0) {
                keyStr = "minecraft:" + keyStr;
            }
            Key key = Key.key(keyStr);
            player.playSound(Sound.sound(key, Sound.Source.MASTER, 0.8f, 1.0f));
        } catch (RuntimeException e) {
            this.core.getLogger().warning("Invalid security denied-sound key '" + rawSound + "': " + e.getMessage());
        }
    }

    @NotNull
    private static String stripLeadingSlash(@NotNull String suggestion) {
        if (suggestion.startsWith("/")) {
            return suggestion.substring(1).toLowerCase(Locale.ROOT);
        }
        return suggestion.toLowerCase(Locale.ROOT);
    }
}
