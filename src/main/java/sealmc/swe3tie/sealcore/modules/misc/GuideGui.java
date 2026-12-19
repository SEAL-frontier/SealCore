package sealmc.swe3tie.sealcore.modules.misc;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;

import java.util.Map;

/**
 * 27-slot {@code /huongdan} ({@code /guide}) server guide GUI.
 */
public final class GuideGui {

    public static final class Holder implements InventoryHolder {
        private final Player player;
        private final GuideGuiConfig config;
        private Inventory inventory;

        public Holder(@NotNull Player player, @NotNull GuideGuiConfig config) {
            this.player = player;
            this.config = config;
        }

        @NotNull
        public Player player() {
            return this.player;
        }

        @NotNull
        public GuideGuiConfig config() {
            return this.config;
        }

        void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("GuideGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    private GuideGui() {
    }

    public static void open(@NotNull Player player, @NotNull MiscModule module) {
        if (!module.isActive() || !player.isOnline()) return;

        SealCore core = module.core();
        LangService lang = core.lang();
        GuideGuiConfig cfg = module.guideGuiConfig();

        Component title = lang.parse(MiscGuiHelper.ensureNonItalic(cfg.title()), player);
        Holder holder = new Holder(player, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        for (GuideGuiConfig.GuideSlotItem entry : cfg.items().values()) {
            if (entry.slot() >= 0 && entry.slot() < inv.getSize()) {
                inv.setItem(entry.slot(), MiscGuiHelper.buildItem(
                    entry.material(),
                    null,
                    true,
                    false,
                    entry.name(),
                    entry.lore(),
                    player,
                    lang,
                    Map.of("PLAYER", player.getName())
                ));
            }
        }

        player.openInventory(inv);
    }

    public static void closeAll(@NotNull SealCore core) {
        MiscGuiHelper.closeAll(core, Holder.class);
    }
}
