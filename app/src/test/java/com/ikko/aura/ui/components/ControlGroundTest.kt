package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlGroundTest {
    private val side = 24
    private fun cover(ground: Int, under: Int) = IntArray(side * side) { i ->
        val x = i % side; val y = i / side
        // The patch the player's star and ⋯ sit on: the lower right of the cover, as the player lays it out.
        if (x >= 18 && y in 18..21) under else ground
    }

    @Test fun readsOnlyThePatchUnderTheButtons() {
        val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt()
        assertEquals(1f, controlGroundLuma(cover(ground = black, under = white), side), 1e-3f)
        assertEquals(0f, controlGroundLuma(cover(ground = white, under = black), side), 1e-3f)
    }

    @Test fun aPaleGroundTurnsTheDiscsDark() {
        assertTrue(controlsOnLight(0.8f))
        assertFalse(controlsOnLight(0.2f))
        // A cover not read yet keeps today's look.
        assertFalse(controlsOnLight(null))
    }
}
