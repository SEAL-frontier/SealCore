package sealmc.swe3tie.sealcore.modules.teleport.warp;

import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.module.SealSubmodule;
import sealmc.swe3tie.sealcore.modules.teleport.TeleportModule;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Server warp ({@code /warp}, {@code /sealcore warp set|remove}, and {@code /<alias>})
 * submodule under {@link TeleportModule}.
 */
public final class WarpSubmodule extends SealSubmodule<TeleportModule> {

    private final Path warpsPath;
    private final WarpStore store = new WarpStore();
    private final WarpCommand command;
    private final WarpService service;
    private volatile WarpConfig config = WarpConfig.load(null);
    private boolean listenerRegistered;

    public WarpSubmodule(@NotNull TeleportModule parent) {
        super(parent, "warp");
        this.warpsPath = parent.core().getDataFolder().toPath().resolve("modules/teleport/warps.yml");
        this.command = new WarpCommand(this);
        this.service = new WarpService(this);
    }

    public void registerCommands() {
        this.config = WarpConfig.load(this.settings());
        this.store.loadFile(this.warpsPath);
        this.command.register();
    }

    @Override
    protected void onEnable() {
        this.loadConfigs();
        this.parent.core().getServer().getPluginManager().registerEvents(this.command, this.parent.core());
        this.listenerRegistered = true;
    }

    @Override
    protected void onReload() {
        this.loadConfigs();
        for (String alias : this.store.aliases()) {
            this.command.registerDynamicAlias(alias);
        }
    }

    @Override
    protected void onDisable() {
        this.parent.core().warmup().cancelByOwner("warp");
        this.command.unregisterAllDynamicAliases();
        if (this.listenerRegistered) {
            HandlerList.unregisterAll(this.command);
            this.listenerRegistered = false;
        }
    }

    private void loadConfigs() {
        this.config = WarpConfig.load(this.settings());
        this.store.loadFile(this.warpsPath);
    }

    public void saveWarps() throws IOException {
        this.store.saveFile(this.warpsPath);
    }

    @NotNull
    public TeleportModule parent() {
        return this.parent;
    }

    @NotNull
    public WarpConfig config() {
        return this.config;
    }

    @NotNull
    public WarpStore store() {
        return this.store;
    }

    @NotNull
    WarpCommand command() {
        return this.command;
    }

    @NotNull
    public WarpService service() {
        return this.service;
    }
}
