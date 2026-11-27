package com.ikko.aura.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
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

    @Test fun `near-black and near-white compression noise stays neutral white`() {
        val nearBlackNoise = listOf(Color(0xFF0A0606), Color(0xFF121010), Color(0xFF050506))
        val nearWhiteNoise = listOf(Color(0xFFFCF8F5), Color(0xFFEBE9E7), Color(0xFFF5F5F7))
        assertEquals(VibrantInk.Neutral, VibrantInk.targetsFor(nearBlackNoise, Color(0xFF0A0A0A)))
        assertEquals(VibrantInk.Neutral, VibrantInk.targetsFor(nearWhiteNoise, Color(0xFF141414)))
    }

    @Test fun `bright backdrop boosts alphas to preserve WCAG readability`() {
        fun contrast(fg: Color, bg: Color): Float {
            val c = fg.compositeOver(bg)
            val l1 = maxOf(c.luminance(), bg.luminance())
            val l2 = minOf(c.luminance(), bg.luminance())
            return (l1 + 0.05f) / (l2 + 0.05f)
        }
        val brightGlow = Color(0xFF6A6A6A)
        val whiteTargets = VibrantInk.neutralFor(Color(0xFF141414), brightGlow)
        assertTrue("meta keeps >= 3.0 contrast on brighter white-album glow", contrast(whiteTargets.meta, brightGlow) >= 2.95f)
        assertTrue("meta alpha was raised above 0.48", whiteTargets.meta.alpha > VibrantInk.META_ALPHA)

        val tintedTargets = VibrantInk.targetsFor(listOf(Color(0xFFE5C8A0), Color(0xFF3A3022)), Color(0xFF282218), Color(0xFF6B5D4A))
        assertTrue("tinted title stays >= 4.5 contrast", contrast(tintedTargets.title, Color(0xFF554B3C)) >= 4.4f)
    }

    @Test fun `subtle tinted monochrome uses restrained proportional chroma`() {
        // Warm cream / ivory monochrome (~HCT chroma 11) should not jump to vivid 32 chroma neon.
        val t = VibrantInk.targetsFor(listOf(Color(0xFFD6CEC2), Color(0xFF8C8479)), Color(0xFF141210))
        val c = Hct.of(t.title.copy(alpha = 1f)).chroma
        assertTrue("expected subtle pastel chroma < 18 (was $c)", c in 4.0..18.0)
    }
}
