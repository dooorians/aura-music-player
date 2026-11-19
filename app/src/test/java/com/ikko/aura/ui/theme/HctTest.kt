package com.ikko.aura.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HctTest {
    private fun hueGap(a: Double, b: Double) = abs(a - b).let { if (it > 180) 360 - it else it }

    @Test fun `a pastel comes out at the tone and the hue that were asked`() {
        for (hue in 0 until 360 step 20) {
            val c = Hct.color(hue.toDouble(), 32.0, 90.0)
            val back = Hct.of(c)
            assertEquals("tone at hue $hue", 90.0, back.tone, 1.0)
            assertTrue("hue at $hue: ${back.hue}", hueGap(hue.toDouble(), back.hue) < 6.0 || back.chroma < 8.0)
            assertTrue("chroma at $hue: ${back.chroma}", back.chroma in 8.0..36.0)
        }
    }

    @Test fun `a known colour reads as the reference does`() {
        // Pure sRGB red: hue about 27, chroma about 113, tone about 53 in Material's HCT.
        val red = Hct.of(Color(0xFFFF0000))
        assertEquals(27.4, red.hue, 1.5)
        assertEquals(113.4, red.chroma, 4.0)
        assertEquals(53.2, red.tone, 0.6)
    }

    @Test fun `no chroma, or no light, gives a grey`() {
        val grey = Hct.color(120.0, 0.0, 50.0)
        assertTrue(abs(grey.red - grey.green) < 0.01f && abs(grey.green - grey.blue) < 0.01f)
        assertEquals(Color.Black, Hct.color(10.0, 40.0, 0.0))
        assertEquals(Color.White, Hct.color(10.0, 40.0, 100.0))
    }

    @Test fun `a cover with no colour is set in white`() {
        val t = VibrantInk.targetsFor(listOf(Color(0xFF202020), Color(0xFF808080)), Color(0xFF101010))
        assertEquals(VibrantInk.Neutral, t)
    }

    @Test fun `a cover that only looks grey is set in the tint its controls wear, not in white`() {
        // Warm greys: low saturation, but a hue (a cover the controls tint).
        val swatches = listOf(Color(0xFF4A4540), Color(0xFF6B635A), Color(0xFF2A2724), Color(0xFF8A8176))
        val t = VibrantInk.targetsFor(swatches, Color(0xFF1A1816))
        assertTrue("not the neutral white", t != VibrantInk.Neutral)
        assertTrue("a pastel is light", Hct.of(t.title.copy(alpha = 1f)).tone > 80.0)
        // The hue is the one of the controls: the mean hue of the swatches (moved on by the HCT shift).
        val meanHue = com.ikko.aura.ui.components.hueChoiceOf(swatches).bgHue
        val expected = Hct.of(com.ikko.aura.ui.components.hslColor(meanHue, 0.6f, 0.5f)).hue + 8.0
        val diff = Math.abs(Hct.of(t.title.copy(alpha = 1f)).hue - expected).let { if (it > 180) 360 - it else it }
        assertTrue("hue within 8 degrees of the controls' (was $diff)", diff < 8.0)
    }

    @Test fun `a coloured cover is set in a pastel of three strengths`() {
        val t = VibrantInk.targetsFor(listOf(Color(0xFFB03020), Color(0xFF8A2A1C)), Color(0xFF2A100C))
        assertEquals(0.88f, t.title.alpha, 0.01f)
        assertEquals(0.68f, t.subtitle.alpha, 0.01f)
        assertEquals(0.48f, t.meta.alpha, 0.01f)
        assertTrue("a pastel is not white", t.title.copy(alpha = 1f) != Color.White)
        assertTrue("a pastel is light", Hct.of(t.title.copy(alpha = 1f)).tone > 80.0)
    }
}
