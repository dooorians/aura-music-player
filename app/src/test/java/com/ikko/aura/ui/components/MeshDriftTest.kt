package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshDriftTest {
    @Test fun `the field holds while a cover goes to its page`() = assertTrue(MeshDrift.heldDuring(HeroPhase.Opening))

    @Test fun `the field holds while a page goes back to its cover`() = assertTrue(MeshDrift.heldDuring(HeroPhase.Closing))

    @Test fun `the field drifts when nothing is travelling`() = assertFalse(MeshDrift.heldDuring(HeroPhase.Idle))

    @Test fun `the field drifts on a page that is open`() = assertFalse(MeshDrift.heldDuring(HeroPhase.Settled))

    @Test fun `the hold goes on for a second after the trip`() {
        val until = MeshDrift.holdUntil(tripping = true, nowNs = 5_000_000_000L, current = 0L)
        assertEquals(6_000_000_000L, until)
        assertTrue(MeshDrift.holds(5_900_000_000L, until))
        assertFalse(MeshDrift.holds(6_000_000_000L, until))
    }

    @Test fun `with no trip the hold is what it was`() {
        assertEquals(7L, MeshDrift.holdUntil(tripping = false, nowNs = 9_000_000_000L, current = 7L))
    }

    @Test fun `a field that never held does not hold`() {
        assertFalse(MeshDrift.holds(1L, 0L))
    }
}
