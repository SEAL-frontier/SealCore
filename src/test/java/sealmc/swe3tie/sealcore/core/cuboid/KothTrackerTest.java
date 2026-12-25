package sealmc.swe3tie.sealcore.core.cuboid;

import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.core.cuboid.KothTracker.EventKind;
import sealmc.swe3tie.sealcore.core.cuboid.KothTracker.Occupant;
import sealmc.swe3tie.sealcore.core.cuboid.KothTracker.State;
import sealmc.swe3tie.sealcore.core.cuboid.KothTracker.TickResult;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class KothTrackerTest {

    @Test
    void defaultsMatch120sCaptureAnd5sGrace() {
        assertEquals(120, KothTracker.DEFAULT_CAPTURE_SECONDS);
        assertEquals(5, KothTracker.DEFAULT_GRACE_SECONDS);
    }

    @Test
    void fullCaptureTransitionsToOwnerColorAndNewChallengerSeizes() {
        var tracker = new KothTracker(120, 5);
        var alice = new Occupant(UUID.randomUUID(), "Alice");
        var bob = new Occupant(UUID.randomUUID(), "Bob");

        TickResult first = tracker.tick(List.of(alice));
        assertEquals(EventKind.CAPTURE_STARTED, first.event());
        assertEquals(State.CAPTURING, first.state());
        assertEquals(1, first.progressSeconds());
        assertEquals(119, first.remainingSeconds());

        for (int s = 2; s < 120; s++) {
            TickResult mid = tracker.tick(List.of(alice));
            assertEquals(EventKind.NONE, mid.event());
            assertEquals(State.CAPTURING, mid.state());
            assertEquals(s, mid.progressSeconds());
        }

        TickResult captured = tracker.tick(List.of(alice));
        assertEquals(EventKind.CAPTURED, captured.event());
        assertEquals(State.CAPTURED, captured.state());
        assertEquals(alice.id(), captured.ownerId());
        assertEquals(1.0f, captured.progressFraction());

        // Owner standing alone keeps ownership without restarting capture
        TickResult hold = tracker.tick(List.of(alice));
        assertEquals(EventKind.NONE, hold.event());
        assertEquals(State.CAPTURED, hold.state());
        assertEquals(alice.id(), hold.ownerId());

        // Challenger steps on alone and starts fresh capture
        TickResult challenge = tracker.tick(List.of(bob));
        assertEquals(EventKind.CAPTURE_STARTED, challenge.event());
        assertEquals(State.CAPTURING, challenge.state());
        assertEquals(bob.id(), challenge.activePlayerId());
        assertEquals(alice.id(), challenge.ownerId());
        assertEquals(1, challenge.progressSeconds());
    }

    @Test
    void gracePeriodPreservesProgressOnQuickReentryAndResetsAfterFiveSeconds() {
        var tracker = new KothTracker(120, 5);
        var alice = new Occupant(UUID.randomUUID(), "Alice");

        for (int i = 0; i < 10; i++) {
            tracker.tick(List.of(alice));
        }
        assertEquals(10, tracker.progressSeconds());

        // Leave hill -> grace starts with 5s
        TickResult graceStart = tracker.tick(List.of());
        assertEquals(EventKind.GRACE_STARTED, graceStart.event());
        assertEquals(State.GRACE, graceStart.state());
        assertEquals(5, graceStart.graceRemainingSeconds());

        // Wait 4 more ticks (remaining drops 4, 3, 2, 1) -> still in grace
        assertEquals(4, tracker.tick(List.of()).graceRemainingSeconds());
        assertEquals(3, tracker.tick(List.of()).graceRemainingSeconds());
        assertEquals(2, tracker.tick(List.of()).graceRemainingSeconds());
        assertEquals(1, tracker.tick(List.of()).graceRemainingSeconds());

        // Alice re-enters before 5s elapses -> resumes from 10 -> 11
        TickResult resumed = tracker.tick(List.of(alice));
        assertEquals(EventKind.CAPTURE_RESUMED, resumed.event());
        assertEquals(State.CAPTURING, resumed.state());
        assertEquals(11, resumed.progressSeconds());

        // Leave again and stay off all 5s -> resets to IDLE
        assertEquals(EventKind.GRACE_STARTED, tracker.tick(List.of()).event());
        tracker.tick(List.of()); // 4
        tracker.tick(List.of()); // 3
        tracker.tick(List.of()); // 2
        tracker.tick(List.of()); // 1
        TickResult reset = tracker.tick(List.of()); // 0 -> reset
        assertEquals(EventKind.CAPTURE_RESET, reset.event());
        assertEquals(State.IDLE, reset.state());
        assertEquals(0, reset.progressSeconds());
        assertNull(reset.activePlayerId());
    }

    @Test
    void contestedPausesProgressAndResumesForSurvivorOrSwitchesToChallenger() {
        var tracker = new KothTracker(120, 5);
        var alice = new Occupant(UUID.randomUUID(), "Alice");
        var bob = new Occupant(UUID.randomUUID(), "Bob");

        for (int i = 0; i < 30; i++) {
            tracker.tick(List.of(alice));
        }
        assertEquals(30, tracker.progressSeconds());

        // Bob enters -> contested, progress paused at 30
        TickResult contested = tracker.tick(List.of(alice, bob));
        assertEquals(EventKind.CONTESTED_STARTED, contested.event());
        assertEquals(State.CONTESTED, contested.state());
        assertEquals(30, contested.progressSeconds());
        assertEquals(2, contested.occupantCount());

        // Next contested tick emits NONE and stays frozen at 30
        TickResult stillContested = tracker.tick(List.of(alice, bob));
        assertEquals(EventKind.NONE, stillContested.event());
        assertEquals(30, stillContested.progressSeconds());

        // Bob leaves -> Alice resumes at 31
        TickResult aliceResumes = tracker.tick(List.of(alice));
        assertEquals(EventKind.CAPTURE_RESUMED, aliceResumes.event());
        assertEquals(State.CAPTURING, aliceResumes.state());
        assertEquals(31, aliceResumes.progressSeconds());

        // Contest again, then Alice leaves -> Bob starts fresh at 1
        assertEquals(EventKind.CONTESTED_STARTED, tracker.tick(List.of(alice, bob)).event());
        TickResult bobTakes = tracker.tick(List.of(bob));
        assertEquals(EventKind.CAPTURE_STARTED, bobTakes.event());
        assertEquals(State.CAPTURING, bobTakes.state());
        assertEquals(bob.id(), bobTakes.activePlayerId());
        assertEquals(1, bobTakes.progressSeconds());
    }
}
