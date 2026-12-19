package sealmc.swe3tie.sealcore.modules.misc;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.module.SealModule;

/**
 * Miscellaneous server utilities module providing {@code /discord}, {@code /huongdan} ({@code /guide}),
 * and {@code /rank}.
 */
public final class MiscModule extends SealModule {

    private final YamlFile guideGuiFile = this.resolveFile("gui/guide-gui.yml");
    private final YamlFile rankGuiFile = this.resolveFile("gui/rank-gui.yml");
    private final RankService rankService = new RankService(this);
    private final MiscCommand command = new MiscCommand(this);

    private volatile MiscConfig miscConfig = MiscConfig.load(null);
    private volatile GuideGuiConfig guideGuiConfig = GuideGuiConfig.load(null);
    private volatile RankGuiConfig rankGuiConfig = RankGuiConfig.load(null);

    public MiscModule(@NotNull SealCore core) {
        super(core, "misc");
    }

    @Override
    protected @NotNull java.util.Collection<String> freeSections() {
        return java.util.List.of("rank.packages");
    }

    @Override
    protected void onRegisterCommands() {
        this.miscConfig = MiscConfig.load(this.config());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        this.loadConfigs();
        this.listen(new GuideListener(this));
        this.listen(new RankListener(this));
    }

    @Override
    protected void onReload() throws ConfigException {
        this.loadConfigs();
    }

    @Override
    protected void onDisable() {
        GuideGui.closeAll(this.core);
        RankGui.closeAll(this.core);
        RankBuyConfirmGui.closeAll(this.core);
        this.rankService.clearAll();
    }

    private void loadConfigs() throws ConfigException {
        this.miscConfig = MiscConfig.load(this.config());
        this.guideGuiConfig = GuideGuiConfig.load(this.guideGuiFile.load());
        this.rankGuiConfig = RankGuiConfig.load(this.rankGuiFile.load());
    }

    @NotNull
    public MiscConfig miscConfig() {
        return this.miscConfig;
    }

    @NotNull
    public GuideGuiConfig guideGuiConfig() {
        return this.guideGuiConfig;
    }

    @NotNull
    public RankGuiConfig rankGuiConfig() {
        return this.rankGuiConfig;
    }

    @NotNull
    public RankService rankService() {
        return this.rankService;
    }
}
