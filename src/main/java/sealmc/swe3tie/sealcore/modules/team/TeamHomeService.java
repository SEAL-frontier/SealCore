package sealmc.swe3tie.sealcore.modules.team;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.teleport.WarmupService;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamHome;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;

/** Team Home set/delete and warmup-aware teleportation. */
final class TeamHomeService {

    private final TeamModule module;
    private final TeamService service;
    private final SealCore core;

    TeamHomeService(@NotNull TeamModule module, @NotNull TeamService service) {
        this.module = module;
        this.service = service;
        this.core = module.core();
    }

    boolean setTeamHome(@NotNull Player actor) {
        if (!this.module.isActive()) return false;
        TeamRecord team = this.service.requireTeam(actor);
        if (team == null) return false;
        if (!team.isOwner(actor.getUniqueId())) {
            this.service.sendError(actor, "team.home-owner-only");
            return false;
        }

        Location loc = actor.getLocation();
        String worldName = loc.getWorld().getName();
        if (this.module.teamConfig().isBlockedSetHomeWorld(worldName) && !actor.hasPermission("sealcore.admin")) {
            this.service.sendError(actor, "team.home-world-blocked", Placeholder.unparsed("world", worldName));
            return false;
        }

        TeamHome home = new TeamHome(worldName, loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        this.module.store().updateHome(team.id(), home);
        this.core.lang().send(actor, "team.home-set");
        actor.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        return true;
    }

    boolean deleteTeamHome(@NotNull Player actor) {
        if (!this.module.isActive()) return false;
        TeamRecord team = this.service.requireTeam(actor);
        if (team == null) return false;
        if (!team.isOwner(actor.getUniqueId())) {
            this.service.sendError(actor, "team.home-owner-only");
            return false;
        }
        if (team.home() == null) {
            this.service.sendError(actor, "team.home-not-set");
            return false;
        }
        this.module.store().updateHome(team.id(), null);
        this.core.lang().send(actor, "team.home-deleted", Placeholder.unparsed("team", team.name()));
        actor.playSound(actor.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.5f, 1.3f);
        return true;
    }

    void teleportTeamHome(@NotNull Player player) {
        if (!this.module.isActive()) return;
        TeamRecord team = this.service.requireTeam(player);
        if (team == null) return;
        if (!team.hasPermission(player.getUniqueId(), TeamPermission.USE_HOME)) {
            this.service.sendError(player, "team.no-permission");
            return;
        }
        TeamHome home = team.home();
        if (home == null) {
            this.service.sendError(player, "team.home-not-set");
            return;
        }
        World world = Bukkit.getWorld(home.worldName());
        if (world == null) {
            this.service.sendError(player, "team.home-world-missing");
            return;
        }

        WarmupService warmup = this.core.warmup();
        if (warmup.isInCombatBlocked(player)) {
            warmup.sendCombatBlocked(player);
            return;
        }

        if (this.module.teamConfig().bypassesWarmup(player.getWorld().getName())) {
            if (warmup.isWarmingUp(player.getUniqueId())) {
                this.service.sendError(player, "core.warmup.already-teleporting");
                return;
            }
            this.performTeamHomeTeleport(player, team.id(), team.name(), home);
            return;
        }

        warmup.begin("team", player, ready -> {
            if (!this.module.isActive()) return;
            TeamRecord latest = this.module.store().teamById(team.id());
            if (latest == null || latest.home() == null || !latest.hasPermission(ready.getUniqueId(), TeamPermission.USE_HOME)) {
                return;
            }
            this.performTeamHomeTeleport(ready, latest.id(), latest.name(), latest.home());
        });
    }

    private void performTeamHomeTeleport(
        @NotNull Player player,
        @NotNull String teamId,
        @NotNull String teamName,
        @NotNull TeamHome home
    ) {
        World world = Bukkit.getWorld(home.worldName());
        if (world == null) {
            this.service.sendError(player, "team.home-world-missing");
            return;
        }
        Location target = new Location(world, home.x(), home.y(), home.z(), home.yaw(), home.pitch());
        player.teleportAsync(target).thenAccept(success -> {
            if (!success) return;
            this.core.scheduler().entity(player, () -> {
                if (!player.isOnline()) return;
                this.core.lang().send(player, "team.home-teleported.chat", Placeholder.unparsed("team", teamName));
                this.core.lang().sendActionBar(player, "team.home-teleported.actionbar");
                player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.15f);
            });
        });
    }
}
