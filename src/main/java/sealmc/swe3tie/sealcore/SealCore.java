package sealmc.swe3tie.sealcore;

import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.command.CommandService;
import sealmc.swe3tie.sealcore.core.command.SealCommand;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.ConfigService;
import sealmc.swe3tie.sealcore.core.config.CoreSettings;
import sealmc.swe3tie.sealcore.core.cuboid.CuboidStore;
import sealmc.swe3tie.sealcore.core.cuboid.KothService;
import sealmc.swe3tie.sealcore.core.cuboid.SpawnProtectionListener;
import sealmc.swe3tie.sealcore.core.cuboid.TempBlockService;
import sealmc.swe3tie.sealcore.core.cuboid.SpawnEntityFreeze;
import sealmc.swe3tie.sealcore.core.hook.Hook;
import sealmc.swe3tie.sealcore.core.hook.HookManager;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.module.ModuleManager;
import sealmc.swe3tie.sealcore.core.scheduler.SealScheduler;
import sealmc.swe3tie.sealcore.core.storage.StorageService;
import sealmc.swe3tie.sealcore.core.teleport.WarmupService;
import sealmc.swe3tie.sealcore.core.ui.VirtualSignService;
import sealmc.swe3tie.sealcore.modules.auction.AuctionModule;
import sealmc.swe3tie.sealcore.modules.order.OrderModule;
import sealmc.swe3tie.sealcore.modules.combat.CombatModule;
import sealmc.swe3tie.sealcore.modules.discord.DiscordModule;
import sealmc.swe3tie.sealcore.modules.economy.EconomyModule;
import sealmc.swe3tie.sealcore.modules.home.HomeModule;
import sealmc.swe3tie.sealcore.modules.messages.MessagesModule;
import sealmc.swe3tie.sealcore.modules.misc.MiscModule;
import sealmc.swe3tie.sealcore.modules.rtp.RtpModule;
import sealmc.swe3tie.sealcore.modules.security.SecurityModule;
import sealmc.swe3tie.sealcore.modules.shards.ShardsModule;
import sealmc.swe3tie.sealcore.modules.spawner.SpawnerModule;
import sealmc.swe3tie.sealcore.modules.stats.StatsModule;
import sealmc.swe3tie.sealcore.modules.team.TeamModule;
import sealmc.swe3tie.sealcore.modules.teleport.TeleportModule;
import java.util.logging.Level;

/** SealCore: all-in-one Economy SMP plugin for Paper and Folia. */
public final class SealCore extends JavaPlugin {

    private final Object reloadLock = new Object();

    private ConfigService config;
    private LangService lang;
    private SealScheduler scheduler;
    private StorageService storage;
    private HookManager hooks;
    private CommandService commands;
    private CuboidStore cuboids;
    private SpawnEntityFreeze spawnFreeze;
    private TempBlockService tempBlocks;
    private KothService koth;
    private WarmupService warmup;
    private VirtualSignService virtualSign;
    private ModuleManager modules;

