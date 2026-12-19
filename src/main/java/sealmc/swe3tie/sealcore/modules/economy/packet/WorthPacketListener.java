package sealmc.swe3tie.sealcore.modules.economy.packet;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.BundleContents;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemContainerContents;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemEnchantments;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemLore;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemPotionContents;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetCursorItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.modules.economy.ItemPriceService;
import sealmc.swe3tie.sealcore.modules.economy.util.ContainerHelper;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Injects client-side worth lore into outbound inventory packets and strips it from
 * inbound client packets to ensure pristine server-side ItemStack data for crafting/splitting.
 */
public final class WorthPacketListener extends PacketListenerAbstract {

    private final ItemPriceService priceService;
    @Nullable
    private final WorthInventoryListener inventoryState;
    private volatile WorthLoreConfig loreConfig;

    public WorthPacketListener(@NotNull ItemPriceService priceService) {
        this(priceService, WorthLoreConfig.load(null), null);
    }

    public WorthPacketListener(@NotNull ItemPriceService priceService, @NotNull WorthLoreConfig loreConfig) {
        this(priceService, loreConfig, null);
    }

    public WorthPacketListener(@NotNull ItemPriceService priceService, @NotNull WorthLoreConfig loreConfig,
                               @Nullable WorthInventoryListener inventoryState) {
        super(PacketListenerPriority.NORMAL);
        this.priceService = priceService;
        this.loreConfig = loreConfig;
        this.inventoryState = inventoryState;
    }

    public void setConfig(@NotNull WorthLoreConfig loreConfig) {
        this.loreConfig = loreConfig;
    }

    @NotNull
    public WorthLoreConfig config() {
        return this.loreConfig;
    }

    public void register() {
        PacketEvents.getAPI().getEventManager().registerListener(this);
    }

    public void unregister() {
        PacketEvents.getAPI().getEventManager().unregisterListener(this);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (!this.loreConfig.enabled()) return;
        UUID playerId = event.getUser() != null ? event.getUser().getUUID() : null;
        if (playerId == null && event.getPlayer() instanceof Player p) {
            playerId = p.getUniqueId();
        }
        if (playerId != null && this.inventoryState != null && this.inventoryState.isCreative(playerId)) {
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.SET_SLOT) {
            WrapperPlayServerSetSlot wrapper = new WrapperPlayServerSetSlot(event);
            if (this.isGuiSlot(playerId, wrapper.getWindowId(), wrapper.getSlot())) {
                return;
            }
            com.github.retrooper.packetevents.protocol.item.ItemStack item = wrapper.getItem();
            if (item != null && !item.isEmpty()) {
                var modified = this.appendWorthLore(item);
                if (modified != null) {
                    wrapper.setItem(modified);
                }
            }
        } else if (event.getPacketType() == PacketType.Play.Server.SET_CURSOR_ITEM) {
            WrapperPlayServerSetCursorItem wrapper = new WrapperPlayServerSetCursorItem(event);
            com.github.retrooper.packetevents.protocol.item.ItemStack item = wrapper.getStack();
            if (item != null && !item.isEmpty()) {
                var modified = this.appendWorthLore(item);
                if (modified != null) {
                    wrapper.setStack(modified);
                }
            }
        } else if (event.getPacketType() == PacketType.Play.Server.SET_PLAYER_INVENTORY) {
            WrapperPlayServerSetPlayerInventory wrapper = new WrapperPlayServerSetPlayerInventory(event);
            com.github.retrooper.packetevents.protocol.item.ItemStack item = wrapper.getStack();
            if (item != null && !item.isEmpty()) {
                var modified = this.appendWorthLore(item);
                if (modified != null) {
                    wrapper.setStack(modified);
                }
            }
        } else if (event.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
            WrapperPlayServerWindowItems wrapper = new WrapperPlayServerWindowItems(event);
            int windowId = wrapper.getWindowId();
            List<com.github.retrooper.packetevents.protocol.item.ItemStack> items = wrapper.getItems();
            if (items != null) {
                boolean changed = false;
                List<com.github.retrooper.packetevents.protocol.item.ItemStack> newItems = new ArrayList<>(items.size());
                for (int slot = 0; slot < items.size(); slot++) {
                    var item = items.get(slot);
                    if (item == null || item.isEmpty() || this.isGuiSlot(playerId, windowId, slot)) {
                        newItems.add(item);
                        continue;
                    }
                    var modified = this.appendWorthLore(item);
                    if (modified != null) {
                        newItems.add(modified);
                        changed = true;
                    } else {
                        newItems.add(item);
                    }
                }
                if (changed) {
                    wrapper.setItems(newItems);
                }
            }
            wrapper.getCarriedItem().ifPresent(carried -> {
                if (!carried.isEmpty()) {
                    var modified = this.appendWorthLore(carried);
                    if (modified != null) {
                        wrapper.setCarriedItem(modified);
                    }
                }
            });
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow wrapper = new WrapperPlayClientClickWindow(event);
            var carried = wrapper.getCarriedItemStack();
            if (carried != null && !carried.isEmpty()) {
                var sanitized = stripWorthLore(carried);
                if (sanitized != null) {
                    wrapper.setCarriedItemStack(sanitized);
                }
            }
            wrapper.getSlots().ifPresent(slotsMap -> {
                boolean changed = false;
                Map<Integer, com.github.retrooper.packetevents.protocol.item.ItemStack> sanitizedMap = new HashMap<>(slotsMap.size());
                for (Map.Entry<Integer, com.github.retrooper.packetevents.protocol.item.ItemStack> entry : slotsMap.entrySet()) {
                    var item = entry.getValue();
                    if (item != null && !item.isEmpty()) {
                        var sanitized = stripWorthLore(item);
                        if (sanitized != null) {
                            sanitizedMap.put(entry.getKey(), sanitized);
                            changed = true;
                            continue;
                        }
                    }
                    sanitizedMap.put(entry.getKey(), item);
                }
                if (changed) {
                    wrapper.setSlots(sanitizedMap);
                }
            });
        } else if (event.getPacketType() == PacketType.Play.Client.CREATIVE_INVENTORY_ACTION) {
            WrapperPlayClientCreativeInventoryAction wrapper = new WrapperPlayClientCreativeInventoryAction(event);
            var item = wrapper.getItemStack();
            if (item != null && !item.isEmpty()) {
                var sanitized = stripWorthLore(item);
                if (sanitized != null) {
                    wrapper.setItemStack(sanitized);
                }
            }
        }
    }

