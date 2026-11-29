package sealmc.swe3tie.sealcore.modules.economy.packet;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.modules.economy.EconomyModule;
import sealmc.swe3tie.sealcore.modules.economy.gui.SellInventoryHolder;
import sealmc.swe3tie.sealcore.modules.economy.gui.WorthInventoryHolder;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Listens for inventory interactions to schedule an inventory update on the next tick,
 * and caches player gamemode and open GUI state in thread-safe collections so Netty packet
 * threads never invoke non-thread-safe Bukkit APIs.
 */
public final class WorthInventoryListener implements Listener {

    public record OpenGuiState(int topSize, boolean allBlocked, boolean sellGui, @NotNull Set<Integer> sellSlots) {
        public boolean isGuiSlot(int slot) {
            if (slot < 0 || slot >= this.topSize) return false;
            if (this.sellGui) return !this.sellSlots.contains(slot);
            return this.allBlocked;
        }
    }

    private final EconomyModule module;
    private final Set<UUID> pendingUpdates = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<UUID> creativePlayers = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<UUID, OpenGuiState> openGuis = new ConcurrentHashMap<>();

    public WorthInventoryListener(@NotNull EconomyModule module) {
        this.module = module;
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            Runnable sync = () -> {
                if (player.getGameMode() == GameMode.CREATIVE) {
                    this.creativePlayers.add(uuid);
                }
                Inventory top = player.getOpenInventory().getTopInventory();
                OpenGuiState state = inspectTopInventory(top);
                if (state != null) {
                    this.openGuis.put(uuid, state);
                }
            };
            if (module.core().scheduler().owns(player)) {
                sync.run();
            } else {
                module.core().scheduler().entity(player, sync);
            }
        }
    }

    public boolean isCreative(@NotNull UUID playerId) {
        return this.creativePlayers.contains(playerId);
    }

    public boolean isGuiSlot(@NotNull UUID playerId, int windowId, int slot) {
        if (windowId <= 0) return false;
        OpenGuiState state = this.openGuis.get(playerId);
        return state != null && state.isGuiSlot(slot);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            this.creativePlayers.add(player.getUniqueId());
        } else {
            this.creativePlayers.remove(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        this.creativePlayers.remove(uuid);
        this.openGuis.remove(uuid);
        this.pendingUpdates.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        OpenGuiState state = inspectTopInventory(event.getView().getTopInventory());
        if (state != null) {
            this.openGuis.put(player.getUniqueId(), state);
        } else {
            this.openGuis.remove(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        this.openGuis.remove(event.getPlayer().getUniqueId());
    }

    private static OpenGuiState inspectTopInventory(Inventory top) {
        if (top == null) return null;
        InventoryHolder holder = top.getHolder();
        int size = top.getSize();
        if (holder instanceof WorthInventoryHolder) {
            return new OpenGuiState(size, true, false, Set.of());
        }
        if (holder instanceof SellInventoryHolder sellHolder) {
            if (sellHolder.isProgressGui() || sellHolder.isMultiplierGui()) {
                return new OpenGuiState(size, true, false, Set.of());
            }
            return new OpenGuiState(size, false, true, sellHolder.sellSlots());
        }
        if (holder != null
            && !(holder instanceof Container)
            && !(holder instanceof DoubleChest)
            && !(holder instanceof BlockInventoryHolder)
            && !(holder instanceof Entity)) {
            return new OpenGuiState(size, true, false, Set.of());
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!this.module.worthLoreConfig().enabled()) return;
        if (event.getWhoClicked() instanceof Player player) {
            if (player.getGameMode() == GameMode.CREATIVE) return;
            this.scheduleUpdate(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!this.module.worthLoreConfig().enabled()) return;
        if (event.getWhoClicked() instanceof Player player) {
            if (player.getGameMode() == GameMode.CREATIVE) return;
            this.scheduleUpdate(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        if (event.getNewGameMode() == GameMode.CREATIVE) {
            this.creativePlayers.add(player.getUniqueId());
        } else {
            this.creativePlayers.remove(player.getUniqueId());
        }
        if (!this.module.worthLoreConfig().enabled()) return;
        this.scheduleUpdate(player);
    }

    private void scheduleUpdate(@NotNull Player player) {
        UUID uuid = player.getUniqueId();
        if (!this.pendingUpdates.add(uuid)) {
            return;
        }

        this.module.core().scheduler().entityLater(player, () -> {
            this.pendingUpdates.remove(uuid);
            if (player.isOnline()) {
                player.updateInventory();
            }
        }, () -> this.pendingUpdates.remove(uuid), 1);
    }
}
