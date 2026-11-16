package com.ikko.aura.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * HCT: a hue and a chroma from the CAM16 appearance model, and a tone that is the CIE L* (so equal tones read as equally light, whatever the hue).
 * A small port of Google's reference (Material Color Utilities): the forward model of a colour, and the search of the colour of a given hue,
 * chroma and tone, the chroma lowered where the sRGB gamut does not reach it. Used where a colour must be pale and legible whatever its hue.
 */
class Hct(val hue: Double, val chroma: Double, val tone: Double) {
    /** The colour, opaque. */
    fun toColor(): Color = Color(solve(hue, chroma, tone))

    companion object {
        /** The hue, chroma and tone of [color] (opaque, in sRGB). */
        fun of(color: Color): Hct {
            val argb = (0xFF shl 24) or (channel(color.red) shl 16) or (channel(color.green) shl 8) or channel(color.blue)
            val cam = Cam.fromArgb(argb)
            return Hct(cam.hue, cam.chroma, lstarOfArgb(argb))
        }

        /** The colour of this [hue] (degrees), [chroma] and [tone] (0 to 100): the most chromatic one the screen can show, up to [chroma]. */
        fun color(hue: Double, chroma: Double, tone: Double): Color = Hct(hue, chroma, tone).toColor()

        private fun channel(v: Float) = (v * 255f).roundToInt().coerceIn(0, 255)
    }
}

// ---- the viewing conditions of the reference: D65 white, a background of L* 50, an average surround ----

private object Viewing {
    val whiteX = 95.047
    val whiteY = 100.0
    val whiteZ = 108.883
    val adaptingLuminance = 200.0 / Math.PI * yOfLstar(50.0) / 100.0
    val backgroundLstar = 50.0
    val surround = 2.0
    val rW = whiteX * 0.401288 + whiteY * 0.650173 + whiteZ * -0.051461
    val gW = whiteX * -0.250268 + whiteY * 1.204414 + whiteZ * 0.045854
    val bW = whiteX * -0.002079 + whiteY * 0.048952 + whiteZ * 0.953127
    val f = 0.8 + surround / 10.0
    val c = if (f >= 0.9) lerp(0.59, 0.69, (f - 0.9) * 10.0) else lerp(0.525, 0.59, (f - 0.8) * 10.0)
    val d = (f * (1.0 - 1.0 / 3.6 * exp((-adaptingLuminance - 42.0) / 92.0))).coerceIn(0.0, 1.0)
    val nc = f
    val rgbD = doubleArrayOf(d * (100.0 / rW) + 1.0 - d, d * (100.0 / gW) + 1.0 - d, d * (100.0 / bW) + 1.0 - d)
    val k = 1.0 / (5.0 * adaptingLuminance + 1.0)
    val k4 = k * k * k * k
    val k4F = 1.0 - k4
    val fl = k4 * adaptingLuminance + 0.1 * k4F * k4F * cbrt(5.0 * adaptingLuminance)
    val n = yOfLstar(backgroundLstar) / whiteY
    val z = 1.48 + sqrt(n)
    val nbb = 0.725 / n.pow(0.2)
    val ncb = nbb
    val flRoot = fl.pow(0.25)
    private fun adapted(w: Double, dd: Double): Double {
        val x = (fl * dd * w / 100.0).pow(0.42)
        return 400.0 * x / (x + 27.13)
    }
    val aw = (40.0 * adapted(rW, rgbD[0]) + 20.0 * adapted(gW, rgbD[1]) + adapted(bW, rgbD[2])) / 20.0 * nbb
    val tPower = (1.64 - 0.29.pow(n)).pow(0.73)
}

