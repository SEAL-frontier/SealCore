package sealmc.swe3tie.sealcore.core.cuboid;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Point;
import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Type;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Admin commands and transient wand selections; only finished regions are persisted. */
public final class CuboidCommand implements Listener {
    private record Selection(String world, Point first, Point second) {}

    private final SealCore core;
    private final NamespacedKey wandKey;
    private final Map<UUID, Selection> selections = new ConcurrentHashMap<>();

    public CuboidCommand(@NotNull SealCore core) {
        this.core = core;
        this.wandKey = new NamespacedKey(core, "cuboid_wand");
    }

    private static boolean allowed(CommandSender sender) {
        return sender.isOp() || sender.hasPermission("sealcore.admin") || sender.hasPermission("sealcore.command.cuboid");
    }

    public LiteralArgumentBuilder<CommandSourceStack> node() {
        var create = Commands.literal("create").executes(ctx -> usage(ctx.getSource().getSender(), "create <spawn|afk|rtpq|pvp|koth>"));
        var world = Commands.argument("world", StringArgumentType.string())
            .suggests((ctx, builder) -> {
                String prefix = builder.getRemainingLowerCase();
                for (World loaded : Bukkit.getWorlds()) {
                    String name = StringArgumentType.escapeIfRequired(loaded.getName());
                    if (name.toLowerCase(Locale.ROOT).startsWith(prefix)) builder.suggest(name);
                }
                return builder.buildFuture();
            })
            .executes(ctx -> usage(ctx.getSource().getSender(), "world <world> <spawn|afk|rtpq|pvp|koth>"));
        var removeWorld = Commands.argument("world", StringArgumentType.string())
            .suggests((ctx, builder) -> {
                String prefix = builder.getRemainingLowerCase();
                this.core.cuboids().all().stream()
                    .map(Cuboid::world)
                    .distinct()
                    .map(StringArgumentType::escapeIfRequired)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                    .forEach(builder::suggest);
                return builder.buildFuture();
            })
            .executes(ctx -> usage(ctx.getSource().getSender(), "remove <world> <spawn|afk|rtpq|pvp|koth>"));
        for (Type type : Type.values()) {
            create.then(Commands.literal(type.id()).executes(ctx -> create(ctx.getSource().getSender(), type)));
            world.then(Commands.literal(type.id()).executes(ctx -> wholeWorld(ctx.getSource().getSender(),
                StringArgumentType.getString(ctx, "world"), type)));
            removeWorld.then(Commands.literal(type.id()).executes(ctx -> remove(ctx.getSource().getSender(),
                StringArgumentType.getString(ctx, "world"), type)));
        }
        return Commands.literal("cuboid")
            .requires(source -> allowed(source.getSender()))
            .executes(ctx -> usage(ctx.getSource().getSender(), "<wand|world|create|remove>"))
            .then(Commands.literal("wand").executes(ctx -> giveWand(ctx.getSource().getSender())))
            .then(Commands.literal("world").executes(ctx -> usage(ctx.getSource().getSender(), "world <world> <spawn|afk|rtpq|pvp|koth>"))
                .then(world))
            .then(create)
            .then(Commands.literal("remove").executes(ctx -> usage(ctx.getSource().getSender(), "remove <world> <spawn|afk|rtpq|pvp|koth>"))
                .then(removeWorld));
    }

    private int usage(CommandSender sender, String syntax) {
        CommandUsage.send(this.core.lang(), sender, "/sealcore cuboid " + syntax);
        return 0;
    }

    private int giveWand(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.core.lang().send(sender, "core.players-only");
            return 0;
        }
        ItemStack wand = ItemStack.of(Material.BLAZE_ROD);
        wand.editMeta(meta -> {
            meta.displayName(this.core.lang().component("core.cuboid.wand-name", player));
            meta.lore(this.core.lang().render("core.cuboid.wand-info", player));
            meta.getPersistentDataContainer().set(this.wandKey, PersistentDataType.BYTE, (byte) 1);
        });
        if (!player.getInventory().addItem(wand).isEmpty()) {
            this.core.lang().send(player, "core.cuboid.inventory-full");
            return 0;
        }
        this.core.lang().send(player, "core.cuboid.wand-info");
        return 1;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || event.getHand() != EquipmentSlot.HAND || event.getMaterial() != Material.BLAZE_ROD
            || !event.getItem().getPersistentDataContainer().has(this.wandKey, PersistentDataType.BYTE)) return;
        boolean first = event.getAction() == Action.LEFT_CLICK_BLOCK;
        if (!first && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (!allowed(player)) return;
        event.setCancelled(true);
        String world = block.getWorld().getName();
        Point point = new Point(block.getX(), block.getY(), block.getZ());
        this.selections.compute(player.getUniqueId(), (id, old) -> {
            if (old == null || !old.world.equals(world)) old = new Selection(world, null, null);
            return first ? new Selection(world, point, old.second) : new Selection(world, old.first, point);
        });
        this.core.lang().send(player, "core.cuboid.corner", Placeholder.unparsed("corner", first ? "1" : "2"),
            Placeholder.unparsed("world", world), Placeholder.unparsed("position", point.x() + ", " + point.y() + ", " + point.z()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        this.selections.remove(event.getPlayer().getUniqueId());
    }

    private int create(CommandSender sender, Type type) {
        if (!(sender instanceof Player player)) {
            this.core.lang().send(sender, "core.players-only");
            return 0;
        }
        Selection selected = this.selections.get(player.getUniqueId());
        if (selected == null || selected.first == null || selected.second == null || !selected.world.equals(player.getWorld().getName())) {
            this.core.lang().send(player, "core.cuboid.incomplete");
            return 0;
        }
        return save(player, new Cuboid(type, selected.world, selected.first, selected.second));
    }

    private int wholeWorld(CommandSender sender, String name, Type type) {
        World world = Bukkit.getWorld(name);
        if (world == null) {
            this.core.lang().send(sender, "core.cuboid.unknown-world", Placeholder.unparsed("world", name));
            return 0;
        }
        return save(sender, new Cuboid(type, world.getName(), null, null));
    }

    private int save(CommandSender sender, Cuboid area) {
        this.core.scheduler().async(() -> {
            try {
                this.core.cuboids().set(area);
            } catch (ConfigException e) {
                this.core.getLogger().warning(e.getMessage());
                reply(sender, "core.cuboid.save-failed", area);
                return;
            }
            reply(sender, area.min() == null ? "core.cuboid.world-set" : "core.cuboid.created", area);
        });
        return 1;
    }

    private int remove(CommandSender sender, String world, Type type) {
        this.core.scheduler().async(() -> {
            boolean removed;
            try {
                removed = this.core.cuboids().remove(world, type);
            } catch (ConfigException e) {
                this.core.getLogger().warning(e.getMessage());
                reply(sender, "core.cuboid.save-failed", world, type);
                return;
            }
            reply(sender, removed ? "core.cuboid.removed" : "core.cuboid.not-found", world, type);
        });
        return 1;
    }

    private void reply(CommandSender sender, String key, Cuboid area) {
        reply(sender, key, area.world(), area.type());
    }

    private void reply(CommandSender sender, String key, String world, Type type) {
        Runnable send = () -> this.core.lang().send(sender, key, Placeholder.unparsed("world", world),
            Placeholder.unparsed("type", type.id()));
        if (sender instanceof Player player) this.core.scheduler().entity(player, send);
        else this.core.scheduler().global(send);
    }
}
