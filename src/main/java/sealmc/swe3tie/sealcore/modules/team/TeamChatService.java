package sealmc.swe3tie.sealcore.modules.team;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Team chat routing and per-player chat toggle state. */
public final class TeamChatService implements Listener {

    private final TeamModule module;
    private final SealCore core;
    private final Set<UUID> teamChatToggled = ConcurrentHashMap.newKeySet();

    public TeamChatService(@NotNull TeamModule module) {
        this.module = module;
        this.core = module.core();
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
        TeamRecord team = this.module.service().requireTeam(player);
        if (team == null) return;
        if (!team.hasPermission(player.getUniqueId(), TeamPermission.TEAM_CHAT)) {
            this.module.service().sendError(player, "team.no-permission");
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

    void clear(@NotNull UUID playerId) {
        this.teamChatToggled.remove(playerId);
    }

    void clearAll() {
        this.teamChatToggled.clear();
    }
}
