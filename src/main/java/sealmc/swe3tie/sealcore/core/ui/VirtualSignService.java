package sealmc.swe3tie.sealcore.core.ui;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.Hook;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Shared virtual sign input service used across modules ({@code home} rename, {@code team} search, etc.).
 * Delegates to PacketEvents when available and returns {@code false} from {@link #open} when absent so
 * callers can fall back to timed chat prompts cleanly.
 */
public final class VirtualSignService {

    interface SignBridge {
        void register();

        void unregister();

        void open(
            @NotNull Player player,
            @NotNull List<String> lines,
            long timeoutSeconds,
            @NotNull Consumer<String> onInput,
            @NotNull Runnable onTimeout
        );

        void clearPlayer(@NotNull UUID playerId);

        void clearAll();
    }

    private final SealCore core;
    @Nullable
    private volatile SignBridge bridge;

    public VirtualSignService(@NotNull SealCore core) {
        this.core = core;
    }

    public void refresh() {
        if (this.core.hooks().isAvailable(Hook.PACKETEVENTS)) {
            if (this.bridge == null) {
                VirtualSignPacketBridge created = new VirtualSignPacketBridge(this.core);
                created.register();
                this.bridge = created;
            }
        } else {
            this.shutdown();
        }
    }

    public boolean isSupported() {
        return this.bridge != null && this.core.hooks().isAvailable(Hook.PACKETEVENTS);
    }

    public boolean open(
        @NotNull Player player,
        @NotNull List<String> lines,
        long timeoutSeconds,
        @NotNull Consumer<String> onInput,
        @NotNull Runnable onTimeout
    ) {
        SignBridge current = this.bridge;
        if (current == null || !this.core.hooks().isAvailable(Hook.PACKETEVENTS)) {
            return false;
        }
        current.open(player, lines, timeoutSeconds, onInput, onTimeout);
        return true;
    }

    public void clearPlayer(@NotNull UUID playerId) {
        SignBridge current = this.bridge;
        if (current != null) {
            current.clearPlayer(playerId);
        }
    }

    public void clearAll() {
        SignBridge current = this.bridge;
        if (current != null) {
            current.clearAll();
        }
    }

    public void shutdown() {
        SignBridge current = this.bridge;
        if (current != null) {
            this.bridge = null;
            current.unregister();
        }
    }
}
