package sealmc.swe3tie.sealcore.modules.teleport.warp;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Thread-safe warp registry backed by {@code modules/teleport/warps.yml}.
 */
public final class WarpStore {

    public record WarpEntry(
        @NotNull String name,
        @NotNull String worldName,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        @Nullable String alias
    ) {
    }

    private final Map<String, WarpEntry> byName = new LinkedHashMap<>();
    private final Map<String, String> aliasToNameKey = new LinkedHashMap<>();

    @Nullable
    public static String normalizeAlias(@Nullable String raw) {
        if (raw == null) return null;
        String clean = raw.trim();
        while (clean.startsWith("/")) {
            clean = clean.substring(1).trim();
        }
        if (clean.isEmpty()) return null;
        return clean.toLowerCase(Locale.ROOT);
    }

    public synchronized void put(@NotNull WarpEntry entry) {
        String key = entry.name().toLowerCase(Locale.ROOT);
        WarpEntry previous = this.byName.get(key);
        if (previous != null && previous.alias() != null) {
            this.aliasToNameKey.remove(previous.alias());
        }

        String alias = normalizeAlias(entry.alias());
        if (alias != null) {
            String otherKey = this.aliasToNameKey.get(alias);
            if (otherKey != null && !otherKey.equals(key)) {
                WarpEntry other = this.byName.get(otherKey);
                if (other != null) {
                    this.byName.put(otherKey, new WarpEntry(
                        other.name(), other.worldName(), other.x(), other.y(), other.z(), other.yaw(), other.pitch(), null
                    ));
                }
            }
            this.aliasToNameKey.put(alias, key);
        }

        this.byName.put(key, new WarpEntry(
            entry.name(), entry.worldName(), entry.x(), entry.y(), entry.z(), entry.yaw(), entry.pitch(), alias
        ));
    }

    @Nullable
    public synchronized WarpEntry findByName(@NotNull String name) {
        return this.byName.get(name.trim().toLowerCase(Locale.ROOT));
    }

    @Nullable
    public synchronized WarpEntry findByAlias(@NotNull String alias) {
        String normalized = normalizeAlias(alias);
        if (normalized == null) return null;
        String key = this.aliasToNameKey.get(normalized);
        return key == null ? null : this.byName.get(key);
    }

    @Nullable
    public synchronized WarpEntry remove(@NotNull String name) {
        String key = name.trim().toLowerCase(Locale.ROOT);
        WarpEntry removed = this.byName.remove(key);
        if (removed != null && removed.alias() != null) {
            this.aliasToNameKey.remove(removed.alias());
        }
        return removed;
    }

    @NotNull
    public synchronized List<String> names() {
        List<String> out = new ArrayList<>(this.byName.size());
        for (WarpEntry entry : this.byName.values()) {
            out.add(entry.name());
        }
        return out;
    }

    @NotNull
    public synchronized List<String> aliases() {
        return List.copyOf(this.aliasToNameKey.keySet());
    }

    public synchronized void loadFrom(@Nullable ConfigurationSection root) {
        this.byName.clear();
        this.aliasToNameKey.clear();
        if (root == null) return;
        ConfigurationSection warps = root.getConfigurationSection("warps");
        if (warps == null) return;

        for (String key : warps.getKeys(false)) {
            ConfigurationSection sec = warps.getConfigurationSection(key);
            if (sec == null) continue;
            String worldName = sec.getString("world");
            if (worldName == null || worldName.isBlank()) continue;
            String displayName = sec.getString("name", key);
            if (displayName == null || displayName.isBlank()) displayName = key;
            String alias = normalizeAlias(sec.getString("alias"));
            this.put(new WarpEntry(
                displayName.trim(),
                worldName.trim(),
                sec.getDouble("x"),
                sec.getDouble("y"),
                sec.getDouble("z"),
                (float) sec.getDouble("yaw"),
                (float) sec.getDouble("pitch"),
                alias
            ));
        }
    }

    public synchronized void saveTo(@NotNull YamlConfiguration root) {
        root.set("warps", null);
        for (Map.Entry<String, WarpEntry> mapEntry : this.byName.entrySet()) {
            WarpEntry w = mapEntry.getValue();
            String path = "warps." + mapEntry.getKey();
            root.set(path + ".name", w.name());
            root.set(path + ".world", w.worldName());
            root.set(path + ".x", w.x());
            root.set(path + ".y", w.y());
            root.set(path + ".z", w.z());
            root.set(path + ".yaw", w.yaw());
            root.set(path + ".pitch", w.pitch());
            if (w.alias() != null) {
                root.set(path + ".alias", w.alias());
            }
        }
    }

    public void loadFile(@NotNull Path path) {
        if (!Files.exists(path)) {
            this.loadFrom(null);
            return;
        }
        this.loadFrom(YamlConfiguration.loadConfiguration(path.toFile()));
    }

    public void saveFile(@NotNull Path path) throws IOException {
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        this.saveTo(yaml);
        Path tmp = path.resolveSibling(path.getFileName().toString() + ".tmp");
        yaml.save(tmp.toFile());
        try {
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
