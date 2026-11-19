package com.ikko.aura.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipRegressionGuardTest {
    private val last = 1279

    @Test fun `going back after a press on next is the controller's late picture, not a request`() {
        val g = SkipRegressionGuard()
        g.pressedNext(1_000L)
        assertTrue(g.isStale(newIndex = 161, shownIndex = 163, lastIndex = last, nowMs = 1_150L))
    }

    @Test fun `going forward is never stale`() {
        val g = SkipRegressionGuard()
        g.pressedNext(1_000L)
        assertFalse(g.isStale(newIndex = 164, shownIndex = 163, lastIndex = last, nowMs = 1_100L))
        assertFalse(g.isStale(newIndex = 163, shownIndex = 163, lastIndex = last, nowMs = 1_100L))
    }

    @Test fun `with no press on next nothing is stale`() {
        assertFalse(SkipRegressionGuard().isStale(newIndex = 3, shownIndex = 9, lastIndex = last, nowMs = 1_000L))
    }

    @Test fun `a request for something else (previous, a row of the queue, a new queue) lets the player go back`() {
        val g = SkipRegressionGuard()
        g.pressedNext(1_000L)
        g.pressedOther()
        assertFalse(g.isStale(newIndex = 161, shownIndex = 163, lastIndex = last, nowMs = 1_100L))
    }

    @Test fun `it holds for a second and a half after the last press, then lets the player correct the screen`() {
        val g = SkipRegressionGuard()
        g.pressedNext(1_000L)
        assertTrue(g.isStale(161, 163, last, nowMs = 2_499L))
        assertFalse(g.isStale(161, 163, last, nowMs = 2_500L))
    }

    @Test fun `each press on next holds it again`() {
        val g = SkipRegressionGuard()
        g.pressedNext(1_000L)
        g.pressedNext(2_000L)
        assertTrue(g.isStale(161, 163, last, nowMs = 3_400L))
    }

    @Test fun `from the last song, next goes round to the first (repeat all) is not stale`() {
        val g = SkipRegressionGuard()
        g.pressedNext(1_000L)
        assertFalse(g.isStale(newIndex = 0, shownIndex = last, lastIndex = last, nowMs = 1_050L))
    }

    @Test fun `going ahead after a press on previous is the controller's late picture, not a request`() {
        val g = SkipRegressionGuard()
        g.pressedPrevious(1_000L)
        assertTrue(g.isStale(newIndex = 165, shownIndex = 163, lastIndex = last, nowMs = 1_150L))
    }

    @Test fun `going back after a press on previous is never stale`() {
        val g = SkipRegressionGuard()
        g.pressedPrevious(1_000L)
        assertFalse(g.isStale(newIndex = 162, shownIndex = 163, lastIndex = last, nowMs = 1_100L))
        assertFalse(g.isStale(newIndex = 163, shownIndex = 163, lastIndex = last, nowMs = 1_100L))
    }

    @Test fun `from the first song, previous goes round to the last (repeat all) is not stale`() {
        val g = SkipRegressionGuard()
        g.pressedPrevious(1_000L)
        assertFalse(g.isStale(newIndex = last, shownIndex = 0, lastIndex = last, nowMs = 1_050L))
    }

    @Test fun `the last press decides the direction`() {
        val g = SkipRegressionGuard()
        g.pressedPrevious(1_000L)
        g.pressedNext(1_100L)
        assertTrue(g.isStale(newIndex = 161, shownIndex = 163, lastIndex = last, nowMs = 1_200L))
        assertFalse(g.isStale(newIndex = 165, shownIndex = 163, lastIndex = last, nowMs = 1_200L))
    }

    @Test fun `previous holds for a second and a half like next, and something else lets the player go`() {
        val g = SkipRegressionGuard()
        g.pressedPrevious(1_000L)
        assertTrue(g.isStale(165, 163, last, nowMs = 2_499L))
        assertFalse(g.isStale(165, 163, last, nowMs = 2_500L))
        g.pressedPrevious(3_000L)
        g.pressedOther()
        assertFalse(g.isStale(165, 163, last, nowMs = 3_100L))
    }
}
