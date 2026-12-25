package sealmc.swe3tie.sealcore.modules.misc;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.teleport.TeleportModule;
import sealmc.swe3tie.sealcore.modules.teleport.warp.WarpStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Teleports players to the configured spawn warp on first join / join / respawn
 * and grants the configured starter spawn kit.
 */
public final class SpawnAndKitListener implements Listener {

    private final MiscModule module;
    private final SealCore core;

    public SpawnAndKitListener(@NotNull MiscModule module) {
        this.module = module;
        this.core = module.core();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        if (!this.module.isActive()) return;

        Player player = event.getPlayer();
        boolean firstJoin = !player.hasPlayedBefore();
        MiscConfig cfg = this.module.miscConfig();
        MiscConfig.SpawnConfig spawn = cfg.spawn();
        MiscConfig.SpawnKitConfig kit = cfg.spawnKit();

        boolean shouldTeleport = spawn.enabled() && ((firstJoin && spawn.onFirstJoin()) || spawn.onJoin());
        boolean shouldGiveKit = kit.enabled() && (!kit.firstJoinOnly() || firstJoin) && !kit.items().isEmpty();
        if (!shouldTeleport && !shouldGiveKit) return;

        Location spawnDest = shouldTeleport ? this.resolveSpawnLocation(spawn.warp()) : null;
        this.core.scheduler().entity(player, () -> {
            if (!this.module.isActive() || !player.isOnline()) return;
            if (spawnDest != null) {
                player.teleportAsync(spawnDest);
            }
            if (shouldGiveKit) {
                this.giveKit(player, kit);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerRespawn(@NotNull PlayerRespawnEvent event) {
        if (!this.module.isActive()) return;
        MiscConfig.SpawnConfig spawn = this.module.miscConfig().spawn();
        if (!spawn.enabled() || !spawn.onRespawn()) return;
        if (!spawn.overrideBedRespawn() && (event.isBedSpawn() || event.isAnchorSpawn())) return;

        Location dest = this.resolveSpawnLocation(spawn.warp());
        if (dest != null) {
            event.setRespawnLocation(dest);
        }
    }

    @Nullable
    private Location resolveSpawnLocation(@NotNull String warpName) {
        if (warpName.isBlank()) return null;
        if (!(this.core.modules().find("teleport") instanceof TeleportModule tp) || !tp.isActive()) {
            return null;
        }
        if (!tp.warp().isEnabled()) return null;

        WarpStore.WarpEntry entry = tp.warp().store().findByName(warpName);
        if (entry == null) return null;

        World world = Bukkit.getWorld(entry.worldName());
        if (world == null) return null;

        return new Location(world, entry.x(), entry.y(), entry.z(), entry.yaw(), entry.pitch());
    }

    private void giveKit(@NotNull Player player, @NotNull MiscConfig.SpawnKitConfig kit) {
        PlayerInventory inv = player.getInventory();
        LangService lang = this.core.lang();
        var enchantRegistry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);

        for (MiscConfig.SpawnKitItem spec : kit.items()) {
            ItemStack item = this.buildItem(spec, player, lang, enchantRegistry);
            if (item == null) continue;

            if (placeInPreferredSlot(inv, spec.slot(), item)) {
                continue;
            }
            Map<Integer, ItemStack> overflow = inv.addItem(item);
            if (kit.dropIfFull() && !overflow.isEmpty()) {
                Location loc = player.getLocation();
                World world = loc.getWorld();
                if (world != null) {
                    for (ItemStack extra : overflow.values()) {
                        world.dropItemNaturally(loc, extra);
                    }
                }
            }
        }
    }

    @Nullable
    private ItemStack buildItem(
        @NotNull MiscConfig.SpawnKitItem spec,
        @NotNull Player player,
        @NotNull LangService lang,
        @NotNull org.bukkit.Registry<Enchantment> enchantRegistry
    ) {
        if (!spec.material().isItem() || spec.material().isAir()) return null;
        int amount = Math.min(spec.amount(), Math.max(1, spec.material().getMaxStackSize()));
        ItemStack item = new ItemStack(spec.material(), amount);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (!spec.name().isEmpty()) {
                meta.displayName(lang.parse(MiscGuiHelper.ensureNonItalic(spec.name()), player)
                    .decoration(TextDecoration.ITALIC, false));
            }
            if (!spec.lore().isEmpty()) {
                List<Component> lore = new ArrayList<>(spec.lore().size());
                for (String line : spec.lore()) {
                    lore.add(lang.parse(MiscGuiHelper.ensureNonItalic(line), player)
                        .decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
            }
            item.setItemMeta(meta);
        }

        for (Map.Entry<String, Integer> entry : spec.enchants().entrySet()) {
            NamespacedKey key = NamespacedKey.fromString(entry.getKey());
            if (key == null) continue;
            Enchantment enchant = enchantRegistry.get(key);
            if (enchant != null) {
                item.addUnsafeEnchantment(enchant, entry.getValue());
            }
        }
        return item;
    }

    private static boolean placeInPreferredSlot(@NotNull PlayerInventory inv, @Nullable String rawSlot, @NotNull ItemStack item) {
        if (rawSlot == null || rawSlot.isBlank()) return false;
        String slot = rawSlot.trim().toLowerCase(Locale.ROOT);
        switch (slot) {
            case "helmet", "head" -> {
                if (isEmpty(inv.getHelmet())) {
                    inv.setHelmet(item);
                    return true;
                }
                return false;
            }
            case "chestplate", "chest" -> {
                if (isEmpty(inv.getChestplate())) {
                    inv.setChestplate(item);
                    return true;
                }
                return false;
            }
            case "leggings", "legs" -> {
                if (isEmpty(inv.getLeggings())) {
                    inv.setLeggings(item);
                    return true;
                }
                return false;
            }
            case "boots", "feet" -> {
                if (isEmpty(inv.getBoots())) {
                    inv.setBoots(item);
                    return true;
                }
                return false;
            }
            case "offhand", "off_hand" -> {
                if (isEmpty(inv.getItemInOffHand())) {
                    inv.setItemInOffHand(item);
                    return true;
                }
                return false;
            }
            default -> {
                try {
                    int index = Integer.parseInt(slot) - 1;
                    if (index >= 0 && index < 36 && isEmpty(inv.getItem(index))) {
                        inv.setItem(index, item);
                        return true;
                    }
                } catch (NumberFormatException ignored) {
                }
                return false;
            }
        }
    }

    private static boolean isEmpty(@Nullable ItemStack item) {
        return item == null || item.getType().isAir();
    }
}
