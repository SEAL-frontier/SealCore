package sealmc.swe3tie.sealcore.modules.team;

import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.module.SealModule;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.TeamHomeConfig;

import java.sql.SQLException;
import java.util.UUID;

/**
 * Player teams module with SQL storage, 6-row management GUI, per-member permissions,
 * PvP toggle, Team Home warmup teleportation, and shared {@code /home} integration.
 */
public final class TeamModule extends SealModule {

    private final YamlFile mainGuiFile = this.resolveFile("gui/team-main.yml");
    private final YamlFile editMemberGuiFile = this.resolveFile("gui/team-edit-member.yml");
    private final YamlFile confirmGuiFile = this.resolveFile("gui/team-confirm.yml");
    private final TeamStore store = new TeamStore(this.core.storage(), this.core.getLogger());
    private final TeamSearchService searchService = new TeamSearchService(this);
    private final TeamChatService chatService = new TeamChatService(this);
    private final TeamService service = new TeamService(this, this.chatService);
    private final TeamCommand command = new TeamCommand(this);
    private volatile TeamConfig teamConfig = TeamConfig.load(null);
    private volatile TeamGuiConfig guiConfig = TeamGuiConfig.load(null);

    public TeamModule(@NotNull SealCore core) {
        super(core, "team");
    }

    @Override
    protected void onRegisterCommands() {
        this.teamConfig = TeamConfig.load(this.config());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        try {
            TeamStore.migrate(this.core.storage());
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to migrate team SQL tables", e);
        }
        this.store.loadAllSync();
        this.loadConfigs();

        this.listen(this.service);
        this.listen(this.chatService);
        this.listen(this.searchService);
        this.listen(new TeamPvpListener(this));
        this.listen(new TeamGui(this));
        this.listen(new TeamEditMemberGui(this));
        this.listen(new TeamConfirmGui(this));

        this.registerPlaceholders(this::resolvePlaceholder);
    }

    @Override
    protected void onReload() throws ConfigException {
        this.loadConfigs();
    }

    @Override
    protected void onDisable() {
        this.core.warmup().cancelByOwner("team");
        TeamConfirmGui.closeAll(this.core);
        TeamEditMemberGui.closeAll(this.core);
        TeamGui.closeAll(this.core);
        TeamGui.clearAllViewStates();
        this.searchService.clearAll();
        this.service.clearAllRuntimeState();
        this.store.flushSync(5L);
        this.store.clearCache();
    }

    private void loadConfigs() throws ConfigException {
        this.teamConfig = TeamConfig.load(this.config());
        this.guiConfig = TeamGuiConfig.load(
            this.mainGuiFile.load(),
            this.editMemberGuiFile.load(),
            this.confirmGuiFile.load()
        );
    }

    public boolean hasTeam(@NotNull UUID playerId) {
        return this.isActive() && this.store.teamOf(playerId) != null;
    }

    public boolean isTeamChatEnabled(@NotNull UUID playerId) {
        return this.isActive() && this.service.isTeamChatEnabled(playerId);
    }

    public enum TeamHomeState {
        NO_TEAM,
        UNSET_OWNER,
        UNSET_NO_PERMISSION,
        SET_OWNER,
        SET_NO_PERMISSION
    }

    @NotNull
    public TeamHomeState teamHomeState(@NotNull Player viewer) {
        TeamRecord team = this.store.teamOf(viewer.getUniqueId());
        if (team == null) return TeamHomeState.NO_TEAM;
        boolean isOwner = team.isOwner(viewer.getUniqueId());
        if (team.home() == null) {
            return isOwner ? TeamHomeState.UNSET_OWNER : TeamHomeState.UNSET_NO_PERMISSION;
        }
        return isOwner ? TeamHomeState.SET_OWNER : TeamHomeState.SET_NO_PERMISSION;
    }

    /**
     * Builds the Team Home banner matching the 4 states used by both {@link TeamGui} Slot 53 and {@code /home} Slot 20.
     * Returns {@code null} if {@code viewer} is not currently in a team.
     */
    @Nullable
    public ItemStack createTeamHomeBanner(@NotNull Player viewer, boolean includeRightClickDeleteHint) {
        TeamRecord team = this.store.teamOf(viewer.getUniqueId());
        if (team == null) return null;
        return this.createTeamHomeBanner(viewer, team, includeRightClickDeleteHint);
    }

