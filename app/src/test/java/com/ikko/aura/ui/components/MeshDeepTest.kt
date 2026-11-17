package com.ikko.aura.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min

class MeshDeepTest {
    private val accent = Color(0.8f, 0.2f, 0.3f)

    private fun theme(
        hue: Float?, sat: Float, light: Float, otherHues: List<Float> = emptyList(), regions: List<Color> = emptyList(),
    ) = AlbumTheme(
        accent = accent, accentSoft = accent, onAccent = Color.White, solid = accent,
        glows = listOf(accent) + otherHues.map { hslColor(it, 0.4f, 0.4f) },
        hue = hue, coverSaturation = sat, coverLightness = light, regions = regions,
    )

    private fun sat(c: Color) = hslOf(c)[1]
    private fun light(c: Color) = hslOf(c)[2]
    private fun hue(c: Color) = hslOf(c)[0]
    private fun hueGap(a: Float, b: Float): Float { val d = abs(a - b) % 360f; return min(d, 360f - d) }
    private fun argb(c: Color): Int = (0xFF shl 24) or (Math.round(c.red * 255) shl 16) or (Math.round(c.green * 255) shl 8) or Math.round(c.blue * 255)

    // --- without the cover's regions (a theme read before they were kept): the cover as a whole

    @Test fun `a theme whose cover has not been read keeps the old colours`() {
        assertNull(meshColoursOfDeepCover(theme(350f, sat = 0f, light = 0f)))
    }

    @Test fun `a vivid cover gives a deep and rich background, with no pool greyed`() {
        val (ground, pools) = meshColoursOfDeepCover(theme(350f, 0.8f, 0.4f))!!
        assertTrue(sat(ground) >= 0.65f)
        pools.forEach { assertTrue("pool saturation ${sat(it)}", sat(it) >= 0.5f) }
    }

    @Test fun `the pools are richer than the ones a list gets, for the same cover`() {
        val t = theme(350f, 0.6f, 0.3f)
        val deep = meshColoursOfDeepCover(t)!!.second
        val list = meshColoursOfCover(t)!!.second
        deep.indices.forEach { assertTrue(sat(deep[it]) > sat(list[it])) }
    }

    @Test fun `a pale cover is still richer than a grey wash`() {
        val pools = meshColoursOfDeepCover(theme(350f, 0.25f, 0.3f))!!.second
        assertTrue(sat(pools[0]) >= 0.4f)
    }

    @Test fun `a bright cover gives a bright background and a dark one a dark background`() {
        val brightCover = meshColoursOfDeepCover(theme(0f, 0.8f, 0.45f))!!
        val darkCover = meshColoursOfDeepCover(theme(0f, 0.8f, 0.12f))!!
        assertTrue(light(brightCover.second[4]) > 0.30f)
        assertTrue(light(darkCover.second[4]) < 0.20f)
        assertTrue(light(brightCover.first) > light(darkCover.first))
    }

    @Test fun `the light stays under what white type reads on`() {
        val (ground, pools) = meshColoursOfDeepCover(theme(0f, 1f, 1f))!!
        assertTrue(light(ground) <= 0.145f)
        pools.forEach { assertTrue(light(it) <= 0.425f) }
    }

    @Test fun `each pool takes another hue of the cover`() {
        val pools = meshColoursOfDeepCover(theme(350f, 0.8f, 0.4f, otherHues = listOf(210f, 30f)))!!.second
        assertTrue(hueGap(hue(pools[0]), 350f) < 6f)
        assertTrue(hueGap(hue(pools[1]), 210f) < 6f)
        assertTrue(hueGap(hue(pools[3]), 30f) < 6f)
    }

    @Test fun `a cover with no colour gives a neutral grey that follows its lightness, not black`() {
        val darkCover = meshColoursOfDeepCover(theme(null, 0.02f, 0.15f))!!
        val lightCover = meshColoursOfDeepCover(theme(null, 0.02f, 0.60f))!!
        assertTrue(light(lightCover.second[4]) > light(darkCover.second[4]))
        assertTrue(light(darkCover.second[4]) > 0.08f)
        lightCover.second.forEach { assertTrue(light(it) <= 0.265f) }
        assertEquals(0f, sat(lightCover.second[2]), 0.12f)
    }

    @Test fun `the deep light scale goes from 0,8 to 3 with the cover's light`() {
        assertEquals(0.8f, deepLightnessScale(0.10f), 1e-4f)
        assertEquals(0.8f, deepLightnessScale(0.15f), 1e-4f)
        assertEquals(3.0f, deepLightnessScale(0.45f), 1e-4f)
        assertEquals(3.0f, deepLightnessScale(1f), 1e-4f)
        assertTrue(deepLightnessScale(0.30f) in 1.5f..2.3f)
    }