    public boolean isGuiSlot(@Nullable UUID playerId, int windowId, int slot) {
        if (windowId <= 0 || playerId == null || this.inventoryState == null) return false;
        return this.inventoryState.isGuiSlot(playerId, windowId, slot);
    }

    public boolean isGuiSlot(@Nullable Player player, int windowId, int slot) {
        return player != null && this.isGuiSlot(player.getUniqueId(), windowId, slot);
    }

    private static final int MAX_PACKET_CONTAINER_NODES = 256;

    public double calculateWorth(@NotNull com.github.retrooper.packetevents.protocol.item.ItemStack peItem) {
        return this.calculateWorth(peItem, 0, new int[]{0});
    }

    /**
     * Computes item worth strictly from PacketEvents data components on Netty threads
     * (never calling CraftBukkit/NMS conversion off-thread).
     */
    private double calculateWorth(
        @NotNull com.github.retrooper.packetevents.protocol.item.ItemStack peItem,
        int depth,
        int[] visited
    ) {
        if (peItem.isEmpty()) return 0D;
        var type = peItem.getType();
        if (type == null || type.getName() == null) return 0D;
        String clean = stripNamespace(type.getName().toString());
        Material material = Material.getMaterial(clean.toUpperCase(Locale.ROOT));
        if (material == null || material.isAir()) return 0D;

        int amount = Math.max(1, peItem.getAmount());
        if (++visited[0] <= MAX_PACKET_CONTAINER_NODES && depth < ContainerHelper.MAX_CONTAINER_DEPTH) {
            if (ContainerHelper.isShulkerBox(material)) {
                ItemContainerContents container = peItem.getComponentOr(ComponentTypes.CONTAINER, null);
                if (container != null && !container.getItems().isEmpty()) {
                    double innerTotal = 0D;
                    boolean hasNonEmpty = false;
                    for (var inner : container.getItems()) {
                        if (inner != null && !inner.isEmpty()) {
                            hasNonEmpty = true;
                            innerTotal += this.calculateWorth(inner, depth + 1, visited);
                        }
                    }
                    if (hasNonEmpty) return innerTotal * amount;
                }
            } else if (ContainerHelper.isBundle(material)) {
                BundleContents bundle = peItem.getComponentOr(ComponentTypes.BUNDLE_CONTENTS, null);
                if (bundle != null && !bundle.getItems().isEmpty()) {
                    double innerTotal = 0D;
                    boolean hasNonEmpty = false;
                    for (var inner : bundle.getItems()) {
                        if (inner != null && !inner.isEmpty()) {
                            hasNonEmpty = true;
                            innerTotal += this.calculateWorth(inner, depth + 1, visited);
                        }
                    }
                    if (hasNonEmpty) return innerTotal * amount;
                }
            }
        }

        String potionType = null;
        if (material == Material.POTION || material == Material.SPLASH_POTION || material == Material.LINGERING_POTION) {
            ItemPotionContents potion = peItem.getComponentOr(ComponentTypes.POTION_CONTENTS, null);
            if (potion != null && potion.getPotion() != null && potion.getPotion().getName() != null) {
                potionType = stripNamespace(potion.getPotion().getName().toString());
            }
        }

        Map<String, Integer> enchants = Map.of();
        if (material == Material.ENCHANTED_BOOK) {
            ItemEnchantments stored = peItem.getComponentOr(ComponentTypes.STORED_ENCHANTMENTS, null);
            if (stored != null && !stored.isEmpty()) {
                Map<String, Integer> map = new HashMap<>(stored.getEnchantmentCount());
                stored.getEnchantments().forEach((enchType, level) -> {
                    if (enchType != null && enchType.getName() != null && level != null && level > 0) {
                        map.put(stripNamespace(enchType.getName().toString()), level);
                    }
                });
                enchants = map;
            }
        }

        double unit = this.priceService.getUnitPrice(material, potionType, enchants);
        return unit > 0D ? unit * amount : 0D;
    }

