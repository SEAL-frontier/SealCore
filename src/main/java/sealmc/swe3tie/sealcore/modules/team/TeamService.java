package sealmc.swe3tie.sealcore.modules.team;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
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
import sealmc.swe3tie.sealcore.core.teleport.WarmupService;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamHome;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamMember;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.SortMode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/**
 * Coordinates all team operations: create/disband, invites/joins, kicks/leaves, permission toggles,
 * PvP toggle, Team Home teleportation with core warmup, member filtering/sorting, and chat toggle state.
 */
public final class TeamService implements Listener {

    public record PendingInvite(
        @NotNull String teamId,
        @NotNull String teamName,
        @NotNull UUID inviterId,
        long expiresAtMs
    ) {
    }

    private static final long INVITE_COOLDOWN_MS = 5_000L;

    private final TeamModule module;
    private final SealCore core;
    private final ConcurrentMap<UUID, Map<String, PendingInvite>> invitesByTarget = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Long> inviteCooldowns = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Integer> ownerMaxMembersCache = new ConcurrentHashMap<>();
    private final Set<UUID> teamChatToggled = ConcurrentHashMap.newKeySet();

    public TeamService(@NotNull TeamModule module) {
        this.module = module;
        this.core = module.core();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        if (!this.module.isActive()) return;
        Player player = event.getPlayer();
        this.cacheOwnerMaxMembers(player);
        TeamRecord team = this.module.store().teamOf(player.getUniqueId());
        if (team != null) {
            TeamMember member = team.member(player.getUniqueId());
            if (member != null && !member.lastKnownName().equals(player.getName())) {
                this.module.store().addOrUpdateMember(team.id(), member.withName(player.getName()));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        this.invitesByTarget.remove(playerId);
        this.teamChatToggled.remove(playerId);
        this.inviteCooldowns.keySet().removeIf(k -> k.endsWith(":" + playerId));
        this.module.searchService().clearPlayer(playerId);
        TeamGui.clearViewState(playerId);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAsyncChat(@NotNull AsyncChatEvent event) {
        if (!this.module.isActive()) return;
        Player sender = event.getPlayer();
        if (!this.isTeamChatEnabled(sender.getUniqueId())) return;

        TeamRecord team = this.module.store().teamOf(sender.getUniqueId());
        if (team == null || !team.hasPermission(sender.getUniqueId(), TeamPermission.TEAM_CHAT)) {
            this.teamChatToggled.remove(sender.getUniqueId());
            return;
        }

        event.setCancelled(true);
        String plain = PlainTextComponentSerializer.plainText().serialize(event.message());
        this.sendTeamChat(sender, team, plain);
    }

    private void sendTeamChat(@NotNull Player sender, @NotNull TeamRecord team, @NotNull String plainMessage) {
        for (UUID memberId : team.members().keySet()) {
            Player online = Bukkit.getPlayer(memberId);
            if (online != null && online.isOnline()) {
                this.core.scheduler().entity(online, () -> {
                    if (!online.isOnline()) return;
                    this.core.lang().send(
                        online,
                        "team.chat-format",
                        Placeholder.unparsed("team", team.name()),
                        Placeholder.unparsed("player", sender.getName()),
                        Placeholder.unparsed("message", plainMessage)
                    );
                });
            }
        }
    }

    public boolean isTeamChatEnabled(@NotNull UUID playerId) {
        TeamRecord team = this.module.store().teamOf(playerId);
        return team != null
            && team.hasPermission(playerId, TeamPermission.TEAM_CHAT)
            && this.teamChatToggled.contains(playerId);
    }

    public void toggleTeamChat(@NotNull Player player) {
        if (!this.module.isActive()) return;
        TeamRecord team = this.requireTeam(player);
        if (team == null) return;
        if (!team.hasPermission(player.getUniqueId(), TeamPermission.TEAM_CHAT)) {
            this.sendError(player, "team.no-permission");
            return;
        }
        UUID id = player.getUniqueId();
        if (this.teamChatToggled.add(id)) {
            this.core.lang().send(player, "team.chat-enabled");
        } else {
            this.teamChatToggled.remove(id);
            this.core.lang().send(player, "team.chat-disabled");
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.1f);
    }

    public void createTeam(@NotNull Player owner, @NotNull String rawName) {
        if (!this.module.isActive()) return;
        if (this.module.store().teamOf(owner.getUniqueId()) != null) {
            this.sendError(owner, "team.already-in-team");
            return;
        }

        TeamNameValidator.Result validation = TeamNameValidator.validate(rawName);
        if (!validation.isValid() || validation.normalizedName() == null) {
            this.sendError(owner, "team.name-invalid");
            return;
        }

        String name = validation.normalizedName();
        if (this.module.store().isNameTaken(name)) {
            this.sendError(owner, "team.name-taken", Placeholder.unparsed("team", name));
            return;
        }

        long now = System.currentTimeMillis();
        TeamMember ownerMember = new TeamMember(owner.getUniqueId(), owner.getName(), TeamPermission.allMask(), now);
        Map<UUID, TeamMember> members = new LinkedHashMap<>();
        members.put(owner.getUniqueId(), ownerMember);

        TeamRecord record = new TeamRecord(
            UUID.randomUUID().toString(),
            name,
            owner.getUniqueId(),
            false,
            null,
            now,
            members
        );
        if (!this.module.store().tryCreateTeam(record)) {
            if (this.module.store().teamOf(owner.getUniqueId()) != null) {
                this.sendError(owner, "team.already-in-team");
            } else {
                this.sendError(owner, "team.name-taken", Placeholder.unparsed("team", name));
            }
            return;
        }
        this.cacheOwnerMaxMembers(owner);
        this.core.lang().send(owner, "team.created", Placeholder.unparsed("team", name));
        owner.playSound(owner.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
    }

    public void invite(@NotNull Player inviter, @NotNull Player target) {
        if (!this.module.isActive()) return;
        TeamRecord team = this.requireTeam(inviter);
        if (team == null) return;
        if (!team.hasPermission(inviter.getUniqueId(), TeamPermission.INVITE)) {
            this.sendError(inviter, "team.no-permission");
            return;
        }
        if (inviter.getUniqueId().equals(target.getUniqueId())) {
            this.sendError(inviter, "team.self-action");
            return;
        }
        if (this.module.store().teamOf(target.getUniqueId()) != null) {
            this.sendError(inviter, "team.already-in-team");
            return;
        }

        int maxMembers = this.resolveMaxMembers(team);
        if (team.memberCount() >= maxMembers) {
            this.sendError(
                inviter,
                "team.team-full",
                Placeholder.unparsed("team", team.name()),
                Placeholder.unparsed("limit", String.valueOf(maxMembers))
            );
            return;
        }

        long now = System.currentTimeMillis();
        String cooldownKey = team.id() + ":" + target.getUniqueId();
        Long lastSent = this.inviteCooldowns.get(cooldownKey);
        if (lastSent != null && (now - lastSent) < INVITE_COOLDOWN_MS) {
            this.sendError(inviter, "team.invite-cooldown");
            return;
        }
        this.inviteCooldowns.put(cooldownKey, now);

        long expiresAt = now + (this.module.teamConfig().inviteExpireSeconds() * 1000L);
        PendingInvite invite = new PendingInvite(team.id(), team.name(), inviter.getUniqueId(), expiresAt);
        Map<String, PendingInvite> targetInvites = this.invitesByTarget.computeIfAbsent(target.getUniqueId(), ignored -> new ConcurrentHashMap<>());
        targetInvites.values().removeIf(inv -> inv.expiresAtMs() < now || this.module.store().teamById(inv.teamId()) == null);
        targetInvites.put(team.name().toLowerCase(Locale.ROOT), invite);

        this.core.lang().send(inviter, "team.invite-sent", Placeholder.unparsed("player", target.getName()));
        inviter.playSound(inviter.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);

        String inviterName = inviter.getName();
        String teamName = team.name();
        String cmdName = this.module.teamConfig().teamCommand().name();
        this.core.scheduler().entity(target, () -> {
            if (!target.isOnline()) return;
            Component receiveMsg = this.core.lang().componentOrNull(
                "team.invite-received",
                target,
                Placeholder.unparsed("player", inviterName),
                Placeholder.unparsed("team", teamName)
            );
            if (receiveMsg != null) {
                Component hover = this.core.lang().componentOrNull(
                    "team.invite-hover",
                    target,
                    Placeholder.unparsed("team", teamName)
                );
                Component clickable = receiveMsg.clickEvent(ClickEvent.runCommand("/" + cmdName + " join " + teamName));
                if (hover != null) clickable = clickable.hoverEvent(HoverEvent.showText(hover));
                target.sendMessage(clickable);
                target.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
            }
        });
    }

    public void joinTeam(@NotNull Player player, @NotNull String teamName) {
        if (!this.module.isActive()) return;
        if (this.module.store().teamOf(player.getUniqueId()) != null) {
            this.sendError(player, "team.already-in-team");
            return;
        }

        Map<String, PendingInvite> pendingMap = this.invitesByTarget.get(player.getUniqueId());
        String key = teamName.trim().toLowerCase(Locale.ROOT);
        PendingInvite invite = pendingMap == null ? null : pendingMap.get(key);
        if (invite == null) {
            this.sendError(player, "team.no-invite", Placeholder.unparsed("team", teamName.trim()));
            return;
        }
        if (System.currentTimeMillis() > invite.expiresAtMs()) {
            pendingMap.remove(key, invite);
            this.sendError(player, "team.invite-expired", Placeholder.unparsed("team", invite.teamName()));
            return;
        }

        TeamRecord team = this.module.store().teamById(invite.teamId());
        if (team == null) {
            pendingMap.remove(key, invite);
            this.sendError(player, "team.invite-expired", Placeholder.unparsed("team", invite.teamName()));
            return;
        }

        int maxMembers = this.resolveMaxMembers(team);
        TeamMember newMember = new TeamMember(
            player.getUniqueId(),
            player.getName(),
            this.module.teamConfig().defaultMemberPermissions(),
            System.currentTimeMillis()
        );
        TeamRecord updated = this.module.store().tryAddMember(team.id(), newMember, maxMembers);
        if (updated == null) {
            if (this.module.store().teamOf(player.getUniqueId()) != null) {
                this.sendError(player, "team.already-in-team");
            } else {
                this.sendError(
                    player,
                    "team.team-full",
                    Placeholder.unparsed("team", team.name()),
                    Placeholder.unparsed("limit", String.valueOf(maxMembers))
                );
            }
            return;
        }
        pendingMap.remove(key, invite);

        this.core.lang().send(player, "team.joined", Placeholder.unparsed("team", updated.name()));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
        this.broadcastTeam(
            updated,
            player.getUniqueId(),
            "team.member-joined",
            Placeholder.unparsed("player", player.getName())
        );
    }

    public boolean leaveTeam(@NotNull Player player) {
        if (!this.module.isActive()) return false;
        TeamRecord team = this.requireTeam(player);
        if (team == null) return false;
        if (team.isOwner(player.getUniqueId())) {
            this.sendError(player, "team.owner-must-disband");
            return false;
        }
        this.teamChatToggled.remove(player.getUniqueId());
        TeamRecord updated = this.module.store().removeMember(team.id(), player.getUniqueId());
        this.core.lang().send(player, "team.left", Placeholder.unparsed("team", team.name()));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 0.9f);
        if (updated != null) {
            this.broadcastTeam(updated, player.getUniqueId(), "team.member-left", Placeholder.unparsed("player", player.getName()));
        }
        return true;
    }

    public boolean disbandTeam(@NotNull Player owner) {
        if (!this.module.isActive()) return false;
        TeamRecord team = this.requireTeam(owner);
        if (team == null) return false;
        if (!team.isOwner(owner.getUniqueId())) {
            this.sendError(owner, "team.no-permission");
            return false;
        }

        TeamRecord removed = this.module.store().disbandTeam(team.id());
        if (removed == null) return false;

        this.invitesByTarget.values().forEach(map -> map.values().removeIf(inv -> inv.teamId().equals(removed.id())));
        this.inviteCooldowns.keySet().removeIf(k -> k.startsWith(removed.id() + ":"));

        for (UUID memberId : removed.members().keySet()) {
            this.teamChatToggled.remove(memberId);
            Player online = Bukkit.getPlayer(memberId);
            if (online != null && online.isOnline()) {
                this.core.scheduler().entity(online, () -> {
                    this.core.lang().send(online, "team.disbanded", Placeholder.unparsed("team", removed.name()));
                    if (!online.getUniqueId().equals(owner.getUniqueId())
                        && (online.getOpenInventory().getTopInventory().getHolder() instanceof TeamGui.Holder
                        || online.getOpenInventory().getTopInventory().getHolder() instanceof TeamEditMemberGui.Holder
                        || online.getOpenInventory().getTopInventory().getHolder() instanceof TeamConfirmGui.Holder)) {
                        online.closeInventory();
                    }
                });
            }
        }
        return true;
    }

    public boolean kickMember(@NotNull Player actor, @NotNull UUID targetId) {
        if (!this.module.isActive()) return false;
        TeamRecord team = this.requireTeam(actor);
        if (team == null) return false;
        if (!team.hasPermission(actor.getUniqueId(), TeamPermission.KICK)) {
            this.sendError(actor, "team.no-permission");
            return false;
        }
        if (actor.getUniqueId().equals(targetId)) {
            this.sendError(actor, "team.self-action");
            return false;
        }
        if (team.isOwner(targetId)) {
            this.sendError(actor, "team.cannot-kick-owner");
            return false;
        }
        TeamMember target = team.member(targetId);
        if (target == null) {
            this.sendError(actor, "team.member-not-found", Placeholder.unparsed("player", targetId.toString()));
            return false;
        }

        this.teamChatToggled.remove(targetId);
        this.module.store().removeMember(team.id(), targetId);
        this.core.lang().send(actor, "team.member-kicked", Placeholder.unparsed("player", target.lastKnownName()));
        actor.playSound(actor.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);

        Player onlineTarget = Bukkit.getPlayer(targetId);
        if (onlineTarget != null && onlineTarget.isOnline()) {
            this.core.scheduler().entity(onlineTarget, () -> {
                this.core.lang().send(
                    onlineTarget,
                    "team.kicked",
                    Placeholder.unparsed("team", team.name()),
                    Placeholder.unparsed("by", actor.getName())
                );
                if (onlineTarget.getOpenInventory().getTopInventory().getHolder() instanceof TeamGui.Holder
                    || onlineTarget.getOpenInventory().getTopInventory().getHolder() instanceof TeamEditMemberGui.Holder
                    || onlineTarget.getOpenInventory().getTopInventory().getHolder() instanceof TeamConfirmGui.Holder) {
                    onlineTarget.closeInventory();
                }
            });
        }
        return true;
    }

    public void kickByName(@NotNull Player actor, @NotNull String targetName) {
        TeamRecord team = this.requireTeam(actor);
        if (team == null) return;
        if (!team.hasPermission(actor.getUniqueId(), TeamPermission.KICK)) {
            this.sendError(actor, "team.no-permission");
            return;
        }
        TeamMember target = findMemberByName(team, targetName);
        if (target == null) {
            this.sendError(actor, "team.member-not-found", Placeholder.unparsed("player", targetName.trim()));
            return;
        }
        if (target.playerId().equals(actor.getUniqueId())) {
            this.sendError(actor, "team.self-action");
            return;
        }
        if (team.isOwner(target.playerId())) {
            this.sendError(actor, "team.cannot-kick-owner");
            return;
        }
        TeamConfirmGui.openKick(actor, team.id(), target.playerId(), target.lastKnownName(), false, this.module);
    }

    public boolean toggleMemberPermission(@NotNull Player actor, @NotNull UUID targetId, @NotNull TeamPermission permission) {
        if (!this.module.isActive()) return false;
        TeamRecord team = this.requireTeam(actor);
        if (team == null) return false;
        if (!team.hasPermission(actor.getUniqueId(), TeamPermission.MANAGE_PERMS)) {
            this.sendError(actor, "team.no-permission");
            return false;
        }
        if (team.isOwner(targetId) || actor.getUniqueId().equals(targetId)) {
            return false;
        }
        TeamMember member = team.member(targetId);
        if (member == null) return false;
        if (!team.isOwner(actor.getUniqueId())
            && (permission == TeamPermission.MANAGE_PERMS || member.has(TeamPermission.MANAGE_PERMS))) {
            this.sendError(actor, "team.no-permission");
            return false;
        }
        int nextPerms = TeamPermission.toggle(member.permissions(), permission);
        this.module.store().addOrUpdateMember(team.id(), member.withPermissions(nextPerms));
        actor.playSound(actor.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
        return true;
    }

    public boolean togglePvp(@NotNull Player actor) {
        if (!this.module.isActive()) return false;
        TeamRecord team = this.requireTeam(actor);
        if (team == null) return false;
        if (!team.hasPermission(actor.getUniqueId(), TeamPermission.TOGGLE_PVP)) {
            this.sendError(actor, "team.no-permission");
            return false;
        }
        boolean nextPvp = !team.pvpEnabled();
        this.module.store().updatePvp(team.id(), nextPvp);
        String statusKey = nextPvp ? "team.pvp-on" : "team.pvp-off";
        Component statusComp = this.core.lang().componentOrNull(statusKey, actor);
        this.core.lang().send(
            actor,
            "team.pvp-toggled",
            Placeholder.component("status", statusComp != null ? statusComp : Component.text(nextPvp ? "ON" : "OFF"))
        );
        actor.playSound(actor.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, nextPvp ? 1.2f : 0.9f);
        return true;
    }

    public boolean setTeamHome(@NotNull Player actor) {
        if (!this.module.isActive()) return false;
        TeamRecord team = this.requireTeam(actor);
        if (team == null) return false;
        if (!team.isOwner(actor.getUniqueId())) {
            this.sendError(actor, "team.home-owner-only");
            return false;
        }

        Location loc = actor.getLocation();
        String worldName = loc.getWorld().getName();
        if (this.module.teamConfig().isBlockedSetHomeWorld(worldName) && !actor.hasPermission("sealcore.admin")) {
            this.sendError(actor, "team.home-world-blocked", Placeholder.unparsed("world", worldName));
            return false;
        }

        TeamHome home = new TeamHome(worldName, loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        this.module.store().updateHome(team.id(), home);
        this.core.lang().send(actor, "team.home-set");
        actor.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        return true;
    }

    public boolean deleteTeamHome(@NotNull Player actor) {
        if (!this.module.isActive()) return false;
        TeamRecord team = this.requireTeam(actor);
        if (team == null) return false;
        if (!team.isOwner(actor.getUniqueId())) {
            this.sendError(actor, "team.home-owner-only");
            return false;
        }
        if (team.home() == null) {
            this.sendError(actor, "team.home-not-set");
            return false;
        }
        this.module.store().updateHome(team.id(), null);
        this.core.lang().send(actor, "team.home-deleted", Placeholder.unparsed("team", team.name()));
        actor.playSound(actor.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.5f, 1.3f);
        return true;
    }

    public void teleportTeamHome(@NotNull Player player) {
        if (!this.module.isActive()) return;
        TeamRecord team = this.requireTeam(player);
        if (team == null) return;
        if (!team.hasPermission(player.getUniqueId(), TeamPermission.USE_HOME)) {
            this.sendError(player, "team.no-permission");
            return;
        }
        TeamHome home = team.home();
        if (home == null) {
            this.sendError(player, "team.home-not-set");
            return;
        }
        World world = Bukkit.getWorld(home.worldName());
        if (world == null) {
            this.sendError(player, "team.home-world-missing");
            return;
        }

        WarmupService warmup = this.core.warmup();
        if (warmup.isInCombatBlocked(player)) {
            warmup.sendCombatBlocked(player);
            return;
        }

        if (this.module.teamConfig().bypassesWarmup(player.getWorld().getName())) {
            if (warmup.isWarmingUp(player.getUniqueId())) {
                this.sendError(player, "core.warmup.already-teleporting");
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
            this.sendError(player, "team.home-world-missing");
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

    private int cacheOwnerMaxMembers(@NotNull Player player) {
        TeamConfig.LimitsConfig limits = this.module.teamConfig().limits();
        String prefix = limits.sizePermissionPrefix();
        boolean wildcard = player.isOp()
            || player.hasPermission("sealcore.admin")
            || player.hasPermission(prefix + "*");
        int resolved = resolveMaxMembers(
            limits.defaultMaxMembers(),
            limits.maxMembersCap(),
            wildcard,
            size -> player.hasPermission(prefix + size)
        );
        this.ownerMaxMembersCache.put(player.getUniqueId(), resolved);
        return resolved;
    }

    public int resolveMaxMembers(@NotNull TeamRecord team) {
        TeamConfig.LimitsConfig limits = this.module.teamConfig().limits();
        Player onlineOwner = Bukkit.getPlayer(team.ownerId());
        if (onlineOwner != null && this.core.scheduler().owns(onlineOwner)) {
            return this.cacheOwnerMaxMembers(onlineOwner);
        }
        return this.ownerMaxMembersCache.getOrDefault(team.ownerId(), limits.defaultMaxMembers());
    }

    public static int resolveMaxMembers(
        int defaultMax,
        int cap,
        boolean hasWildcardOrAdmin,
        @NotNull IntPredicate hasSizePerm
    ) {
        int clampedCap = Math.clamp(cap, 2, 100);
        int clampedDef = Math.clamp(defaultMax, 2, clampedCap);
        if (hasWildcardOrAdmin) {
            return clampedCap;
        }
        for (int size = clampedCap; size >= 2; size--) {
            if (hasSizePerm.test(size)) {
                return size;
            }
        }
        return clampedDef;
    }

    @NotNull
    public static List<TeamMember> filterAndSortMembers(
        @NotNull Collection<TeamMember> members,
        @NotNull SortMode mode,
        @Nullable String searchQuery,
        @NotNull Predicate<UUID> isOnline
    ) {
        String filter = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<TeamMember> list = new ArrayList<>();
        for (TeamMember m : members) {
            if (filter.isEmpty() || m.lastKnownName().toLowerCase(Locale.ROOT).contains(filter)) {
                list.add(m);
            }
        }

        Comparator<TeamMember> comparator = switch (mode) {
            case JOINED_AT -> Comparator.comparingLong(TeamMember::joinedAt)
                .thenComparing(TeamMember::lastKnownName, String.CASE_INSENSITIVE_ORDER);
            case ONLINE -> Comparator.<TeamMember>comparingInt(m -> isOnline.test(m.playerId()) ? 0 : 1)
                .thenComparingLong(TeamMember::joinedAt)
                .thenComparing(TeamMember::lastKnownName, String.CASE_INSENSITIVE_ORDER);
            case NAME_ASC -> Comparator.comparing(TeamMember::lastKnownName, String.CASE_INSENSITIVE_ORDER)
                .thenComparingLong(TeamMember::joinedAt);
            case NAME_DESC -> Comparator.comparing(TeamMember::lastKnownName, String.CASE_INSENSITIVE_ORDER).reversed()
                .thenComparingLong(TeamMember::joinedAt);
        };
        list.sort(comparator);
        return list;
    }

    public static int totalPages(int totalItems, int pageSize) {
        int safeSize = Math.max(1, pageSize);
        return Math.max(1, (totalItems + safeSize - 1) / safeSize);
    }

    @NotNull
    public static <T> List<T> pageSlice(@NotNull List<T> items, int page, int pageSize) {
        int safeSize = Math.max(1, pageSize);
        int maxPage = totalPages(items.size(), safeSize);
        int clampedPage = Math.clamp(page, 1, maxPage);
        int from = (clampedPage - 1) * safeSize;
        int to = Math.min(items.size(), from + safeSize);
        return items.subList(from, to);
    }

    @Nullable
    public static TeamMember findMemberByName(@NotNull TeamRecord team, @NotNull String name) {
        String clean = name.trim();
        for (TeamMember m : team.members().values()) {
            if (m.lastKnownName().equalsIgnoreCase(clean)) {
                return m;
            }
        }
        return null;
    }

    public boolean isOnline(@NotNull UUID playerId) {
        Player p = Bukkit.getPlayer(playerId);
        return p != null && p.isOnline();
    }

    @Nullable
    public TeamRecord requireTeam(@NotNull Player player) {
        TeamRecord team = this.module.store().teamOf(player.getUniqueId());
        if (team == null) {
            this.sendError(player, "team.not-in-team");
        }
        return team;
    }

    public void broadcastTeam(
        @NotNull TeamRecord team,
        @Nullable UUID exceptId,
        @NotNull String langKey,
        @NotNull TagResolver... resolvers
    ) {
        for (UUID memberId : team.members().keySet()) {
            if (memberId.equals(exceptId)) continue;
            Player online = Bukkit.getPlayer(memberId);
            if (online != null && online.isOnline()) {
                this.core.scheduler().entity(online, () -> this.core.lang().send(online, langKey, resolvers));
            }
        }
    }

    @NotNull
    public List<String> pendingInvitesFor(@NotNull UUID playerId) {
        Map<String, PendingInvite> map = this.invitesByTarget.get(playerId);
        if (map == null || map.isEmpty()) return List.of();
        long now = System.currentTimeMillis();
        return map.values().stream()
            .filter(inv -> inv.expiresAtMs() >= now)
            .map(PendingInvite::teamName)
            .sorted()
            .toList();
    }

    public void sendError(@NotNull Player player, @NotNull String key, @NotNull TagResolver... resolvers) {
        this.core.lang().send(player, key, resolvers);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
    }

    public void clearAllRuntimeState() {
        this.invitesByTarget.clear();
        this.inviteCooldowns.clear();
        this.ownerMaxMembersCache.clear();
        this.teamChatToggled.clear();
    }
}
