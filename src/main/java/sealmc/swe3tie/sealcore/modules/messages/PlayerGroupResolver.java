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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Resolves and caches a player's display prefix and primary group on entity/join threads via
 * PlaceholderAPI (with a cached LuckPerms reflection fallback), so {@code AsyncChatEvent} never
 * invokes PlaceholderAPI or reflection lookup off the owning thread.
 */
final class PlayerGroupResolver {

    record MetaSnapshot(@NotNull String prefix, @NotNull String group) {
    }

    private static volatile boolean lpResolved;
    private static volatile Class<?> lpClass;
    private static volatile Method lpGetUserManager;
    private static volatile Method umGetUser;
    private static volatile Method userGetCachedData;
    private static volatile Method userGetPrimaryGroup;
    private static volatile Method cachedGetMetaData;
    private static volatile Method metaGetPrefix;

    private final SealCore core;
    private final ConcurrentMap<UUID, MetaSnapshot> cache = new ConcurrentHashMap<>();

    PlayerGroupResolver(@NotNull SealCore core) {
        this.core = core;
    }

    @NotNull
    MetaSnapshot refresh(@NotNull Player player, @NotNull MessagesConfig.ChatConfig chat) {
        String prefix = this.resolvePrefixLive(player, chat);
        String group = this.resolveGroupLive(player, chat);
        MetaSnapshot snap = new MetaSnapshot(prefix, group);
        this.cache.put(player.getUniqueId(), snap);
        return snap;
    }

    @NotNull
    MetaSnapshot snapshot(@NotNull UUID playerId, @NotNull MessagesConfig.ChatConfig chat) {
        MetaSnapshot cached = this.cache.get(playerId);
        if (cached != null) {
            return cached;
        }
        String lpPrefix = this.resolveLuckPermsPrefix(playerId);
        String lpGroup = this.resolveLuckPermsGroup(playerId);
        return new MetaSnapshot(
            lpPrefix != null ? lpPrefix : "",
            lpGroup != null && !lpGroup.isBlank() ? lpGroup.trim() : chat.defaultGroup()
        );
    }

    void evict(@NotNull UUID playerId) {
        this.cache.remove(playerId);
    }

    void clear() {
        this.cache.clear();
    }

    @NotNull
    private String resolvePrefixLive(@NotNull Player player, @NotNull MessagesConfig.ChatConfig chat) {
        String fromPapi = this.resolveViaPlaceholderApi(player, chat.prefixPlaceholder());
        if (fromPapi != null) {
            return fromPapi;
        }
        String fromLp = this.resolveLuckPermsPrefix(player.getUniqueId());
        return fromLp != null ? fromLp : "";
    }

    @NotNull
    private String resolveGroupLive(@NotNull Player player, @NotNull MessagesConfig.ChatConfig chat) {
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
            Method getCached = userGetCachedData;
            if (getCached == null) {
                getCached = user.getClass().getMethod("getCachedData");
                userGetCachedData = getCached;
            }
            Object cachedData = getCached.invoke(user);
            if (cachedData == null) return null;
            Method getMeta = cachedGetMetaData;
            if (getMeta == null) {
                getMeta = cachedData.getClass().getMethod("getMetaData");
                cachedGetMetaData = getMeta;
            }
            Object metaData = getMeta.invoke(cachedData);
            if (metaData == null) return null;
            Method getPrefix = metaGetPrefix;
            if (getPrefix == null) {
                getPrefix = metaData.getClass().getMethod("getPrefix");
                metaGetPrefix = getPrefix;
            }
            Object prefix = getPrefix.invoke(metaData);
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
            Method getGroup = userGetPrimaryGroup;
            if (getGroup == null) {
                getGroup = user.getClass().getMethod("getPrimaryGroup");
                userGetPrimaryGroup = getGroup;
            }
            Object group = getGroup.invoke(user);
            return group instanceof String s ? s : null;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    @Nullable
    private Object loadLuckPermsUser(@NotNull UUID playerId) throws ReflectiveOperationException {
        if (!lpResolved) {
            try {
                Class<?> cls = Class.forName("net.luckperms.api.LuckPerms");
                lpGetUserManager = cls.getMethod("getUserManager");
                lpClass = cls;
            } catch (ClassNotFoundException | NoSuchMethodException | LinkageError ignored) {
                lpClass = null;
                lpGetUserManager = null;
            } finally {
                lpResolved = true;
            }
        }
        Class<?> cls = lpClass;
        Method getUm = lpGetUserManager;
        if (cls == null || getUm == null) return null;
        RegisteredServiceProvider<?> registration = Bukkit.getServicesManager().getRegistration(cls);
        if (registration == null) return null;
        Object luckPerms = registration.getProvider();
        Object userManager = getUm.invoke(luckPerms);
        if (userManager == null) return null;
        Method getUser = umGetUser;
        if (getUser == null) {
            getUser = userManager.getClass().getMethod("getUser", UUID.class);
            umGetUser = getUser;
        }
        return getUser.invoke(userManager, playerId);
    }
}