/** The CAM16 appearance of a colour: its hue (degrees), its chroma and its lightness J. */
private class Cam(val hue: Double, val chroma: Double, val j: Double) {
    companion object {
        fun fromArgb(argb: Int): Cam {
            val rL = linearize((argb shr 16) and 255)
            val gL = linearize((argb shr 8) and 255)
            val bL = linearize(argb and 255)
            val x = rL * 0.41233895 + gL * 0.35762064 + bL * 0.18051042
            val y = rL * 0.2126 + gL * 0.7152 + bL * 0.0722
            val z = rL * 0.01932141 + gL * 0.11916382 + bL * 0.95034478
            val rC = 0.401288 * x + 0.650173 * y - 0.051461 * z
            val gC = -0.250268 * x + 1.204414 * y + 0.045854 * z
            val bC = -0.002079 * x + 0.048952 * y + 0.953127 * z
            val rA = adapt(Viewing.rgbD[0] * rC)
            val gA = adapt(Viewing.rgbD[1] * gC)
            val bA = adapt(Viewing.rgbD[2] * bC)
            val a = (11.0 * rA - 12.0 * gA + bA) / 11.0
            val b = (rA + gA - 2.0 * bA) / 9.0
            val u = (20.0 * rA + 20.0 * gA + 21.0 * bA) / 20.0
            val p2 = (40.0 * rA + 20.0 * gA + bA) / 20.0
            val hue = sanitize(Math.toDegrees(atan2(b, a)))
            val ac = p2 * Viewing.nbb
            val j = 100.0 * (ac / Viewing.aw).pow(Viewing.c * Viewing.z)
            val huePrime = if (hue < 20.14) hue + 360.0 else hue
            val eHue = 0.25 * (cos(Math.toRadians(huePrime) + 2.0) + 3.8)
            val p1 = 50000.0 / 13.0 * eHue * Viewing.nc * Viewing.ncb
            val t = p1 * hypot(a, b) / (u + 0.305)
            val alpha = t.pow(0.9) * Viewing.tPower
            return Cam(hue, alpha * sqrt(j / 100.0), j)
        }

        /** The colour of lightness [j], chroma [c] and hue [h], as the sRGB the screen can show (clipped where it cannot). */
        fun argbOf(j: Double, c: Double, h: Double): Int {
            val alpha = if (c == 0.0 || j == 0.0) 0.0 else c / sqrt(j / 100.0)
            val t = (alpha / Viewing.tPower).pow(1.0 / 0.9)
            val hRad = Math.toRadians(h)
            val eHue = 0.25 * (cos(hRad + 2.0) + 3.8)
            val ac = Viewing.aw * (j / 100.0).pow(1.0 / Viewing.c / Viewing.z)
            val p1 = eHue * (50000.0 / 13.0) * Viewing.nc * Viewing.ncb
            val p2 = ac / Viewing.nbb
            val hSin = sin(hRad)
            val hCos = cos(hRad)
            val gamma = 23.0 * (p2 + 0.305) * t / (23.0 * p1 + 11.0 * t * hCos + 108.0 * t * hSin)
            val a = gamma * hCos
            val b = gamma * hSin
            val rA = (460.0 * p2 + 451.0 * a + 288.0 * b) / 1403.0
            val gA = (460.0 * p2 - 891.0 * a - 261.0 * b) / 1403.0
            val bA = (460.0 * p2 - 220.0 * a - 6300.0 * b) / 1403.0
            val rF = unadapt(rA) / Viewing.rgbD[0]
            val gF = unadapt(gA) / Viewing.rgbD[1]
            val bF = unadapt(bA) / Viewing.rgbD[2]
            val x = rF * 1.86206786 - gF * 1.01125463 + bF * 0.14918677
            val y = rF * 0.38752654 + gF * 0.62144744 - bF * 0.00897398
            val z = rF * -0.01584150 - gF * 0.03412294 + bF * 1.04996444
            val rL = 3.2413774792388685 * x - 1.5376652402851851 * y - 0.49885366846268053 * z
            val gL = -0.9691452513005321 * x + 1.8758853451067872 * y + 0.04156585616912061 * z
            val bL = 0.05562093689691305 * x - 0.20395524564742123 * y + 1.0571799111220335 * z
            return (0xFF shl 24) or (delinearize(rL) shl 16) or (delinearize(gL) shl 8) or delinearize(bL)
        }

        private fun adapt(d: Double): Double {
            val x = (Viewing.fl * abs(d) / 100.0).pow(0.42)
            return sign(d) * 400.0 * x / (x + 27.13)
        }

        private fun unadapt(a: Double): Double {
            val base = max(0.0, 27.13 * abs(a) / (400.0 - abs(a)))
            return sign(a) * 100.0 / Viewing.fl * base.pow(1.0 / 0.42)
        }
    }
}

