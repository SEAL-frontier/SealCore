package sealmc.swe3tie.sealcore.modules.spawner;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;

import java.sql.SQLException;

/**
 * Stackable virtual spawner module with take-only 6-row storage GUIs, Silk Touch stacking/breaking,
 * disabled natural spawners, KingdomsX claim protection soft-hook, and {@code /sell} integration.
 */
public final class SpawnerModule extends SealModule {

    private final YamlFile mainGuiFile = this.resolveFile("gui/main.yml");
    private final SpawnerStore store = new SpawnerStore(this.core.storage(), this.core.getLogger());
    private final KingdomsHook kingdoms = new KingdomsHook(this.core.getLogger());
    private final SpawnerService service = new SpawnerService(this);
    private volatile SpawnerConfig spawnerConfig = SpawnerConfig.load(null);
    private volatile SpawnerGuiConfig guiConfig = SpawnerGuiConfig.load(null);
    private SealTask productionTask;

    public SpawnerModule(@NotNull SealCore core) {
        super(core, "spawner");
    }

    @Override
    protected void onEnable() throws ConfigException {
        try {
            SpawnerStore.migrate(this.core.storage());
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to migrate spawner SQL tables", e);
        }
        this.store.loadAllSync();
        this.loadConfigs();

        this.listen(new SpawnerListener(this));
        this.scheduleProductionTask();
    }

    @Override
    protected void onReload() throws ConfigException {
        this.loadConfigs();
        this.scheduleProductionTask();
    }

    @Override
    protected void onDisable() {
        SpawnerGui.closeAll(this);
        this.productionTask = null;
        this.store.flushAllSync(5L);
        this.store.clearCache();
    }

    private void loadConfigs() throws ConfigException {
        this.spawnerConfig = SpawnerConfig.load(this.config());
        this.guiConfig = SpawnerGuiConfig.load(this.mainGuiFile.load());
    }

    private void scheduleProductionTask() {
        if (this.productionTask != null) {
            this.productionTask.cancel();
            this.untrack(this.productionTask);
            this.productionTask = null;
        }
        long periodTicks = Math.max(20L, this.spawnerConfig.cycleSeconds() * 20L);
        SealTask task = this.core.scheduler().globalTimer(this.service::tickProduction, periodTicks, periodTicks);
        this.productionTask = task;
        this.track(task);
    }

    @NotNull
    public SpawnerStore store() {
        return this.store;
    }

    @NotNull
    public KingdomsHook kingdoms() {
        return this.kingdoms;
    }

    @NotNull
    public SpawnerService service() {
        return this.service;
    }

    @NotNull
    public SpawnerConfig spawnerConfig() {
        return this.spawnerConfig;
    }

    @NotNull
    public SpawnerGuiConfig guiConfig() {
        return this.guiConfig;
    }
}
