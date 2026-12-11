package sealmc.swe3tie.sealcore.modules.auction;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Tracks temporarily staged items while players use the 5-slot Hopper sell GUI or enter a price.
 * Guarantees safe return to inventory (or drop at feet) if the player cancels, closes, dies, or quits.
 */
public final class AuctionSellSessionService {

    private final ConcurrentMap<UUID, ItemStack> stagedItems = new ConcurrentHashMap<>();

    public boolean hasStaged(@NotNull UUID playerId) {
        return this.stagedItems.containsKey(playerId);
    }

    @Nullable
    public ItemStack peekStaged(@NotNull UUID playerId) {
        ItemStack current = this.stagedItems.get(playerId);
        return current == null ? null : current.clone();
    }

    /**
     * Stages {@code nextItem} for {@code player}, returning the previously staged item (if any) back
     * to the player's inventory first.
     */
    public void stage(@NotNull Player player, @NotNull ItemStack nextItem, @NotNull AuctionModule module) {
        UUID playerId = player.getUniqueId();
        ItemStack previous = this.stagedItems.put(playerId, nextItem.clone());
        if (!AuctionItemHelper.isEmpty(previous)) {
            boolean overflowed = AuctionItemHelper.giveOrDrop(player, previous);
            module.core().lang().send(player, "auction.slot-occupied");
            if (overflowed) {
                module.core().lang().send(player, "auction.inventory-full-dropped");
            }
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
    }

    @Nullable
    public ItemStack consumeStaged(@NotNull UUID playerId) {
        return this.stagedItems.remove(playerId);
    }

    public void returnStagedIfPresent(@NotNull Player player, @Nullable AuctionModule module) {
        ItemStack staged = this.stagedItems.remove(player.getUniqueId());
        if (AuctionItemHelper.isEmpty(staged)) return;
        boolean overflowed = AuctionItemHelper.giveOrDrop(player, staged);
        if (overflowed && module != null && module.isActive() && player.isOnline()) {
            module.core().lang().send(player, "auction.inventory-full-dropped");
        }
    }

    public void flushAllOnline() {
        for (UUID playerId : ListKeysCopy()) {
            Player player = org.bukkit.Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                this.returnStagedIfPresent(player, null);
            } else {
                this.stagedItems.remove(playerId);
            }
        }
        this.stagedItems.clear();
    }

    private java.util.List<UUID> ListKeysCopy() {
        return java.util.List.copyOf(this.stagedItems.keySet());
    }
}
