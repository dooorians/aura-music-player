package com.ikko.aura.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshTransitionTest {
    @Test fun `the fade goes by steps of the drift's rate`() {
        // 450 ms at about 30 a second is 14 steps; 150 ms is 5.
        assertEquals(14, MeshTransition.stepsFor(450))
        assertEquals(5, MeshTransition.stepsFor(150))
        assertEquals(2, MeshTransition.stepsFor(20))
    }

    @Test fun `progress is held to the step it is in`() {
        assertEquals(0f, MeshTransition.held(0.00f, 10), 1e-6f)
        assertEquals(0.4f, MeshTransition.held(0.49f, 10), 1e-6f)
        assertEquals(0.9f, MeshTransition.held(0.99f, 10), 1e-6f)
    }

    @Test fun `the fade ends exactly on the colours it goes to`() {
        assertEquals(1f, MeshTransition.held(1f, 10), 1e-6f)
        assertEquals(1f, MeshTransition.held(1.2f, 10), 1e-6f)
    }

    @Test fun `no step comes before the start`() {
        assertEquals(0f, MeshTransition.held(-0.3f, 10), 1e-6f)
    }

    @Test fun `the colours at the start and at the end of a fade are the two sets`() {
        val a = listOf(Color(0.1f, 0.1f, 0.1f), Color(0.2f, 0.3f, 0.4f))
        val b = listOf(Color(0.5f, 0.1f, 0.2f), Color(0.0f, 0.6f, 0.9f))
        assertEquals(a, MeshTransition.mix(a, b, 0f))
        assertEquals(b, MeshTransition.mix(a, b, 1f))
    }

    @Test fun `half way is between the two`() {
        val a = listOf(Color(0.0f, 0.0f, 0.0f))
        val b = listOf(Color(0.8f, 0.8f, 0.8f))
        val mid = MeshTransition.mix(a, b, 0.5f)[0]
        assertTrue(mid.red > 0.1f && mid.red < 0.7f)
    }

    @Test fun `a fade between sets of the same size keeps the size`() {
        val a = List(6) { Color(0.1f * it, 0.2f, 0.3f) }
        val b = List(6) { Color(0.3f, 0.2f * it, 0.1f) }
        assertEquals(6, MeshTransition.mix(a, b, 0.3f).size)
    }
}
