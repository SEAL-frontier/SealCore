package sealmc.swe3tie.sealcore.modules.discord;

import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.module.SealModule;

import java.sql.SQLException;
import java.util.Locale;

/**
 * Discord account linking module providing {@code /link}, {@code /unlink},
 * admin/bot confirmation {@code /link confirm <code> <discord_id> [tag]}, and placeholders.
 */
public final class DiscordModule extends SealModule {

    private final DiscordLinkStore store = new DiscordLinkStore(this.core.storage());
    private final DiscordLinkService linkService = new DiscordLinkService();
    private final DiscordCommand command = new DiscordCommand(this);
    private volatile DiscordConfig discordConfig = DiscordConfig.load(null);

    public DiscordModule(@NotNull SealCore core) {
        super(core, "discord");
    }

    @Override
    protected void onRegisterCommands() {
        this.discordConfig = DiscordConfig.load(this.config());
        this.command.register();
    }

    @Override
    protected void onEnable() throws ConfigException {
        try {
            DiscordLinkStore.migrate(this.core.storage());
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to migrate discord SQL tables", e);
        }
        this.store.loadAllSync();
        this.discordConfig = DiscordConfig.load(this.config());
        this.registerPlaceholders(this::resolvePlaceholder);
    }

    @Override
    protected void onReload() throws ConfigException {
        this.discordConfig = DiscordConfig.load(this.config());
    }

    @Override
    protected void onDisable() {
        this.linkService.clearAll();
        this.store.clearCache();
    }

    @NotNull
    public DiscordConfig discordConfig() {
        return this.discordConfig;
    }

    @NotNull
    public DiscordLinkStore store() {
        return this.store;
    }

    @NotNull
    public DiscordLinkService linkService() {
        return this.linkService;
    }

    @Nullable
    private String resolvePlaceholder(@Nullable OfflinePlayer player, @NotNull String params) {
        String key = params.toLowerCase(Locale.ROOT);
        if (key.equals("count")) {
            return Integer.toString(this.store.count());
        }
        if (player == null) return null;
        DiscordLinkStore.LinkRecord record = this.store.findByUuid(player.getUniqueId());
        return switch (key) {
            case "linked" -> Boolean.toString(record != null);
            case "id" -> record != null ? record.discordId() : "";
            case "tag" -> record != null ? record.discordTag() : "";
            default -> null;
        };
    }
}
