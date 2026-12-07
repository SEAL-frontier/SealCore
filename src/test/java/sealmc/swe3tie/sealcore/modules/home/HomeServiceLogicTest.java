package sealmc.swe3tie.sealcore.modules.home;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class HomeServiceLogicTest {

    @Test
    void resolvesHighestPermissionOrWildcardLimit() {
        assertEquals(2, HomeService.resolveLimit(2, 10, false, slot -> false));
        assertEquals(6, HomeService.resolveLimit(2, 10, false, slot -> slot == 4 || slot == 6));
        assertEquals(10, HomeService.resolveLimit(2, 10, true, slot -> false));
        assertEquals(5, HomeService.resolveLimit(2, 5, true, slot -> false));
    }

    @Test
    void entryDisplayNameFallsBackToSlotNumber() {
        UUID id = UUID.randomUUID();
        HomeEntry unnamed = new HomeEntry(id, 4, null, "world", 1, 64, 1, 0f, 0f, 0L);
        HomeEntry named = unnamed.withName("Nông trại", 1L);
        assertEquals("4", unnamed.displayName());
        assertEquals("Nông trại", named.displayName());
    }

    @Test
    void resolvesHomeByNameOrSlotNumberAndFindsFirstFreeSlot() {
        UUID id = UUID.randomUUID();
        HomeEntry slot1 = new HomeEntry(id, 1, "Spawn Base", "world", 1, 64, 1, 0f, 0f, 0L);
        HomeEntry slot3 = new HomeEntry(id, 3, null, "world_nether", 2, 70, 2, 0f, 0f, 0L);
        Map<Integer, HomeEntry> homes = Map.of(1, slot1, 3, slot3);

        HomeEntry byName = HomeStore.resolveByQuery(homes, "spawn base");
        HomeEntry bySlot = HomeStore.resolveByQuery(homes, "3");
        assertNotNull(byName);
        assertEquals(1, byName.slot());
        assertNotNull(bySlot);
        assertEquals(3, bySlot.slot());
        assertNull(HomeStore.resolveByQuery(homes, "2"));
        assertNull(HomeStore.resolveByQuery(homes, "missing"));

        assertEquals(2, HomeStore.firstAvailableSlot(homes, 4));
        assertEquals(-1, HomeStore.firstAvailableSlot(Map.of(1, slot1, 2, slot3), 2));
    }
}