    private static String stripNamespace(@NotNull String raw) {
        int colon = raw.indexOf(':');
        return colon >= 0 && colon + 1 < raw.length() ? raw.substring(colon + 1) : raw;
    }

    @NotNull
    public List<Component> stripWorthLinesFromList(
        @NotNull List<Component> original,
        @NotNull WorthLoreConfig config
    ) {
        return config.stripWorthLines(original);
    }

    @Nullable
    public com.github.retrooper.packetevents.protocol.item.ItemStack appendWorthLore(
        @NotNull com.github.retrooper.packetevents.protocol.item.ItemStack peItem
    ) {
        if (peItem.isEmpty()) return null;
        WorthLoreConfig config = this.loreConfig;
        if (config == null || !config.enabled()) return null;

        double worth = this.calculateWorth(peItem);
        if (!(worth > 0D) || !Double.isFinite(worth)) return null;

        com.github.retrooper.packetevents.protocol.item.ItemStack copy = peItem.copy();

        Optional<ItemLore> currentLore = copy.getComponent(ComponentTypes.LORE);
        List<Component> lines;
        if (currentLore.isPresent()) {
            lines = this.stripWorthLinesFromList(currentLore.get().getLines(), config);
        } else {
            lines = new ArrayList<>(config.lines().size());
        }

        String standard = MoneyFormat.formatStandard(worth);
        String compact = MoneyFormat.formatCompact(worth);

        for (String template : config.lines()) {
            String rendered = template
                .replace("{CURRENCY_PREFIX}", "<green>$")
                .replace("{CURRENCY_SUFFIX}", "")
                .replace("{PRICE_FORMATTED}", compact)
                .replace("{price_formatted}", compact)
                .replace("{PRICE_COMPACT}", compact)
                .replace("{price_compact}", compact)
                .replace("{PRICE}", standard)
                .replace("{price}", standard)
                .replace("{WORTH_FORMATTED}", compact)
                .replace("{worth_formatted}", compact)
                .replace("{WORTH_COMPACT}", compact)
                .replace("{worth_compact}", compact)
                .replace("{WORTH}", standard)
                .replace("{worth}", standard);

            Component lineComp = MiniMessage.miniMessage()
                .deserialize(rendered)
                .decoration(TextDecoration.ITALIC, false);
            lines.add(lineComp);
        }

        copy.setComponent(ComponentTypes.LORE, new ItemLore(lines));
        return copy;
    }

    @Nullable
    public com.github.retrooper.packetevents.protocol.item.ItemStack stripWorthLore(
        @NotNull com.github.retrooper.packetevents.protocol.item.ItemStack peItem
    ) {
        Optional<ItemLore> loreOpt = peItem.getComponent(ComponentTypes.LORE);
        if (loreOpt.isEmpty()) return null;
        ItemLore lore = loreOpt.get();
        List<Component> lines = lore.getLines();
        if (lines.isEmpty()) return null;

        WorthLoreConfig config = this.loreConfig;
        if (config == null) return null;

        boolean hasWorth = false;
        for (Component c : lines) {
            if (config.isWorthValueLine(c)) {
                hasWorth = true;
                break;
            }
        }
        if (!hasWorth) return null;

        List<Component> newLines = this.stripWorthLinesFromList(lines, config);
        com.github.retrooper.packetevents.protocol.item.ItemStack copy = peItem.copy();
        if (newLines.isEmpty()) {
            copy.unsetComponent(ComponentTypes.LORE);
        } else {
            copy.setComponent(ComponentTypes.LORE, new ItemLore(newLines));
        }
        return copy;
    }
}
