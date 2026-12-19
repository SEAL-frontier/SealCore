package sealmc.swe3tie.sealcore.modules.messages;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.Hook;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Resolves a player's display prefix and primary group via PlaceholderAPI, with a reflection-based
 * LuckPerms fallback when PlaceholderAPI is absent or the LuckPerms expansion is not installed.
 */
final class PlayerGroupResolver {

    private final SealCore core;

    PlayerGroupResolver(@NotNull SealCore core) {
        this.core = core;
    }

    @NotNull
    String resolvePrefix(@NotNull Player player, @NotNull MessagesConfig.ChatConfig chat) {
        String fromPapi = this.resolveViaPlaceholderApi(player, chat.prefixPlaceholder());
        if (fromPapi != null) {
            return fromPapi;
        }
        String fromLp = this.resolveLuckPermsPrefix(player.getUniqueId());
        return fromLp != null ? fromLp : "";
    }

    @NotNull
    String resolveGroup(@NotNull Player player, @NotNull MessagesConfig.ChatConfig chat) {
        String fromPapi = this.resolveViaPlaceholderApi(player, chat.groupPlaceholder());
        if (fromPapi != null && !fromPapi.isBlank()) {
            return fromPapi.trim();
        }
        String fromLp = this.resolveLuckPermsGroup(player.getUniqueId());
        return (fromLp != null && !fromLp.isBlank()) ? fromLp.trim() : chat.defaultGroup();
    }

    @Nullable
    private String resolveViaPlaceholderApi(@NotNull Player player, @NotNull String placeholder) {
        if (placeholder.isBlank() || !this.core.hooks().isAvailable(Hook.PLACEHOLDERAPI)) {
            return null;
        }
        String parsed = this.core.hooks().placeholders().parse(player, placeholder);
        if (parsed.equals(placeholder)) {
            return null;
        }
        return parsed;
    }

    @Nullable
    private String resolveLuckPermsPrefix(@NotNull UUID playerId) {
        try {
            Object user = this.loadLuckPermsUser(playerId);
            if (user == null) return null;
            Object cachedData = user.getClass().getMethod("getCachedData").invoke(user);
            Object metaData = cachedData.getClass().getMethod("getMetaData").invoke(cachedData);
            Object prefix = metaData.getClass().getMethod("getPrefix").invoke(metaData);
            return prefix instanceof String s ? s : null;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    @Nullable
    private String resolveLuckPermsGroup(@NotNull UUID playerId) {
        try {
            Object user = this.loadLuckPermsUser(playerId);
            if (user == null) return null;
            Object group = user.getClass().getMethod("getPrimaryGroup").invoke(user);
            return group instanceof String s ? s : null;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    @Nullable
    private Object loadLuckPermsUser(@NotNull UUID playerId) throws ReflectiveOperationException {
        Class<?> lpClass = Class.forName("net.luckperms.api.LuckPerms");
        RegisteredServiceProvider<?> registration = Bukkit.getServicesManager().getRegistration(lpClass);
        if (registration == null) return null;
        Object luckPerms = registration.getProvider();
        Object userManager = lpClass.getMethod("getUserManager").invoke(luckPerms);
        Method getUser = userManager.getClass().getMethod("getUser", UUID.class);
        return getUser.invoke(userManager, playerId);
    }
}