    // --- saturation: the lighter a pool, the less saturated it can be (a bright vivid cover was neon)

    @Test fun `the saturation a pool may have falls as it gets lighter`() {
        assertEquals(0.92f, saturationCap(0.15f), 1e-4f)
        assertEquals(0.815f, saturationCap(0.30f), 1e-3f)
        assertEquals(0.707f, saturationCap(0.42f), 1e-3f)
        assertEquals(0.60f, saturationCap(1f), 1e-4f)
    }

    @Test fun `a bright vivid cover is not neon`() {
        val pools = meshColoursOfDeepCover(theme(0f, 1f, 0.45f))!!.second
        pools.forEach { assertTrue("saturation ${sat(it)} at light ${light(it)}", sat(it) <= saturationCap(light(it)) + 0.01f) }
        assertTrue(pools.maxOf { sat(it) } <= 0.82f)
    }

    // --- with the cover's regions: each pool takes the colour of its own part of the cover, and no colour the cover does not have

    private val blue = Color(0.10f, 0.25f, 0.60f)
    private val red = Color(0.60f, 0.12f, 0.16f)
    private val navy = Color(0.05f, 0.10f, 0.25f)

    @Test fun `each pool takes the hue of its own region of the cover`() {
        val regions = listOf(blue, red, blue, navy, red)
        val pools = meshColoursOfDeepCover(theme(300f, 0.5f, 0.3f, regions = regions))!!.second
        regions.indices.forEach { i -> assertTrue("pool $i", hueGap(hue(pools[i]), hue(regions[i])) < 8f) }
    }

    @Test fun `no hue is made up and every pool's hue is one of the cover's regions`() {
        // The cover as a whole averages to a purple (300) that none of its regions has.
        val regions = listOf(blue, red, blue, navy, red)
        val hues = regions.map { hue(it) }
        val pools = meshColoursOfDeepCover(theme(300f, 0.5f, 0.3f, regions = regions))!!.second
        pools.forEach { p -> assertTrue("hue ${hue(p)}", hues.any { hueGap(hue(p), it) < 8f }) }
    }

    @Test fun `a grey region gives a grey pool, not a colour`() {
        val regions = listOf(blue, Color(0.30f, 0.30f, 0.31f), blue, blue, blue)
        val pools = meshColoursOfDeepCover(theme(220f, 0.5f, 0.3f, regions = regions))!!.second
        assertTrue(sat(pools[1]) < 0.15f)
    }

    @Test fun `two covers of the same hue but not the same layout give different backgrounds`() {
        val a = meshColoursOfDeepCover(theme(220f, 0.5f, 0.3f, regions = listOf(blue, blue, red, red, blue)))!!.second
        val b = meshColoursOfDeepCover(theme(220f, 0.5f, 0.3f, regions = listOf(red, blue, blue, blue, red)))!!.second
        assertNotEquals(a.map { argb(it) }, b.map { argb(it) })
    }

    @Test fun `a lighter region gives a lighter pool`() {
        val dark = Color(0.20f, 0.05f, 0.08f)
        val bright = Color(0.85f, 0.25f, 0.30f)
        val pools = meshColoursOfDeepCover(theme(350f, 0.7f, 0.3f, regions = listOf(bright, dark, dark, dark, dark)))!!.second
        assertTrue(light(pools[0]) > light(pools[1]) + 0.05f)
    }

    // --- reading the regions from a 24 x 24 picture

    @Test fun `the regions are read where the pools are`() {
        val pixels = IntArray(24 * 24) { i -> if (i / 24 < 12) argb(blue) else argb(red) }
        val regions = regionColors(pixels)
        assertEquals(5, regions.size)
        assertTrue("top left", hueGap(hue(regions[0]), hue(blue)) < 8f)
        assertTrue("lower left", hueGap(hue(regions[2]), hue(red)) < 8f)
        assertTrue("bottom right", hueGap(hue(regions[3]), hue(red)) < 8f)
    }

    @Test fun `what is coloured counts for more than the grey round it`() {
        val pixels = IntArray(24 * 24) { argb(Color(0.4f, 0.4f, 0.4f)) }
        for (y in 2..5) for (x in 2..5) pixels[y * 24 + x] = argb(Color(0.9f, 0.1f, 0.1f))
        val top = regionColors(pixels)[0]
        assertTrue(sat(top) > 0.5f)
    }
}
