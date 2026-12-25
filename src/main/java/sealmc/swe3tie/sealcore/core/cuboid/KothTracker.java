package sealmc.swe3tie.sealcore.core.cuboid;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Pure state machine for traditional seize-territory KoTH capture mechanics.
 * <p>
 * Rules:
 * <ul>
 *   <li>Capture time: {@code 120s} default (configurable).</li>
 *   <li>Grace period: {@code 5s} default when the capturing player leaves an otherwise empty hill.</li>
 *   <li>Contested when 2+ eligible players occupy the hill (capture progress pauses).</li>
 *   <li>When progress reaches {@code captureSeconds}, the hill turns the player's color and records ownership.</li>
 *   <li>If a different player stands alone on an already-owned hill, they start a fresh capture to seize it.</li>
 * </ul>
 */
public final class KothTracker {

    public static final int DEFAULT_CAPTURE_SECONDS = 120;
    public static final int DEFAULT_GRACE_SECONDS = 5;

    public enum State {
        IDLE,
        CAPTURING,
        GRACE,
        CONTESTED,
        CAPTURED
    }

    public enum EventKind {
        NONE,
        CAPTURE_STARTED,
        CONTESTED_STARTED,
        GRACE_STARTED,
        CAPTURE_RESUMED,
        CAPTURE_RESET,
        CAPTURED
    }

    public record Occupant(@NotNull UUID id, @NotNull String name) {
    }

    public record TickResult(
        @NotNull EventKind event,
        @NotNull State state,
        @Nullable UUID activePlayerId,
        @Nullable String activePlayerName,
        @Nullable UUID ownerId,
        @Nullable String ownerName,
        int progressSeconds,
        int captureSeconds,
        int graceRemainingSeconds,
        int occupantCount
    ) {
        public int remainingSeconds() {
            return Math.max(0, this.captureSeconds - this.progressSeconds);
        }

        public float progressFraction() {
            if (this.state == State.CAPTURED) return 1.0f;
            if (this.captureSeconds <= 0) return 0.0f;
            return Math.clamp((float) this.progressSeconds / (float) this.captureSeconds, 0.0f, 1.0f);
        }
    }

    private final int captureSeconds;
    private final int graceSeconds;

    private State state = State.IDLE;
    @Nullable
    private UUID capturerId;
    @Nullable
    private String capturerName;
    @Nullable
    private UUID ownerId;
    @Nullable
    private String ownerName;
    private int progressSeconds;
    private int graceRemainingSeconds;

    public KothTracker() {
        this(DEFAULT_CAPTURE_SECONDS, DEFAULT_GRACE_SECONDS);
    }

    public KothTracker(int captureSeconds, int graceSeconds) {
        this.captureSeconds = Math.max(1, captureSeconds);
        this.graceSeconds = Math.max(0, graceSeconds);
    }

    public void reset() {
        this.state = State.IDLE;
        this.capturerId = null;
        this.capturerName = null;
        this.ownerId = null;
        this.ownerName = null;
        this.progressSeconds = 0;
        this.graceRemainingSeconds = 0;
    }

    @NotNull
    public State state() {
        return this.state;
    }

    @Nullable
    public UUID ownerId() {
        return this.ownerId;
    }

    @Nullable
    public String ownerName() {
        return this.ownerName;
    }

    @Nullable
    public UUID capturerId() {
        return this.capturerId;
    }

    public int progressSeconds() {
        return this.progressSeconds;
    }

    public int graceRemainingSeconds() {
        return this.graceRemainingSeconds;
    }