    @Override
    public void onEnable() {
        try {
            this.config = new ConfigService(this);
            this.config.load();

            this.scheduler = new SealScheduler(this);
            this.lang = new LangService(this);
            this.lang.load(this.config.settings());

            this.storage = new StorageService(this);
            this.storage.start(this.config.settings().storage());

            this.hooks = new HookManager(this);
            this.hooks.enable(this.config.settings());
            this.lang.setPlaceholderParser(this.hooks.placeholders()::parse);

            if (this.config.settings().economy().required() && !this.hooks.isAvailable(Hook.ECONOMY)) {
                throw new IllegalStateException("ExcellentEconomy is required (hooks.excellent-economy.required) but is not available");
            }

            this.cuboids = new CuboidStore(this.config.dataFolder().resolve("cuboids.yml"));
            this.cuboids.load();
            this.tempBlocks = new TempBlockService(this);
            this.tempBlocks.start();
            this.getServer().getPluginManager().registerEvents(new SpawnProtectionListener(this.cuboids, this.tempBlocks, this.lang), this);
            this.spawnFreeze = new SpawnEntityFreeze(this);
            this.spawnFreeze.start();
            this.koth = new KothService(this);
            this.koth.start();

            this.commands = new CommandService(this);
            this.commands.install();
            new SealCommand(this).register(this.commands);

            this.warmup = new WarmupService(this);
            this.warmup.install();

            this.virtualSign = new VirtualSignService(this);
            this.virtualSign.refresh();

            this.modules = new ModuleManager(this);
            this.modules.register(new EconomyModule(this));
            this.modules.register(new CombatModule(this));
            this.modules.register(new TeleportModule(this));
            this.modules.register(new RtpModule(this));
            this.modules.register(new HomeModule(this));
            this.modules.register(new TeamModule(this));
            this.modules.register(new AuctionModule(this));
            this.modules.register(new OrderModule(this));
            this.modules.register(new MessagesModule(this));
            this.modules.register(new MiscModule(this));
            this.modules.register(new ShardsModule(this));
            this.modules.register(new SpawnerModule(this));
            this.modules.register(new StatsModule(this));
            this.modules.register(new SecurityModule(this));
            this.modules.register(new DiscordModule(this));
            this.modules.freeze();
            this.modules.sync();
        } catch (Exception | LinkageError e) {
            this.getLogger().log(Level.SEVERE, "SealCore could not start: " + e.getMessage(), e);
            this.getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.getLogger().info("SealCore " + this.getPluginMeta().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        runShutdownStep("warmup", () -> {
            if (this.warmup != null) this.warmup.cancelAll();
        });
        runShutdownStep("virtualSign", () -> {
            if (this.virtualSign != null) this.virtualSign.shutdown();
        });
        runShutdownStep("modules", () -> {
            if (this.modules != null) this.modules.disableAll();
        });
        runShutdownStep("koth", () -> {
            if (this.koth != null) this.koth.stop();
        });
        runShutdownStep("tempBlocks", () -> {
            if (this.tempBlocks != null) this.tempBlocks.stop();
        });
        runShutdownStep("spawnFreeze", () -> {
            if (this.spawnFreeze != null) this.spawnFreeze.stop();
        });
        runShutdownStep("scheduler", () -> {
            if (this.scheduler != null) this.scheduler.cancelAll();
        });
        runShutdownStep("hooks", () -> {
            if (this.hooks != null) this.hooks.disable();
        });
        runShutdownStep("storage", () -> {
            if (this.storage != null) this.storage.close();
        });
    }

    private void runShutdownStep(@NotNull String step, @NotNull Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            this.getLogger().log(Level.WARNING, "Shutdown step '" + step + "' threw an error", t);
        }
    }

    /**
     * Re-reads config.yml and languages and applies module toggles. If config.yml or a language file
     * is invalid, the previous state stays active and the error is thrown to the caller.
     * Storage settings are restart-only.
     */
    public void reload() throws ConfigException {
        synchronized (this.reloadLock) {
            CoreSettings nextSettings = this.config.previewLoad();
            this.lang.load(nextSettings);
            this.cuboids.load();
            this.config.commit(nextSettings);
            if (this.koth != null) this.koth.onSettingsReloaded();
            this.hooks.enable(nextSettings);
            try {
                this.virtualSign.refresh();
            } catch (RuntimeException | LinkageError e) {
                this.getLogger().log(Level.WARNING, "Could not refresh VirtualSignService on reload", e);
            }
            this.modules.sync();
        }
    }

    @NotNull
    public ConfigService config() {
        return this.config;
    }

    @NotNull
    public CoreSettings settings() {
        return this.config.settings();
    }

    @NotNull
    public LangService lang() {
        return this.lang;
    }

    @NotNull
    public SealScheduler scheduler() {
        return this.scheduler;
    }

    @NotNull
    public StorageService storage() {
        return this.storage;
    }

    @NotNull
    public HookManager hooks() {
        return this.hooks;
    }

    @NotNull
    public CommandService commands() {
        return this.commands;
    }

    @NotNull
    public CuboidStore cuboids() {
        return this.cuboids;
    }

    @NotNull
    public KothService koth() {
        return this.koth;
    }

    @NotNull
    public WarmupService warmup() {
        return this.warmup;
    }

    @NotNull
    public VirtualSignService virtualSign() {
        return this.virtualSign;
    }

    @NotNull
    public ModuleManager modules() {
        return this.modules;
    }
}
