package com.ikko.aura.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * The background Apple Music puts behind a playing record, rebuilt from the same recipe: four copies
 * of the cover, at 25%, 50%, 80% and 125% of the screen, the small two set on circular tracks and all
 * four turned at their own angles; the whole thing swirled by a twist that grows towards a point;
 * then blurred until only the colours are left, and saturated well past the cover's own.
 *
 * It is worked out on a small bitmap — 80 pixels wide, because the result is all soft colour and
 * gains nothing from more — and the screen scales it up. [AuroraRenderer.render] takes the moment in
 * the animation as a parameter, which is what the surface view in AuroraBackground steps.
 */

/** A stand-in for a cover, for when there is no cover: the theme's own colours as soft pools. */
internal fun neutralArt(theme: AlbumTheme): Bitmap {
    val size = 96
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    canvas.drawColor(theme.solid.toArgbInt())
    val spots = arrayOf(0.25f to 0.25f, 0.8f to 0.4f, 0.4f to 0.85f, 0.85f to 0.9f)
    theme.glows.take(spots.size).forEachIndexed { i, colour ->
        val (fx, fy) = spots[i]
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                fx * size, fy * size, size * 0.6f,
                colour.copy(alpha = 0.9f).toArgbInt(), colour.copy(alpha = 0f).toArgbInt(), Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
    }
    return bitmap
}

private fun androidx.compose.ui.graphics.Color.toArgbInt(): Int = AndroidColor.argb(
    (alpha * 255f + 0.5f).toInt(), (red * 255f + 0.5f).toInt(), (green * 255f + 0.5f).toInt(), (blue * 255f + 0.5f).toInt(),
)

internal const val AURORA_W = 80
internal const val AURORA_H = 92

/**
 * The colour and the light of the background follow the cover faithfully across the full dynamic range:
 *  - Dark / black covers stay deep and velvety (never lifted into muddy grey by a high V floor).
 *  - White / bright covers stay luminous frosted pearl/silver (never crushed down to dark #484848 grey),
 *    while the soft highlight knee still protects white UI typography on top.
 *  - Vivid covers preserve distinct swirling colour pools instead of averaging into grey soup.
 */
private const val MIN_TARGET_S = 0.24f
private const val MAX_TARGET_S = 0.68f
private const val MIN_TARGET_V = 0.06f
private const val MAX_TARGET_V = 0.78f
private const val S_HEADROOM = 0.06f
private const val S_CEILING = 0.74f
private const val V_HEADROOM = 0.12f

/** Where the brightness ceiling begins (of 255), and how much of what is above it is kept. */
private const val KNEE = 148f
private const val KNEE_SLOPE = 0.32f

/**
 * Deep enough that nothing of the cover can be read — no faces, no lettering, and no hard edges of
 * the four circles — while tight enough that distinct colour pools stay recognisable.
 */
private const val BLUR_RADIUS = 8
private const val BLUR_PASSES = 3

private const val MESH_W = 14
private const val MESH_H = 16

internal const val AURORA_PIXELS = AURORA_W * AURORA_H

internal object AuroraNative {
    val available: Boolean = runCatching { System.loadLibrary("aura_frost") }.isSuccess

    @JvmStatic
    external fun nativeBlurAndGrade(
        bitmap: Bitmap,
        outR: IntArray,
        outG: IntArray,
        outB: IntArray,
        scratch: IntArray,
        radius: Int,
        passes: Int,
        applyGrade: Boolean,
        boost: Float,
        vGain: Float,
        shadowDepth: Float,
        knee: Float,
        kneeSlope: Float,
    ): Boolean
}

/** [vivid]: the colourful look of the library's pages, saturated well past the cover's own and a little brighter. */
internal class AuroraRenderer(originalArt: Bitmap, private val vivid: Boolean = false) {
    private val art = android.graphics.Bitmap.createScaledBitmap(originalArt, 64, 64, true)
    private val scene = Bitmap.createBitmap(AURORA_W, AURORA_H, Bitmap.Config.ARGB_8888)
    private val sceneCanvas = AndroidCanvas(scene)
    private val meshed = Bitmap.createBitmap(AURORA_W, AURORA_H, Bitmap.Config.ARGB_8888)
    private val meshedCanvas = AndroidCanvas(meshed)

