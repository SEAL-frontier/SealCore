package sealmc.swe3tie.sealcore.modules.stats;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.ui.GuiSupport;
import sealmc.swe3tie.sealcore.core.ui.GuiTemplates.ButtonTemplate;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.stats.StatsData.StatsSnapshot;
import sealmc.swe3tie.sealcore.modules.stats.StatsGuiConfig.StatsMenuConfig;

import java.util.Map;

/**
 * 3-row {@code /stats [player]} GUI.
 */
public final class StatsGui {

    private StatsGui() {
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final StatsSection returnSection;
        private boolean suppressReturn;
        private Inventory inventory;

        public Holder(@NotNull Player viewer, @Nullable StatsSection returnSection) {
            this.viewer = viewer;
            this.returnSection = returnSection;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @Nullable
        public StatsSection returnSection() {
            return this.returnSection;
        }

        public void suppressReturnOnClose() {
            this.suppressReturn = true;
        }

        public boolean shouldReturnOnClose() {
            return this.returnSection != null && !this.suppressReturn;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("StatsGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    public static void open(
        @NotNull Player viewer,
        @NotNull StatsSnapshot snapshot,
        @Nullable StatsSection returnSection,
        @NotNull StatsModule module
    ) {
        if (!module.isActive() || !viewer.isOnline()) return;

        StatsMenuConfig cfg = module.guiConfig().stats();
        LangService lang = module.core().lang();

        String moneyCompact = MoneyFormat.formatCompact(snapshot.money());
        String moneyStandard = MoneyFormat.formatStandard(snapshot.money());
        String shardsCompact = MoneyFormat.formatCompact(snapshot.shards());
        String shardsStandard = MoneyFormat.formatStandard(snapshot.shards());
        String killsText = MoneyFormat.formatStandard(snapshot.kills());
        String deathsText = MoneyFormat.formatStandard(snapshot.deaths());
        String playtimeText = StatsTimeFormat.formatPlaytimeTicks(snapshot.playtimeTicks());
        String spentCompact = MoneyFormat.formatCompact(snapshot.totalSpent());
        String spentStandard = MoneyFormat.formatStandard(snapshot.totalSpent());
        String soldCompact = MoneyFormat.formatCompact(snapshot.totalSold());
        String soldStandard = MoneyFormat.formatStandard(snapshot.totalSold());

        TagResolver[] resolvers = {
            Placeholder.unparsed("player", snapshot.name()),
            Placeholder.unparsed("money", moneyStandard),
            Placeholder.unparsed("money_formatted", moneyCompact),
            Placeholder.unparsed("shards", shardsStandard),
            Placeholder.unparsed("shards_formatted", shardsCompact),
            Placeholder.unparsed("kills", killsText),
            Placeholder.unparsed("deaths", deathsText),
            Placeholder.unparsed("playtime", playtimeText),
            Placeholder.unparsed("total_spent", spentStandard),
            Placeholder.unparsed("total_spent_formatted", spentCompact),
            Placeholder.unparsed("total_sold", soldStandard),
            Placeholder.unparsed("total_sold_formatted", soldCompact)
        };

        Component title = lang.parse(cfg.title(), viewer, Placeholder.unparsed("player", snapshot.name()));
        Holder holder = new Holder(viewer, returnSection);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        for (Map.Entry<StatsSection, ButtonTemplate> entry : cfg.items().entrySet()) {
            ButtonTemplate template = entry.getValue();
            int slot = template.zeroBasedSlot();
            if (slot < 0 || slot >= inv.getSize()) continue;
            inv.setItem(slot, template.createItem(viewer, lang, resolvers));
        }

        viewer.openInventory(inv);
    }

    public static void closeAll(@NotNull StatsModule module) {
        GuiSupport.closeAll(module.core(), Holder.class, Holder::suppressReturnOnClose);
    }
}
