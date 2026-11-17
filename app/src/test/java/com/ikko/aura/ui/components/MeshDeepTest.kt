package com.ikko.aura.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min

class MeshDeepTest {
    private val accent = Color(0.8f, 0.2f, 0.3f)

    private fun theme(hue: Float?, sat: Float, light: Float, otherHues: List<Float> = emptyList()) = AlbumTheme(
        accent = accent, accentSoft = accent, onAccent = Color.White, solid = accent,
        glows = listOf(accent) + otherHues.map { hslColor(it, 0.4f, 0.4f) },
        hue = hue, coverSaturation = sat, coverLightness = light,
    )

    private fun sat(c: Color) = hslOf(c)[1]
    private fun light(c: Color) = hslOf(c)[2]
    private fun hueGap(a: Float, b: Float): Float { val d = abs(a - b) % 360f; return min(d, 360f - d) }

    @Test fun `a theme whose cover has not been read keeps the old colours`() {
        assertNull(meshColoursOfDeepCover(theme(350f, sat = 0f, light = 0f)))
    }

    @Test fun `a vivid cover gives a deep and rich background, with no pool greyed`() {
        val (ground, pools) = meshColoursOfDeepCover(theme(350f, 0.8f, 0.4f))!!
        assertTrue(sat(ground) >= 0.7f)
        pools.forEach { assertTrue("pool saturation ${sat(it)}", sat(it) >= 0.6f) }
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
        assertTrue(hueGap(hslOf(pools[0])[0], 350f) < 6f)
        assertTrue(hueGap(hslOf(pools[1])[0], 210f) < 6f)
        assertTrue(hueGap(hslOf(pools[3])[0], 30f) < 6f)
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
}
