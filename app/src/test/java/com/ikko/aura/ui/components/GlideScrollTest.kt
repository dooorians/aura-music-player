package com.ikko.aura.ui.components

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlideScrollTest {
    private val size = 1240f

    @Test fun `the edge follows the finger less and less, and never past the page`() {
        val steps = listOf(100f, 200f, 300f, 400f).map { GlidePhysics.resisted(it, size) }
        assertTrue(steps[0] in 45f..60f)
        steps.zipWithNext { a, b -> b - a }.zipWithNext { a, b -> assertTrue(b < a) }
        assertTrue(GlidePhysics.resisted(1_000_000f, size) < size)
        assertEquals(-GlidePhysics.resisted(300f, size), GlidePhysics.resisted(-300f, size), 0.01f)
    }

    @Test fun `a page caught while it comes back is taken where it is`() {
        for (pull in listOf(-500f, -20f, 0f, 35f, 900f)) {
            assertEquals(pull, GlidePhysics.pullOf(GlidePhysics.resisted(pull, size), size), 0.5f)
        }
    }

    @Test fun `it comes back to rest without swinging past the edge`() {
        val back = GlidePhysics.Back(200f, 0f)
        var last = 200f
        for (ms in 10..1000 step 10) {
            val x = back.at(ms / 1000f)
            assertTrue(x in 0f..last)
            last = x
        }
        assertTrue(last < 0.5f)
    }

    @Test fun `thrown into the edge it goes over a little, whatever the speed, and returns`() {
        val v = GlidePhysics.edgeSpeed(60_000f, size)
        val back = GlidePhysics.Back(0f, v)
        val peak = (0..100).maxOf { back.at(it / 100f) }
        assertTrue(peak in size * 0.1f..size * 0.2f)
        assertTrue(abs(back.at(1.2f)) < 0.5f)
        assertEquals(800f, GlidePhysics.edgeSpeed(800f, size), 0f)
    }

    @Test fun `quick flicks the same way add up, others do not`() {
        assertTrue(GlidePhysics.flick(4000f, last = 5000f, sinceMs = 120, max = 24_000f) > 4000f)
        assertEquals(4000f, GlidePhysics.flick(4000f, last = -5000f, sinceMs = 120, max = 24_000f), 0f)
        assertEquals(4000f, GlidePhysics.flick(4000f, last = 5000f, sinceMs = 900, max = 24_000f), 0f)
        // A slow release after a fast glide is a stop, not one more push.
        assertEquals(300f, GlidePhysics.flick(300f, last = 5000f, sinceMs = 120, max = 24_000f), 0f)
        assertEquals(-24_000f, GlidePhysics.flick(-23_000f, last = -20_000f, sinceMs = 50, max = 24_000f), 0f)
    }

    @Test fun `a light flick turns the page, a slow release goes to the nearest`() {
        assertEquals(1, GlidePhysics.pageAfter(0.1f, 0.8f, 2))
        assertEquals(0, GlidePhysics.pageAfter(0.9f, -0.8f, 2))
        assertEquals(0, GlidePhysics.pageAfter(0.4f, 0.1f, 2))
        assertEquals(1, GlidePhysics.pageAfter(0.6f, -0.1f, 2))
        // Pulled past an end, whichever way it is let go.
        assertEquals(0, GlidePhysics.pageAfter(-0.1f, -3f, 2))
        assertEquals(0, GlidePhysics.pageAfter(-0.1f, 3f, 2))
        assertEquals(1, GlidePhysics.pageAfter(1.1f, 3f, 2))
        assertEquals(1, GlidePhysics.pageAfter(1.1f, -3f, 2))
    }

    @Test fun `a page lands without going past, however fast it was thrown`() {
        for (v in listOf(0f, 2f, 8f, 60f)) {
            val away = -0.8f
            val back = GlidePhysics.Back(away, GlidePhysics.pageSpeed(v, away), GlidePhysics.PAGE)
            var last = away
            for (ms in 1..900) {
                val x = back.at(ms / 1000f)
                assertTrue("v=$v at $ms: $x", x in last..0f)
                last = x
            }
            assertTrue(abs(last) < 0.001f)
        }
        // Thrown past an end: it goes on a little, never far, whatever the speed.
        val over = GlidePhysics.Back(-0.1f, GlidePhysics.pageSpeed(-60f, -0.1f), GlidePhysics.PAGE)
        assertTrue((0..900).minOf { over.at(it / 1000f) } in -0.2f..-0.1f)
    }
}
