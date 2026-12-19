package sealmc.swe3tie.sealcore.modules.misc;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.jetbrains.annotations.NotNull;

/**
 * Handles clicks and blocks item movement/dragging inside {@link GuideGui}.
 */
public final class GuideListener implements Listener {

    private final MiscModule module;

    public GuideListener(@NotNull MiscModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof GuideGui.Holder holder)) return;

        event.setCancelled(true);
        if (!this.module.isActive()) {
            event.getWhoClicked().closeInventory();
            return;
        }
        if (event.getClickedInventory() != top) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int rawSlot = event.getRawSlot();
        GuideGuiConfig.GuideSlotItem entry = holder.config().items().get(rawSlot);
        if (entry == null) return;

        String command = event.isRightClick() && !entry.rightCommand().isEmpty()
            ? entry.rightCommand()
            : entry.leftCommand();

        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
        if (command.isEmpty()) return;

        player.closeInventory();
        this.module.core().scheduler().entity(player, () -> {
            if (this.module.isActive() && player.isOnline()) {
                player.performCommand(command);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof GuideGui.Holder) {
            event.setCancelled(true);
        }
    }
}
