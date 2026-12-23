package sealmc.swe3tie.sealcore.modules.shards;

/** Monotonic real-time clock; lag cannot queue a burst of rewards and async deposits cannot overlap. */
final class AfkSession {
    private long interval;
    private long nextReward;
    private boolean pending;

    AfkSession(long now, long intervalSeconds) {
        updateInterval(now, intervalSeconds);
    }

    synchronized void updateInterval(long now, long seconds) {
        long nanos = seconds * 1_000_000_000L;
        if (this.interval == nanos) return;
        this.interval = nanos;
        this.nextReward = now + nanos;
    }

    synchronized long secondsLeft(long now) {
        return Math.max(0, (this.nextReward - now + 999_999_999L) / 1_000_000_000L);
    }

    synchronized boolean beginReward(long now) {
        if (this.pending || now - this.nextReward < 0) return false;
        this.pending = true;
        return true;
    }

    synchronized void finishReward(long now) {
        this.pending = false;
        this.nextReward = now + this.interval;
    }
}
