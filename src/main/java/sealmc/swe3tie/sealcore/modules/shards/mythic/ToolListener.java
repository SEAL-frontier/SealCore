package sealmc.swe3tie.sealcore.modules.shards.mythic;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static sealmc.swe3tie.sealcore.modules.shards.mythic.ToolType.*;

public final class ToolListener implements Listener {
    private static final Particle.DustOptions PURPLE = new Particle.DustOptions(Color.fromRGB(170, 88, 252), 1);
    private final MythicTools tools;
    private final ChestSales sales;
    private final Map<UUID, BlockFace> faces = new ConcurrentHashMap<>();
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();
    private final Set<Event> probes = ConcurrentHashMap.newKeySet();

    public ToolListener(MythicTools tools) {
        this.tools = tools;
        sales = new ChestSales(tools, this);
    }

    boolean allowed(Cancellable action) {
        Event event = (Event) action;
        probes.add(event);
        try {
            return event.callEvent();
        } finally {
            probes.remove(event);
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        faces.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void interact(PlayerInteractEvent event) {
        if (probes.contains(event) || event.getHand() == null || event.getAction() == Action.PHYSICAL) return;
        var player = event.getPlayer();
        if (event.getAction() == Action.LEFT_CLICK_BLOCK) faces.put(player.getUniqueId(), event.getBlockFace());
        if (blocked(player, player.getInventory().getItem(event.getHand()))) {
            // Repair menus must remain reachable while holding an exhausted tool.
            if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null
                && Tag.ANVIL.isTagged(event.getClickedBlock().getType())) {
                event.setUseItemInHand(Event.Result.DENY);
            } else {
                event.setCancelled(true);
            }
        }
    }

    private boolean blocked(Player player, ItemStack item) {
        var type = tools.type(item);
        return type != null && !tools.usable(player, item, type);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void attack(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && blocked(p, p.getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void entity(PlayerInteractEntityEvent e) {
        var p = e.getPlayer();
        var item = p.getInventory().getItem(e.getHand());
        if (blocked(p, item) || tools.type(item) == AMETHYST_BUCKET) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(PlayerItemDamageEvent event) {
        var item = event.getItem();
        var type = tools.type(item);
        if (type == null || type == AMETHYST_BUCKET || !(item.getItemMeta() instanceof Damageable damage)) return;
        int limit = MythicTools.limit(item, damage);
        if ((long) damage.getDamage() + event.getDamage() <= limit) return;
        event.setCancelled(true);
        damage.setDamage(limit);
        item.setItemMeta(damage);
        tools.feedback(event.getPlayer(), "repair", Sound.ENTITY_VILLAGER_NO);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void validate(BlockBreakEvent event) {
        if (probes.contains(event)) return;
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (blocked(player, item)) {
            event.setCancelled(true);
            return;
        }
        Material material = event.getBlock().getType();
        if (tools.type(item) == AMETHYST_SELL_AXE && (material == Material.CHEST || material == Material.TRAPPED_CHEST)) {
            event.setCancelled(true);
            sales.start(player, event.getBlock(), tools.identify(item));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void mine(BlockBreakEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        if (probes.contains(event) || busy.contains(id)) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        ToolType type = tools.type(item);
        if (type == null || !type.timed || !tools.usable(p, item, type)) return;
        Block root = event.getBlock();
        String family = Mining.family(root.getType().name());
        boolean tree = type == AMETHYST_AXE;
        if (tree ? family == null : !Mining.preferred(root, item)) return;
        String uuid = tools.identify(item);
        if (!busy.add(id)) return;
        try {
            var targets = tree ? Mining.tree(root, family) : Mining.plane(faces.getOrDefault(id, BlockFace.UP))
                .stream().map(o -> Mining.nearby(root, o.x(), o.y(), o.z())).filter(Objects::nonNull).toList();
            sound(root);
            dust(root);
            for (Block b : targets) {
                var held = p.getInventory().getItemInMainHand();
                if (!tools.active() || !tools.same(held, uuid) || !tools.usable(p, held, type)) break;
                String name = b.getType().name();
                if (tree ? !family.equals(Mining.family(name)) && !Mining.foliage(family, name)
                    : !Mining.preferred(b, held)) continue;
                if (p.breakBlock(b)) dust(b);
            }
        } finally {
            busy.remove(id);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void fill(PlayerBucketFillEvent event) {
        if (probes.contains(event)) return;
        var p = event.getPlayer();
        var hand = event.getHand();
        var item = p.getInventory().getItem(hand);
        if (tools.type(item) != AMETHYST_BUCKET) return;
        event.setCancelled(true);
        if (!tools.usable(p, item, AMETHYST_BUCKET) || !busy.add(p.getUniqueId())) return;
        try {
            var center = event.getBlock();
            String uuid = tools.identify(item);
            sound(center);
            dust(center);
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        Block b = Mining.nearby(center, x, y, z);
                        if (b == null || b.getType() != Material.WATER) continue;
                        if (!b.equals(center) && !allowed(new PlayerBucketFillEvent(p, b, b, event.getBlockFace(),
                            Material.BUCKET, new ItemStack(Material.WATER_BUCKET), hand))) continue;
                        if (!allowed(new BlockBreakEvent(b, p)) || b.getType() != Material.WATER) continue;
                        if (!tools.same(p.getInventory().getItem(hand), uuid)) return;
                        b.setType(Material.AIR);
                        dust(b);
                    }
                }
            }
            var current = p.getInventory().getItem(hand);
            if (tools.same(current, uuid)) tools.consume(p, current);
        } finally {
            busy.remove(p.getUniqueId());
        }
    }

    static void sound(Block b) {
        b.getWorld().playSound(b.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1, 1);
    }

    private static void dust(Block b) {
        b.getWorld().spawnParticle(Particle.DUST, b.getLocation().add(.5, .5, .5), 5, .4, .4, .4, 0, PURPLE);
    }

    static void outline(Block b) {
        for (int i = 0; i <= 5; i++) {
            for (int j = 0; j < 4; j++) {
                double a = j / 2, c = j % 2, t = i / 5D;
                for (var offset : new double[][]{{a, c, t}, {a, t, c}, {t, a, c}}) {
                    b.getWorld().spawnParticle(Particle.DUST, b.getLocation().add(offset[0], offset[1], offset[2]), 1, PURPLE);
                }
            }
        }
    }
}
