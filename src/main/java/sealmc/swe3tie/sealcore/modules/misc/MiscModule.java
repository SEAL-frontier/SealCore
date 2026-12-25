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
    private final YamlFile rankMainGuiFile = this.resolveFile("gui/rank-main.yml");
    private final YamlFile rankConfirmGuiFile = this.resolveFile("gui/rank-confirm.yml");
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
        this.listen(new SpawnAndKitListener(this));
        this.registerPlaceholders(this::resolvePlaceholder);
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
        this.rankGuiConfig = RankGuiConfig.load(this.rankMainGuiFile.load(), this.rankConfirmGuiFile.load());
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

    @org.jetbrains.annotations.Nullable
    private String resolvePlaceholder(@org.jetbrains.annotations.Nullable org.bukkit.OfflinePlayer player,
                                      @NotNull String params) {
        String key = params.toLowerCase(java.util.Locale.ROOT);
        if (key.equals("discord")) {
            return this.miscConfig.discord().url();
        }
        if (player == null) return null;
        org.bukkit.entity.Player online = player.getPlayer();
        if (online == null) return null;
        var head = this.rankGuiConfig.main().head();
        return switch (key) {
            case "rank" -> head.resolveRankId(online::hasPermission);
            case "rank_display" -> head.resolveRankLabel(online::hasPermission);
            default -> null;
        };
    }
}
