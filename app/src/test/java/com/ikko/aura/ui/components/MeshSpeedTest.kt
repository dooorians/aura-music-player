package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshSpeedTest {
    @Test fun `the background drifts slower than real time`() {
        assertTrue(MeshSpeed.FACTOR > 0f && MeshSpeed.FACTOR < 1f)
    }

    @Test fun `the clock advances by the time that passed, at that speed`() {
        assertEquals(0.033f * MeshSpeed.FACTOR, MeshSpeed.advance(0f, 0.033f), 1e-6f)
        assertEquals(10f + 0.045f * MeshSpeed.FACTOR, MeshSpeed.advance(10f, 0.045f), 1e-5f)
    }

    @Test fun `a long pause is not caught up on`() {
        // A frame that came after a pause (the screen was off) must not throw the field forward.
        assertEquals(0.1f * MeshSpeed.FACTOR, MeshSpeed.advance(0f, 5f), 1e-6f)
    }

    @Test fun `the clock wraps at 70 seconds, where every movement is back where it was`() {
        val t = MeshSpeed.advance(69.99f, 0.1f)
        assertTrue("wrapped: $t", t in 0f..1f)
    }
}
