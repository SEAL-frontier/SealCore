package sealmc.swe3tie.sealcore.modules.order;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Consumer;

/**
 * Pure dispatch policy for items returned while a player is dying.
 * <p>
 * While the {@link org.bukkit.event.entity.PlayerDeathEvent} is still open, returned items belong
 * in the event's keep or drop list. Once {@link #close()} has run, the server has already collected
 * those lists, so late returns must be dropped at the recorded death location instead.
 */
final class OrderDeathReturnPolicy {

    private volatile boolean closed;

    <T> void dispatch(
        @NotNull List<T> items,
        boolean keepInventory,
        @NotNull Consumer<List<T>> itemsToKeep,
        @NotNull Consumer<List<T>> drops,
        @NotNull Consumer<List<T>> dropAtDeathLocation
    ) {
        if (items.isEmpty()) return;
        if (this.closed) {
            dropAtDeathLocation.accept(items);
            return;
        }
        if (keepInventory) {
            itemsToKeep.accept(items);
        } else {
            drops.accept(items);
        }
    }

    void close() {
        this.closed = true;
    }

    boolean isClosed() {
        return this.closed;
    }
}
