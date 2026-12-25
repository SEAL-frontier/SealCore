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
import sealmc.swe3tie.sealcore.core.teleport.WarmupService;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.regex.Pattern;

/**
 * Coordinates warp creation/removal, warmup bypass world checks, and Folia-safe teleportation.
 */
public final class WarpService {

    private static final Pattern SAFE_WARP_NAME = Pattern.compile("^[a-zA-Z0-9_-]{1,32}$");
    private static final Set<String> RESERVED_ALIASES = Set.of(
        "sealcore", "sc", "warp", "warps", "home", "homes", "sethome", "delhome", "deletehome", "rmhome",
        "tpa", "tpahere", "tpaccept", "tpcancel", "rtp", "wild", "team", "teams", "t",
        "ah", "auction", "order", "donhang", "sell", "sel", "shop", "worth", "balance", "bal", "pay",
        "msg", "w", "whisper", "tell", "r", "reply", "discord", "huongdan", "guide", "rank", "ranks",
        "op", "deop", "stop", "restart", "reload", "rl", "lp", "luckperms", "ban", "kick", "give", "gamemode", "gm"
    );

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

        WarmupService warmup = this.core.warmup();
        if (warmup.isInCombatBlocked(player)) {
            warmup.sendCombatBlocked(player);
            return;
        }

        String currentWorld = player.getWorld().getName();
        if (this.submodule.config().bypassesWarmup(currentWorld)) {
            if (warmup.isWarmingUp(player.getUniqueId())) {
                this.sendErrorWithSound(player, "core.warmup.already-teleporting");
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
        if (!SAFE_WARP_NAME.matcher(cleanName).matches()) {
            this.sendErrorWithSound(player, "teleport.warp.invalid-name");
            return false;
        }

        String normalizedAlias = WarpStore.normalizeAlias(alias);
        if (normalizedAlias != null && (!SAFE_WARP_NAME.matcher(normalizedAlias).matches()
            || RESERVED_ALIASES.contains(normalizedAlias.toLowerCase(Locale.ROOT)))) {
            this.sendErrorWithSound(player, "teleport.warp.invalid-alias", Placeholder.unparsed("alias", normalizedAlias));
            return false;
        }

        WarpStore.WarpEntry previous = this.submodule.store().findByName(cleanName);
        String previousAlias = previous != null ? previous.alias() : null;
        boolean aliasChanged = previous != null && !java.util.Objects.equals(previousAlias, normalizedAlias);

        Location loc = player.getLocation();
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
        this.core.scheduler().async(() -> {
            try {
                this.submodule.saveWarps();
            } catch (IOException e) {
                this.core.getLogger().log(Level.SEVERE, "Failed to save warps.yml", e);
                this.sendErrorWithSound(player, "teleport.warp.save-failed");
                return;
            }
            if (normalizedAlias != null || aliasChanged) {
                this.core.scheduler().global(() -> {
                    if (previousAlias != null && !previousAlias.equals(normalizedAlias)) {
                        this.submodule.command().unregisterDynamicAlias(previousAlias);
                    }
                    if (normalizedAlias != null) {
                        this.submodule.command().registerDynamicAlias(normalizedAlias);
                    }
                    this.core.commands().refreshOnlinePlayers();
                });
            }
            this.runOnEntity(player, () -> {
                if (normalizedAlias != null) {
                    this.core.lang().send(
                        player,
                        "teleport.warp.set-with-alias",
                        Placeholder.unparsed("warp", cleanName),
                        Placeholder.unparsed("alias", normalizedAlias)
                    );
                } else {
                    this.core.lang().send(player, "teleport.warp.set", Placeholder.unparsed("warp", cleanName));
                }
            });
        });
        return true;
    }

    public boolean removeWarp(@NotNull org.bukkit.command.CommandSender sender, @NotNull String warpName) {
        WarpStore.WarpEntry removed = this.submodule.store().remove(warpName);
        if (removed == null) {
            this.core.lang().send(sender, "teleport.warp.not-found", Placeholder.unparsed("warp", warpName));
            return false;
        }
        this.core.scheduler().async(() -> {
            try {
                this.submodule.saveWarps();
            } catch (IOException e) {
                this.core.getLogger().log(Level.SEVERE, "Failed to save warps.yml", e);
                this.core.scheduler().global(() -> this.core.lang().send(sender, "teleport.warp.save-failed"));
                return;
            }
            if (removed.alias() != null) {
                this.core.scheduler().global(() -> {
                    this.submodule.command().unregisterDynamicAlias(removed.alias());
                    this.core.commands().refreshOnlinePlayers();
                });
            }
            Runnable notify = () -> this.core.lang().send(sender, "teleport.warp.removed", Placeholder.unparsed("warp", removed.name()));
            if (sender instanceof Player player) {
                this.runOnEntity(player, notify);
            } else {
                this.core.scheduler().global(notify);
            }
        });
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
