package sealmc.swe3tie.sealcore.modules.teleport.warp;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.modules.teleport.TeleportWarmupService;

import java.io.IOException;
import java.util.List;
import java.util.logging.Level;

/**
 * Coordinates warp creation/removal, warmup bypass world checks, and Folia-safe teleportation.
 */
public final class WarpService {

    private final WarpSubmodule submodule;
    private final SealCore core;

    public WarpService(@NotNull WarpSubmodule submodule) {
        this.submodule = submodule;
        this.core = submodule.parent().core();
    }

    public void listWarps(@NotNull Player player) {
        if (!this.isSubmoduleActive()) return;
        List<String> names = this.submodule.store().names();
        if (names.isEmpty()) {
            this.core.lang().send(player, "teleport.warp.list-empty");
            return;
        }
        this.core.lang().send(
            player,
            "teleport.warp.list",
            Placeholder.unparsed("count", String.valueOf(names.size())),
            Placeholder.unparsed("warps", String.join(", ", names))
        );
    }

    public void teleportToWarp(@NotNull Player player, @NotNull String warpName) {
        if (!this.isSubmoduleActive()) return;
        WarpStore.WarpEntry warp = this.submodule.store().findByName(warpName);
        if (warp == null) {
            this.sendErrorWithSound(player, "teleport.warp.not-found", Placeholder.unparsed("warp", warpName));
            return;
        }
        this.teleportToEntry(player, warp);
    }

    public void teleportByAlias(@NotNull Player player, @NotNull String alias) {
        if (!this.isSubmoduleActive()) return;
        WarpStore.WarpEntry warp = this.submodule.store().findByAlias(alias);
        if (warp == null) {
            this.sendErrorWithSound(player, "teleport.warp.not-found", Placeholder.unparsed("warp", alias));
            return;
        }
        this.teleportToEntry(player, warp);
    }

    private void teleportToEntry(@NotNull Player player, @NotNull WarpStore.WarpEntry warp) {
        World world = Bukkit.getWorld(warp.worldName());
        if (world == null) {
            this.sendErrorWithSound(player, "teleport.warp.world-missing", Placeholder.unparsed("warp", warp.name()));
            return;
        }

        TeleportWarmupService warmup = this.submodule.parent().warmup();
        if (warmup.isInCombatBlocked(player)) {
            warmup.sendCombatBlocked(player);
            return;
        }

        String currentWorld = player.getWorld().getName();
        if (this.submodule.config().bypassesWarmup(currentWorld)) {
            if (warmup.isWarmingUp(player.getUniqueId())) {
                this.sendErrorWithSound(player, "teleport.warmup.already-teleporting");
                return;
            }
            this.performTeleport(player, warp);
            return;
        }

        warmup.begin(
            "warp",
            player,
            null,
            tpPlayer -> this.performTeleport(tpPlayer, warp),
            null
        );
    }

    private void performTeleport(@NotNull Player player, @NotNull WarpStore.WarpEntry warp) {
        if (!this.isSubmoduleActive() || !player.isOnline()) return;
        World world = Bukkit.getWorld(warp.worldName());
        if (world == null) {
            this.sendErrorWithSound(player, "teleport.warp.world-missing", Placeholder.unparsed("warp", warp.name()));
            return;
        }

        Location dest = new Location(world, warp.x(), warp.y(), warp.z(), warp.yaw(), warp.pitch());
        player.teleportAsync(dest).whenComplete((ok, err) -> {
            if (err == null && Boolean.TRUE.equals(ok)) {
                this.runOnEntity(player, () -> {
                    this.core.lang().send(player, "teleport.warp.teleported.chat", Placeholder.unparsed("warp", warp.name()));
                    this.core.lang().sendActionBar(player, "teleport.warp.teleported.actionbar");
                    player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                });
            } else if (err != null) {
                this.core.getLogger().log(Level.WARNING, "Warp teleportAsync failed for " + player.getName(), err);
            }
        });
    }

    public boolean setWarp(@NotNull Player player, @NotNull String warpName, @Nullable String alias) {
        String cleanName = warpName.trim();
        if (cleanName.isEmpty()) return false;

        Location loc = player.getLocation();
        String normalizedAlias = WarpStore.normalizeAlias(alias);
        WarpStore.WarpEntry entry = new WarpStore.WarpEntry(
            cleanName,
            loc.getWorld().getName(),
            loc.getX(),
            loc.getY(),
            loc.getZ(),
            loc.getYaw(),
            loc.getPitch(),
            normalizedAlias
        );
        this.submodule.store().put(entry);
        try {
            this.submodule.saveWarps();
        } catch (IOException e) {
            this.core.getLogger().log(Level.WARNING, "Failed to save warps.yml", e);
        }

        if (normalizedAlias != null) {
            this.core.commands().refreshOnlinePlayers();
            this.core.lang().send(
                player,
                "teleport.warp.set-with-alias",
                Placeholder.unparsed("warp", cleanName),
                Placeholder.unparsed("alias", normalizedAlias)
            );
        } else {
            this.core.lang().send(player, "teleport.warp.set", Placeholder.unparsed("warp", cleanName));
        }
        return true;
    }

    public boolean removeWarp(@NotNull org.bukkit.command.CommandSender sender, @NotNull String warpName) {
        WarpStore.WarpEntry removed = this.submodule.store().remove(warpName);
        if (removed == null) {
            this.core.lang().send(sender, "teleport.warp.not-found", Placeholder.unparsed("warp", warpName));
            return false;
        }
        try {
            this.submodule.saveWarps();
        } catch (IOException e) {
            this.core.getLogger().log(Level.WARNING, "Failed to save warps.yml", e);
        }
        if (removed.alias() != null) {
            this.core.commands().refreshOnlinePlayers();
        }
        this.core.lang().send(sender, "teleport.warp.removed", Placeholder.unparsed("warp", removed.name()));
        return true;
    }

    private void sendErrorWithSound(@NotNull Player player, @NotNull String key, @NotNull TagResolver... resolvers) {
        this.runOnEntity(player, () -> {
            this.core.lang().send(player, key, resolvers);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        });
    }

    private void runOnEntity(@NotNull Player player, @NotNull Runnable task) {
        if (this.core.scheduler().owns(player)) {
            if (player.isOnline()) task.run();
            return;
        }
        this.core.scheduler().entity(player, () -> {
            if (player.isOnline()) task.run();
        });
    }

    private boolean isSubmoduleActive() {
        return this.submodule.parent().isActive() && this.submodule.isEnabled();
    }
}
