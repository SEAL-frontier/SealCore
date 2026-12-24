package sealmc.swe3tie.sealcore.modules.stats;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Central GUI and player lifecycle listener for the {@code stats} module.
 */
public final class StatsGuiListener implements Listener {

    private final StatsModule module;

    public StatsGuiListener(@NotNull StatsModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!isStatsHolder(holder)) return;

        event.setCancelled(true);
        if (!this.module.isActive()) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= top.getSize()) return;

        if (holder instanceof LeaderboardMainGui.Holder mainHolder) {
            LeaderboardMainGui.handleClick(mainHolder, rawSlot, this.module);
        } else if (holder instanceof LeaderboardDetailGui.Holder detailHolder) {
            LeaderboardDetailGui.handleClick(detailHolder, rawSlot, event.isRightClick(), this.module);
        }
        // StatsGui is display-only.
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!isStatsHolder(top.getHolder())) return;

        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= 0 && rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(@NotNull InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!isStatsHolder(holder)) return;
        if (!this.module.isActive()) return;

        if (holder instanceof LeaderboardDetailGui.Holder detailHolder) {
            if (!detailHolder.shouldReturnOnClose()) return;
            this.module.core().scheduler().entityLater(player, () -> {
                if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                    LeaderboardMainGui.open(player, this.module);
                }
            }, null, 1L);
            return;
        }

        if (holder instanceof StatsGui.Holder statsHolder) {
            StatsSection returnSection = statsHolder.returnSection();
            if (returnSection == null || !statsHolder.shouldReturnOnClose()) return;
            this.module.core().scheduler().entityLater(player, () -> {
                if (this.module.isActive() && player.isOnline() && !player.isDead()) {
                    LeaderboardDetailGui.open(player, returnSection, this.module);
                }
            }, null, 1L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        if (!this.module.isActive()) return;
        Player player = event.getPlayer();
        this.module.core().scheduler().entity(player, () -> {
            if (this.module.isActive() && player.isOnline()) {
                this.module.service().syncPlayer(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        this.module.inputs().clearPlayer(playerId);
        this.module.service().evictViewState(playerId);
        if (this.module.isActive()) {
            this.module.service().syncPlayer(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(@NotNull PlayerDeathEvent event) {
        if (!this.module.isActive()) return;
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        // Sync 1 tick later so vanilla PLAYER_KILLS / DEATHS counters have incremented.
        this.module.core().scheduler().entityLater(victim, () -> {
            if (this.module.isActive() && victim.isOnline()) {
                this.module.service().syncPlayer(victim);
            }
        }, null, 1L);
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            this.module.core().scheduler().entityLater(killer, () -> {
                if (this.module.isActive() && killer.isOnline()) {
                    this.module.service().syncPlayer(killer);
                }
            }, null, 1L);
        }
    }

    private static boolean isStatsHolder(InventoryHolder holder) {
        return holder instanceof StatsGui.Holder
            || holder instanceof LeaderboardMainGui.Holder
            || holder instanceof LeaderboardDetailGui.Holder;
    }
}
