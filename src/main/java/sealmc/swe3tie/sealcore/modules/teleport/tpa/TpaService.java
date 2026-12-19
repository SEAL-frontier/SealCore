package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.teleport.WarmupService;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Coordinates TPA requests, validation, acceptance/decline/cancel, and Folia-safe live teleportation.
 */
public final class TpaService {

    private final TpaSubmodule submodule;
    private final SealCore core;
    private final TpaRequestStore store = new TpaRequestStore();
    private final Map<UUID, UUID> activeDestinationByTeleportee = new ConcurrentHashMap<>();

    public TpaService(@NotNull TpaSubmodule submodule) {
        this.submodule = submodule;
        this.core = submodule.parent().core();
    }

    public boolean canPrepareSend(@NotNull Player sender, @NotNull Player target) {
        if (!this.isSubmoduleActive()) return false;
        if (sender.getUniqueId().equals(target.getUniqueId())) {
            this.sendErrorWithSound(sender, "teleport.tpa.self");
            return false;
        }
        if (!target.isOnline()) {
            this.sendErrorWithSound(sender, "teleport.tpa.target-offline", Placeholder.unparsed("player", target.getName()));
            return false;
        }

        WarmupService warmup = this.core.warmup();
        if (warmup.isInCombatBlocked(sender)) {
            warmup.sendCombatBlocked(sender);
            return false;
        }

        TpaConfig cfg = this.submodule.config();
        boolean bypassCooldown = sender.isOp()
            || sender.hasPermission("sealcore.admin")
            || sender.hasPermission(cfg.bypassPermission());
        if (!bypassCooldown && cfg.cooldownSeconds() > 0L) {
            long remaining = this.store.remainingCooldownSeconds(sender.getUniqueId(), cfg.cooldownSeconds(), System.currentTimeMillis());
            if (remaining > 0L) {
                this.sendErrorWithSound(sender, "teleport.tpa.cooldown", Placeholder.unparsed("seconds", String.valueOf(remaining)));
                return false;
            }
        }
        return true;
    }

    public void sendRequest(@NotNull Player sender, @NotNull Player target, @NotNull TpaType type) {
        if (!this.canPrepareSend(sender, target)) return;

        TpaConfig cfg = this.submodule.config();
        long now = System.currentTimeMillis();
        long expiresAt = now + cfg.requestTimeoutSeconds() * 1000L;

        TpaRequestStore.TpaRequest req = new TpaRequestStore.TpaRequest(
            sender.getUniqueId(),
            sender.getName(),
            target.getUniqueId(),
            target.getName(),
            type,
            now,
            expiresAt
        );
        this.store.put(req);

        boolean bypassCooldown = sender.isOp()
            || sender.hasPermission("sealcore.admin")
            || sender.hasPermission(cfg.bypassPermission());
        if (!bypassCooldown && cfg.cooldownSeconds() > 0L) {
            this.store.markCooldown(sender.getUniqueId(), now);
        }

        String senderKey = type == TpaType.TPA ? "teleport.tpa.sent.tpa-chat" : "teleport.tpa.sent.tpahere-chat";
        this.runOnEntity(sender, () -> {
            this.core.lang().send(sender, senderKey, Placeholder.unparsed("player", target.getName()));
            this.core.lang().sendActionBar(sender, "teleport.tpa.sent.actionbar");
        });

        String receiverKey = type == TpaType.TPA ? "teleport.tpa.received.tpa-chat" : "teleport.tpa.received.tpahere-chat";
        String senderName = sender.getName();
        String acceptCmd = cfg.tpacceptCommand().name();
        this.runOnEntity(target, () -> {
            Component msg = this.core.lang().component(receiverKey, target, Placeholder.unparsed("player", senderName))
                .clickEvent(ClickEvent.runCommand("/" + acceptCmd + " " + senderName))
                .hoverEvent(HoverEvent.showText(this.core.lang().component("teleport.tpa.received.hover", target)));
            target.sendMessage(msg);
        });
    }

    public void declineRequest(@NotNull Player receiver, @NotNull UUID senderId) {
        TpaRequestStore.TpaRequest removed = this.store.remove(senderId, receiver.getUniqueId());
        if (removed == null) return;
        this.runOnEntity(receiver, () ->
            this.core.lang().send(receiver, "teleport.tpa.declined", Placeholder.unparsed("player", removed.senderName()))
        );
        Player sender = Bukkit.getPlayer(senderId);
        if (sender != null && sender.isOnline()) {
            this.runOnEntity(sender, () ->
                this.core.lang().send(sender, "teleport.tpa.declined-sender", Placeholder.unparsed("player", receiver.getName()))
            );
        }
    }

