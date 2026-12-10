package com.ikko.aura.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.random.Random

/** The inks are computed once per set of colours: the same values as the computation itself, the same object when asked again. */
class VibrantInkMemoTest {
    private fun colour(rnd: Random) = Color(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat())

    @Test fun remembersTheSameInksAsTheComputationGives() {
        val rnd = Random(7)
        repeat(200) {
            val swatches = List(rnd.nextInt(1, 7)) { colour(rnd) }
            val ground = colour(rnd)
            val glow = if (rnd.nextBoolean()) colour(rnd) else null
            val direct = VibrantInk.computeTargets(swatches, ground, glow)
            val first = VibrantInk.targetsFor(swatches, ground, glow)
            assertEquals(direct, first)
            assertSame(first, VibrantInk.targetsFor(swatches.toList(), ground, glow))
            val neutral = VibrantInk.computeNeutral(ground, glow)
            assertEquals(neutral, VibrantInk.neutralFor(ground, glow))
            assertSame(VibrantInk.neutralFor(ground, glow), VibrantInk.neutralFor(ground, glow))
        }
    }
}
