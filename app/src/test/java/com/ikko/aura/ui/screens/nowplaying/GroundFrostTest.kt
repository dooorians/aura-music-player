package com.ikko.aura.ui.screens.nowplaying

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The lighter frost must give exactly the original's pixels: the original, copied as it was, is the reference. */
class GroundFrostTest {
    private val radii = intArrayOf(1, 2, 4, 6, 9, 13)
    private val passes = intArrayOf(1, 2, 2, 2, 2, 2)

    /** The rows' depth and saturation as the bake makes them, for a screen of [w] x [h] cut by [divisor]. */
    private fun ramp(w: Int, h: Int, divisor: Int): Pair<FloatArray, FloatArray> {
        val sh = h / divisor
        val stages = 6
        val top = -70f * (w / 1080f)
        val rampStartY = top + 0.48f * w
        val rampSpan = (h.toFloat() - rampStartY).coerceAtLeast(1f)
        val rowDepth = FloatArray(sh)
        val rowSat = FloatArray(sh)
        for (sy in 0 until sh) {
            val y = (sy + 0.5f) * divisor
            val t = ((y - rampStartY) / rampSpan).coerceIn(0f, 1f)
            rowDepth[sy] = stages * Math.pow(t.toDouble(), 1.45).toFloat()
            rowSat[sy] = 1f + 0.80f * Math.pow(t.toDouble(), 1.15).toFloat()
        }
        return rowDepth to rowSat
    }

    /** A picture with smooth areas, sharp edges and noise, like a cover. */
    private fun picture(sw: Int, sh: Int, seed: Int): IntArray {
        val rnd = Random(seed)
        return IntArray(sw * sh) { i ->
            val x = i % sw
            val y = i / sw
            val r = ((x * 255) / sw + rnd.nextInt(-40, 40)).coerceIn(0, 255)
            val g = (if ((x / 17 + y / 23) % 2 == 0) 230 else 20) + rnd.nextInt(-20, 20)
            val b = ((y * 255) / sh + rnd.nextInt(-60, 60)).coerceIn(0, 255)
            (0xFF shl 24) or (r shl 16) or (g.coerceIn(0, 255) shl 8) or b
        }
    }

    @Test fun theSamePixelsAsTheOriginalOnTheIkkoScreen() {
        val (rowDepth, rowSat) = ramp(1080, 1240, 3)
        for (seed in 1..4) {
            val src = picture(360, 413, seed)
            assertArrayEquals("image $seed", reference(src.copyOf(), 360, 413, rowDepth, rowSat), GroundFrost.progressive(src.copyOf(), 360, 413, rowDepth, rowSat, radii, passes))
        }
    }

    @Test fun theSamePixelsOnOtherScreens() {
        for ((w, h) in listOf(720 to 1600, 1080 to 2400, 1440 to 1200, 90 to 300)) {
            val (rowDepth, rowSat) = ramp(w, h, 3)
            val sw = w / 3
            val sh = rowDepth.size
            val src = picture(sw, sh, w + h)
            assertArrayEquals("$w x $h", reference(src.copyOf(), sw, sh, rowDepth, rowSat), GroundFrost.progressive(src.copyOf(), sw, sh, rowDepth, rowSat, radii, passes))
        }
    }

    @Test fun theDeepStagesAreOnlyMadeLow() {
        val (rowDepth, _) = ramp(1080, 1240, 3)
        val exact = GroundFrost.exactRows(rowDepth, radii, passes)
        assertTrue(exact[0] == 0)
        // The last stage is needed only on the lowest rows of the screen.
        assertTrue("${exact.toList()}", exact[5] > rowDepth.size * 3 / 4)
        for (s in 1 until 6) assertTrue(exact[s] >= exact[s - 1])
    }

    /** The original six stages, copied as they were in bakeGroundWithBlurred. */
    @Suppress("NAME_SHADOWING")
    private fun reference(srcPixels: IntArray, sw: Int, sh: Int, rowDepth: FloatArray, rowSat: FloatArray): IntArray {
        val n = sw * sh
        val stages = 6
        val stageRadii = radii
        val stagePasses = passes
        val outPixels = IntArray(n)
        val curR = IntArray(n)
        val curG = IntArray(n)
        val curB = IntArray(n)
        val prevR = IntArray(n)
        val prevG = IntArray(n)
        val prevB = IntArray(n)
        val scratch = IntArray(n)
        for (i in 0 until n) {
            val p = srcPixels[i]
            curR[i] = (p ushr 16) and 0xFF
            curG[i] = (p ushr 8) and 0xFF
            curB[i] = p and 0xFF
        }

        for (stage in 1..stages) {
            if (stage > 1) {
                System.arraycopy(curR, 0, prevR, 0, n)
                System.arraycopy(curG, 0, prevG, 0, n)
                System.arraycopy(curB, 0, prevB, 0, n)
            }
            val r = stageRadii[stage - 1]
            repeat(stagePasses[stage - 1]) {
                com.ikko.aura.ui.wispmenu.render.FrostStill.boxBlur(curR, scratch, sw, sh, r)
                com.ikko.aura.ui.wispmenu.render.FrostStill.boxBlur(curG, scratch, sw, sh, r)
                com.ikko.aura.ui.wispmenu.render.FrostStill.boxBlur(curB, scratch, sw, sh, r)
            }

            val lowerBound = (stage - 1).toFloat()
            val upperBound = stage.toFloat()
            for (sy in 0 until sh) {
                val d = rowDepth[sy]
                val matches = when (stage) {
                    1 -> d <= 1f
                    stages -> d > lowerBound
                    else -> d > lowerBound && d <= upperBound
                }
                if (!matches) continue
                val sat = rowSat[sy]
                val rowOff = sy * sw
                if (stage == 1) {
                    for (x in 0 until sw) {
                        val idx = rowOff + x
                        val rf = curR[idx].toFloat()
                        val gf = curG[idx].toFloat()
                        val bf = curB[idx].toFloat()
                        val lum = 0.213f * rf + 0.715f * gf + 0.072f * bf
                        val rr = (lum + (rf - lum) * sat).toInt().coerceIn(0, 255)
                        val gg = (lum + (gf - lum) * sat).toInt().coerceIn(0, 255)
                        val bb = (lum + (bf - lum) * sat).toInt().coerceIn(0, 255)
                        outPixels[idx] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                    }
                } else {
                    val f = (d - lowerBound).coerceIn(0f, 1f)
                    val inv = 1f - f
                    for (x in 0 until sw) {
                        val idx = rowOff + x
                        val rf = prevR[idx] * inv + curR[idx] * f
                        val gf = prevG[idx] * inv + curG[idx] * f
                        val bf = prevB[idx] * inv + curB[idx] * f
                        val lum = 0.213f * rf + 0.715f * gf + 0.072f * bf
                        val rr = (lum + (rf - lum) * sat).toInt().coerceIn(0, 255)
                        val gg = (lum + (gf - lum) * sat).toInt().coerceIn(0, 255)
                        val bb = (lum + (bf - lum) * sat).toInt().coerceIn(0, 255)
                        outPixels[idx] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                    }
                }
            }
        }

        return outPixels
    }
}
