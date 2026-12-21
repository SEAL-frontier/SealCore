package sealmc.swe3tie.sealcore.modules.order;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Consumer;

/**
 * Collects items returned by {@link OrderService#processDelivery} while a player is dying.
 * <p>
 * The delivery is persisted asynchronously, so a late failure path can hand items back after the
 * {@link PlayerDeathEvent} has already been consumed by the server. Adding to
 * {@code getDrops()}/{@code getItemsToKeep()} at that point silently loses the items, so once
 * {@link #close()} has run the returns are dropped at the recorded death location instead.
 * <p>
 * Every method runs on the thread owning the player; the plugin never calls this off-region.
 */
final class OrderDeathReturns implements Consumer<List<ItemStack>> {

    private final PlayerDeathEvent event;
    private final Player player;
    private final Location deathLocation;
    private volatile boolean closed;

    OrderDeathReturns(@NotNull PlayerDeathEvent event) {
        this.event = event;
        this.player = event.getEntity();
        this.deathLocation = this.player.getLocation().clone();
    }

    @Override
    public void accept(@NotNull List<ItemStack> items) {
        if (items.isEmpty()) return;
        if (this.closed) {
            this.dropAtDeathLocation(items);
            return;
        }
        if (this.event.getKeepInventory()) {
            this.event.getItemsToKeep().addAll(items);
        } else {
            this.event.getDrops().addAll(items);
        }
    }

    /**
     * Marks the death event as fully handled. Any later return is dropped in the world because the
     * server has already collected the drop list.
     */
    void close() {
        this.closed = true;
    }

    private void dropAtDeathLocation(@NotNull List<ItemStack> items) {
        for (ItemStack item : items) {
            if (item == null || item.getType().isAir() || item.getAmount() <= 0) continue;
            this.deathLocation.getWorld().dropItemNaturally(this.deathLocation, item);
        }
    }
}