    /**
     * The latest frame, one plane per colour, each value in 8.8 fixed point (255 is 65280). Kept that
     * precise on purpose: this picture is nothing but slow gradients, and cut to eight bits here it would
     * carry a visible band at every step of them all the way to the screen. The screen's own copy is made
     * from these, dithered — see [AuroraSurfaceView].
     */
    val outR = IntArray(AURORA_PIXELS)
    val outG = IntArray(AURORA_PIXELS)
    val outB = IntArray(AURORA_PIXELS)

    private val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val meshPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private val mesh = FloatArray((MESH_W + 1) * (MESH_H + 1) * 2)
    private val pixels = IntArray(AURORA_PIXELS)
    private val scratch = IntArray(AURORA_PIXELS)
    private val dst = RectF()
    private val clipPath = android.graphics.Path()

    /** The cover's average, dark: what shows through wherever the four copies leave a gap. */
    private val ground: Int

    // What the background is graded to, from the cover's own colour and light.
    private val coverV: Float
    private val targetS: Float
    private val targetV: Float
    private val sCap: Float
    private val vCap: Float

    // Worked out from the first frame, once, so the grading does not drift as the picture moves.
    private var calibrated = false
    private var boost = 1f
    private var vGain = 1f
    private val hsv = FloatArray(3)

    init {
        val one = Bitmap.createScaledBitmap(art, 1, 1, true)
        val c = one.getPixel(0, 0)
        one.recycle()
        ground = AndroidColor.rgb(AndroidColor.red(c) * 6 / 10, AndroidColor.green(c) * 6 / 10, AndroidColor.blue(c) * 6 / 10)

        val small = Bitmap.createScaledBitmap(art, 24, 24, true)
        val sample = IntArray(24 * 24)
        small.getPixels(sample, 0, 24, 0, 0, 24, 24)
        small.recycle()
        var vSum = 0f
        var sWeighted = 0f
        val h = FloatArray(3)
        for (px in sample) {
            AndroidColor.RGBToHSV(AndroidColor.red(px), AndroidColor.green(px), AndroidColor.blue(px), h)
            vSum += h[2]
            sWeighted += h[1] * h[2]
        }
        coverV = vSum / sample.size
        val coverS = if (vSum > 0f) sWeighted / vSum else 0f
        targetS = coverS.coerceIn(MIN_TARGET_S, MAX_TARGET_S)
        targetV = coverV.coerceIn(MIN_TARGET_V, MAX_TARGET_V)
        sCap = (targetS + S_HEADROOM).coerceAtMost(S_CEILING)
        vCap = (targetV + V_HEADROOM).coerceAtMost(0.88f)
    }

    fun render(clock: Float) {
        // The library's aurora drifts about three times faster: the colours visibly travel.
        val t = if (vivid) clock * 3.2f else clock
        val w = AURORA_W.toFloat()
        val h = AURORA_H.toFloat()

        sceneCanvas.drawColor(ground)
        // Apple's four sizes, as fractions of the width — nudged up a little because a phone is taller
        // than a browser window. Largest first, so the small ones travel over the big ones.
        layer(1.40f * w, 0.50f * w, 0.50f * h, t * 360f / 150f)
        layer(0.90f * w, 0.36f * w, 0.64f * h, -t * 360f / 105f)
        val a2 = t * 2f * PI.toFloat() / 52f
        layer(0.55f * w, w * (0.5f + 0.34f * cos(a2)), h * (0.46f + 0.28f * sin(a2)), t * 360f / 36f)
        val a1 = -t * 2f * PI.toFloat() / 39f + 1.3f
        layer(0.28f * w, w * (0.5f + 0.38f * cos(a1)), h * (0.5f + 0.32f * sin(a1)), -t * 360f / 25f)

        twistMesh(t, w, h)
        meshedCanvas.drawColor(ground)
        meshedCanvas.drawBitmapMesh(scene, MESH_W, MESH_H, mesh, 0, null, 0, meshPaint)
        val shadowDepth = if (coverV < 0.28f) ((0.28f - coverV) / 0.28f).coerceIn(0f, 1f) * 0.35f else 0f
        if (AuroraNative.available && AuroraNative.nativeBlurAndGrade(
                meshed, outR, outG, outB, scratch, BLUR_RADIUS, BLUR_PASSES,
                calibrated, boost, vGain, shadowDepth, KNEE, KNEE_SLOPE,
            )
        ) {
            if (!calibrated) grade()
            return
        }
        meshed.getPixels(pixels, 0, AURORA_W, 0, 0, AURORA_W, AURORA_H)
        for (i in 0 until AURORA_PIXELS) {
            val c = pixels[i]
            outR[i] = ((c shr 16) and 0xFF) shl 8
            outG[i] = ((c shr 8) and 0xFF) shl 8
            outB[i] = (c and 0xFF) shl 8
        }
        blur()
        grade()
    }

