package sealmc.swe3tie.sealcore.core.cuboid;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Point;
import sealmc.swe3tie.sealcore.core.cuboid.Cuboid.Type;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CuboidTest {
    @TempDir Path temp;

    @Test
    void reversedCornersNormalizeAllAxesAndIncludeEdges() {
        var area = new Cuboid(Type.SPAWN, "world", new Point(5, 70, -2), new Point(-5, -10, -20));
        assertEquals(new Point(-5, -10, -20), area.min());
        assertEquals(new Point(5, 70, -2), area.max());
        assertTrue(area.contains(-5, -10, -20));
        assertTrue(area.contains(5, 70, -2));
        assertFalse(area.contains(6, 70, -2));
        assertFalse(area.contains(-5, -11, -20));
        assertFalse(area.contains(0, 0, -21));
    }

    @Test
    void wholeWorldHasNoHeightOrCoordinateLimits() {
        var area = new Cuboid(Type.AFK, "world", null, null);
        assertTrue(area.contains(Integer.MIN_VALUE, Integer.MAX_VALUE, 0));
        assertThrows(IllegalArgumentException.class, () -> new Cuboid(Type.SPAWN, "world", new Point(0, 0, 0), null));
        assertThrows(IllegalArgumentException.class, () -> new Cuboid(Type.SPAWN, " ", null, null));
    }

    @Test
    void persistsOverlappingTypesAndIndependentWorldsThenReplacesSameWorldType() throws Exception {
        Path file = temp.resolve("cuboids.yml");
        var store = new CuboidStore(file);
        store.load();
        assertFalse(store.contains(Type.SPAWN, "world", 0, 0, 0));
        store.set(new Cuboid(Type.SPAWN, "world", null, null));
        store.set(new Cuboid(Type.AFK, "world", new Point(-3, -3, -3), new Point(3, 3, 3)));
        store.set(new Cuboid(Type.RTPQ, "other", null, null));
        var restored = new CuboidStore(file);
        restored.load();
        assertTrue(restored.contains(Type.SPAWN, "world", -100, 200, 100));
        assertFalse(restored.contains(Type.SPAWN, "other", 0, 0, 0));
        assertTrue(restored.contains(Type.AFK, "world", 0, 0, 0));
        assertFalse(restored.contains(Type.AFK, "world", 4, 0, 0));
        assertTrue(restored.contains(Type.RTPQ, "other", 100, 200, 100));
        restored.set(new Cuboid(Type.AFK, "world", new Point(10, 10, 10), new Point(11, 11, 11)));
        restored.load();
        assertFalse(restored.contains(Type.AFK, "world", 0, 0, 0));
        assertTrue(restored.contains(Type.AFK, "world", 10, 10, 10));
        assertTrue(restored.contains(Type.SPAWN, "world", 0, 0, 0));
    }

    @Test
    void badYamlAndMalformedEntriesRetainExistingProtection() throws Exception {
        Path file = temp.resolve("cuboids.yml");
        var store = new CuboidStore(file);
        store.set(new Cuboid(Type.SPAWN, "world", null, null));
        for (String invalid : List.of("cuboids: [", "cuboids: false", "cuboids:\n- world: world\n  type: typo\n",
            "cuboids:\n- world: world\n  type: spawn\n  min: [0.1, 0, 0]\n  max: [1, 1, 1]\n")) {
            Files.writeString(file, invalid);
            assertThrows(ConfigException.class, store::load, invalid);
            assertTrue(store.contains(Type.SPAWN, "world", 0, 0, 0));
        }
        var yaml = new YamlConfiguration();
        var entry = Map.of("world", "world", "type", "spawn", "whole-world", true);
        yaml.set("cuboids", List.of(entry, entry));
        yaml.save(file.toFile());
        assertThrows(ConfigException.class, store::load);
        assertTrue(store.contains(Type.SPAWN, "world", 0, 0, 0));
    }

    @Test
    void failedSaveDoesNotPublishPhantomRegion() throws Exception {
        Path blocker = temp.resolve("not-directory");
        Files.writeString(blocker, "blocked");
        var store = new CuboidStore(blocker.resolve("cuboids.yml"));
        assertThrows(ConfigException.class, () -> store.set(new Cuboid(Type.SPAWN, "world", null, null)));
        assertFalse(store.contains(Type.SPAWN, "world", 0, 0, 0));
    }
}
