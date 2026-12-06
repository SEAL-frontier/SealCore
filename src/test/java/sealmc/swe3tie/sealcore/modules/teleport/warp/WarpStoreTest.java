package sealmc.swe3tie.sealcore.modules.teleport.warp;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class WarpStoreTest {

    @Test
    void storesFindsReassignsAliasAndRemovesWarps() {
        WarpStore store = new WarpStore();
        store.put(new WarpStore.WarpEntry("Crates", "world", 10.5, 64.0, -20.5, 90.0f, 0.0f, "/Crates"));

        WarpStore.WarpEntry byName = store.findByName("crates");
        assertNotNull(byName);
        assertEquals("Crates", byName.name());
        assertEquals("crates", byName.alias());

        WarpStore.WarpEntry byAlias = store.findByAlias("/CRATES");
        assertNotNull(byAlias);
        assertEquals("Crates", byAlias.name());

        // Reassign alias to another warp
        store.put(new WarpStore.WarpEntry("Shop", "spawn", 0.5, 70.0, 0.5, 0.0f, 0.0f, "crates"));
        assertNull(store.findByName("crates").alias());
        assertEquals("Shop", store.findByAlias("crates").name());

        WarpStore.WarpEntry removed = store.remove("shop");
        assertNotNull(removed);
        assertNull(store.findByName("shop"));
        assertNull(store.findByAlias("crates"));
        assertEquals(List.of("Crates"), store.names());
    }

    @Test
    void persistsAndLoadsFromYamlFile(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("warps.yml");
        WarpStore store = new WarpStore();
        store.put(new WarpStore.WarpEntry("Spawn", "spawn", 0.5, 100.0, 0.5, 180.0f, 0.0f, "hub"));
        store.saveFile(file);

        WarpStore reloaded = new WarpStore();
        reloaded.loadFile(file);
        WarpStore.WarpEntry entry = reloaded.findByName("spawn");
        assertNotNull(entry);
        assertEquals("Spawn", entry.name());
        assertEquals("spawn", entry.worldName());
        assertEquals(100.0, entry.y());
        assertEquals("hub", entry.alias());
        assertNotNull(reloaded.findByAlias("hub"));

        YamlConfiguration raw = YamlConfiguration.loadConfiguration(file.toFile());
        assertEquals("hub", raw.getString("warps.spawn.alias"));
    }
}
