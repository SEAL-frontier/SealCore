package sealmc.swe3tie.sealcore.modules.shards.mythic;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import sealmc.swe3tie.sealcore.modules.shards.ShardsModule;

import java.util.ArrayList;
import java.util.UUID;

import static org.bukkit.persistence.PersistentDataType.*;

/** Use on the owning thread. Create once per reward, never clone an issued tool. */
public final class MythicTools {
    public static final String ID_KEY = "mythic_tool_id";
    static final String LANG = "shards.tools.";
    final ShardsModule module;
    private final NamespacedKey id, instance, expiry, uses, paused;

    public MythicTools(ShardsModule module) {
        this.module = module;
        id = key(ID_KEY);
        instance = key("mythic_tool_instance_id");
        expiry = key("expiry_timestamp");
        uses = key("remaining_uses");
        paused = key("remaining_ms");
    }

    boolean active() { return module.isActive() && module.mythicTools() == this; }

    private NamespacedKey key(String local) {
        return new NamespacedKey(module.core(), local);
    }

    public ItemStack createTool(String toolId, String durationOrUses) {
        ToolType type = ToolType.find(toolId);
        if (type == null) throw new IllegalArgumentException("Unknown mythic tool");
        long budget = type.budget(durationOrUses, System.currentTimeMillis());
        var item = new ItemStack(type.material);
        item.editMeta(meta -> {
            var data = meta.getPersistentDataContainer();
            data.set(id, STRING, type.id);
            data.set(instance, STRING, UUID.randomUUID().toString());
            if (type.timed) data.set(expiry, LONG, budget);
            else data.set(uses, INTEGER, Math.toIntExact(budget));
            meta.setMaxStackSize(1);
            if (type != ToolType.AMETHYST_BUCKET) {
                meta.addEnchant(Enchantment.EFFICIENCY, 5, false);
                meta.addEnchant(Enchantment.UNBREAKING, 3, false);
                if (type.timed) meta.addEnchant(Enchantment.SILK_TOUCH, 1, false);
                meta.addEnchant(Enchantment.MENDING, 1, false);
            }
        });
        updateItemLore(item);
        return item;
    }

    ToolType type(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return null;
        var data = item.getPersistentDataContainer();
        return data.has(id, STRING) ? ToolType.find(data.get(id, STRING)) : null;
    }

    public String getToolId(ItemStack item) {
        ToolType type = type(item);
        return type == null ? null : type.id;
    }

    public boolean isMythicTool(ItemStack item) {
        return type(item) != null;
    }

    String identify(ItemStack item) {
        String existing = item.getPersistentDataContainer().get(instance, STRING);
        if (existing != null && item.getAmount() == 1 && item.getMaxStackSize() == 1) return existing;
        String uuid = existing == null ? UUID.randomUUID().toString() : existing;
        item.setAmount(1);
        item.editMeta(meta -> {
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(instance, STRING, uuid);
        });
        return uuid;
    }

    boolean same(ItemStack item, String uuid) {
        return isMythicTool(item) && uuid.equals(item.getPersistentDataContainer().get(instance, STRING));
    }

    private long remaining(ItemStack item) {
        var data = item.getPersistentDataContainer();
        if (data.has(paused, LONG)) return data.getOrDefault(paused, LONG, 0L);
        long end = data.getOrDefault(expiry, LONG, 0L);
        return end <= 0 ? 0 : end - System.currentTimeMillis();
    }

    private int uses(ItemStack item) {
        return item.getPersistentDataContainer().getOrDefault(uses, INTEGER, 0);
    }

    public boolean pauseTimer(ItemStack item) {
        ToolType type = type(item);
        if (type == null || !type.timed || item.getPersistentDataContainer().has(paused)) return false;
        long left = remaining(item);
        if (left <= 0) return false;
        item.editPersistentDataContainer(data -> {
            data.remove(expiry);
            data.set(paused, LONG, left);
        });
        updateItemLore(item);
        return true;
    }

    public boolean resumeTimer(ItemStack item) {
        ToolType type = type(item);
        if (type == null || !type.timed || !item.getPersistentDataContainer().has(paused, LONG)) return false;
        long left = remaining(item), now = System.currentTimeMillis();
        if (left <= 0 || left > Long.MAX_VALUE - now) return false;
        item.editPersistentDataContainer(data -> {
            data.remove(paused);
            data.set(expiry, LONG, now + left);
        });
        updateItemLore(item);
        return true;
    }

    public void updateItemLore(ItemStack item) {
        ToolType type = type(item);
        if (type == null) return;
        var lang = module.core().lang();
        String prefix = LANG + type.id;
        Component name = plain(lang.component(prefix + ".name", null));
        var lore = new ArrayList<Component>();
        var meta = item.getItemMeta();
        if (meta.hasEnchants()) {
            lore.add(plain(lang.component(LANG + "enchants", null)));
            meta.getEnchants().forEach((enchantment, level) ->
                lore.add(plain(lang.component(LANG + "enchant", null,
                    Placeholder.component("enchantment", enchantment.displayName(level))))));
        }
        for (var line : lang.render(prefix + ".ability", null)) lore.add(plain(line));
        lore.add(plain(lang.component(LANG + (type.timed ? "time" : "uses"), null,
            Placeholder.unparsed("value", type.timed ? ToolType.time(remaining(item)) : Integer.toString(uses(item))))));
        if (name.equals(meta.displayName()) && lore.equals(meta.lore())
            && (!meta.hasEnchants() || meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS))) return;
        meta.displayName(name);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
    }

    private static Component plain(Component component) {
        return component.decoration(TextDecoration.ITALIC, false);
    }

    boolean spent(ItemStack item, ToolType type) {
        return type.timed ? remaining(item) <= 0 : uses(item) <= 0;
    }

    boolean usable(Player player, ItemStack item, ToolType type) {
        if (item.getType() != type.material) return false;
        identify(item);
        if (spent(item, type)) {
            destroy(player, item, type);
            return false;
        }
        if (item.getPersistentDataContainer().has(paused)) {
            feedback(player, "paused", Sound.ENTITY_VILLAGER_NO);
            return false;
        }
        if (type != ToolType.AMETHYST_BUCKET && item.getItemMeta() instanceof Damageable damage && damage.getDamage() >= limit(item, damage)) {
            feedback(player, "repair", Sound.ENTITY_VILLAGER_NO);
            return false;
        }
        return true;
    }

    static int limit(ItemStack item, Damageable damage) {
        return (damage.hasMaxDamage() ? damage.getMaxDamage() : item.getType().getMaxDurability()) - 1;
    }

    void consume(Player player, ItemStack item) {
        int left = uses(item) - 1;
        if (left <= 0) destroy(player, item, type(item));
        else {
            item.editPersistentDataContainer(data -> data.set(uses, INTEGER, left));
            updateItemLore(item);
        }
    }

    void destroy(Player player, ItemStack item, ToolType type) {
        item.setAmount(0);
        if (player != null) feedback(player, type.timed ? "expired" : "exhausted", Sound.ENTITY_ITEM_BREAK);
    }

    void feedback(Player p, String key, Sound sound) {
        p.playSound(p.getLocation(), sound, 1, 1);
        var lang = module.core().lang();
        lang.send(p, LANG + key);
        lang.sendActionBar(p, LANG + key);
    }
}
