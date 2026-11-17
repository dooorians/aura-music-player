package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshDriftTest {
    @Test fun `the field slows while a cover goes to its page`() = assertTrue(MeshDrift.heldDuring(HeroPhase.Opening))

    @Test fun `the field slows while a page goes back to its cover`() = assertTrue(MeshDrift.heldDuring(HeroPhase.Closing))

    @Test fun `the field drifts when nothing is travelling`() = assertFalse(MeshDrift.heldDuring(HeroPhase.Idle))

    @Test fun `the field drifts on a page that is open`() = assertFalse(MeshDrift.heldDuring(HeroPhase.Settled))

    @Test fun `the slow-down goes on for a second after the trip`() {
        val until = MeshDrift.holdUntil(tripping = true, nowNs = 5_000_000_000L, current = 0L)
        assertEquals(6_000_000_000L, until)
        assertTrue(MeshDrift.holds(5_900_000_000L, until))
        assertFalse(MeshDrift.holds(6_000_000_000L, until))
    }

    @Test fun `with no trip the hold is what it was`() {
        assertEquals(7L, MeshDrift.holdUntil(tripping = false, nowNs = 9_000_000_000L, current = 7L))
    }

    @Test fun `a field that never slowed does not slow`() {
        assertFalse(MeshDrift.holds(1L, 0L))
    }

    // --- the field slows down in the trip and takes up again, it does not stop

    @Test fun `the field never stops, it slows to a quarter`() {
        assertEquals(0.25f, MeshDrift.SLOW, 1e-6f)
        assertTrue(MeshDrift.SLOW > 0f)
    }

    @Test fun `it eases towards the speed it is given, without passing it`() {
        val down = MeshDrift.easeSpeed(1f, MeshDrift.SLOW, 0.033f)
        assertTrue(down < 1f && down > MeshDrift.SLOW)
        val farDown = MeshDrift.easeSpeed(1f, MeshDrift.SLOW, 10f)
        assertEquals(MeshDrift.SLOW, farDown, 1e-3f)
        val up = MeshDrift.easeSpeed(MeshDrift.SLOW, 1f, 0.033f)
        assertTrue(up > MeshDrift.SLOW && up < 1f)
        assertEquals(1f, MeshDrift.easeSpeed(MeshDrift.SLOW, 1f, 10f), 1e-3f)
    }

    @Test fun `it slows faster than it takes up again`() {
        val slowed = 1f - MeshDrift.easeSpeed(1f, MeshDrift.SLOW, 0.1f)
        val raised = MeshDrift.easeSpeed(MeshDrift.SLOW, 1f, 0.1f) - MeshDrift.SLOW
        assertTrue("slowed $slowed raised $raised", slowed / (1f - MeshDrift.SLOW) > raised / (1f - MeshDrift.SLOW))
    }

    @Test fun `at the same speed it stays there`() {
        assertEquals(0.6f, MeshDrift.easeSpeed(0.6f, 0.6f, 0.05f), 1e-6f)
    }

    @Test fun `in a trip a slower field is moved less often, never less than every 66 ms`() {
        assertEquals(0.033f, MeshDrift.tickInterval(0.033f, 1f), 1e-6f)
        assertEquals(0.033f / 0.5f, MeshDrift.tickInterval(0.033f, 0.25f), 1e-5f)
        assertEquals(0.033f / 0.5f, MeshDrift.tickInterval(0.033f, 0.05f), 1e-5f)
        assertTrue(MeshDrift.tickInterval(0.033f, 0.25f) <= 0.0661f)
    }

    @Test fun `after the trip the field is moved as often as ever, whatever its speed`() {
        assertEquals(0.033f, MeshDrift.pace(0.033f, 0.25f, tripping = false), 1e-6f)
        assertEquals(0.045f, MeshDrift.pace(0.045f, 0.4f, tripping = false), 1e-6f)
        assertEquals(0.033f / 0.5f, MeshDrift.pace(0.033f, 0.25f, tripping = true), 1e-5f)
    }

    @Test fun `the clock goes at the speed it is given`() {
        assertEquals(0.1f * MeshSpeed.FACTOR * 0.25f, MeshSpeed.advance(0f, 0.1f, 0.25f), 1e-6f)
    }
}