    /** Advances the KoTH hill state by one second given the eligible players currently on the hill. */
    @NotNull
    public TickResult tick(@NotNull List<Occupant> occupants) {
        int count = occupants.size();

        // Multiple players on the hill -> contested (pause progress)
        if (count >= 2) {
            if (this.capturerId != null) {
                EventKind kind = this.state == State.CONTESTED ? EventKind.NONE : EventKind.CONTESTED_STARTED;
                this.state = State.CONTESTED;
                this.graceRemainingSeconds = 0;
                return snapshot(kind, count);
            }
            // No active capturer yet (hill was IDLE or CAPTURED), but multiple players are fighting on it
            EventKind kind = this.state == State.CONTESTED ? EventKind.NONE : EventKind.CONTESTED_STARTED;
            this.state = State.CONTESTED;
            return snapshot(kind, count);
        }

        // Empty hill
        if (count == 0) {
            if (this.capturerId != null) {
                if (this.graceSeconds <= 0) {
                    return resetCaptureToBase(EventKind.CAPTURE_RESET, 0);
                }
                if (this.state != State.GRACE) {
                    this.state = State.GRACE;
                    this.graceRemainingSeconds = this.graceSeconds;
                    return snapshot(EventKind.GRACE_STARTED, 0);
                }
                this.graceRemainingSeconds--;
                if (this.graceRemainingSeconds <= 0) {
                    return resetCaptureToBase(EventKind.CAPTURE_RESET, 0);
                }
                return snapshot(EventKind.NONE, 0);
            }
            this.state = this.ownerId != null ? State.CAPTURED : State.IDLE;
            return snapshot(EventKind.NONE, 0);
        }

        // Exactly 1 player on the hill
        Occupant solo = occupants.getFirst();

        // Already owns the hill and no one else is challenging it
        if (this.ownerId != null && this.ownerId.equals(solo.id()) && (this.capturerId == null || this.capturerId.equals(solo.id()))) {
            this.capturerId = null;
            this.capturerName = null;
            this.progressSeconds = 0;
            this.graceRemainingSeconds = 0;
            this.ownerName = solo.name();
            this.state = State.CAPTURED;
            return snapshot(EventKind.NONE, 1);
        }

        // Same player returning during grace or winning a contest
        if (this.capturerId != null && this.capturerId.equals(solo.id())) {
            this.capturerName = solo.name();
            EventKind kind = (this.state == State.GRACE || this.state == State.CONTESTED)
                ? EventKind.CAPTURE_RESUMED
                : EventKind.NONE;
            this.state = State.CAPTURING;
            this.graceRemainingSeconds = 0;
            this.progressSeconds++;
            if (this.progressSeconds >= this.captureSeconds) {
                this.ownerId = solo.id();
                this.ownerName = solo.name();
                this.capturerId = null;
                this.capturerName = null;
                this.progressSeconds = 0;
                this.state = State.CAPTURED;
                return snapshot(EventKind.CAPTURED, 1);
            }
            return snapshot(kind, 1);
        }

        // New solo player starts a fresh capture (taking over from IDLE, CAPTURED, GRACE, or a lost CONTESTED)
        this.capturerId = solo.id();
        this.capturerName = solo.name();
        this.progressSeconds = 1;
        this.graceRemainingSeconds = 0;
        if (this.progressSeconds >= this.captureSeconds) {
            this.ownerId = solo.id();
            this.ownerName = solo.name();
            this.capturerId = null;
            this.capturerName = null;
            this.progressSeconds = 0;
            this.state = State.CAPTURED;
            return snapshot(EventKind.CAPTURED, 1);
        }
        this.state = State.CAPTURING;
        return snapshot(EventKind.CAPTURE_STARTED, 1);
    }

    @NotNull
    private TickResult resetCaptureToBase(@NotNull EventKind kind, int occupantCount) {
        this.capturerId = null;
        this.capturerName = null;
        this.progressSeconds = 0;
        this.graceRemainingSeconds = 0;
        this.state = this.ownerId != null ? State.CAPTURED : State.IDLE;
        return snapshot(kind, occupantCount);
    }

    @NotNull
    private TickResult snapshot(@NotNull EventKind event, int occupantCount) {
        UUID activeId = this.capturerId != null ? this.capturerId : this.ownerId;
        String activeName = this.capturerId != null ? this.capturerName : this.ownerName;
        return new TickResult(
            event,
            this.state,
            activeId,
            activeName,
            this.ownerId,
            this.ownerName,
            this.progressSeconds,
            this.captureSeconds,
            this.graceRemainingSeconds,
            occupantCount
        );
    }
}
