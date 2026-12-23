package sealmc.swe3tie.sealcore.modules.shards;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.modules.shards.mythic.MythicTools;
import sealmc.swe3tie.sealcore.modules.shards.mythic.ToolInventories;
import sealmc.swe3tie.sealcore.modules.shards.mythic.ToolListener;

import java.util.Collection;
import java.util.List;

/** Shard rewards and mythic tools. Kill earning remains owned by combat, spending by economy. */
public final class ShardsModule extends SealModule {
    private volatile ShardsConfig settings;
    private AfkService afk;
    private PassiveShardService passive;
    private volatile MythicTools tools;

    public ShardsModule(@NotNull SealCore core) {
        super(core, "shards");
    }

    public MythicTools mythicTools() {
        return tools;
    }

    private void checkCurrency(ShardsConfig settings) {
        var currency = core.hooks().currency();
        if (currency == null || !currency.exists(settings.currency())) {
            core.getLogger().warning("Shard rewards unavailable: missing currency " + settings.currency());
        }
    }

    @Override
    protected Collection<String> freeSections() {
        return List.of();
    }

    private ShardsConfig readSettings() throws ConfigException {
        // Read rank ownership config without requiring the misc GUI module to be enabled.
        return ShardsConfig.from(config(), this.core.config().moduleFile("misc", List.of("rank.packages")).load());
    }

    @Override
    protected void onEnable() throws ConfigException {
        this.settings = readSettings();
        checkCurrency(settings);
        tools = new MythicTools(this);
        var inventories = new ToolInventories(tools);
        listen(inventories);
        listen(new ToolListener(tools));
        track(core.scheduler().globalTimer(inventories::tick, 1L, 20L));
        if (this.afk == null) this.afk = new AfkService(this);
        listen(this.afk);
        track(this.core.scheduler().globalTimer(this.afk::tickOnlinePlayers, 1L, 20L));
        if (this.passive == null) this.passive = new PassiveShardService(this);
        listen(this.passive);
        track(this.core.scheduler().globalTimer(this.passive::tickOnlinePlayers, 1L, 20L));
    }

    @Override
    protected void onReload() throws ConfigException {
        ShardsConfig next = readSettings();
        checkCurrency(next);
        this.settings = next;
        if (this.afk != null) this.afk.clear();
        if (this.passive != null) this.passive.clear();
    }

    @Override
    protected void onDisable() {
        tools = null;
        if (this.afk != null) this.afk.clear();
        if (this.passive != null) this.passive.clear();
    }

    ShardsConfig shardSettings() {
        return this.settings;
    }
}
