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
        // The foot is on the screen's foot by then (FOOT_JOIN_P): no strip of the page left under the card.
        assertEquals(h, m.bottom, 0.01f)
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
    fun theOpeningFollowsTheReferenceCurve() {
        // Measured on the reference recording (Apple Music, 12-09): 49 % of the way at 50 ms, 68 % at 100, 90 % at 200, 98 % by 350.
        val spring = PlayerMorph.openSpringSpec().vectorize(Float.VectorConverter)
        val zero = androidx.compose.animation.core.AnimationVector1D(0f)
        val one = androidx.compose.animation.core.AnimationVector1D(1f)
        val launch = androidx.compose.animation.core.AnimationVector1D(PlayerMorph.openLaunchVelocity(0f))
        fun at(ms: Long) = spring.getValueFromNanos(ms * 1_000_000L, zero, one, launch).value
        assertEquals(0.68f, at(100), 0.04f)
        assertEquals(0.90f, at(200), 0.03f)
        assertTrue("at 350: ${at(350)}", at(350) >= 0.97f)
        // Never past the screen's top.
        for (ms in 0L..900L step 10L) assertTrue(at(ms) <= 1.0001f)
    }

    @Test
    fun theCloseFallsIntoTheMiniPlayerAtSpeed() {
        // Measured on the reference: let go, the card gathers speed and is in the mini player about 170 ms later, still moving fast.
        val spring = PlayerMorph.closeSpringSpec().vectorize(Float.VectorConverter)
        val reach = PlayerMorph.closeReachNanos(spring, from = 0f, to = 2000f, velocity = 0f)
        assertTrue("reach ${reach / 1_000_000} ms", reach in 140_000_000L..190_000_000L)
        val far = androidx.compose.animation.core.AnimationVector1D(PlayerMorph.closeTarget(0f, 2000f))
        val speed = spring.getVelocityFromNanos(reach, androidx.compose.animation.core.AnimationVector1D(0f), far,
            androidx.compose.animation.core.AnimationVector1D(0f)).value
        assertTrue("speed at the mini player $speed px/s", speed > 4000f)
        // Already there: no time.
        assertEquals(0L, PlayerMorph.closeReachNanos(spring, from = 2000f, to = 2000f, velocity = 0f))
    }

    @Test
    fun theCardSwellsExactlyAsTheMiniPlayerDoes() {
        // The iKKO's mini player: 1000 × 150 px at 2.75: its swell is capped across its width (11 dp), not 4 dp on its height.
        val density = 2.75f
        val pill = PlayerMorph.jellyScale(press = 1f, pillWidth = 1000f, pillHeight = 150f, density = density, p = 0f)
        assertEquals(1f + jellySwellDelta(1000f, 150f, density), pill, 1e-5f)
        assertEquals(1f + 11f * density / 1000f, pill, 1e-5f)
    }

    @Test
    fun theOtherControlsRideTheCoversCurveToTheEnd() {
        for (p in listOf(0f, 0.3f, 0.68f, 0.9f, 0.98f, 1f)) {
            assertEquals(p, PlayerMorph.chromeMotion(p), 1e-6f)
            assertEquals(p, PlayerMorph.chromeReveal(p, closing = false), 1e-6f)
            assertEquals(p, PlayerMorph.chromeReveal(p, closing = true), 1e-6f)
        }
    }

    @Test
    fun theControlsAreLaidIntoTheGrowingCard() {
        val w = 1080f; val h = 1240f
        // Full screen: where they are.
        assertEquals(PlayerMorph.ChromePlace(0f, 0f, 1f), PlayerMorph.chromePlace(540f, 1180f, PlayerMorph.Frame(0f, 0f, w, h, 0f), w, h, 1f))
        // Half way up a card from 620 to the foot: their place in proportion between its top and foot, not moved sideways, and grown
        // as the title grows.
        val half = PlayerMorph.chromePlace(980f, 1180f, PlayerMorph.Frame(0f, 620f, w, h, 0f), w, h, 0.5f)
        assertEquals(620f + 1180f * 0.5f, 1180f + half.dy, 1e-3f)
        assertEquals(0f, half.dx, 1e-3f)
        assertEquals(PlayerMorph.CHROME_START_SCALE + (1f - PlayerMorph.CHROME_START_SCALE) * 0.5f, half.scale, 1e-5f)
        // Their order is kept: a control above another stays above it.
        val star = PlayerMorph.chromePlace(980f, 850f, PlayerMorph.Frame(0f, 620f, w, h, 0f), w, h, 0.5f)
        assertTrue(850f + star.dy < 1180f + half.dy)
    }

    @Test
    fun theCardsFootJoinsTheScreensFootEarlyAndSoftly() {
        val pill = PlayerMorph.Frame(30f, 1055f, 1050f, 1215f, 40f)
        val w = 1080f; val h = 1240f; val screenR = 60f
        fun at(p: Float) = PlayerMorph.frame(p, pill, w, h, screenR)
        assertEquals(1215f, at(0f).bottom, 1e-3f)
        // On the screen's foot by 40 % of the way, with the screen's own corners there: no strip, no corner left to fill at the end.
        assertEquals(h, at(PlayerMorph.FOOT_JOIN_P).bottom, 1e-3f)
        assertEquals(screenR, at(PlayerMorph.FOOT_JOIN_P).bottomRadius, 1e-3f)
        assertEquals(h, at(0.7f).bottom, 1e-3f)
        // Softly: it slows into the foot, never jumps, and is always ahead of the old straight line.
        var last = at(0f).bottom
        for (i in 1..40) {
            val p = i / 100f
            val b = at(p).bottom
            assertTrue(b >= last)
            assertTrue(b >= 1215f + (h - 1215f) * p - 1e-3f)
            assertTrue("step at $p", b - last < 4f)
            last = b
        }
        assertEquals(PlayerMorph.Frame(0f, 0f, w, h, screenR, screenR), at(1f))
    }

    @Test
    fun theCloseReachesTheMiniPlayerInScreenFractions() {
        // La carte va en fraction de l'écran (0 en haut, ~0,85 au mini lecteur) : elle l'atteint en ~165 ms depuis le haut.
        val spring = PlayerMorph.closeSpringSpec().vectorize(Float.VectorConverter)
        val reach = PlayerMorph.closeReachNanos(spring, from = 0f, to = 0.85f, velocity = 0f)
        assertTrue("reach ${reach / 1_000_000} ms", reach in 140_000_000L..190_000_000L)
        val v = spring.getValueFromNanos(reach, androidx.compose.animation.core.AnimationVector1D(0f),
            androidx.compose.animation.core.AnimationVector1D(PlayerMorph.closeTarget(0f, 0.85f)),
            androidx.compose.animation.core.AnimationVector1D(0f)).value
        // Au mini lecteur à quelques pixels près (la position est bornée à lui dans la boucle de fermeture).
        assertEquals(0.85f, v, 0.005f)
    }
}
