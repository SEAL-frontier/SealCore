package sealmc.swe3tie.sealcore.core.ui;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;

import java.util.function.Consumer;

/**
 * Shared GUI lifecycle helpers.
 * <p>
 * Every module used to carry its own {@code closeAll} loop, and the copies disagreed about Folia
 * safety: some called {@link Player#closeInventory()} straight from whatever thread disabled the
 * module. These helpers always hop to the player's owning region thread first.
 */
public final class GuiSupport {

    private GuiSupport() {
    }

    /** Closes the GUI of every online player whose top inventory uses {@code holderClass}. */
    public static <T extends InventoryHolder> void closeAll(@NotNull SealCore core, @NotNull Class<T> holderClass) {
        closeAll(core, holderClass, null);
    }

    /**
     * Closes the GUI of every online player whose top inventory uses {@code holderClass}.
     *
     * @param beforeClose invoked on the owning region thread with the holder before closing, so GUIs
     *                    can suppress their own close-reopen/close-return behaviour
     */
    public static <T extends InventoryHolder> void closeAll(
        @NotNull SealCore core,
        @NotNull Class<T> holderClass,
        @Nullable Consumer<T> beforeClose
    ) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Runnable close = () -> {
                Inventory top = player.getOpenInventory().getTopInventory();
                InventoryHolder holder = top.getHolder();
                if (!holderClass.isInstance(holder)) return;
                if (beforeClose != null) beforeClose.accept(holderClass.cast(holder));
                player.closeInventory();
            };
            if (core.scheduler().owns(player)) {
                close.run();
            } else {
                core.scheduler().entity(player, close);
            }
        }
    }
}
