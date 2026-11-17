package com.ikko.aura.reco

import com.ikko.aura.reco.ListenRules.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListenRulesTest {
    private fun v(playedMs: Long, durationMs: Long, t: Transition) = ListenRules.verdict(playedMs, durationMs, t)

    @Test
    fun `four fifths heard is a full listen however it was left`() {
        assertEquals(Verdict.COMPLETED, v(160_000, 200_000, Transition.USER_SKIP))
        assertEquals(Verdict.COMPLETED, v(160_000, 200_000, Transition.UNKNOWN))
        assertEquals(Verdict.COMPLETED, v(164_000, 200_000, Transition.QUEUE_REPLACED))
    }

    @Test
    fun `a natural end after a seek to the last seconds is not a full listen`() {
        assertEquals(Verdict.INTERRUPTED, v(8_000, 200_000, Transition.AUTO))
    }

    @Test
    fun `an unknown cause or a replaced queue is never a skip`() {
        assertEquals(Verdict.INTERRUPTED, v(3_000, 200_000, Transition.UNKNOWN))
        assertEquals(Verdict.INTERRUPTED, v(3_000, 200_000, Transition.QUEUE_REPLACED))
        assertEquals(Verdict.GLANCE, v(1_000, 200_000, Transition.UNKNOWN))
    }

    @Test
    fun `the listener's skips are graded by how soon they came`() {
        assertEquals(Verdict.SKIPPED_INSTANT, v(4_999, 200_000, Transition.USER_SKIP))
        assertEquals(Verdict.SKIPPED_QUICK, v(14_999, 200_000, Transition.USER_SKIP))
        assertEquals(Verdict.SKIPPED, v(40_000, 200_000, Transition.USER_SKIP))
        assertEquals(Verdict.PARTIAL, v(90_000, 200_000, Transition.USER_SKIP))
    }

    @Test
    fun `a song of unknown length is judged on time alone`() {
        assertEquals(Verdict.COMPLETED, v(30_000, 0, Transition.AUTO))
        assertEquals(Verdict.PARTIAL, v(60_000, 0, Transition.USER_SKIP))
        assertEquals(Verdict.SKIPPED_QUICK, v(10_000, -1, Transition.USER_SKIP))
        assertEquals(Verdict.INTERRUPTED, v(10_000, 0, Transition.UNKNOWN))
    }

    @Test
    fun `a repeat is a replay, and a glance is not written`() {
        assertEquals(Verdict.REPLAY, v(200_000, 200_000, Transition.REPEAT))
        assertNull(ListenRules.outcome(Verdict.GLANCE))
        assertEquals(Outcome.SKIPPED_EARLY, ListenRules.outcome(Verdict.SKIPPED_INSTANT))
        assertEquals(Outcome.COMPLETED, ListenRules.outcome(Verdict.REPLAY))
    }
}
