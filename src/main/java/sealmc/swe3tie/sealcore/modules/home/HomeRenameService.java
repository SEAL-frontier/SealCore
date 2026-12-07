package sealmc.swe3tie.sealcore.modules.home;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.scheduler.SealTask;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

/**
 * Handles home renaming via PacketEvents virtual sign when available, falling back to
 * a timed chat input prompt otherwise.
 */
public final class HomeRenameService implements Listener {

    /**
     * Abstraction isolating PacketEvents sign implementation from core/module linkage.
     */
    interface SignOpener {
        void open(
            @NotNull Player player,
            int slot,
            @NotNull List<String> lines,
            long timeoutSeconds,
            @NotNull Consumer<String> onInput,
            @NotNull Runnable onTimeout
        );

        void clearPlayer(@NotNull UUID playerId);

        void clearAll();

        void unregister();
    }

    private static final class PendingChatRename {
        final int slot;
        volatile SealTask timeoutTask;

        PendingChatRename(int slot) {
            this.slot = slot;
        }
    }

    private final HomeModule module;
    private final SealCore core;
    private final ConcurrentMap<UUID, PendingChatRename> pendingChat = new ConcurrentHashMap<>();
    @Nullable
    private volatile SignOpener signOpener;

    public HomeRenameService(@NotNull HomeModule module) {
        this.module = module;
        this.core = module.core();
    }

    public void setSignOpener(@Nullable SignOpener signOpener) {
        SignOpener previous = this.signOpener;
        if (previous != null && previous != signOpener) {
            previous.unregister();
        }
        this.signOpener = signOpener;
    }

    public void startRename(@NotNull Player player, @NotNull HomeEntry entry) {
        if (!this.module.isActive()) return;
        UUID playerId = player.getUniqueId();
        this.clearPlayer(playerId);

        HomeConfig.RenameConfig renameCfg = this.module.homeConfig().rename();
        SignOpener opener = this.signOpener;

        player.closeInventory();

        if (renameCfg.preferVirtualSign() && opener != null) {
            opener.open(
                player,
                entry.slot(),
                renameCfg.signLines(),
                renameCfg.timeoutSeconds(),
                rawInput -> this.applyRenameInput(player, entry.slot(), rawInput, false),
                () -> {
                    if (!this.module.isActive() || !player.isOnline()) return;
                    this.core.lang().send(player, "home.rename-timeout");
                    HomeGui.open(player, this.module);
                }
            );
            return;
        }

        PendingChatRename session = new PendingChatRename(entry.slot());
        this.pendingChat.put(playerId, session);
        this.core.lang().send(
            player,
            "home.rename-prompt",
            Placeholder.unparsed("name", entry.displayName())
        );

        session.timeoutTask = this.core.scheduler().entityLater(player, () -> {
            if (!this.pendingChat.remove(playerId, session)) return;
            if (!this.module.isActive() || !player.isOnline()) return;
            this.core.lang().send(player, "home.rename-timeout");
            HomeGui.open(player, this.module);
        }, null, renameCfg.timeoutSeconds() * 20L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(@NotNull AsyncChatEvent event) {
        Player player = event.getPlayer();
        PendingChatRename session = this.pendingChat.remove(player.getUniqueId());
        if (session == null) return;

        event.setCancelled(true);
        if (session.timeoutTask != null) {
            session.timeoutTask.cancel();
        }

        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        this.core.scheduler().entity(player, () -> {
            if (!this.module.isActive() || !player.isOnline()) return;
            this.applyRenameInput(player, session.slot, text, true);
        });
    }

    private void applyRenameInput(
        @NotNull Player player,
        int slot,
        @NotNull String rawInput,
        boolean isChatFallback
    ) {
        if (!this.module.isActive() || !player.isOnline()) return;

        String trimmed = rawInput.trim();
        if (isChatFallback && trimmed.equalsIgnoreCase("cancel")) {
            this.core.lang().send(player, "home.rename-cancelled");
            HomeGui.open(player, this.module);
            return;
        }

        String candidate = isChatFallback && trimmed.equalsIgnoreCase("reset") ? "" : rawInput;
        HomeNameValidator.Result validation = HomeNameValidator.validate(candidate);
        if (!validation.isValid()) {
            this.core.lang().send(player, "home.rename-invalid");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            HomeGui.open(player, this.module);
            return;
        }

        HomeStore store = this.module.store();
        HomeEntry current = store.getSlot(player.getUniqueId(), slot);
        if (current == null) {
            HomeGui.open(player, this.module);
            return;
        }

        String normalizedName = validation.normalizedName();
        if (normalizedName != null) {
            Map<Integer, HomeEntry> existing = store.cachedHomes(player.getUniqueId());
            if (HomeNameValidator.isDuplicateName(existing, slot, normalizedName)) {
                this.core.lang().send(player, "home.rename-duplicate", Placeholder.unparsed("name", normalizedName));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                HomeGui.open(player, this.module);
                return;
            }
        }

        HomeEntry updated = current.withName(normalizedName, System.currentTimeMillis());
        store.save(updated);

        if (normalizedName == null) {
            this.core.lang().send(player, "home.rename-reset", Placeholder.unparsed("name", String.valueOf(slot)));
        } else {
            this.core.lang().send(player, "home.renamed", Placeholder.unparsed("name", normalizedName));
        }
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        HomeGui.open(player, this.module);
    }

    public void clearPlayer(@NotNull UUID playerId) {
        PendingChatRename removed = this.pendingChat.remove(playerId);
        if (removed != null && removed.timeoutTask != null) {
            removed.timeoutTask.cancel();
        }
        SignOpener opener = this.signOpener;
        if (opener != null) {
            opener.clearPlayer(playerId);
        }
    }

    public void clearAll() {
        for (PendingChatRename session : this.pendingChat.values()) {
            if (session.timeoutTask != null) {
                session.timeoutTask.cancel();
            }
        }
        this.pendingChat.clear();
        SignOpener opener = this.signOpener;
        if (opener != null) {
            opener.clearAll();
        }
    }
}
