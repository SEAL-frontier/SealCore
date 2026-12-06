package sealmc.swe3tie.sealcore.modules.teleport.rtp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;

import java.util.Map;

/**
 * 3-row dimension selection GUI for {@code /rtp}.
 */
public final class RtpGui implements Listener {

    public static final class Holder implements InventoryHolder {
        private final Player player;
        private final RtpGuiConfig config;
        private Inventory inventory;

        public Holder(@NotNull Player player, @NotNull RtpGuiConfig config) {
            this.player = player;
            this.config = config;
        }

        @NotNull
        public Player player() {
            return this.player;
        }

        @NotNull
        public RtpGuiConfig config() {
            return this.config;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("RtpGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    private final RtpSubmodule submodule;

    public RtpGui(@NotNull RtpSubmodule submodule) {
        this.submodule = submodule;
    }

    public static void open(@NotNull Player player, @NotNull RtpSubmodule submodule) {
        SealCore core = submodule.parent().core();
        RtpGuiConfig cfg = submodule.guiConfig();
        Component title = core.lang().parse(cfg.title(), player);

        Holder holder = new Holder(player, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        for (Map.Entry<RtpDimension, RtpGuiConfig.GuiItem> entry : cfg.items().entrySet()) {
            RtpDimension dim = entry.getKey();
            RtpGuiConfig.GuiItem item = entry.getValue();
            if (item.slot() >= 0 && item.slot() < inv.getSize()) {
                boolean accessible = submodule.service().isAccessible(dim);
                inv.setItem(item.slot(), item.createItemStack(player, core.lang(), accessible));
            }
        }

        player.openInventory(inv);
    }

    public static void closeAll(@NotNull SealCore core) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Runnable close = () -> {
                if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                    player.closeInventory();
                }
            };
            if (core.scheduler().owns(player)) {
                close.run();
            } else {
                core.scheduler().entity(player, close);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder holder)) return;

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot != event.getSlot() || rawSlot < 0 || rawSlot >= top.getSize()) return;

        for (Map.Entry<RtpDimension, RtpGuiConfig.GuiItem> entry : holder.config().items().entrySet()) {
            if (entry.getValue().slot() == rawSlot) {
                player.closeInventory();
                this.submodule.service().teleport(player, entry.getKey());
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        this.submodule.service().onPlayerQuit(event.getPlayer().getUniqueId());
    }
}
