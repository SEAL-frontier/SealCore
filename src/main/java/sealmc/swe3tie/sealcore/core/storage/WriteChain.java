package sealmc.swe3tie.sealcore.core.storage;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Serializes asynchronous storage writes onto one ordered chain and lets shutdown drain it completely.
 * <p>
 * A single snapshot of the chain tail is not enough to flush: a write may be enqueued from the
 * completion callback of an earlier write, so the tail can move after the snapshot was taken.
 * {@link #drain(long)} therefore re-reads the tail until it stops moving, bounded by a deadline.
 * <p>
 * Writes never block the caller: {@link #enqueue(Supplier)} returns immediately with the future of
 * that one write, and a failed write is logged without breaking the chain for later writes.
 */
public final class WriteChain {

    private final Object lock = new Object();
    private final Logger logger;
    private final String label;
    private CompletableFuture<Void> tail = CompletableFuture.completedFuture(null);

    public WriteChain(@NotNull Logger logger, @NotNull String label) {
        this.logger = logger;
        this.label = label;
    }

    /**
     * Appends {@code work} to the chain. {@code work} is only invoked once every previously enqueued
     * write has finished, so SQL statements keep their submission order.
     *
     * @return a future that completes when this write finishes (exceptionally if it failed)
     */
    @NotNull
    public CompletableFuture<Void> enqueue(@NotNull Supplier<CompletableFuture<Void>> work) {
        synchronized (this.lock) {
            CompletableFuture<Void> next = this.tail
                .handle((ignored, err) -> null)
                .thenCompose(ignored -> work.get())
                .whenComplete((ignored, err) -> {
                    if (err != null) {
                        this.logger.log(Level.SEVERE, this.label + " storage write failed", err);
                    }
                });
            this.tail = next;
            return next;
        }
    }

    /**
     * Blocks the calling thread until the chain is empty and stable, or the timeout expires.
     * Call this only from shutdown paths, never from a gameplay handler.
     *
     * @return {@code true} if every write finished, {@code false} on timeout
     */
    public boolean drain(long timeoutMillis) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.max(1L, timeoutMillis));
        while (true) {
            CompletableFuture<Void> snapshot;
            synchronized (this.lock) {
                snapshot = this.tail;
            }
            if (snapshot.isDone()) {
                // Re-check under the lock: a completion callback may have enqueued another write.
                synchronized (this.lock) {
                    if (this.tail == snapshot) return true;
                }
                continue;
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0L) return false;
            try {
                snapshot.get(remaining, TimeUnit.NANOSECONDS);
            } catch (TimeoutException e) {
                return false;
            } catch (ExecutionException e) {
                // The write already logged its failure; keep draining the writes queued behind it.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
            synchronized (this.lock) {
                if (this.tail == snapshot) return true;
            }
        }
    }
}
