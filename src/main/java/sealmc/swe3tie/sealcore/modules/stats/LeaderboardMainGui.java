package sealmc.swe3tie.sealcore.modules.stats;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.ui.GuiSupport;
import sealmc.swe3tie.sealcore.core.ui.GuiTemplates.ButtonTemplate;
import sealmc.swe3tie.sealcore.modules.stats.StatsGuiConfig.LeaderboardMenuConfig;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3-row {@code /leaderboard} ({@code /lb}, {@code /bxh}, {@code /bangxephang}) section selector GUI.
 */
public final class LeaderboardMainGui {

    private LeaderboardMainGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final Map<Integer, StatsSection> slotSections = new ConcurrentHashMap<>();
        private Inventory inventory;

        public Holder(@NotNull Player viewer) {
            this.viewer = viewer;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @Nullable
        public StatsSection sectionAt(int zeroBasedSlot) {
            return this.slotSections.get(zeroBasedSlot);
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("LeaderboardMainGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(@NotNull Player viewer, @NotNull StatsModule module) {
        if (!module.isActive() || !viewer.isOnline()) return;

        LeaderboardMenuConfig cfg = module.guiConfig().leaderboard();
        LangService lang = module.core().lang();
        Component title = lang.parse(cfg.title(), viewer);

        Holder holder = new Holder(viewer);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        for (Map.Entry<StatsSection, ButtonTemplate> entry : cfg.items().entrySet()) {
            ButtonTemplate template = entry.getValue();
            int slot = template.zeroBasedSlot();
            if (slot < 0 || slot >= inv.getSize()) continue;
            inv.setItem(slot, template.createItem(viewer, lang));
            holder.slotSections.put(slot, entry.getKey());
        }

        viewer.openInventory(inv);
    }

    public static void handleClick(@NotNull Holder holder, int rawSlot, @NotNull StatsModule module) {
        StatsSection section = holder.sectionAt(rawSlot);
        if (section == null) return;
        Player player = holder.viewer();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
        LeaderboardDetailGui.open(player, section, module);
    }

    public static void closeAll(@NotNull StatsModule module) {
        GuiSupport.closeAll(module.core(), Holder.class);
    }
}
