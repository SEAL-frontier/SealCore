package sealmc.swe3tie.sealcore.modules.teleport;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.modules.teleport.tpa.TpaSubmodule;
import sealmc.swe3tie.sealcore.modules.teleport.warp.WarpSubmodule;

/**
 * Teleport module hosting navigation submodules ({@code tpa}, {@code warp}).
 */
public final class TeleportModule extends SealModule {

    private final TpaSubmodule tpa;
    private final WarpSubmodule warp;

    public TeleportModule(@NotNull SealCore core) {
        super(core, "teleport");
        this.tpa = this.addSubmodule(new TpaSubmodule(this));
        this.warp = this.addSubmodule(new WarpSubmodule(this));
    }

    @Override
    protected void onRegisterCommands() {
        this.tpa.registerCommands();
        this.warp.registerCommands();
    }

    @Override
    protected void onEnable() {
        // Submodule lifecycle is driven by SealModule after onEnable().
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
