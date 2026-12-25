package sealmc.swe3tie.sealcore.core.module;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;

import java.util.logging.Level;

/**
 * A feature inside a module with its own config at {@code modules/<parent>/submodules/<id>.yml},
 * toggled by root {@code enabled}.
 * Resources must be registered through the parent module so they are released with it.
 */
public abstract class SealSubmodule<P extends SealModule> {

    protected final P parent;
    private final String id;
    private final YamlFile configFile;
    private volatile YamlConfiguration config;
    private volatile boolean enabled;

    protected SealSubmodule(@NotNull P parent, @NotNull String id) {
        this.parent = parent;
        this.id = id;
        this.configFile = parent.resolveFile("submodules/" + id + ".yml");
    }

    @NotNull
    public final String id() {
        return this.id;
    }

    public final boolean isEnabled() {
        return this.enabled;
    }

    protected final void reloadSettings() throws ConfigException {
        this.config = this.configFile.load();
    }

    /** Root configuration loaded from {@code modules/<parent>/submodules/<id>.yml} (never null). */
    @NotNull
    protected final ConfigurationSection settings() {
        YamlConfiguration current = this.config;
        if (current == null) {
            try {
                current = this.configFile.load();
            } catch (ConfigException e) {
                this.parent.core.getLogger().log(Level.WARNING,
                    "Failed to load submodule config " + this.parent.id() + "/submodules/" + this.id + ".yml", e);
                current = new YamlConfiguration();
            }
            this.config = current;
        }
        return current;
    }

    protected abstract void onEnable() throws Exception;

    protected void onDisable() {
    }

    protected void onReload() throws Exception {
    }

    final void enableIfConfigured() {
        try {
            this.reloadSettings();
        } catch (ConfigException e) {
            this.parent.core.getLogger().log(Level.SEVERE,
                "Submodule " + this.parent.id() + "/" + this.id + " config failed to load", e);
            return;
        }
        if (!this.settings().getBoolean("enabled", true)) return;
        try {
            this.onEnable();
            this.enabled = true;
        } catch (Exception e) {
            this.parent.core.getLogger().log(Level.SEVERE,
                "Submodule " + this.parent.id() + "/" + this.id + " failed to enable", e);
        }
    }

    final void reload() throws Exception {
        this.reloadSettings();
        boolean wanted = this.settings().getBoolean("enabled", true);
        if (this.enabled && !wanted) {
            this.disable();
        } else if (!this.enabled && wanted) {
            this.enableIfConfigured();
        } else if (this.enabled) {
            this.onReload();
        }
    }

    final void disable() {
        if (!this.enabled) return;
        this.enabled = false;
        try {
            this.onDisable();
        } catch (RuntimeException e) {
            this.parent.core.getLogger().log(Level.WARNING,
                "Submodule " + this.parent.id() + "/" + this.id + " threw while disabling", e);
        }
    }
}