    private fun layer(size: Float, cx: Float, cy: Float, degrees: Float) {
        sceneCanvas.save()
        sceneCanvas.translate(cx, cy)
        sceneCanvas.rotate(degrees)
        clipPath.reset()
        clipPath.addCircle(0f, 0f, size / 2f, android.graphics.Path.Direction.CW)
        sceneCanvas.clipPath(clipPath)
        dst.set(-size / 2f, -size / 2f, size / 2f, size / 2f)
        sceneCanvas.drawBitmap(art, null, dst, layerPaint)
        sceneCanvas.restore()
    }

    /**
     * Apple's twist, applied to a grid: inside [radius] of a wandering point each vertex is turned about
     * it by an angle that grows with the square of how close it is, so the picture is wound up into a
     * swirl around that point and left alone outside.
     */
    private fun twistMesh(t: Float, w: Float, h: Float) {
        val ox = w * (0.50f + 0.20f * cos(t * 0.11f))
        val oy = h * (0.42f + 0.16f * sin(t * 0.09f + 0.7f))
        val radius = 0.80f * h
        val angle = 0.5f * sin(t * 0.13f) + 0.25f
        var i = 0
        for (row in 0..MESH_H) {
            val y = h * row / MESH_H
            for (col in 0..MESH_W) {
                val x = w * col / MESH_W
                var dx = x - ox
                var dy = y - oy
                val d = hypot(dx, dy)
                if (d < radius) {
                    val ratio = (radius - d) / radius
                    val a = ratio * ratio * angle
                    val s = sin(a)
                    val c = cos(a)
                    val nx = dx * c - dy * s
                    dy = dx * s + dy * c
                    dx = nx
                }
                mesh[i++] = ox + dx
                mesh[i++] = oy + dy
            }
        }
    }

    /** Separable box blur, three times over, which is close enough to a Gaussian at this size. */
    private fun blur() {
        for (plane in arrayOf(outR, outG, outB)) {
            repeat(BLUR_PASSES) {
                boxAxis(plane, scratch, AURORA_W, AURORA_H, horizontal = true)
                boxAxis(scratch, plane, AURORA_W, AURORA_H, horizontal = false)
            }
        }
    }

