package sealmc.swe3tie.sealcore.modules.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamMember;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.SortMode;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/**
 * Coordinates team membership lifecycle: create/disband, invites/joins, kicks/leaves,
 * permission toggles, PvP toggle, shared runtime state, and delegates for chat and Team Home.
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
    private final TeamChatService chatService;
    private final TeamHomeService homeService;
    private final ConcurrentMap<UUID, Map<String, PendingInvite>> invitesByTarget = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Long> inviteCooldowns = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Integer> ownerMaxMembersCache = new ConcurrentHashMap<>();

    public TeamService(@NotNull TeamModule module, @NotNull TeamChatService chatService) {
        this.module = module;
        this.core = module.core();
        this.chatService = chatService;
        this.homeService = new TeamHomeService(module, this);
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
        this.chatService.clear(playerId);
        this.inviteCooldowns.keySet().removeIf(k -> k.endsWith(":" + playerId));
        this.module.searchService().clearPlayer(playerId);
        TeamGui.clearViewState(playerId);
    }

    public boolean isTeamChatEnabled(@NotNull UUID playerId) {
        return this.chatService.isTeamChatEnabled(playerId);
    }

    public void toggleTeamChat(@NotNull Player player) {
        this.chatService.toggleTeamChat(player);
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
        this.chatService.clear(player.getUniqueId());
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
            this.chatService.clear(memberId);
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

        this.chatService.clear(targetId);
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
        return this.homeService.setTeamHome(actor);
    }

    public boolean deleteTeamHome(@NotNull Player actor) {
        return this.homeService.deleteTeamHome(actor);
    }

    public void teleportTeamHome(@NotNull Player player) {
        this.homeService.teleportTeamHome(player);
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
        return TeamQueryService.resolveMaxMembers(defaultMax, cap, hasWildcardOrAdmin, hasSizePerm);
    }

    @NotNull
    public static List<TeamMember> filterAndSortMembers(
        @NotNull Collection<TeamMember> members,
        @NotNull SortMode mode,
        @Nullable String searchQuery,
        @NotNull Predicate<UUID> isOnline
    ) {
        return TeamQueryService.filterAndSortMembers(members, mode, searchQuery, isOnline);
    }

    public static int totalPages(int totalItems, int pageSize) {
        return TeamQueryService.totalPages(totalItems, pageSize);
    }

    @NotNull
    public static <T> List<T> pageSlice(@NotNull List<T> items, int page, int pageSize) {
        return TeamQueryService.pageSlice(items, page, pageSize);
    }

    @Nullable
    public static TeamMember findMemberByName(@NotNull TeamRecord team, @NotNull String name) {
        return TeamQueryService.findMemberByName(team, name);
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
        this.chatService.clearAll();
    }
}
