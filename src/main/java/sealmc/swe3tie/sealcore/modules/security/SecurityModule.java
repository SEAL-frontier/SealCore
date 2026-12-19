package sealmc.swe3tie.sealcore.modules.security;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.module.SealModule;

import java.util.Collection;
import java.util.List;

/**
 * Security module: blocks unnecessary commands, plugin command namespaces ({@code plugin:cmd}),
 * and tab completion for non-bypass players with configurable denied messages.
 */
public final class SecurityModule extends SealModule {

    private volatile SecurityConfig securityConfig = SecurityConfig.load(null);
    private volatile SecurityListener listener;

    public SecurityModule(@NotNull SealCore core) {
        super(core, "security");
    }

    @Override
    protected @NotNull Collection<String> freeSections() {
        return List.of("messages.per-command");
    }

    @Override
    protected void onEnable() {
        this.securityConfig = SecurityConfig.load(this.config());
        SecurityListener created = new SecurityListener(this);
        this.listener = created;
        this.listen(created);

        // Ensure online players receive the filtered command tree after enable finishes.
        if (!Bukkit.getOnlinePlayers().isEmpty()) {
            this.core.scheduler().global(this.core.commands()::refreshOnlinePlayers);
        }
    }

    @Override
    protected void onReload() {
        this.securityConfig = SecurityConfig.load(this.config());
        SecurityListener activeListener = this.listener;
        if (activeListener != null) {
            activeListener.clearCache();
        }
        this.core.commands().refreshOnlinePlayers();
    }

    @Override
    protected void onDisable() {
        SecurityListener activeListener = this.listener;
        if (activeListener != null) {
            activeListener.clearCache();
            this.listener = null;
        }
        if (this.core.isEnabled() && !Bukkit.getOnlinePlayers().isEmpty()) {
            this.core.commands().refreshOnlinePlayers();
        }
    }

    @NotNull
    public SecurityConfig securityConfig() {
        return this.securityConfig;
    }

    /** Refreshes command tab-completion for a single online player. */
    public void refreshPlayer(@NotNull Player player) {
        this.core.scheduler().entity(player, () -> {
            if (player.isOnline()) {
                player.updateCommands();
            }
        });
    }
}
