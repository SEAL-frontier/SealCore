package test;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.modules.shards.ShardsModule;
import sealmc.swe3tie.sealcore.modules.shards.mythic.MythicTools;

/** Isolated test server only. Exposes destructive fixtures through /mtprobe. */
public final class Probe extends JavaPlugin implements Listener {
    private SealCore core;
    public void onEnable() {
        core = JavaPlugin.getPlugin(SealCore.class);
        Bukkit.getPluginManager().registerEvents(this, this);
    }
    @EventHandler public void command(PlayerCommandPreprocessEvent e) {
        if (!e.getMessage().startsWith("/mtprobe ")) return;
        e.setCancelled(true);
        var p = e.getPlayer();
        String action = e.getMessage().substring(9);
        try { run(p, action); } catch (Throwable ex) { getLogger().log(java.util.logging.Level.SEVERE, action, ex); p.sendMessage("FAIL " + action + " " + ex); }
    }
    private MythicTools tools() { return ((ShardsModule)core.modules().find("shards")).mythicTools(); }
    private Block b(Player p, int x, int y, int z) { return p.getWorld().getBlockAt(p.getLocation().getBlockX()+x, 80+y, p.getLocation().getBlockZ()+z); }
    private void set(Player p,int x,int y,int z,Material m) { b(p,x,y,z).setType(m,false); }
    private void check(boolean result,String name) { if (!result) throw new AssertionError(name); getLogger().info("PASS " + name); }
    private ItemStack held(Player p) { return p.getInventory().getItemInMainHand(); }
    private int damage(ItemStack i) { return ((Damageable)i.getItemMeta()).getDamage(); }
    private void state(Player p) {
        var i=held(p);
        p.sendMessage("STATE "+tools().getToolId(i)+" damage="+(i.getItemMeta() instanceof Damageable ? damage(i) : 0)+" uses="+i.getPersistentDataContainer().get(new NamespacedKey(core,"remaining_uses"),PersistentDataType.INTEGER));
    }
    private void run(Player p,String action) {
        if(action.equals("home") || action.equals("remote")) {
            var loc=new Location(p.getWorld(), action.equals("remote")?2048.5:.5,80,.5);
            p.teleportAsync(loc).thenAccept(ok -> core.scheduler().entity(p,()->{
                p.setFallDistance(0);
                for (int x=-3;x<=3;x++) for(int z=-3;z<=4;z++) b(p,x,-1,z).setType(Material.STONE);
                p.sendMessage("READY location");
            }));
            return;
        }
        if(action.equals("repair-mine")) {
            for(int x=-1;x<=1;x++) for(int y=0;y<=2;y++) set(p,x,y,2,Material.STONE);
            p.sendMessage("READY repair-mine");return;
        }
        if(action.equals("state")) { state(p); return; }
        if(action.equals("xp")) {
            p.getWorld().spawn(p.getLocation(),ExperienceOrb.class,o->o.setExperience(100));
            core.scheduler().entityLater(p,()->{check(damage(held(p))<2030,"Mending repairs exhausted tool");state(p);p.sendMessage("READY xp");},null,30);
            return;
        }
        if(action.equals("hopper-check")) {
            var source=((Container)b(p,0,2,2).getState()).getInventory();
            var hopper=((Container)b(p,0,1,2).getState()).getInventory();
            var dest=((Container)b(p,0,0,2).getState()).getInventory();
            check(source.isEmpty() && hopper.isEmpty() && tools().isMythicTool(dest.getItem(0)),"hopper moves live tool");
            check(!dest.contains(Material.NETHERITE_SHOVEL),"hopper removes expired tool");
            p.sendMessage("READY hopper-check");return;
        }
        if(action.equals("repair-check")) {check(tools().isMythicTool(held(p)) && damage(held(p))<2030,"repaired tool retains metadata");state(p);p.sendMessage("READY repair-check");return;}
        p.closeInventory();p.getInventory().clear();p.setGameMode(GameMode.SURVIVAL);p.setFoodLevel(20);p.setHealth(20);
        for(int x=-3;x<=3;x++) for(int z=-3;z<=4;z++) for(int y=-1;y<=4;y++) set(p,x,y,z,y==-1?Material.STONE:Material.AIR);
        String id=switch(action) {case "pickaxe","durability","anvil","mending"->"pickaxe";case "shovel"->"shovel";case "axe"->"axe";case "sale"->"sell_axe";default->"bucket";};
        var tool=tools().createTool("amethyst_"+id,id.equals("bucket")||id.equals("sell_axe")?"2":"7d");
        p.getInventory().setItem(0,tool);p.getInventory().setHeldItemSlot(0);
        switch(action) {
            case "pickaxe","shovel","durability" -> {
                for(int x=-1;x<=1;x++) for(int y=0;y<=2;y++) set(p,x,y,2,action.equals("shovel")?Material.DIRT:Material.STONE);
                if(action.equals("durability")) {tool.removeEnchantment(Enchantment.UNBREAKING);tool.editMeta(m->((Damageable)m).setDamage(2029));p.getInventory().setItem(0,tool);}
            }
            case "axe" -> { for(int y=0;y<3;y++) set(p,0,y,2,Material.OAK_LOG);set(p,0,3,2,Material.OAK_LEAVES);set(p,1,2,2,Material.BIRCH_LOG); }
            case "sale" -> {set(p,0,1,2,Material.CHEST);((Chest)b(p,0,1,2).getState()).getInventory().setItem(0,new ItemStack(Material.STONE,12));}
            case "bucket","offhand" -> { for(int x=-1;x<=1;x++) for(int y=0;y<=2;y++) for(int z=1;z<=3;z++) set(p,x,y,z,Material.WATER);if(action.equals("offhand")){p.getInventory().setItemInMainHand(null);p.getInventory().setItemInOffHand(tool);} }
            case "anvil","mending" -> {tool.editMeta(m->((Damageable)m).setDamage(2030));p.getInventory().setItem(0,tool);if(action.equals("anvil")){set(p,0,0,2,Material.ANVIL);p.setLevel(100);p.getInventory().setItem(1,new ItemStack(Material.NETHERITE_INGOT,4));}}
            case "hopper" -> {
                p.getInventory().clear();set(p,0,0,2,Material.CHEST);set(p,0,1,2,Material.HOPPER);set(p,0,2,2,Material.CHEST);
                var inv=((Chest)b(p,0,2,2).getState()).getInventory();inv.setItem(0,tools().createTool("amethyst_pickaxe","7d"));
                var expired=tools().createTool("amethyst_shovel","1s");expired.editPersistentDataContainer(d->d.set(new NamespacedKey(core,"expiry_timestamp"),PersistentDataType.LONG,1L));inv.setItem(1,expired);
            }
            default -> throw new IllegalArgumentException(action);
        }
        p.sendMessage("READY "+action);
    }
}
