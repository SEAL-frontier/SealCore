package sealmc.swe3tie.sealcore.modules.order;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.scheduler.SealScheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Collects items returned by {@link OrderService#processDelivery} while a player is dying.
 * <p>
 * The delivery is persisted asynchronously, so a late failure path can hand items back after the
 * {@link PlayerDeathEvent} has already been consumed by the server. Adding to
 * {@code getDrops()}/{@code getItemsToKeep()} at that point silently loses the items, so once
 * {@link #close()} has run the returns are scheduled on the region owning the recorded death
 * location and dropped there instead.
 * <p>
 * Every mutation of the death event runs while it is still open on the owning region thread;
 * closed-path drops are always scheduled through the region scheduler.
 */
final class OrderDeathReturns implements Consumer<List<ItemStack>> {

    private final SealScheduler scheduler;
    private final PlayerDeathEvent event;
    private final Location deathLocation;
    private final OrderDeathReturnPolicy policy = new OrderDeathReturnPolicy();

    OrderDeathReturns(@NotNull SealScheduler scheduler, @NotNull PlayerDeathEvent event) {
        this.scheduler = scheduler;
        this.event = event;
        this.deathLocation = event.getEntity().getLocation().clone();
    }

    @Override
    public void accept(@NotNull List<ItemStack> items) {
        this.policy.dispatch(
            items,
            this.event.getKeepInventory(),
            this.event.getItemsToKeep()::addAll,
            this.event.getDrops()::addAll,
            this::dropAtDeathLocation
        );
    }

    /**
     * Marks the death event as fully handled. Any later return is dropped in the world because the
     * server has already collected the drop list.
     */
    void close() {
        this.policy.close();
    }

    boolean isClosed() {
        return this.policy.isClosed();
    }

    private void dropAtDeathLocation(@NotNull List<ItemStack> items) {
        World world = this.deathLocation.getWorld();
        if (world == null) return;

        List<ItemStack> valid = new ArrayList<>();
        for (ItemStack item : items) {
            if (item == null || item.getType().isAir() || item.getAmount() <= 0) continue;
            valid.add(item.clone());
        }
        if (valid.isEmpty()) return;

        Location dropLocation = this.deathLocation.clone();
        this.scheduler.at(dropLocation, () -> {
            World dropWorld = dropLocation.getWorld();
            if (dropWorld == null) return;
            for (ItemStack item : valid) {
                dropWorld.dropItemNaturally(dropLocation, item);
            }
        });
    }
}