// ---- the search: the colour of a hue, a chroma and a tone ----

/** The ARGB of this hue, chroma and tone; the chroma is lowered, by bisection, to the highest the gamut reaches. */
private fun solve(hue: Double, chroma: Double, tone: Double): Int {
    if (chroma < 1.0 || tone <= 0.0 || tone >= 100.0) return grey(tone)
    val h = sanitize(hue)
    var low = 0.0
    var high = chroma
    var mid = chroma
    var first = true
    var answer = 0
    while (abs(low - high) >= 0.4) {
        val found = byJ(h, mid, tone)
        if (first) {
            if (found != 0) return found
            first = false
            mid = low + (high - low) / 2.0
            continue
        }
        if (found != 0) {
            answer = found
            low = mid
        } else {
            high = mid
        }
        mid = low + (high - low) / 2.0
    }
    return if (answer != 0) answer else grey(tone)
}

/** The colour of this hue and chroma whose tone is [tone], found on J; 0 when this chroma is out of the gamut at that tone. */
private fun byJ(hue: Double, chroma: Double, tone: Double): Int {
    var low = 0.0
    var high = 100.0
    var best = 0
    var bestDl = 1000.0
    while (abs(low - high) > 0.01) {
        val mid = low + (high - low) / 2.0
        val clipped = Cam.argbOf(mid, chroma, hue)
        val lstar = lstarOfArgb(clipped)
        val dl = abs(tone - lstar)
        if (dl < 0.2) {
            val cam = Cam.fromArgb(clipped)
            val dHue = abs(cam.hue - hue).let { if (it > 180.0) 360.0 - it else it }
            // In gamut when the colour that came out still has the hue and the chroma that were asked.
            if (dHue < 2.5 && abs(cam.chroma - chroma) < 2.0 && dl <= bestDl) {
                best = clipped
                bestDl = dl
            }
        }
        if (bestDl == 0.0) break
        if (lstar < tone) low = mid else high = mid
    }
    return best
}

private fun grey(tone: Double): Int {
    val c = delinearize(yOfLstar(tone))
    return (0xFF shl 24) or (c shl 16) or (c shl 8) or c
}

private fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t

private fun sanitize(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

/** An sRGB channel (0 to 255) to linear light, 0 to 100. */
private fun linearize(v: Int): Double {
    val n = v / 255.0
    return (if (n <= 0.040449936) n / 12.92 else ((n + 0.055) / 1.055).pow(2.4)) * 100.0
}

/** Linear light (0 to 100) to an sRGB channel, 0 to 255. */
private fun delinearize(v: Double): Int {
    val n = v / 100.0
    val d = if (n <= 0.0031308) n * 12.92 else 1.055 * n.pow(1.0 / 2.4) - 0.055
    return (d * 255.0).roundToInt().coerceIn(0, 255)
}

private fun lstarOfArgb(argb: Int): Double {
    val y = linearize((argb shr 16) and 255) * 0.2126 + linearize((argb shr 8) and 255) * 0.7152 + linearize(argb and 255) * 0.0722
    val t = y / 100.0
    val f = if (t > 216.0 / 24389.0) cbrt(t) else (24389.0 / 27.0 * t + 16.0) / 116.0
    return 116.0 * f - 16.0
}

private fun yOfLstar(l: Double): Double =
    if (l > 8.0) ((l + 16.0) / 116.0).pow(3.0) * 100.0 else l / (24389.0 / 27.0) * 100.0
