package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TpaRequestStoreTest {

    @Test
    void supportsMultipleIncomingAndRefreshesPerPair() {
        TpaRequestStore store = new TpaRequestStore();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        UUID charlie = UUID.randomUUID();

        long now = 1_000_000L;
        store.put(new TpaRequestStore.TpaRequest(alice, "Alice", charlie, "Charlie", TpaType.TPA, now, now + 60_000L));
        store.put(new TpaRequestStore.TpaRequest(bob, "Bob", charlie, "Charlie", TpaType.TPAHERE, now + 1_000L, now + 61_000L));

        TpaRequestStore.TpaRequest latest = store.latestIncoming(charlie, now + 2_000L);
        assertNotNull(latest);
        assertEquals("Bob", latest.senderName());
        assertEquals(TpaType.TPAHERE, latest.type());

        TpaRequestStore.TpaRequest fromAlice = store.incomingFrom(charlie, "alice", now + 2_000L);
        assertNotNull(fromAlice);
        assertEquals(alice, fromAlice.senderId());

        // Re-sending refreshes the (alice, charlie) pair without duplicating
        store.put(new TpaRequestStore.TpaRequest(alice, "Alice", charlie, "Charlie", TpaType.TPAHERE, now + 5_000L, now + 65_000L));
        List<String> senders = store.incomingSenders(charlie, now + 6_000L);
        assertEquals(2, senders.size());
        assertTrue(senders.contains("Alice"));
        assertTrue(senders.contains("Bob"));

        TpaRequestStore.TpaRequest latestAfterRefresh = store.latestIncoming(charlie, now + 6_000L);
        assertNotNull(latestAfterRefresh);
        assertEquals("Alice", latestAfterRefresh.senderName());
        assertEquals(TpaType.TPAHERE, latestAfterRefresh.type());
    }

    @Test
    void prunesExpiredAndRemovesAtomically() {
        TpaRequestStore store = new TpaRequestStore();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        long now = 10_000L;

        store.put(new TpaRequestStore.TpaRequest(alice, "Alice", bob, "Bob", TpaType.TPA, now, now + 60_000L));
        assertNotNull(store.latestIncoming(bob, now + 59_999L));
        assertNull(store.latestIncoming(bob, now + 60_000L));

        store.put(new TpaRequestStore.TpaRequest(alice, "Alice", bob, "Bob", TpaType.TPA, now + 70_000L, now + 130_000L));
        assertNotNull(store.remove(alice, bob));
        assertNull(store.remove(alice, bob));
    }

    @Test
    void removesAllRequestsOnQuitAndTracksCooldown() {
        TpaRequestStore store = new TpaRequestStore();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        UUID charlie = UUID.randomUUID();
        long now = 50_000L;

        store.put(new TpaRequestStore.TpaRequest(alice, "Alice", bob, "Bob", TpaType.TPA, now, now + 60_000L));
        store.put(new TpaRequestStore.TpaRequest(charlie, "Charlie", alice, "Alice", TpaType.TPAHERE, now, now + 60_000L));
        store.removeAllForPlayer(alice);

        assertNull(store.latestIncoming(bob, now));
        assertNull(store.latestOutgoing(charlie, now));

        store.markCooldown(alice, now);
        assertEquals(5L, store.remainingCooldownSeconds(alice, 5L, now));
        assertEquals(2L, store.remainingCooldownSeconds(alice, 5L, now + 3_000L));
        assertEquals(0L, store.remainingCooldownSeconds(alice, 5L, now + 5_000L));
    }
}
