package sealmc.swe3tie.sealcore.core.storage;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WriteChainTest {

    private static final Logger LOGGER = Logger.getLogger("WriteChainTest");

    @Test
    void runsWritesInSubmissionOrder() {
        WriteChain chain = new WriteChain(LOGGER, "Test");
        List<Integer> order = new CopyOnWriteArrayList<>();
        for (int i = 0; i < 20; i++) {
            int value = i;
            chain.enqueue(() -> CompletableFuture.runAsync(() -> order.add(value)));
        }
        assertTrue(chain.drain(5_000L));
        assertEquals(20, order.size());
        for (int i = 0; i < 20; i++) {
            assertEquals(i, order.get(i));
        }
    }

    @Test
    void drainWaitsForWritesEnqueuedByEarlierWrites() {
        WriteChain chain = new WriteChain(LOGGER, "Test");
        AtomicInteger ran = new AtomicInteger();
        chain.enqueue(() -> CompletableFuture.runAsync(() -> {
            ran.incrementAndGet();
            // A completion callback enqueues another write: a single tail snapshot would miss it.
            chain.enqueue(() -> CompletableFuture.runAsync(ran::incrementAndGet));
        }));
        assertTrue(chain.drain(5_000L));
        assertEquals(2, ran.get());
    }

    @Test
    void aFailedWriteDoesNotBreakTheChain() {
        WriteChain chain = new WriteChain(LOGGER, "Test");
        AtomicInteger ran = new AtomicInteger();
        chain.enqueue(() -> CompletableFuture.failedFuture(new IllegalStateException("boom")));
        chain.enqueue(() -> CompletableFuture.runAsync(ran::incrementAndGet));
        assertTrue(chain.drain(5_000L));
        assertEquals(1, ran.get());
    }

    @Test
    void drainReportsTimeoutWhenAWriteNeverCompletes() {
        WriteChain chain = new WriteChain(LOGGER, "Test");
        chain.enqueue(CompletableFuture::new);
        assertFalse(chain.drain(120L));
    }

    @Test
    void drainOnAnEmptyChainSucceedsImmediately() {
        assertTrue(new WriteChain(LOGGER, "Test").drain(50L));
    }
}
