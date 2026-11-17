package com.ikko.aura.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MeshByCoverTest {
    private val accent = Color(0.8f, 0.2f, 0.3f)

    private fun hsl(c: Color): Triple<Float, Float, Float> {
        val mx = max(c.red, max(c.green, c.blue)); val mn = min(c.red, min(c.green, c.blue)); val l = (mx + mn) / 2f; val d = mx - mn
        if (d < 1e-6f) return Triple(0f, 0f, l)
        val s = d / (1f - abs(2f * l - 1f))
        val h = when (mx) {
            c.red -> ((c.green - c.blue) / d) % 6f
            c.green -> (c.blue - c.red) / d + 2f
            else -> (c.red - c.green) / d + 4f
        } * 60f
        return Triple((h + 360f) % 360f, s, l)
    }

    private fun hueGap(a: Float, b: Float): Float { val d = abs(a - b) % 360f; return min(d, 360f - d) }

    /** A theme as the app builds one: the accent first among the glows, then the other hues of the cover. */
    private fun theme(hue: Float?, sat: Float, light: Float, otherHues: List<Float> = emptyList()) = AlbumTheme(
        accent = accent, accentSoft = accent, onAccent = Color.White, solid = accent,
        glows = listOf(accent) + otherHues.map { hslColor(it, 0.4f, 0.4f) },
        hue = hue, coverSaturation = sat, coverLightness = light,
    )

    @Test fun `a theme whose cover has not been read keeps the old colours`() {
        assertNull(meshColoursOfCover(theme(350f, sat = 0f, light = 0f)))
    }

    @Test fun `a lighter cover gives a lighter ground`() {
        val dark = meshColoursOfCover(theme(350f, 0.6f, 0.15f))!!
        val light = meshColoursOfCover(theme(350f, 0.6f, 0.60f))!!
        assertTrue(hsl(light.second[4]).third > hsl(dark.second[4]).third + 0.05f)
        assertTrue(hsl(light.first).third > hsl(dark.first).third)
    }

    @Test fun `the ground stays dark whatever the cover`() {
        val g = meshColoursOfCover(theme(350f, 1f, 1f))!!
        assertTrue(hsl(g.first).third <= 0.125f)
        g.second.forEach { assertTrue(hsl(it).third <= 0.305f) }
    }

    @Test fun `a vivid cover gives richer colours than a pale one`() {
        val vivid = meshColoursOfCover(theme(350f, 0.85f, 0.4f))!!
        val pale = meshColoursOfCover(theme(350f, 0.20f, 0.4f))!!
        assertTrue(hsl(vivid.second[0]).second > 2f * hsl(pale.second[0]).second)
    }

    @Test fun `the other hues of the cover light the other pools`() {
        val pools = meshColoursOfCover(theme(350f, 0.8f, 0.4f, otherHues = listOf(285f, 190f, 28f)))!!.second
        assertTrue(hueGap(hsl(pools[1]).first, 285f) < 6f)
        assertTrue(hueGap(hsl(pools[3]).first, 190f) < 6f)
        assertTrue(hueGap(hsl(pools[4]).first, 28f) < 6f)
        // The first pool and the third are the cover's own colour.
        assertTrue(hueGap(hsl(pools[0]).first, 350f) < 6f)
        assertTrue(hueGap(hsl(pools[2]).first, 356f) < 6f)
    }

    @Test fun `a cover with few hues has the missing ones taken a little round the wheel`() {
        val pools = meshColoursOfCover(theme(350f, 0.8f, 0.4f, otherHues = listOf(285f)))!!.second
        assertTrue(hueGap(hsl(pools[1]).first, 285f) < 6f)
        assertTrue(hueGap(hsl(pools[3]).first, 350f + 35f) < 6f)
        assertTrue(hueGap(hsl(pools[4]).first, 350f - 40f) < 6f)
    }

    @Test fun `a cover with no colour keeps a slate that follows its lightness`() {
        val dark = meshColoursOfCover(theme(null, 0.05f, 0.10f))!!
        val light = meshColoursOfCover(theme(null, 0.05f, 0.70f))!!
        assertNotNull(light.first)
        assertTrue(hsl(light.second[4]).third > hsl(dark.second[4]).third)
        light.second.forEach { assertTrue(hsl(it).third <= 0.265f) }
    }

    @Test fun `the light of the ground goes from 70 to 160 percent of the usual with the cover`() {
        assertEquals(0.70f, lightnessScale(0f), 1e-4f)
        assertEquals(1.60f, lightnessScale(0.6f), 1e-4f)
        assertEquals(1.60f, lightnessScale(1f), 1e-4f)
    }
}