    public void cancelRequest(@NotNull Player sender, @Nullable String targetName) {
        if (!this.isSubmoduleActive()) return;
        long now = System.currentTimeMillis();
        TpaRequestStore.TpaRequest req = targetName == null || targetName.isBlank()
            ? this.store.latestOutgoing(sender.getUniqueId(), now)
            : this.store.outgoingTo(sender.getUniqueId(), targetName, now);

        if (req == null) {
            if (targetName == null || targetName.isBlank()) {
                this.sendErrorWithSound(sender, "teleport.tpa.no-outgoing");
            } else {
                this.sendErrorWithSound(sender, "teleport.tpa.no-outgoing-to", Placeholder.unparsed("player", targetName));
            }
            return;
        }

        if (this.store.remove(req.senderId(), req.receiverId()) == null) {
            this.sendErrorWithSound(sender, "teleport.tpa.no-outgoing");
            return;
        }

        this.runOnEntity(sender, () ->
            this.core.lang().send(sender, "teleport.tpa.cancelled.sender", Placeholder.unparsed("player", req.receiverName()))
        );

        Player receiver = Bukkit.getPlayer(req.receiverId());
        if (receiver != null && receiver.isOnline()) {
            this.runOnEntity(receiver, () ->
                this.core.lang().send(receiver, "teleport.tpa.cancelled.receiver", Placeholder.unparsed("player", req.senderName()))
            );
        }
    }

    public void acceptRequest(@NotNull Player receiver, @NotNull UUID senderId) {
        if (!this.isSubmoduleActive()) return;
        long now = System.currentTimeMillis();
        TpaRequestStore.TpaRequest req = this.store.incomingFrom(receiver.getUniqueId(), senderId, now);
        if (req == null) {
            this.sendErrorWithSound(receiver, "teleport.tpa.no-request");
            return;
        }

        Player sender = Bukkit.getPlayer(senderId);
        if (sender == null || !sender.isOnline()) {
            this.store.remove(senderId, receiver.getUniqueId());
            this.sendErrorWithSound(receiver, "teleport.tpa.target-offline", Placeholder.unparsed("player", req.senderName()));
            return;
        }

        Player teleportee = req.type() == TpaType.TPA ? sender : receiver;
        Player destination = req.type() == TpaType.TPA ? receiver : sender;
        WarmupService warmup = this.core.warmup();

        if (warmup.isInCombatBlocked(teleportee)) {
            if (teleportee.getUniqueId().equals(receiver.getUniqueId())) {
                warmup.sendCombatBlocked(receiver);
            } else {
                this.sendErrorWithSound(receiver, "teleport.tpa.target-in-combat", Placeholder.unparsed("player", sender.getName()));
            }
            return;
        }

        if (warmup.isInCombatBlocked(destination)) {
            if (destination.getUniqueId().equals(receiver.getUniqueId())) {
                warmup.sendCombatBlocked(receiver);
            } else {
                this.sendErrorWithSound(receiver, "teleport.tpa.target-in-combat", Placeholder.unparsed("player", sender.getName()));
            }
            return;
        }

        if (warmup.isWarmingUp(teleportee.getUniqueId())) {
            if (teleportee.getUniqueId().equals(receiver.getUniqueId())) {
                this.sendErrorWithSound(receiver, "core.warmup.already-teleporting");
            } else {
                this.sendErrorWithSound(receiver, "teleport.tpa.target-already-teleporting",
                    Placeholder.unparsed("player", teleportee.getName()));
            }
            return;
        }

        if (this.store.remove(senderId, receiver.getUniqueId()) == null) {
            this.sendErrorWithSound(receiver, "teleport.tpa.no-request");
            return;
        }

        UUID teleporteeId = teleportee.getUniqueId();
        UUID destId = destination.getUniqueId();
        String destName = destination.getName();
        this.activeDestinationByTeleportee.put(teleporteeId, destId);

        boolean started = warmup.begin(
            "tpa",
            teleportee,
            null,
            tpPlayer -> this.executeLiveTeleport(tpPlayer, destId, destName),
            () -> this.activeDestinationByTeleportee.remove(teleporteeId)
        );
        if (!started) {
            this.activeDestinationByTeleportee.remove(teleporteeId);
            return;
        }

        this.runOnEntity(receiver, () ->
            this.core.lang().send(receiver, "teleport.tpa.accepted.receiver", Placeholder.unparsed("player", sender.getName()))
        );
        this.runOnEntity(sender, () ->
            this.core.lang().send(sender, "teleport.tpa.accepted.sender", Placeholder.unparsed("player", receiver.getName()))
        );
    }

