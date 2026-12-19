package sealmc.swe3tie.sealcore.modules.order;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared display-item builder for {@link BuyOrder} previews across all {@code order} GUIs.
 */
final class OrderItemDisplay {

    private OrderItemDisplay() {
    }

    @NotNull
    static ItemStack buildOrderItem(
        @NotNull BuyOrder order,
        @NotNull Player viewer,
        @NotNull String nameTemplate,
        @NotNull List<String> loreTemplates,
        long nowMillis,
        @NotNull OrderModule module,
        @NotNull TagResolver... extraResolvers
    ) {
        Material mat = OrderCatalog.parseMaterialOrStone(order.materialName());
        ItemStack stack = new ItemStack(mat);
        OrderCatalog.applyEnchantments(stack, order.enchantments());

        LangService lang = module.core().lang();
        OrderConfig.TimeFormatConfig timeCfg = module.orderConfig().timeFormat();
        OrderGuiConfig.YourOrdersConfig yourCfg = module.guiConfig().yourOrders();

        String timeText;
        if (order.isExpired(nowMillis)) {
            timeText = yourCfg.timeLeftExpired();
        } else {
            String formatted = OrderTimeFormat.formatRemaining(order.expireAt(), nowMillis, timeCfg);
            timeText = yourCfg.timeLeftActive().replace("{TIME}", formatted);
        }
        Component timeLeftComp = lang.parse(timeText, viewer);
        int unclaimed = module.store().countUnclaimedStacks(order.id());

        List<TagResolver> all = new ArrayList<>();
        all.add(Placeholder.unparsed("player", order.ownerName()));
        all.add(Placeholder.unparsed("amount", MoneyFormat.formatStandard(order.amount())));
        all.add(Placeholder.unparsed("item", order.itemDisplayName()));
        all.add(Placeholder.unparsed("money_formatted", MoneyFormat.formatCompact(order.pricePerItem())));
        all.add(Placeholder.unparsed("delivered", MoneyFormat.formatStandard(order.deliveredAmount())));
        all.add(Placeholder.unparsed("paid_formatted", MoneyFormat.formatCompact(order.paidAmount())));
        all.add(Placeholder.unparsed("ordered_money", MoneyFormat.formatCompact(order.orderedMoney())));
        all.add(Placeholder.unparsed("refund_formatted", MoneyFormat.formatCompact(order.unspentMoney())));
        all.add(Placeholder.unparsed("unclaimed", Integer.toString(unclaimed)));
        all.add(Placeholder.component("time_left", timeLeftComp));
        for (TagResolver extra : extraResolvers) {
            all.add(extra);
        }
        TagResolver[] resolvers = all.toArray(TagResolver[]::new);

        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(lang.parse(nameTemplate, viewer, resolvers).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>(loreTemplates.size());
            for (String line : loreTemplates) {
                lore.add(lang.parse(line, viewer, resolvers).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    static void closeMatching(@NotNull Class<?> holderClass) {
        for (Player online : org.bukkit.Bukkit.getOnlinePlayers()) {
            var top = online.getOpenInventory().getTopInventory();
            if (holderClass.isInstance(top.getHolder())) {
                online.closeInventory();
            }
        }
    }
}
