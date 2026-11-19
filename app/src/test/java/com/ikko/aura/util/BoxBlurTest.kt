package com.ikko.aura.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxBlurTest {
    private fun grey(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    @Test fun `a flat picture stays flat, edges included`() {
        val px = IntArray(8 * 6) { grey(90) }
        boxBlur(px, 8, 6, radius = 3)
        assertTrue(px.all { it == grey(90) })
    }

    @Test fun `a single bright pixel spreads to its neighbours and loses its peak`() {
        val w = 9
        val px = IntArray(w * w) { grey(0) }
        px[4 * w + 4] = grey(255)
        boxBlur(px, w, w, radius = 2, passes = 1)
        val centre = px[4 * w + 4] and 0xFF
        val beside = px[4 * w + 5] and 0xFF
        assertTrue("peak is lowered", centre < 255)
        assertTrue("neighbour is lit", beside > 0)
        assertEquals("symmetric", beside, px[4 * w + 3] and 0xFF)
    }

    @Test fun `radius zero leaves the picture alone`() {
        val px = IntArray(16) { grey(it * 10) }
        val copy = px.copyOf()
        boxBlur(px, 4, 4, radius = 0)
        assertTrue(px.contentEquals(copy))
    }

    @Test fun `alpha is blurred like the colours and an opaque picture stays opaque`() {
        val px = IntArray(25) { grey(if (it % 2 == 0) 0 else 255) }
        boxBlur(px, 5, 5, radius = 1)
        assertTrue(px.all { (it ushr 24) == 0xFF })
    }
}
