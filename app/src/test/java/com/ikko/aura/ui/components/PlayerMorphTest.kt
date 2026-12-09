package com.ikko.aura.ui.components

import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerMorphTest {
    private val pill = PlayerMorph.Frame(left = 30f, top = 1045f, right = 1050f, bottom = 1205f, radius = 40f)
    private val w = 1080f
    private val h = 1240f
    private val screenRadius = 48f

    private fun f(p: Float, landing: Float = 0f) = PlayerMorph.frame(p, pill, w, h, screenRadius, landing)

    @Test fun frameAtZeroIsThePill() = assertEquals(pill, f(0f))

    @Test fun frameAtOneIsTheScreen() = assertEquals(PlayerMorph.Frame(0f, 0f, w, h, screenRadius), f(1f))

    @Test fun frameMidwayMixesEverySideWithGenerousCorners() {
        val m = f(0.5f)
        assertEquals(15f, m.left, 0.01f)
        assertEquals(522.5f, m.top, 0.01f)
        assertEquals(1065f, m.right, 0.01f)
        assertEquals((1205f + 1240f) / 2f, m.bottom, 0.01f)
        // Mid-flight corners stay generously rounded (larger than both endpoints' average).
        assertTrue("mid radius ${m.radius}", m.radius >= pill.radius * 1.4f)
    }

    @Test fun landingDropsSquashesAndNeverClipsOffScreen() {
        val l = f(0f, landing = 1f)
        assertTrue("top drops", l.top > pill.top)
        assertTrue("bottom drops", l.bottom > pill.bottom)
        assertTrue("bottom stays strictly inside screen: ${l.bottom} <= $h", l.bottom <= h)
        assertTrue("subtle vertical squash", l.height < pill.height)
        assertTrue("subtle horizontal narrowing", l.left > pill.left && l.right < pill.right)
    }

    private fun steps(easing: androidx.compose.animation.core.Easing, ms: Int): List<Float> {
        val n = (ms / (1000f / 60f)).toInt()
        val at = (0..n).map { i -> easing.transform((i / n.toFloat()).coerceAtMost(1f)) }
        return at.zipWithNext { a, b -> b - a }
    }

    @Test fun openCurveStartsBriskAndSettlesSmoothly() {
        val s = steps(PlayerMorph.OpenEasing, PlayerMorph.OPEN_MS)
        assertTrue("fast start ${s.first()}", s.first() > 0.07f)
        assertTrue("smooth finish ${s.last()}", s.last() < 0.02f)
    }

    @Test fun closeCurveAcceleratesAndGlides() {
        val s = steps(PlayerMorph.CloseEasing, PlayerMorph.CLOSE_MS)
        assertTrue("gentle start ${s.first()}", s.first() < 0.05f)
        assertTrue("fastest in middle", s.max() > s.first() * 2f)
    }

    @Test fun landingSpringOvershootsSoftlyAndRecovers() {
        val spec = PlayerMorph.landingSpec().vectorize(Float.VectorConverter)
        val from = androidx.compose.animation.core.AnimationVector1D(0f)
        val v = androidx.compose.animation.core.AnimationVector1D(PlayerMorph.LANDING_VELOCITY)
        fun at(ms: Long) = spec.getValueFromNanos(ms * 1_000_000L, from, from, v).value
        val peak = (10L..120L step 10L).maxOf(::at)
        assertTrue("peak $peak", peak in 0.45f..0.95f)
        assertTrue("settled at 260ms: ${at(260L)}", kotlin.math.abs(at(260L)) < 0.05f)
    }

    @Test fun revealAndCoverAlphaAreSmoothAndOrdered() {
        assertEquals(0f, PlayerMorph.reveal(0.70f, closing = false), 0.0001f)
        assertEquals(1f, PlayerMorph.reveal(1f, closing = false), 0.0001f)
        assertEquals(0f, PlayerMorph.coverAlpha(0.20f), 0.0001f)
        assertEquals(1f, PlayerMorph.coverAlpha(0.70f), 0.0001f)
        assertEquals(1f, PlayerMorph.artAlpha(0f), 0.0001f)
        assertEquals(0f, PlayerMorph.artAlpha(0.30f), 0.0001f)
        assertEquals(1f, PlayerMorph.travellerAlpha(0.50f, closing = false), 0.0001f)
        assertEquals(0f, PlayerMorph.travellerAlpha(1.0f, closing = false), 0.0001f)
        // On the cover's own curve, 1:1.
        assertEquals(0.50f, PlayerMorph.travelProgress(0.50f), 0.0001f)
        assertEquals(0.92f, PlayerMorph.iconTravelProgress(0.92f), 0.0001f)
        // Swapped in one frame, never two copies seen together.
        for (p in listOf(0.5f, 0.99f, 0.997f, 0.998f, 1f)) for (closing in listOf(false, true)) {
            assertEquals(1f, PlayerMorph.handoverAlpha(p, closing) + PlayerMorph.travellerAlpha(p, closing), 0.0001f)
        }
        assertEquals(1f, PlayerMorph.travellerAlpha(0.997f, closing = false), 0.0001f)
        assertEquals(1f, PlayerMorph.handoverAlpha(0.998f, closing = false), 0.0001f)
    }

    @Test fun progressFromTheEdge() {
        assertEquals(0f, PlayerMorph.progress(0.86f, 0.86f), 0.0001f)
        assertEquals(1f, PlayerMorph.progress(0f, 0.86f), 0.0001f)
        assertEquals(0.5f, PlayerMorph.progress(0.43f, 0.86f), 0.0001f)
    }

    @Test
    fun theCloseIsAsQuickAsTheOldOne() {
        val spring = PlayerMorph.closeSpringSpec().vectorize(Float.VectorConverter)
        val from = androidx.compose.animation.core.AnimationVector1D(0f)
        val to = androidx.compose.animation.core.AnimationVector1D(1000f)
        val still = androidx.compose.animation.core.AnimationVector1D(0f)
        // Where the landing starts (97.5 % of the way): about 330 ms, neither the 230 ms found too quick nor the old long tail.
        val at300 = spring.getValueFromNanos(300_000_000L, from, to, still).value
        val at360 = spring.getValueFromNanos(360_000_000L, from, to, still).value
        assertTrue("at 300 ms: $at300", at300 < 1000f * (1f - PlayerMorph.CLOSE_LANDING_TRIGGER_P))
        assertTrue("at 360 ms: $at360", at360 >= 1000f * (1f - PlayerMorph.CLOSE_LANDING_TRIGGER_P))
        // And over well within a second, to half a pixel.
        assertTrue(spring.getDurationNanos(from, to, still) < 900_000_000L)
    }

    @Test
    fun theCardSwellsExactlyAsTheMiniPlayerDoes() {
        // The iKKO's mini player: 1000 × 150 px at 2.75: its swell is capped across its width (11 dp), not 4 dp on its height.
        val density = 2.75f
        val pill = PlayerMorph.jellyScale(press = 1f, pillWidth = 1000f, pillHeight = 150f, density = density, p = 0f)
        assertEquals(1f + jellySwellDelta(1000f, 150f, density), pill, 1e-5f)
        assertEquals(1f + 11f * density / 1000f, pill, 1e-5f)
    }
}
