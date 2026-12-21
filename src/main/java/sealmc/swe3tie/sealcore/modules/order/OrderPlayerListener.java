package sealmc.swe3tie.sealcore.modules.order;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.jetbrains.annotations.NotNull;

/**
 * Handles offline delivery notifications on join and runtime session cleanup on quit/death.
 */
public final class OrderPlayerListener implements Listener {

    private final OrderModule module;

    public OrderPlayerListener(@NotNull OrderModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        if (!this.module.isActive()) return;
        this.module.service().deliverOfflineNotifications(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        Player player = event.getPlayer();
        this.flushDeliverIfOpen(player);
        this.module.inputs().clearPlayer(player.getUniqueId());
        this.module.service().evictPlayerState(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(@NotNull PlayerDeathEvent event) {
        Player player = event.getPlayer();
        Inventory top = player.getOpenInventory().getTopInventory();
        if (top.getHolder() instanceof OrderDeliverGui.Holder holder && holder.markProcessed()) {
            // Returns must land in the event's drop list while it is still being built; anything the
            // async delivery path hands back afterwards is dropped at the death location instead.
            OrderDeathReturns returns = new OrderDeathReturns(this.module.core().scheduler(), event);
            try {
                this.module.service().processDelivery(player, holder.orderId(), top, returns);
            } finally {
                returns.close();
            }
        }
        this.module.inputs().clearPlayer(player.getUniqueId());
    }

    private void flushDeliverIfOpen(@NotNull Player player) {
        Inventory top = player.getOpenInventory().getTopInventory();
        if (top.getHolder() instanceof OrderDeliverGui.Holder holder && holder.markProcessed()) {
            this.module.service().processDelivery(player, holder.orderId(), top);
        }
    }
}
