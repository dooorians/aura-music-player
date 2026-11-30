package com.ikko.aura.ui.components

import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerMorphTest {
    private val pill = PlayerMorph.Frame(left = 20f, top = 598f, right = 700f, bottom = 661f, radius = 24f)
    private val w = 720f
    private val h = 826f
    private val screenRadius = 0f

    private fun f(p: Float, landing: Float = 0f) = PlayerMorph.frame(p, pill, w, h, screenRadius, landing)

    @Test fun frameAtZeroIsThePill() = assertEquals(pill, f(0f))

    @Test fun frameAtOneIsTheScreen() = assertEquals(PlayerMorph.Frame(0f, 0f, w, h, screenRadius), f(1f))

    @Test fun frameMidwayMixesEverySide() {
        val m = f(0.5f)
        assertEquals(10f, m.left, 0.01f)
        assertEquals(299f, m.top, 0.01f)
        assertEquals(710f, m.right, 0.01f)
        assertEquals((661f + 826f) / 2f, m.bottom, 0.01f)
        assertEquals(12f, m.radius, 0.01f)
    }

    @Test fun landingDropsAndNarrows() {
        val l = f(0f, landing = 1f)
        assertEquals(pill.top + 0.054f * h, l.top, 0.01f)
        assertEquals(pill.bottom + 0.054f * h, l.bottom, 0.01f)
        assertEquals(pill.left + 0.01f * w, l.left, 0.01f)
        assertEquals(pill.right - 0.01f * w, l.right, 0.01f)
    }

    /** The share of the way covered at each 60 Hz frame of a [ms] tween on [easing]. */
    private fun steps(easing: androidx.compose.animation.core.Easing, ms: Int): List<Float> {
        val n = (ms / (1000f / 60f)).toInt()
        val at = (0..n).map { i -> easing.transform((i / n.toFloat()).coerceAtMost(1f)) }
        return at.zipWithNext { a, b -> b - a }
    }

    @Test fun openCurveStartsFastAndBrakes() {
        val s = steps(PlayerMorph.OpenEasing, PlayerMorph.OPEN_MS)
        s.take(4).forEach { assertTrue("first steps $s", it in 0.09f..0.14f) }
        s.takeLast(4).forEach { assertTrue("last steps $s", it < 0.03f) }
    }

    @Test fun closeCurveAcceleratesThenKeepsMoving() {
        val s = steps(PlayerMorph.CloseEasing, PlayerMorph.CLOSE_MS)
        assertTrue("first $s", s.first() < 0.05f)
        val biggest = s.indices.maxByOrNull { s[it] }!!
        assertTrue("biggest at $biggest of ${s.size}: $s", biggest >= s.size / 3 && biggest < s.size * 2 / 3 + 1)
        assertTrue("last $s", s.last() > 0.05f)
    }

    @Test fun landingSpringOvershootsAndReturns() {
        val spec = PlayerMorph.landingSpec().vectorize(Float.VectorConverter)
        val from = androidx.compose.animation.core.AnimationVector1D(0f)
        val v = androidx.compose.animation.core.AnimationVector1D(PlayerMorph.LANDING_VELOCITY)
        fun at(frame: Int) = spec.getValueFromNanos(frame * 16_666_667L, from, from, v).value
        val firstFour = (1..4).map(::at)
        val peak = firstFour.maxOrNull()!!
        assertTrue("peak $firstFour", peak in 0.8f..1.2f)
        assertTrue("at 12 frames ${at(12)}", kotlin.math.abs(at(12)) < 0.05f)
    }

    @Test fun revealIsLate() {
        assertEquals(0f, PlayerMorph.reveal(0.6f, closing = false), 0.0001f)
        assertEquals(1f, PlayerMorph.reveal(1f, closing = false), 0.0001f)
        val c = PlayerMorph.reveal(0.85f, closing = true)
        assertTrue("$c", c > 0f && c < 1f)
    }

    @Test fun progressFromTheEdge() {
        assertEquals(0f, PlayerMorph.progress(0.86f, 0.86f), 0.0001f)
        assertEquals(1f, PlayerMorph.progress(0f, 0.86f), 0.0001f)
        assertEquals(0.5f, PlayerMorph.progress(0.43f, 0.86f), 0.0001f)
    }
}
