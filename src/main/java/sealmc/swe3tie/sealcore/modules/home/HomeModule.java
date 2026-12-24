package sealmc.swe3tie.sealcore.modules.home;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.module.SealModule;

import java.sql.SQLException;
import java.util.logging.Level;

/**
 * Rank-based personal homes ({@code /home}, {@code /sethome}, {@code /delhome}) with 6-row management
 * GUI, 3-row delete confirmation, PacketEvents virtual sign renaming (chat fallback), and core warmup.
 */
public final class HomeModule extends SealModule {

    private final YamlFile mainGuiFile = this.resolveFile("gui/home-main.yml");
    private final YamlFile deleteGuiFile = this.resolveFile("gui/home-delete.yml");
    private final HomeStore store = new HomeStore(this.core.storage());
    private final HomeRenameService renameService = new HomeRenameService(this);
    private final HomeService service = new HomeService(this);
    private final HomeCommand command = new HomeCommand(this);
    private volatile HomeConfig homeConfig = HomeConfig.load(null);
    private volatile HomeGuiConfig guiConfig = HomeGuiConfig.load(null);

    public HomeModule(@NotNull SealCore core) {
        super(core, "home");
    }

    @Override
    protected void onRegisterCommands() {
        this.homeConfig = HomeConfig.load(this.config());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        try {
            HomeStore.migrate(this.core.storage());
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to migrate home SQL table", e);
        }

        this.loadConfigs();

        this.listen(this.service);
        this.listen(this.renameService);
        this.listen(new HomeGui(this));
        this.listen(new HomeDeleteGui(this));
        this.registerPlaceholders(this::resolvePlaceholder);

        for (Player online : Bukkit.getOnlinePlayers()) {
            this.store.loadPlayer(online.getUniqueId()).exceptionally(err -> {
                this.core.getLogger().log(Level.WARNING, "Failed to load homes for " + online.getName(), err);
                return null;
            });
        }
    }

    @Override
    protected void onReload() throws ConfigException {
        this.loadConfigs();
    }

    @Override
    protected void onDisable() {
        this.core.warmup().cancelByOwner("home");
        HomeDeleteGui.closeAll(this.core);
        HomeGui.closeAll(this.core);
        this.renameService.clearAll();
        this.store.clearCache();
    }

    private void loadConfigs() throws ConfigException {
        this.homeConfig = HomeConfig.load(this.config());
        this.guiConfig = HomeGuiConfig.load(this.mainGuiFile.load(), this.deleteGuiFile.load());
    }

    @NotNull
    public HomeConfig homeConfig() {
        return this.homeConfig;
    }

    @NotNull
    public HomeGuiConfig guiConfig() {
        return this.guiConfig;
    }

    @NotNull
    public HomeStore store() {
        return this.store;
    }

    @NotNull
    public HomeRenameService renameService() {
        return this.renameService;
    }

    @NotNull
    public HomeService service() {
        return this.service;
    }

    @org.jetbrains.annotations.Nullable
    private String resolvePlaceholder(@org.jetbrains.annotations.Nullable org.bukkit.OfflinePlayer player,
                                      @NotNull String params) {
        if (player == null) return null;
        java.util.UUID id = player.getUniqueId();
        var homes = this.store.cachedHomes(id);
        int count = homes != null ? homes.size() : 0;
        Player online = player.getPlayer();
        int limit = online != null ? this.service.resolveLimit(online) : this.homeConfig.limits().defaultLimit();
        return switch (params.toLowerCase(java.util.Locale.ROOT)) {
            case "count" -> Integer.toString(count);
            case "limit" -> Integer.toString(limit);
            case "remaining" -> Integer.toString(Math.max(0, limit - count));
            default -> null;
        };
    }
}