    /**
     * Saturation and brightness, applied after the blur rather than before it: blurring mixes
     * neighbouring hues towards grey, so the saturation has to be put back afterwards to keep the
     * colours as vivid as the cover's — and no more.
     *
     * Done in plain arithmetic on the planes rather than through android.graphics.Color, whose two
     * conversions are native calls that copy a float array in and out: 7,360 pixels twice over, fifteen
     * times a second, was the largest single cost of the whole background.
     */
    private fun grade() {
        if (!calibrated) {
            var vSum = 0f
            var sWeighted = 0f
            for (i in 0 until AURORA_PIXELS) {
                rgbToHsv(outR[i] / 256f, outG[i] / 256f, outB[i] / 256f, hsv)
                vSum += hsv[2]
                sWeighted += hsv[1] * hsv[2]
            }
            val meanV = vSum / AURORA_PIXELS
            val meanS = if (vSum > 0f) sWeighted / vSum else 0f
            boost = (targetS / meanS.coerceAtLeast(0.02f)).coerceIn(0.85f, 2.4f)
            // Preserve true darkness on black/dark covers (never lift obsidian sleeves into grey),
            // and allow bright/white covers to stay luminous instead of crushing them to mid-grey.
            val maxGain = if (coverV < 0.25f) 1.05f else 1.38f
            val minGain = if (coverV > 0.72f) 0.74f else 0.58f
            vGain = (targetV / meanV.coerceAtLeast(0.04f)).coerceIn(minGain, maxGain)
            if (vivid) {
                boost = (boost * 2.1f).coerceAtMost(4.2f)
                vGain = if (coverV < 0.25f) {
                    (vGain * 1.04f).coerceAtMost(1.12f)
                } else {
                    (vGain * 1.08f).coerceAtMost(1.45f)
                }
            }
            calibrated = true
        }
        // Subtle shadow anchor on dark covers so dark areas stay deep velvet while colored accents still glow.
        val shadowDepth = if (coverV < 0.28f) ((0.28f - coverV) / 0.28f).coerceIn(0f, 1f) * 0.35f else 0f
        for (i in 0 until AURORA_PIXELS) {
            var nr = outR[i] / 256f
            var ng = outG[i] / 256f
            var nb = outB[i] / 256f
            val lum = 0.2126f * nr + 0.7152f * ng + 0.0722f * nb
            nr = maxOf(0f, lum + (nr - lum) * boost) * vGain
            ng = maxOf(0f, lum + (ng - lum) * boost) * vGain
            nb = maxOf(0f, lum + (nb - lum) * boost) * vGain
            if (shadowDepth > 0f) {
                val darkFactor = 1f - shadowDepth * (1f - (lum / 96f).coerceIn(0f, 1f))
                nr *= darkFactor; ng *= darkFactor; nb *= darkFactor
            }
            // A soft ceiling on brightness so white typography stays legible even on pure-white covers,
            // while keeping white covers unmistakably luminous pearl/silver rather than dark grey.
            val ny = 0.2126f * nr + 0.7152f * ng + 0.0722f * nb
            if (ny > KNEE) {
                val k = (KNEE + (ny - KNEE) * KNEE_SLOPE) / ny
                nr *= k; ng *= k; nb *= k
            }
            outR[i] = (nr * 256f + 0.5f).toInt().coerceIn(0, 65280)
            outG[i] = (ng * 256f + 0.5f).toInt().coerceIn(0, 65280)
            outB[i] = (nb * 256f + 0.5f).toInt().coerceIn(0, 65280)
        }
    }

    /** r, g, b in 0..255; writes hue in degrees, saturation and value (0..1) into [out]. */
    private fun rgbToHsv(r: Float, g: Float, b: Float, out: FloatArray) {
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        out[2] = max / 255f
        if (delta <= 0f || max <= 0f) {
            out[0] = 0f
            out[1] = 0f
            return
        }
        out[1] = delta / max
        var h = when (max) {
            r -> (g - b) / delta
            g -> 2f + (b - r) / delta
            else -> 4f + (r - g) / delta
        } * 60f
        if (h < 0f) h += 360f
        out[0] = h
    }

    private fun boxAxis(src: IntArray, out: IntArray, width: Int, height: Int, horizontal: Boolean) {
        val r = BLUR_RADIUS
        val window = 2 * r + 1
        val lines = if (horizontal) height else width
        val length = if (horizontal) width else height
        val stride = if (horizontal) 1 else width
        for (line in 0 until lines) {
            val base = if (horizontal) line * width else line
            var sum = 0
            for (k in -r..r) sum += src[base + k.coerceIn(0, length - 1) * stride]
            for (pos in 0 until length) {
                out[base + pos * stride] = sum / window
                val add = src[base + (pos + r + 1).coerceAtMost(length - 1) * stride]
                val sub = src[base + (pos - r).coerceAtLeast(0) * stride]
                sum += add - sub
            }
        }
    }
}
