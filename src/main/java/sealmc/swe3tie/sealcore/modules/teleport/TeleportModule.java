package sealmc.swe3tie.sealcore.modules.teleport;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.modules.teleport.rtp.RtpSubmodule;
import sealmc.swe3tie.sealcore.modules.teleport.tpa.TpaSubmodule;
import sealmc.swe3tie.sealcore.modules.teleport.warp.WarpSubmodule;

/**
 * Teleport module hosting shared warmup handling and teleportation submodules (e.g., {@code rtp}, {@code tpa}, {@code warp}).
 */
public final class TeleportModule extends SealModule {

    private final TeleportWarmupService warmup;
    private final RtpSubmodule rtp;
    private final TpaSubmodule tpa;
    private final WarpSubmodule warp;
    private volatile TeleportConfig teleportConfig = TeleportConfig.load(null);

    public TeleportModule(@NotNull SealCore core) {
        super(core, "teleport");
        this.warmup = new TeleportWarmupService(this);
        this.rtp = this.addSubmodule(new RtpSubmodule(this));
        this.tpa = this.addSubmodule(new TpaSubmodule(this));
        this.warp = this.addSubmodule(new WarpSubmodule(this));
    }

    @Override
    protected void onRegisterCommands() {
        this.rtp.registerCommands();
        this.tpa.registerCommands();
        this.warp.registerCommands();
    }

    @Override
    protected void onEnable() {
        this.teleportConfig = TeleportConfig.load(this.config());
        this.listen(this.warmup);
    }

    @Override
    protected void onReload() {
        this.teleportConfig = TeleportConfig.load(this.config());
    }

    @Override
    protected void onDisable() {
        this.warmup.cancelAll();
    }

    @NotNull
    public TeleportConfig teleportConfig() {
        return this.teleportConfig;
    }

    @NotNull
    public TeleportWarmupService warmup() {
        return this.warmup;
    }

    @NotNull
    public RtpSubmodule rtp() {
        return this.rtp;
    }

    @NotNull
    public TpaSubmodule tpa() {
        return this.tpa;
    }

    @NotNull
    public WarpSubmodule warp() {
        return this.warp;
    }

    @NotNull
    public YamlFile resolveModuleFile(@NotNull String relativePath) {
        return this.resolveFile(relativePath);
    }
}
