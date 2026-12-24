package sealmc.swe3tie.sealcore.modules.home;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.permission.PermissionLimitResolver;
import sealmc.swe3tie.sealcore.core.permission.RankPerks;
import sealmc.swe3tie.sealcore.core.teleport.WarmupService;
import sealmc.swe3tie.sealcore.modules.team.TeamModule;

import java.util.Map;
import java.util.function.IntPredicate;
import java.util.logging.Level;

/**
 * Coordinates rank-based home slot limits, set/delete/teleport actions,
 * and Folia-safe entity scheduling with core warmup integration.
 */
public final class HomeService implements Listener {

    private final HomeModule module;
    private final SealCore core;

    public HomeService(@NotNull HomeModule module) {
        this.module = module;
        this.core = module.core();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        if (!this.module.isActive()) return;
        this.module.store().loadPlayer(event.getPlayer().getUniqueId()).exceptionally(err -> {
            this.core.getLogger().log(Level.WARNING, "Failed to load homes for " + event.getPlayer().getName(), err);
            return null;
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        this.module.renameService().clearPlayer(event.getPlayer().getUniqueId());
        this.module.store().evict(event.getPlayer().getUniqueId());
    }

    public int resolveLimit(@NotNull Player player) {
        HomeConfig.LimitsConfig limits = this.module.homeConfig().limits();
        String prefix = limits.permissionPrefix();
        boolean wildcard = player.isOp()
            || player.hasPermission("sealcore.admin")
            || player.hasPermission(prefix + "*");
        int rankDefault = RankPerks.resolve(player::hasPermission).homeLimit(limits.defaultLimit());
        return resolveLimit(
            rankDefault,
            limits.maxSlots(),
            wildcard,
            slot -> player.hasPermission(prefix + slot)
        );
    }

    public static int resolveLimit(
        int defaultLimit,
        int maxSlots,
        boolean hasWildcardOrAdmin,
        @NotNull IntPredicate hasSlotPermission
    ) {
        return PermissionLimitResolver.resolve(
            defaultLimit,
            Math.clamp(maxSlots, 1, HomeConfig.MAX_SLOTS_CAP),
            1,
            hasWildcardOrAdmin,
            hasSlotPermission
        );
    }

    public boolean setHomeSlot(@NotNull Player player, int slot) {
        if (!this.module.isActive()) return false;

        int limit = this.resolveLimit(player);
        if (slot < 1 || slot > limit) {
            this.sendError(player, "home.slot-locked", Placeholder.unparsed("limit", String.valueOf(limit)));
            return false;
        }

        Location loc = player.getLocation();
        String worldName = loc.getWorld().getName();
        if (this.module.homeConfig().isBlockedSetWorld(worldName) && !player.hasPermission("sealcore.admin")) {
            this.sendError(player, "home.world-blocked", Placeholder.unparsed("world", worldName));
            return false;
        }

        HomeEntry existing = this.module.store().getSlot(player.getUniqueId(), slot);
        String keptName = existing != null ? existing.name() : null;
        HomeEntry entry = new HomeEntry(
            player.getUniqueId(),
            slot,
            keptName,
            worldName,
            loc.getX(),
            loc.getY(),
            loc.getZ(),
            loc.getYaw(),
            loc.getPitch(),
            System.currentTimeMillis()
        );
        this.module.store().save(entry).exceptionally(err -> {
            this.core.getLogger().log(Level.SEVERE, "Failed to save home slot " + slot + " for " + player.getName(), err);
            return null;
        });
        this.core.lang().send(
            player,
            existing == null ? "home.set" : "home.updated",
            Placeholder.unparsed("name", entry.displayName())
        );
        player.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        return true;
    }

    public void setHomeByCommand(@NotNull Player player, @Nullable String query) {
        this.withHomesLoaded(player, homes -> {
            int limit = this.resolveLimit(player);
            Location loc = player.getLocation();
            String worldName = loc.getWorld().getName();
            if (this.module.homeConfig().isBlockedSetWorld(worldName) && !player.hasPermission("sealcore.admin")) {
                this.sendError(player, "home.world-blocked", Placeholder.unparsed("world", worldName));
                return;
            }

            if (query == null || query.isBlank()) {
                int freeSlot = HomeStore.firstAvailableSlot(homes, limit);
                if (freeSlot < 0) {
                    this.sendError(player, "home.limit-reached", Placeholder.unparsed("limit", String.valueOf(limit)));
                    return;
                }
                this.setHomeSlot(player, freeSlot);
                return;
            }

            HomeEntry matched = HomeStore.resolveByQuery(homes, query);
            if (matched != null) {
                if (matched.slot() > limit) {
                    this.sendError(player, "home.slot-locked", Placeholder.unparsed("limit", String.valueOf(limit)));
                    return;
                }
                this.setHomeSlot(player, matched.slot());
                return;
            }

            Integer numericSlot = parseSlotNumber(query);
            if (numericSlot != null) {
                if (numericSlot > limit) {
                    this.sendError(player, "home.slot-locked", Placeholder.unparsed("limit", String.valueOf(limit)));
                    return;
                }
                this.setHomeSlot(player, numericSlot);
                return;
            }

            HomeNameValidator.Result validation = HomeNameValidator.validate(query);
            if (!validation.isValid() || validation.normalizedName() == null) {
                this.sendError(player, "home.rename-invalid");
                return;
            }

            int freeSlot = HomeStore.firstAvailableSlot(homes, limit);
            if (freeSlot < 0) {
                this.sendError(player, "home.limit-reached", Placeholder.unparsed("limit", String.valueOf(limit)));
                return;
            }

            HomeEntry entry = new HomeEntry(
                player.getUniqueId(),
                freeSlot,
                validation.normalizedName(),
                worldName,
                loc.getX(),
                loc.getY(),
                loc.getZ(),
                loc.getYaw(),
                loc.getPitch(),
                System.currentTimeMillis()
            );
            this.module.store().save(entry).exceptionally(err -> {
                this.core.getLogger().log(Level.SEVERE, "Failed to save home slot " + freeSlot + " for " + player.getName(), err);
                return null;
            });
            this.core.lang().send(player, "home.set", Placeholder.unparsed("name", entry.displayName()));
            player.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        });
    }

    public void teleportByQuery(@NotNull Player player, @NotNull String query) {
        if (query.trim().equalsIgnoreCase("team")
            && this.core.modules().find("team") instanceof TeamModule teamMod
            && teamMod.isActive()) {
            teamMod.teleportToTeamHome(player);
            return;
        }
        this.withHomesLoaded(player, homes -> {
            if (homes.isEmpty()) {
                this.sendError(player, "home.no-homes");
                return;
            }
            HomeEntry entry = HomeStore.resolveByQuery(homes, query);
            if (entry == null) {
                this.sendError(player, "home.not-found", Placeholder.unparsed("name", query.trim()));
                return;
            }
            this.teleportToHome(player, entry);
        });
    }

    public void openDeleteByQuery(@NotNull Player player, @NotNull String query) {
        this.withHomesLoaded(player, homes -> {
            if (homes.isEmpty()) {
                this.sendError(player, "home.no-homes");
                return;
            }
            HomeEntry entry = HomeStore.resolveByQuery(homes, query);
            if (entry == null) {
                this.sendError(player, "home.not-found", Placeholder.unparsed("name", query.trim()));
                return;
            }
            HomeDeleteGui.open(player, entry, HomeDeleteGui.ReturnTarget.NONE, this.module);
        });
    }

    public void teleportToHome(@NotNull Player player, @NotNull HomeEntry entry) {
        if (!this.module.isActive()) return;

        int limit = this.resolveLimit(player);
        if (entry.slot() > limit) {
            this.sendError(player, "home.slot-locked", Placeholder.unparsed("limit", String.valueOf(limit)));
            return;
        }

        World world = Bukkit.getWorld(entry.worldName());
        if (world == null) {
            this.sendError(player, "home.world-missing", Placeholder.unparsed("name", entry.displayName()));
            return;
        }

        WarmupService warmup = this.core.warmup();
        if (warmup.isInCombatBlocked(player)) {
            warmup.sendCombatBlocked(player);
            return;
        }

        String currentWorld = player.getWorld().getName();
        if (this.module.homeConfig().bypassesWarmup(currentWorld)) {
            if (warmup.isWarmingUp(player.getUniqueId())) {
                this.sendError(player, "core.warmup.already-teleporting");
                return;
            }
            this.performTeleport(player, entry);
            return;
        }

        warmup.begin("home", player, readyPlayer -> {
            if (!this.module.isActive()) return;
            this.performTeleport(readyPlayer, entry);
        });
    }

    public void deleteHome(@NotNull Player player, @NotNull HomeEntry entry) {
        if (!this.module.isActive()) return;
        this.module.store().delete(player.getUniqueId(), entry.slot()).exceptionally(err -> {
            this.core.getLogger().log(Level.SEVERE, "Failed to delete home slot " + entry.slot() + " for " + player.getName(), err);
            return null;
        });
        this.core.lang().send(player, "home.deleted", Placeholder.unparsed("name", entry.displayName()));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
    }

    private void performTeleport(@NotNull Player player, @NotNull HomeEntry entry) {
        World world = Bukkit.getWorld(entry.worldName());
        if (world == null) {
            this.sendError(player, "home.world-missing", Placeholder.unparsed("name", entry.displayName()));
            return;
        }

        Location target = new Location(world, entry.x(), entry.y(), entry.z(), entry.yaw(), entry.pitch());
        player.teleportAsync(target).thenAccept(success -> {
            if (!success) return;
            this.core.scheduler().entity(player, () -> {
                if (!player.isOnline()) return;
                this.core.lang().send(
                    player,
                    "home.teleported.chat",
                    Placeholder.unparsed("name", entry.displayName())
                );
                this.core.lang().sendActionBar(player, "home.teleported.actionbar");
                player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.15f);
            });
        });
    }

    private void withHomesLoaded(@NotNull Player player, @NotNull java.util.function.Consumer<Map<Integer, HomeEntry>> action) {
        if (!this.module.isActive()) return;
        HomeStore store = this.module.store();
        if (store.isLoaded(player.getUniqueId())) {
            action.accept(store.cachedHomes(player.getUniqueId()));
            return;
        }
        store.ensureLoaded(player.getUniqueId()).thenAccept(homes ->
            this.core.scheduler().entity(player, () -> {
                if (this.module.isActive() && player.isOnline()) {
                    action.accept(homes);
                }
            })
        ).exceptionally(err -> {
            this.core.getLogger().log(Level.WARNING, "Failed to load homes for " + player.getName(), err);
            return null;
        });
    }

    private void sendError(@NotNull Player player, @NotNull String key, @NotNull TagResolver... resolvers) {
        this.core.lang().send(player, key, resolvers);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
    }

    @Nullable
    private static Integer parseSlotNumber(@NotNull String raw) {
        try {
            int val = Integer.parseInt(raw.trim());
            return val >= 1 && val <= HomeConfig.MAX_SLOTS_CAP ? val : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
