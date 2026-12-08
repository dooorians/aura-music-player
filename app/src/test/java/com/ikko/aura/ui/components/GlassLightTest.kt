package com.ikko.aura.ui.components

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sensor reports the sky's direction in the phone's frame: x to the right of the screen, y to its top, z out of it (m/s²). */
class GlassLightTest {
    private val g = 9.81f

    @Test fun flatOnATableIsTheTop() = assertEquals(0f, TiltLight.target(0f, 0f, g), 1e-4f)

    @Test fun uprightIsTheTop() = assertEquals(0f, TiltLight.target(0f, g, 0f), 1e-4f)

    @Test fun tiltedTheLightStaysOnTheSkysSide() {
        // Right side down: the sky is up and to the left of the screen, and so is the light.
        val right = TiltLight.target(-4f, 8.9f, 0f)
        assertTrue(right < 0f)
        assertEquals(-right, TiltLight.target(4f, 8.9f, 0f), 1e-4f)
    }

    @Test fun neverPastTheLimit() {
        assertEquals(-TiltLight.MAX_ANGLE, TiltLight.target(-g, 0f, 0f), 1e-4f)
        val upsideDown = TiltLight.target(-1f, -9.7f, 0f)
        assertTrue(abs(upsideDown) <= TiltLight.MAX_ANGLE + 1e-4f)
    }

    @Test fun noiseOnAFlatPhoneStaysAtTheTop() {
        for (x in listOf(-0.3f, -0.1f, 0.1f, 0.3f)) for (y in listOf(-0.3f, 0.2f)) {
            assertEquals(0f, TiltLight.rounded(TiltLight.target(x, y, 9.8f)), 0f)
        }
    }

    @Test fun smoothingFollowsWithoutJumping() {
        val first = TiltLight.smooth(0f, 0.5f, 16)
        assertTrue(first > 0f && first < 0.5f)
        var a = 0f
        repeat(30) { a = TiltLight.smooth(a, 0.5f, 16) }
        assertEquals(0.5f, a, 0.01f)
    }

    @Test fun roundedToOneDegree() {
        assertEquals(TiltLight.rounded(0.0101f), TiltLight.rounded(0.0099f), 0f)
        assertEquals(Math.toRadians(10.0).toFloat(), TiltLight.rounded(Math.toRadians(10.2).toFloat()), 1e-4f)
    }

    @Test
    fun topTippedBelowTheHorizonDoesNotSwingSideToSide() {
        // Top lower than the bottom, the phone almost level across: hand noise on x must not throw the light from one end to the other.
        val a = TiltLight.target(0.1f, -5f, 8.4f)
        val b = TiltLight.target(-0.1f, -5f, 8.4f)
        assertTrue("a=$a b=$b", kotlin.math.abs(a - b) < 0.05f)
    }

    @Test
    fun aDegreeIsCrossedOnlyWhenTheLightHasReallyMoved() {
        val deg = (Math.PI / 180.0).toFloat()
        assertEquals(0f, TiltLight.shown(0f, 0.6f * deg), 1e-6f)
        assertEquals(deg, TiltLight.shown(0f, 0.8f * deg), 1e-6f)
        // Drifting about the half degree between 1 and 0 stays at 1.
        assertEquals(deg, TiltLight.shown(deg, 0.4f * deg), 1e-6f)
        assertEquals(deg, TiltLight.shown(deg, 1.6f * deg), 1e-6f)
    }
}