    @NotNull
    public ItemStack createTeamHomeBanner(@NotNull Player viewer, @NotNull TeamRecord team, boolean includeRightClickDeleteHint) {
        TeamHomeConfig cfg = this.guiConfig.main().teamHome();
        LangService lang = this.core.lang();
        boolean isOwner = team.isOwner(viewer.getUniqueId());

        if (team.home() == null) {
            return isOwner
                ? cfg.unsetOwner().createItem(viewer, lang)
                : cfg.unsetNoPermission().createItem(viewer, lang);
        }
        if (team.hasPermission(viewer.getUniqueId(), TeamPermission.USE_HOME)) {
            return (isOwner && includeRightClickDeleteHint)
                ? cfg.setPermitted().createItemWithExtraLore(viewer, lang, cfg.ownerExtraLore())
                : cfg.setPermitted().createItem(viewer, lang);
        }
        return cfg.setNoPermission().createItem(viewer, lang);
    }

    /**
     * Handles clicks on the Team Home banner in {@link TeamGui} Slot 53 or {@code /home} Slot 20.
     * Right-clicking never immediately overwrites an existing Team Home; in {@link TeamGui} it opens
     * {@link TeamConfirmGui} to confirm deletion.
     */
    public void handleTeamHomeBannerClick(
        @NotNull Player viewer,
        boolean rightClick,
        boolean allowRightClickDelete,
        @NotNull Runnable onUpdatedInPlace
    ) {
        TeamRecord team = this.store.teamOf(viewer.getUniqueId());
        if (team == null) {
            this.service.sendError(viewer, "team.not-in-team");
            return;
        }
        boolean isOwner = team.isOwner(viewer.getUniqueId());

        if (team.home() == null) {
            if (!isOwner) {
                this.service.sendError(viewer, "team.home-owner-only");
                return;
            }
            if (this.service.setTeamHome(viewer)) {
                onUpdatedInPlace.run();
            }
            return;
        }

        if (rightClick && allowRightClickDelete && isOwner) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            TeamConfirmGui.openDeleteHome(viewer, TeamConfirmGui.ReturnTarget.TEAM_MAIN, this);
            return;
        }

        if (!team.hasPermission(viewer.getUniqueId(), TeamPermission.USE_HOME)) {
            this.service.sendError(viewer, "team.no-permission");
            return;
        }

        viewer.closeInventory();
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
        this.service.teleportTeamHome(viewer);
    }

    /**
     * Handles clicks on the Team Home dye under Slot 20 in {@code /home} (Slot 29).
     */
    public void handleTeamHomeDeleteClick(@NotNull Player viewer, @NotNull Runnable onUpdatedInPlace) {
        TeamRecord team = this.store.teamOf(viewer.getUniqueId());
        if (team == null) {
            this.service.sendError(viewer, "team.not-in-team");
            return;
        }
        if (!team.isOwner(viewer.getUniqueId())) {
            this.service.sendError(viewer, "team.home-owner-only");
            return;
        }
        if (team.home() == null) {
            if (this.service.setTeamHome(viewer)) {
                onUpdatedInPlace.run();
            }
            return;
        }
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
        TeamConfirmGui.openDeleteHome(viewer, TeamConfirmGui.ReturnTarget.HOME_MAIN, this);
    }

    public void teleportToTeamHome(@NotNull Player player) {
        this.service.teleportTeamHome(player);
    }

    @Nullable
    private String resolvePlaceholder(@Nullable OfflinePlayer player, @NotNull String params) {
        if (player == null) return "";
        TeamRecord team = this.store.teamOf(player.getUniqueId());
        return switch (params) {
            case "name" -> team != null ? team.name() : "";
            case "role" -> {
                if (team == null) yield "";
                yield team.isOwner(player.getUniqueId()) ? "owner" : "member";
            }
            case "members" -> team != null ? String.valueOf(team.memberCount()) : "0";
            case "online" -> {
                if (team == null) yield "0";
                long count = team.members().keySet().stream().filter(this.service::isOnline).count();
                yield String.valueOf(count);
            }
            case "pvp" -> team != null ? String.valueOf(team.pvpEnabled()) : "false";
            case "chat" -> String.valueOf(this.isTeamChatEnabled(player.getUniqueId()));
            default -> null;
        };
    }

    @NotNull
    public TeamConfig teamConfig() {
        return this.teamConfig;
    }

    @NotNull
    public TeamGuiConfig guiConfig() {
        return this.guiConfig;
    }

    @NotNull
    public TeamStore store() {
        return this.store;
    }

    @NotNull
    public TeamSearchService searchService() {
        return this.searchService;
    }

    @NotNull
    public TeamService service() {
        return this.service;
    }
}
