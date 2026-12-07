package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.module.SealSubmodule;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;
import sealmc.swe3tie.sealcore.modules.teleport.TeleportModule;

/**
 * Player-to-player teleport request ({@code /tpa}, {@code /tpahere}, {@code /tpaccept}, {@code /tpcancel})
 * submodule under {@link TeleportModule}.
 */
public final class TpaSubmodule extends SealSubmodule<TeleportModule> {

    private final YamlFile guiFile;
    private final TpaCommand command;
    private final TpaService service;
    private volatile TpaConfig config = TpaConfig.load(null);
    private volatile TpaGuiConfig guiConfig = TpaGuiConfig.load(null);
    private TpaGui guiListener;
    private SealTask maintenanceTask;

    public TpaSubmodule(@NotNull TeleportModule parent) {
        super(parent, "tpa");
        this.guiFile = parent.resolveModuleFile("gui/tpa-gui.yml");
        this.command = new TpaCommand(this);
        this.service = new TpaService(this);
    }

    public void registerCommands() {
        this.config = TpaConfig.load(this.settings());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        this.loadConfigs();
        this.guiListener = new TpaGui(this);
        this.parent.core().getServer().getPluginManager().registerEvents(this.guiListener, this.parent.core());
        this.maintenanceTask = this.parent.core().scheduler().globalTimer(this.service::tickMaintenance, 20L, 20L);
    }

    @Override
    protected void onReload() throws ConfigException {
        this.loadConfigs();
    }

    @Override
    protected void onDisable() {
        this.parent.core().warmup().cancelByOwner("tpa");
        TpaGui.closeAll(this.parent.core());
        if (this.maintenanceTask != null) {
            this.maintenanceTask.cancel();
            this.maintenanceTask = null;
        }
        if (this.guiListener != null) {
            HandlerList.unregisterAll(this.guiListener);
            this.guiListener = null;
        }
        this.service.clearAll();
    }

    private void loadConfigs() throws ConfigException {
        this.config = TpaConfig.load(this.settings());
        this.guiConfig = TpaGuiConfig.load(this.guiFile.load());
    }

    @NotNull
    public TeleportModule parent() {
        return this.parent;
    }

    @NotNull
    public TpaConfig config() {
        return this.config;
    }

    @NotNull
    public TpaGuiConfig guiConfig() {
        return this.guiConfig;
    }

    @NotNull
    public TpaService service() {
        return this.service;
    }
}
