package sealmc.swe3tie.sealcore.modules.rtp;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;

/**
 * Random teleport ({@code /rtp}) module with live world border checks, dimension safety,
 * background spot caching, and a 3-row selection GUI.
 */
public final class RtpModule extends SealModule {

    private final YamlFile guiFile = this.resolveFile("gui/rtp-gui.yml");
    private final RtpCommand command = new RtpCommand(this);
    private final RtpService service = new RtpService(this);
    private volatile RtpConfig rtpConfig = RtpConfig.load(null);
    private volatile RtpGuiConfig guiConfig = RtpGuiConfig.load(null);
    private SealTask refillTask;

    public RtpModule(@NotNull SealCore core) {
        super(core, "rtp");
    }

    @Override
    protected void onRegisterCommands() {
        this.rtpConfig = RtpConfig.load(this.config());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        this.loadConfigs();
        this.listen(new RtpGui(this));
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
        this.core.warmup().cancelByOwner("rtp");
        RtpGui.closeAll(this.core);
        if (this.refillTask != null) {
            this.refillTask.cancel();
            this.refillTask = null;
        }
        this.service.clearAll();
    }

    private void loadConfigs() throws ConfigException {
        this.rtpConfig = RtpConfig.load(this.config());
        this.guiConfig = RtpGuiConfig.load(this.guiFile.load());
    }

    private void startRefillTask() {
        if (this.refillTask != null) {
            this.refillTask.cancel();
            this.untrack(this.refillTask);
            this.refillTask = null;
        }
        int cacheSize = this.rtpConfig.cache().sizePerDimension();
        if (cacheSize <= 0) return;

        long interval = this.rtpConfig.cache().refillIntervalTicks();
        this.refillTask = this.core.scheduler().globalTimer(this.service::tickRefill, 1L, interval);
        this.track(this.refillTask);
    }

    @NotNull
    public RtpConfig rtpConfig() {
        return this.rtpConfig;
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
