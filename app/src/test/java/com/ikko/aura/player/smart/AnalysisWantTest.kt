package com.ikko.aura.player.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AnalysisWantTest {
    @Test fun aSongTheWatcherStoppedAskingForIsAbandoned() {
        // Asked last at 10 s; the watcher, still running, has asked only for others since, up to 16 s.
        assertTrue(AnalysisWant.abandoned(wantedAt = 10_000, lastAskAt = 16_000, staleMs = 5_000))
        // Still asked for (it is next): kept.
        assertFalse(AnalysisWant.abandoned(wantedAt = 16_000, lastAskAt = 16_000, staleMs = 5_000))
        // Paused: the watcher asks for nothing at all, so nothing is abandoned however long the pause.
        assertFalse(AnalysisWant.abandoned(wantedAt = 10_000, lastAskAt = 10_000, staleMs = 5_000))
    }

    @Test fun theCheckpointStopsOnlyTheWatchedWorkAndOnlyOnceItIsUnwanted() {
        // Outside an analysis (another decode), the checkpoint is nothing.
        AnalysisWant.checkpoint()
        var wanted = true
        var steps = 0
        try {
            AnalysisWant.watching({ wanted }) {
                repeat(10) {
                    AnalysisWant.checkpoint()
                    steps++
                    if (steps == 3) wanted = false
                }
            }
            fail("not stopped")
        } catch (e: AnalysisWant.Abandoned) {
            assertEquals(3, steps)
        }
        // Not an Exception: the decoder's catch (Exception) must not take it for a failed decode.
        assertFalse(Exception::class.java.isAssignableFrom(AnalysisWant.Abandoned::class.java))
        // And the thread is no longer watched afterwards.
        AnalysisWant.checkpoint()
    }
}
