package sealmc.swe3tie.sealcore.modules.teleport.rtp;

import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.module.SealSubmodule;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;
import sealmc.swe3tie.sealcore.modules.teleport.TeleportModule;

/**
 * Random teleport ({@code /rtp}) submodule under {@link TeleportModule}.
 */
public final class RtpSubmodule extends SealSubmodule<TeleportModule> {

    private final YamlFile guiFile;
    private final RtpCommand command;
    private final RtpService service;
    private volatile RtpConfig config = RtpConfig.load(null);
    private volatile RtpGuiConfig guiConfig = RtpGuiConfig.load(null);
    private RtpGui guiListener;
    private SealTask refillTask;

    public RtpSubmodule(@NotNull TeleportModule parent) {
        super(parent, "rtp");
        this.guiFile = parent.resolveModuleFile("gui/rtp-gui.yml");
        this.command = new RtpCommand(this);
        this.service = new RtpService(this);
    }

    public void registerCommands() {
        this.config = RtpConfig.load(this.settings());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        this.loadConfigs();
        this.guiListener = new RtpGui(this);
        this.parent.core().getServer().getPluginManager().registerEvents(this.guiListener, this.parent.core());
        this.startRefillTask();
    }

    @Override
    protected void onReload() throws ConfigException {
        this.loadConfigs();
        this.service.clearSpotCache();
        this.startRefillTask();
    }

    @Override
    protected void onDisable() {
        this.parent.warmup().cancelByOwner("rtp");
        RtpGui.closeAll(this.parent.core());
        if (this.refillTask != null) {
            this.refillTask.cancel();
            this.refillTask = null;
        }
        if (this.guiListener != null) {
            HandlerList.unregisterAll(this.guiListener);
            this.guiListener = null;
        }
        this.service.clearAll();
    }

    private void loadConfigs() throws ConfigException {
        this.config = RtpConfig.load(this.settings());
        this.guiConfig = RtpGuiConfig.load(this.guiFile.load());
    }

    private void startRefillTask() {
        if (this.refillTask != null) {
            this.refillTask.cancel();
            this.refillTask = null;
        }
        int cacheSize = this.config.cache().sizePerDimension();
        if (cacheSize <= 0) return;

        long interval = this.config.cache().refillIntervalTicks();
        this.refillTask = this.parent.core().scheduler().globalTimer(this.service::tickRefill, 1L, interval);
    }

    @NotNull
    public TeleportModule parent() {
        return this.parent;
    }

    @NotNull
    public RtpConfig config() {
        return this.config;
    }

    @NotNull
    public RtpGuiConfig guiConfig() {
        return this.guiConfig;
    }

    @NotNull
    public RtpService service() {
        return this.service;
    }
}
