package sealmc.swe3tie.sealcore.core.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A YAML file on disk backed by an optional default resource from the jar.
 * <p>
 * On every {@link #load()} the file is created from the default if missing, any registered
 * {@link Migration} steps newer than {@code config-version} are applied, and any key present in
 * the default but missing on disk is copied over with its comments. User values are never
 * overwritten. Paths listed as <em>free sections</em> (for example a user editable map of
 * currencies) are only seeded when the section itself is absent, so deleted entries stay deleted.
 */
public final class YamlFile {

    public static final String VERSION_KEY = "config-version";

    /**
     * Schema migration step applied to an existing file when its {@code config-version} is below
     * {@link #targetVersion()}.
     */
    public record Migration(int targetVersion, @NotNull Consumer<YamlConfiguration> step) {
    }

    private final Path path;
    private final Supplier<InputStream> defaults;
    private final Set<String> freeSections;
    private final List<Migration> migrations;

    private volatile YamlConfiguration config = new YamlConfiguration();

    public YamlFile(@NotNull Path path, @Nullable Supplier<InputStream> defaults, @NotNull Collection<String> freeSections) {
        this(path, defaults, freeSections, List.of());
    }

    public YamlFile(@NotNull Path path, @Nullable Supplier<InputStream> defaults,
                    @NotNull Collection<String> freeSections, @NotNull List<Migration> migrations) {
        this.path = path;
        this.defaults = defaults;
        this.freeSections = Set.copyOf(freeSections);
        this.migrations = migrations.stream()
            .sorted(Comparator.comparingInt(Migration::targetVersion))
            .toList();
    }

    public YamlFile(@NotNull Path path, @Nullable Supplier<InputStream> defaults) {
        this(path, defaults, List.of(), List.of());
    }

    /**
     * Loads (and creates/migrates/merges) the file.
     *
     * @throws ConfigException when the file on disk is not valid YAML or cannot be written
     */
    @NotNull
    public synchronized YamlConfiguration load() throws ConfigException {
        YamlConfiguration defaultConfig = this.loadDefaults();
        YamlConfiguration loaded = new YamlConfiguration();
        boolean existed = Files.exists(this.path);

        try {
            if (existed) {
                String content = Files.readString(this.path, StandardCharsets.UTF_8);
                if (content.startsWith("\uFEFF")) {
                    content = content.substring(1);
                }
                loaded.loadFromString(content);
            }
        } catch (IOException | InvalidConfigurationException e) {
            throw new ConfigException("Invalid YAML in " + this.displayName() + ": " + e.getMessage(), e);
        }

        boolean changed = !existed && defaultConfig != null;
        if (existed && !this.migrations.isEmpty()) {
            changed |= this.applyMigrations(loaded);
        }
        if (defaultConfig != null) {
            changed |= mergeDefaults(loaded, defaultConfig, this.freeSections);
        }

        if (changed) this.save(loaded);
        else this.config = loaded;
        return loaded;
    }

    /** Replace the file atomically before publishing the new configuration. */
    public synchronized void save(@NotNull YamlConfiguration next) throws ConfigException {
        try {
            Path parent = this.path.getParent();
            if (parent != null) Files.createDirectories(parent);
            Path temp = this.path.resolveSibling(this.path.getFileName() + ".tmp");
            Files.writeString(temp, next.saveToString(), StandardCharsets.UTF_8);
            try {
                Files.move(temp, this.path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, this.path, StandardCopyOption.REPLACE_EXISTING);
            }
            this.config = next;
        } catch (IOException e) {
            throw new ConfigException("Could not write " + this.displayName() + ": " + e.getMessage(), e);
        }
    }

    private boolean applyMigrations(@NotNull YamlConfiguration loaded) {
        int currentVersion = loaded.getInt(VERSION_KEY, 0);
        boolean migrated = false;
        for (Migration migration : this.migrations) {
            if (migration.targetVersion() > currentVersion) {
                migration.step().accept(loaded);
                loaded.set(VERSION_KEY, migration.targetVersion());
                currentVersion = migration.targetVersion();
                migrated = true;
            }
        }
        return migrated;
    }

    @NotNull
    private String displayName() {
        Path parent = this.path.getParent();
        Path fileName = this.path.getFileName();
        if (parent != null && parent.getFileName() != null && fileName != null) {
            return parent.getFileName() + "/" + fileName;
        }
        return fileName != null ? fileName.toString() : this.path.toString();
    }

    @NotNull
    public YamlConfiguration config() {
        return this.config;
    }

    @NotNull
    public Path path() {
        return this.path;
    }

    @Nullable
    private YamlConfiguration loadDefaults() throws ConfigException {
        if (this.defaults == null) return null;
        try (InputStream in = this.defaults.get()) {
            if (in == null) return null;
            YamlConfiguration def = new YamlConfiguration();
            def.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return def;
        } catch (IOException | InvalidConfigurationException e) {
            throw new ConfigException("Broken default resource for " + this.path.getFileName(), e);
        }
    }

    /**
     * Copies every key from {@code defaults} that {@code target} lacks, including comments.
     *
     * @return {@code true} if {@code target} was modified
     */
    public static boolean mergeDefaults(@NotNull YamlConfiguration target, @NotNull YamlConfiguration defaults,
                                        @NotNull Set<String> freeSections) {
        boolean changed = false;

        List<String> header = target.options().getHeader();
        if (header.isEmpty() && !defaults.options().getHeader().isEmpty()) {
            target.options().setHeader(defaults.options().getHeader());
            changed = true;
        }

        // Decide up front which free sections the user already has. Checking inside the loop would
        // see the empty section we just created for the first child and skip the rest.
        Set<String> userOwned = new java.util.HashSet<>();
        for (String free : freeSections) {
            if (target.contains(free, true)) userOwned.add(free);
        }

        for (String key : defaults.getKeys(true)) {
            if (isInsideFreeSection(key, userOwned)) continue;
            if (target.contains(key, true)) continue;
            // Parent replaced by a scalar on purpose by the user: leave it alone.
            if (hasScalarParent(target, key)) continue;

            Object value = defaults.get(key);
            if (value instanceof ConfigurationSection) {
                target.createSection(key);
            } else {
                target.set(key, value);
            }
            target.setComments(key, defaults.getComments(key));
            target.setInlineComments(key, defaults.getInlineComments(key));
            changed = true;
        }
        return changed;
    }

    private static boolean isInsideFreeSection(String key, Set<String> userOwned) {
        for (String free : userOwned) {
            if (key.startsWith(free + ".")) return true;
        }
        return false;
    }

    private static boolean hasScalarParent(YamlConfiguration target, String key) {
        int idx = key.lastIndexOf('.');
        while (idx > 0) {
            String parent = key.substring(0, idx);
            if (target.contains(parent, true) && !target.isConfigurationSection(parent)) return true;
            idx = parent.lastIndexOf('.');
        }
        return false;
    }
}
