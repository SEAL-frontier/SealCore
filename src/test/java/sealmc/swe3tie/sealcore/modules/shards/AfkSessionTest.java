package sealmc.swe3tie.sealcore.modules.shards;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AfkSessionTest {
    private static final long SECOND = 1_000_000_000L;

    @Test
    void earnsOnlyAfterFullIntervalAndRoundsCountdownUp() {
        var session = new AfkSession(0, 60);
        assertEquals(60, session.secondsLeft(1));
        assertEquals(1, session.secondsLeft(60 * SECOND - 1));
        assertFalse(session.beginReward(60 * SECOND - 1));
        assertTrue(session.beginReward(60 * SECOND));
        assertFalse(session.beginReward(120 * SECOND));
    }

    @Test
    void slowDepositOrLagCannotQueueCatchupRewards() {
        var session = new AfkSession(0, 30);
        assertTrue(session.beginReward(300 * SECOND));
        assertFalse(session.beginReward(301 * SECOND));
        session.finishReward(305 * SECOND);
        assertEquals(30, session.secondsLeft(305 * SECOND));
        assertFalse(session.beginReward(334 * SECOND));
        assertTrue(session.beginReward(335 * SECOND));
    }

    @Test
    void retryWaitsFullIntervalAfterFailureToo() {
        var session = new AfkSession(0, 45);
        assertTrue(session.beginReward(45 * SECOND));
        session.finishReward(46 * SECOND);
        assertFalse(session.beginReward(90 * SECOND));
        assertTrue(session.beginReward(91 * SECOND));
    }

    @Test
    void rankChangesResetIntervalButRepeatedChecksDoNot() {
        var session = new AfkSession(0, 60);
        session.updateInterval(10 * SECOND, 60);
        assertEquals(50, session.secondsLeft(10 * SECOND));
        session.updateInterval(10 * SECOND, 30);
        assertEquals(30, session.secondsLeft(10 * SECOND));
        session.updateInterval(20 * SECOND, 30);
        assertTrue(session.beginReward(40 * SECOND));
    }
}
