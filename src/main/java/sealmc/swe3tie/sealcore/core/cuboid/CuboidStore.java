package sealmc.swe3tie.sealcore.core.cuboid;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.YamlFile;
import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Point;
import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Type;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One area per world and type. Never take a lock or load chunks on the block event path. */
public final class CuboidStore {
    private final YamlFile file;
    private volatile Map<String, Map<Type, Cuboid>> worlds = Map.of();

    public CuboidStore(@NotNull Path path) {
        this.file = new YamlFile(path, null);
    }

    public boolean contains(Type type, String world, int x, int y, int z) {
        Map<Type, Cuboid> areas = this.worlds.get(world);
        Cuboid area = areas == null ? null : areas.get(type);
        return area != null && area.contains(x, y, z);
    }

    public boolean contains(Type type, Location at) {
        return contains(type, at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    public boolean hasSpawn(String world) {
        return this.worlds.getOrDefault(world, Map.of()).containsKey(Type.SPAWN);
    }

    boolean isSpawn(Block block) {
        return contains(Type.SPAWN, block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public boolean isProtected(String world, int x, int y, int z) {
        return contains(Type.SPAWN, world, x, y, z)
            || contains(Type.AFK, world, x, y, z)
            || contains(Type.PVP, world, x, y, z);
    }

    public boolean isPvp(String world, int x, int y, int z) {
        return contains(Type.PVP, world, x, y, z);
    }

    public boolean isPvp(Location at) {
        return isPvp(at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    public boolean isKoth(String world, int x, int y, int z) {
        return contains(Type.KOTH, world, x, y, z);
    }

    public boolean isNearKoth(String world, int x, int y, int z, int horizontalMargin) {
        Map<Type, Cuboid> areas = this.worlds.get(world);
        Cuboid area = areas == null ? null : areas.get(Type.KOTH);
        return area != null && area.containsWithHorizontalMargin(x, y, z, horizontalMargin);
    }

    /** Returns {@code true} if player-vs-player combat is permitted here (even inside a SPAWN/AFK/PVP cuboid). */
    public boolean allowsPvp(String world, int x, int y, int z) {
        return contains(Type.PVP, world, x, y, z) || contains(Type.KOTH, world, x, y, z);
    }

    public boolean allowsPvp(Location at) {
        return allowsPvp(at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    public Cuboid get(String world, Type type) {
        Map<Type, Cuboid> areas = this.worlds.get(world);
        return areas == null ? null : areas.get(type);
    }

    boolean isProtected(Block block) {
        return isProtected(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    boolean isProtected(Location at) {
        return isProtected(at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    public synchronized void load() throws ConfigException {
        YamlConfiguration yaml = this.file.load();
        Map<String, Map<Type, Cuboid>> next = new LinkedHashMap<>();
        if (yaml.contains("cuboids") && !yaml.isList("cuboids")) throw new ConfigException("Expected a list in cuboids.yml");
        for (Object raw : yaml.getList("cuboids", List.of())) {
            if (!(raw instanceof Map<?, ?> entry) || !(entry.get("world") instanceof String world)
                || !(entry.get("type") instanceof String name)) {
                throw new ConfigException("Missing world or type in cuboids.yml");
            }
            try {
                Type type = Type.valueOf(name.toUpperCase(Locale.ROOT));
                boolean whole = Boolean.TRUE.equals(entry.get("whole-world"));
                if (whole && (entry.containsKey("min") || entry.containsKey("max"))) {
                    throw new IllegalArgumentException("Whole worlds cannot have corners");
                }
                Cuboid area = new Cuboid(type, world, whole ? null : point(entry.get("min")), whole ? null : point(entry.get("max")));
                if (next.computeIfAbsent(world, w -> new EnumMap<>(Type.class)).put(type, area) != null) {
                    throw new IllegalArgumentException("Duplicate area");
                }
            } catch (IllegalArgumentException e) {
                throw new ConfigException("Invalid cuboids.yml entry " + world + "/" + name + ": " + e.getMessage(), e);
            }
        }
        this.worlds = next;
    }

    private static Point point(Object value) {
        if (value instanceof List<?> coords && coords.size() == 3 && coords.get(0) instanceof Integer x
            && coords.get(1) instanceof Integer y && coords.get(2) instanceof Integer z) {
            return new Point(x, y, z);
        }
        throw new IllegalArgumentException("Expected [x, y, z] block coordinates");
    }

    public List<Cuboid> all() {
        List<Cuboid> out = new ArrayList<>();
        for (Map<Type, Cuboid> areas : this.worlds.values()) {
            out.addAll(areas.values());
        }
        return List.copyOf(out);
    }

    /** A failed write must not install a region that will vanish after a restart. */
    public synchronized void set(@NotNull Cuboid area) throws ConfigException {
        var next = new LinkedHashMap<>(this.worlds);
        var areas = new EnumMap<Type, Cuboid>(Type.class);
        areas.putAll(next.getOrDefault(area.world(), Map.of()));
        areas.put(area.type(), area);
        next.put(area.world(), areas);

        save(next);
        this.worlds = next;
    }

    /** Removes a cuboid for the given world and type. Returns {@code false} if no matching cuboid exists. */
    public synchronized boolean remove(@NotNull String world, @NotNull Type type) throws ConfigException {
        Map<Type, Cuboid> existing = this.worlds.get(world);
        if (existing == null || !existing.containsKey(type)) return false;

        var next = new LinkedHashMap<>(this.worlds);
        var areas = new EnumMap<Type, Cuboid>(Type.class);
        areas.putAll(existing);
        areas.remove(type);
        if (areas.isEmpty()) next.remove(world);
        else next.put(world, areas);

        save(next);
        this.worlds = next;
        return true;
    }

    private void save(@NotNull Map<String, Map<Type, Cuboid>> next) throws ConfigException {
        var entries = new ArrayList<Map<String, Object>>();
        for (var world : next.values()) {
            for (Cuboid cuboid : world.values()) {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("world", cuboid.world());
                entry.put("type", cuboid.type().id());
                if (cuboid.min() == null) {
                    entry.put("whole-world", true);
                } else {
                    entry.put("min", List.of(cuboid.min().x(), cuboid.min().y(), cuboid.min().z()));
                    entry.put("max", List.of(cuboid.max().x(), cuboid.max().y(), cuboid.max().z()));
                }
                entries.add(entry);
            }
        }
        var yaml = new YamlConfiguration();
        yaml.set("cuboids", entries);
        this.file.save(yaml);
    }
}