    private void executeLiveTeleport(@NotNull Player teleportee, @NotNull UUID destId, @NotNull String fallbackDestName) {
        this.activeDestinationByTeleportee.remove(teleportee.getUniqueId());
        if (!this.isSubmoduleActive() || !teleportee.isOnline()) return;

        Player destPlayer = Bukkit.getPlayer(destId);
        if (destPlayer == null || !destPlayer.isOnline()) {
            this.sendErrorWithSound(teleportee, "teleport.tpa.target-offline", Placeholder.unparsed("player", fallbackDestName));
            return;
        }

        WarmupService warmup = this.core.warmup();
        this.core.scheduler().entity(destPlayer, () -> {
            if (!this.isSubmoduleActive() || !teleportee.isOnline()) return;
            if (!destPlayer.isOnline()) {
                this.sendErrorWithSound(teleportee, "teleport.tpa.target-offline", Placeholder.unparsed("player", fallbackDestName));
                return;
            }
            if (warmup.isInCombatBlocked(teleportee)) {
                this.runOnEntity(teleportee, () -> warmup.sendCombatBlocked(teleportee));
                return;
            }
            if (warmup.isInCombatBlocked(destPlayer)) {
                this.sendErrorWithSound(teleportee, "teleport.tpa.target-in-combat", Placeholder.unparsed("player", destPlayer.getName()));
                return;
            }

            Location destLoc = destPlayer.getLocation().clone();
            String destName = destPlayer.getName();
            teleportee.teleportAsync(destLoc).whenComplete((ok, err) -> {
                if (err == null && Boolean.TRUE.equals(ok)) {
                    this.runOnEntity(teleportee, () -> {
                        this.core.lang().send(teleportee, "teleport.tpa.teleported.chat", Placeholder.unparsed("player", destName));
                        this.core.lang().sendActionBar(teleportee, "teleport.tpa.teleported.actionbar");
                        teleportee.playSound(teleportee.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                    });
                } else if (err != null) {
                    this.core.getLogger().log(Level.WARNING, "TPA teleportAsync failed for " + teleportee.getName(), err);
                }
            });
        }, () -> {
            if (teleportee.isOnline()) {
                this.sendErrorWithSound(teleportee, "teleport.tpa.target-offline", Placeholder.unparsed("player", fallbackDestName));
            }
        });
    }

    @Nullable
    public TpaRequestStore.TpaRequest findLatestIncoming(@NotNull UUID receiverId) {
        return this.store.latestIncoming(receiverId, System.currentTimeMillis());
    }

    @Nullable
    public TpaRequestStore.TpaRequest findIncomingFrom(@NotNull UUID receiverId, @NotNull String senderName) {
        return this.store.incomingFrom(receiverId, senderName, System.currentTimeMillis());
    }

    @NotNull
    public List<String> incomingSenders(@NotNull UUID receiverId) {
        return this.store.incomingSenders(receiverId, System.currentTimeMillis());
    }

    @NotNull
    public List<String> outgoingTargets(@NotNull UUID senderId) {
        return this.store.outgoingTargets(senderId, System.currentTimeMillis());
    }

    public void tickMaintenance() {
        if (!this.isSubmoduleActive()) return;
        long now = System.currentTimeMillis();
        this.store.purgeExpired(now);
        this.store.purgeExpiredCooldowns(this.submodule.config().cooldownSeconds(), now);

        WarmupService warmup = this.core.warmup();
        for (Map.Entry<UUID, UUID> entry : this.activeDestinationByTeleportee.entrySet()) {
            UUID teleporteeId = entry.getKey();
            UUID destId = entry.getValue();
            Player dest = Bukkit.getPlayer(destId);
            if (dest == null || !dest.isOnline()) {
                if (this.activeDestinationByTeleportee.remove(teleporteeId, destId)) {
                    warmup.cancel(teleporteeId, WarmupService.CancelReason.DISABLED);
                    Player tp = Bukkit.getPlayer(teleporteeId);
                    if (tp != null && tp.isOnline()) {
                        this.sendErrorWithSound(tp, "teleport.tpa.target-offline",
                            Placeholder.unparsed("player", dest != null ? dest.getName() : "?"));
                    }
                }
            } else if (warmup.isInCombatBlocked(dest)) {
                if (this.activeDestinationByTeleportee.remove(teleporteeId, destId)) {
                    warmup.cancel(teleporteeId, WarmupService.CancelReason.DISABLED);
                    Player tp = Bukkit.getPlayer(teleporteeId);
                    if (tp != null && tp.isOnline()) {
                        this.sendErrorWithSound(tp, "teleport.tpa.target-in-combat", Placeholder.unparsed("player", dest.getName()));
                    }
                }
            }
        }
    }

    public void onPlayerQuit(@NotNull UUID playerId, @NotNull String playerName) {
        this.store.removeAllForPlayer(playerId);
        this.activeDestinationByTeleportee.remove(playerId);

        WarmupService warmup = this.core.warmup();
        for (Map.Entry<UUID, UUID> entry : this.activeDestinationByTeleportee.entrySet()) {
            if (entry.getValue().equals(playerId)) {
                UUID teleporteeId = entry.getKey();
                if (this.activeDestinationByTeleportee.remove(teleporteeId, playerId)) {
                    warmup.cancel(teleporteeId, WarmupService.CancelReason.DISABLED);
                    Player tp = Bukkit.getPlayer(teleporteeId);
                    if (tp != null && tp.isOnline()) {
                        this.sendErrorWithSound(tp, "teleport.tpa.target-offline", Placeholder.unparsed("player", playerName));
                    }
                }
            }
        }
    }

    public void clearAll() {
        this.store.clear();
        this.activeDestinationByTeleportee.clear();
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
