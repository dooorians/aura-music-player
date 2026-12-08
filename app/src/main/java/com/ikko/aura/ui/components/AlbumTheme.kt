package com.ikko.aura.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.lerp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.ikko.aura.data.model.Track
import com.ikko.aura.ui.theme.Hct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The colours an album page is built from, read off the cover: nothing here is the picture itself,
 * only what it is made of.
 *
 * [accent] is the record's colour at a strength that works on a button and behind white text;
 * [solid] is the deep, flat colour the page rests on; [glows] are the two or three hues the top of
 * the page is lit with.
 */
@Immutable
class AlbumTheme(
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val solid: Color,
    val glows: List<Color>,
    /** Per-album jitter for where the pools of light sit, so similar palettes are lit differently. */
    val seed: Int = 0,
    /** The cover itself, for the backgrounds that are made from it. Null for the neutral theme. */
    val art: Bitmap? = null,
    /** The hue, in degrees, the cover has as a whole — what the library's accent is made from; null for a grey cover. */
    val hue: Float? = null,
    /** Raw un-dimmed palette swatches from the cover, in population order, so text ink & controls read true cover hues and chromas. */
    val sourceSwatches: List<Color> = emptyList(),
    /** True when the cover as a whole is pure grey, black or white without even a subtle tint. */
    val isAchromatic: Boolean = false,
    /**
     * How saturated the cover's own colour is (HSL, 0..1), held back when the colour is only a detail of the sleeve; null when not read off a
     * coloured cover. The [accent] is that colour brought to a mid-tone for the buttons, and a deep one (a navy, a burgundy) comes out of it
     * a pastel: the background took its saturation from the accent, and such a cover had a grey one.
     */
    val coverSaturation: Float? = null,
    /**
     * How light the cover is under the full-screen player's star and ⋯ (see [controlGroundLuma]), 0..1; null before a cover is read. Read with the
     * theme, off the main thread, so the discs change look in the very frame the cover does.
     */
    val controlGroundLuma: Float? = null,
) {
    fun withArt(seed: Int, art: Bitmap) =
        AlbumTheme(accent, accentSoft, onAccent, solid, glows, seed, art, hue, sourceSwatches, isAchromatic, coverSaturation, controlGroundLumaOf(art))

    /**
     * Whether this theme lights the background exactly as [other] does. Every track change builds a new theme object,
     * and the aurora is made from the cover and the seed alone: the same cover (the cache hands back the one bitmap
     * for an album) and seed mean the same picture, whatever the object.
     */
    fun sameLook(other: AlbumTheme?): Boolean =
        this === other || (other != null && sameLook(art, seed, other.art, other.seed))

    companion object {
        /** Before the cover has been read, and for a cover with no colour to speak of. */
        /**
         * The look of the app when nothing has been played (a fresh install, a profile that was reset): the app's own indigo, lit as a cover
         * is. The neutral theme is for a cover that has no colour; no cover at all is not the same thing, and left the background grey.
         */
        val Default = AlbumTheme(
            accent = Color(0xFF8F9BFF),
            accentSoft = Color(0xFFC4CBFF),
            onAccent = Color(0xFF0B0C1F),
            solid = Color(0xFF12143A),
            glows = listOf(Color(0xFF3A40B0), Color(0xFF6B3FB0)),
            hue = 234f,
        )

        val Neutral = AlbumTheme(
            accent = Color(0xFFE6E6E6),
            accentSoft = Color(0xFFF3F3F3),
            onAccent = Color(0xFF0E0E0E),
            solid = Color(0xFF0E0E0E),
            glows = listOf(Color(0xFF363636), Color(0xFF242424)),
            isAchromatic = true,
        )
    }
}

/**
 * A colour made vivid enough to sit on a control — saturated, and in the mid-tones where white or
 * black type both read on it — or null when it has no colour to speak of.
 */
fun vividAccent(colour: Color): Color? {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(colour.toArgb(), it) }
    if (hsl[1] < NEUTRAL_SATURATION) return null
    return Color(ColorUtils.HSLToColor(floatArrayOf(hsl[0], hsl[1].coerceIn(0.55f, 0.95f), hsl[2].coerceIn(0.46f, 0.66f))))
}

private const val THEME_SIZE_PX = 192

/**
 * How bright the resting colour is, by perceived brightness rather than HSL lightness. At equal HSL
 * lightness a green-yellow is far brighter than a blue, and the page's floor came out visibly lifted
 * on some records and sunk on others; holding the luma fixed makes them one depth.
 */
private const val SOLID_LUMA = 0.118f
private const val NEUTRAL_SATURATION = 0.14f

/**
 * Loaded at the size the player already decodes covers at, under the same key, so opening an album
 * whose track is playing costs a cache hit rather than a decode.
 */
suspend fun buildAlbumTheme(context: Context, track: Track): AlbumTheme =
    withContext(Dispatchers.Default) {
        val bitmap = AlbumArtCache.load(context, track.artworkUri, THEME_SIZE_PX, track.albumId.toString())
        bitmap?.let { albumThemeFromBitmap(it, track.albumId.hashCode()) } ?: AlbumTheme.Neutral
    }

/** The theme of an already-decoded cover; the player view model reads it off the bitmap it has. */
fun albumThemeFromBitmap(bitmap: Bitmap, seed: Int): AlbumTheme {
    val palette = Palette.from(bitmap).maximumColorCount(16).resizeBitmapArea(96 * 96).generate()
    val stats = coverPixelStats(bitmap)
    val swatchHcts = palette.swatches.map { sw ->
        val c = Color(sw.rgb)
        Triple(c, Hct.of(c), sw.population)
    }

    // Meaningful chromatic swatches: ignores tiny 1-2 RGB step JPEG noise on pure black/white sleeves.
    val vividSwatches = swatchHcts.filter { (_, hct, _) -> hct.chroma >= 20.0 }
    val tintedSwatches = swatchHcts.filter { (_, hct, _) -> hct.chroma >= 7.0 }
    val totalPop = swatchHcts.sumOf { it.third }.coerceAtLeast(1)
    val vividShare = vividSwatches.sumOf { it.third }.toFloat() / totalPop

    // 1. Pure grey / white / black covers without meaningful chromatic or tinted pixels.
    if (vividSwatches.isEmpty() && tintedSwatches.isEmpty() && stats.tintChroma < 6.0) {
        return neutralFor(palette, stats.meanLuma).withArt(seed, bitmap)
    }

    // 2. Subtle monochrome (cream white, cool slate/platinum grey, warm sepia/taupe) with no vivid accent.
    if (vividSwatches.isEmpty()) {
        val raw = tintedSwatches.sortedByDescending { it.third }.map { it.first }
            .ifEmpty { listOfNotNull(stats.tintSample) }
        val tintHue = stats.tintHue ?: tintedSwatches.maxByOrNull { it.third * it.second.chroma }?.second?.hue?.toFloat()
            ?: return neutralFor(palette, stats.meanLuma).withArt(seed, bitmap)
        val tintChroma = maxOf(stats.tintChroma, tintedSwatches.maxOfOrNull { it.second.chroma } ?: 0.0)
            .coerceIn(6.0, 20.0)
        // Restraint: warm cream / cool silver keeps subtle charcoal ground & softly tinted controls, never loud neon.
        val accentHct = Hct.color(tintHue.toDouble(), (tintChroma * 1.4).coerceIn(10.0, 28.0), 82.0)
        val baseSolid = Hct.color(tintHue.toDouble(), (tintChroma * 0.45).coerceIn(3.0, 10.0), 10.0)
        val baseGlow = Hct.color(tintHue.toDouble(), (tintChroma * 0.65).coerceIn(4.0, 14.0), (24.0 + stats.meanLuma * 12.0).coerceIn(22.0, 36.0))
        val secondGlow = Hct.color(tintHue.toDouble(), (tintChroma * 0.45).coerceIn(3.0, 10.0), 17.0)
        return AlbumTheme(
            accent = accentHct,
            accentSoft = lerp(accentHct, Color.White, 0.55f),
            onAccent = if (accentHct.luminance() > 0.34f) Color(0xFF0E0E0E) else Color.White,
            solid = atLuma(baseSolid, SOLID_LUMA),
            glows = listOf(baseGlow, secondGlow),
            hue = tintHue,
            sourceSwatches = raw,
            isAchromatic = false,
        ).withArt(seed, bitmap)
    }

    // 3. Colored cover (or black/white minimalist cover with a crisp vivid graphic accent).
    // Cluster chromatic swatches by HCT hue so opposite colors (e.g. blue + orange) don't average into mud.
    val primaryHue = dominantHctHue(vividSwatches)
    val primaryCluster = vividSwatches.filter { (_, hct, _) -> hctHueGap(hct.hue, primaryHue) <= 38.0 }
    val representative = primaryCluster.maxByOrNull { (_, hct, pop) -> pop * hct.chroma }
        ?: vividSwatches.maxBy { (_, hct, pop) -> pop * hct.chroma }
    val primaryColor = representative.first
    val primaryHct = representative.second

    // If color only lives on a small detail (< 18% of a mostly black/white sleeve), restrain ground saturation
    // so the page stays faithful to the dark/white cover while buttons and text ink carry the crisp accent.
    val groundChromaScale = if (vividShare < 0.18f) (0.28 + vividShare * 2.5).coerceIn(0.28, 0.72) else 1.0
    val accent = Hct.color(primaryHue, primaryHct.chroma.coerceIn(36.0, 68.0), 62.0)
    val solidTone = (11.0 + (stats.meanLuma * 3.0)).coerceIn(9.0, 14.0)
    val solid = Hct.color(primaryHue, (primaryHct.chroma * 0.38 * groundChromaScale).coerceIn(8.0, 28.0), solidTone)

    val rawGlowColors = distinctGlows(palette, primaryColor)
    val glows = rawGlowColors.map { c ->
        if (vividShare < 0.18f) lerp(Color(0xFF28282A), atmosphereTone(c), 0.55f) else atmosphereTone(c)
    }
    val rawSwatches = (listOf(primaryColor) + vividSwatches.sortedByDescending { it.third }.map { it.first } + rawGlowColors)
        .distinct()
        .take(6)

    return AlbumTheme(
        accent = accent,
        accentSoft = lerp(accent, Color.White, 0.68f),
        onAccent = if (accent.luminance() > 0.34f) Color(0xFF0E0E0E) else Color.White,
        solid = solid,
        glows = glows,
        hue = primaryHue.toFloat(),
        sourceSwatches = rawSwatches,
        isAchromatic = false,
        coverSaturation = FloatArray(3).also { ColorUtils.colorToHSL(primaryColor.toArgb(), it) }[1] * groundChromaScale.toFloat(),
    ).withArt(seed, bitmap)
}

/** The side of the thumbnail the cover's light is read on. */
private const val GROUND_SIDE = 24

private fun controlGroundLumaOf(art: Bitmap): Float {
    val small = if (art.width == GROUND_SIDE && art.height == GROUND_SIDE) art else Bitmap.createScaledBitmap(art, GROUND_SIDE, GROUND_SIDE, true)
    val pixels = IntArray(GROUND_SIDE * GROUND_SIDE)
    small.getPixels(pixels, 0, GROUND_SIDE, 0, 0, GROUND_SIDE, GROUND_SIDE)
    if (small !== art) small.recycle()
    return controlGroundLuma(pixels, GROUND_SIDE)
}

/**
 * The mean light (0..1) of the patch of a cover the full-screen player's star and ⋯ sit on: its lower right, the player drawing the cover
 * full width from just above the screen's top (rows 0.75 to 0.92 of it, the right quarter). [pixels] is a [side]-square ARGB thumbnail.
 */
internal fun controlGroundLuma(pixels: IntArray, side: Int): Float {
    val y0 = (side * .75f).toInt(); val y1 = (side * .92f).toInt()
    val x0 = (side * .75f).toInt()
    var sum = 0.0; var n = 0
    for (y in y0 until y1) for (x in x0 until side) {
        val px = pixels[y * side + x]
        sum += (0.2126 * ((px ushr 16) and 0xFF) + 0.7152 * ((px ushr 8) and 0xFF) + 0.0722 * (px and 0xFF)) / 255.0
        n++
    }
    return if (n == 0) 0f else (sum / n).toFloat()
}

/** Over a cover this light the discs that lighten what is behind them turn white on white: they darken it instead. */
internal fun controlsOnLight(luma: Float?): Boolean = luma != null && luma > CONTROLS_LIGHT_FROM

private const val CONTROLS_LIGHT_FROM = .55f

private class CoverStats(val meanLuma: Float, val tintHue: Float?, val tintChroma: Double, val tintSample: Color?)

private fun coverPixelStats(art: Bitmap): CoverStats {
    val small = if (art.width == 24 && art.height == 24) art else Bitmap.createScaledBitmap(art, 24, 24, true)
    val pixels = IntArray(24 * 24)
    small.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    var lumaSum = 0.0
    var x = 0.0; var y = 0.0; var tintWeight = 0.0
    var rSum = 0.0; var gSum = 0.0; var bSum = 0.0
    for (px in pixels) {
        val cr = (px ushr 16) and 0xFF
        val cg = (px ushr 8) and 0xFF
        val cb = px and 0xFF
        lumaSum += (0.2126 * cr + 0.7152 * cg + 0.0722 * cb) / 255.0
        val maxC = maxOf(cr, cg, cb)
        val minC = minOf(cr, cg, cb)
        val diff = maxC - minC
        // Ignore ultra-dark near-black pixels (where 2-bit JPEG noise creates fake high HSL saturation).
        if (maxC >= 26 && diff >= 4) {
            val c = Color(px)
            val h = Hct.of(c)
            if (h.chroma >= 3.5) {
                val rad = h.hue * (PI / 180.0)
                val w = h.chroma
                x += cos(rad) * w
                y += sin(rad) * w
                rSum += cr * w; gSum += cg * w; bSum += cb * w
                tintWeight += w
            }
        }
    }
    val meanLuma = (lumaSum / pixels.size).toFloat().coerceIn(0f, 1f)
    if (tintWeight <= 0.0) return CoverStats(meanLuma, null, 0.0, null)
    val sample = Color((rSum / tintWeight).toInt(), (gSum / tintWeight).toInt(), (bSum / tintWeight).toInt())
    val sampleHct = Hct.of(sample)
    val hue = ((atan2(y, x) * 180.0 / PI) + 360.0) % 360.0
    return CoverStats(meanLuma, hue.toFloat(), sampleHct.chroma, sample)
}

private fun dominantHctHue(swatches: List<Triple<Color, Hct, Int>>): Double {
    // 18 hue bins (20° each) weighted by population * chroma^1.3 so clean major color clusters win without muddying opposites.
    val bins = DoubleArray(18)
    for ((_, hct, pop) in swatches) {
        val idx = (((hct.hue % 360.0) + 360.0) % 360.0 / 20.0).toInt().coerceIn(0, 17)
        bins[idx] += pop.toDouble() * hct.chroma.coerceAtLeast(1.0).pow(1.3)
    }
    var bestBin = 0
    var bestScore = -1.0
    for (i in bins.indices) {
        val prev = bins[(i + 17) % 18]
        val next = bins[(i + 1) % 18]
        val smoothed = bins[i] + 0.45 * (prev + next)
        if (smoothed > bestScore) {
            bestScore = smoothed
            bestBin = i
        }
    }
    val centerHue = bestBin * 20.0 + 10.0
    var x = 0.0; var y = 0.0; var wSum = 0.0
    for ((_, hct, pop) in swatches) {
        if (hctHueGap(hct.hue, centerHue) <= 32.0) {
            val rad = hct.hue * (PI / 180.0)
            val w = pop.toDouble() * hct.chroma
            x += cos(rad) * w; y += sin(rad) * w; wSum += w
        }
    }
    if (wSum <= 0.0) return centerHue
    return ((atan2(y, x) * 180.0 / PI) + 360.0) % 360.0
}

private fun hctHueGap(a: Double, b: Double): Double =
    abs(a - b).let { if (it > 180.0) 360.0 - it else it }

/**
 * The hues the background is lit with: the accent first, then up to four more — whichever other
 * swatches sit furthest from what has been picked already around the colour wheel. Three shades of one blue would
 * light the page as one flat wash; a blue, the warm skin tone beside it and a deep violet light it
 * as a place.
 */
private fun distinctGlows(palette: Palette, accent: Color): List<Color> {
    val candidates = listOfNotNull(
        palette.lightVibrantSwatch, palette.darkVibrantSwatch, palette.lightMutedSwatch,
        palette.mutedSwatch, palette.darkMutedSwatch, palette.dominantSwatch,
    ).map { Color(it.rgb) }
    val hues = { c: Color ->
        FloatArray(3).also { ColorUtils.colorToHSL(c.toArgb(), it) }
    }
    val picked = mutableListOf(accent)
    val remaining = candidates.filter { hues(it)[1] > 0.18f }.toMutableList()
    while (picked.size < 5 && remaining.isNotEmpty()) {
        val next = remaining.maxBy { c ->
            picked.minOf { p ->
                val d = kotlin.math.abs(hues(c)[0] - hues(p)[0])
                minOf(d, 360f - d)
            }
        }
        picked += next
        remaining -= next
    }
    return picked
}

private fun atLuma(colour: Color, target: Float): Color {
    val luma = 0.2126f * colour.red + 0.7152f * colour.green + 0.0722f * colour.blue
    if (luma <= 0f) return colour
    val k = target / luma
    return Color((colour.red * k).coerceIn(0f, 1f), (colour.green * k).coerceIn(0f, 1f), (colour.blue * k).coerceIn(0f, 1f))
}

/**
 * A hue as the page's light wants it: the colour of the record, but greyed and taken to a mid-tone.
 * The saturated accent is for buttons; spread across the whole top of the page it is garish, and the
 * page carries white type, so nothing that lights it may be brighter than a mid-tone either.
 */
private fun atmosphereTone(colour: Color): Color {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(colour.toArgb(), it) }
    hsl[1] = (hsl[1] * 0.50f).coerceIn(0.18f, 0.46f)
    hsl[2] = hsl[2].coerceIn(0.34f, 0.44f)
    return Color(ColorUtils.HSLToColor(hsl))
}

/** A black-and-white / grey / white cover gets a pure neutral page, scaled gently to its brightness without fake hue tint. */
private fun neutralFor(palette: Palette, meanLuma: Float = 0.35f): AlbumTheme {
    // Black/obsidian sleeves get a deeper floor (#0A0A0B); white/bright paper sleeves get a slightly softer charcoal (#141416)
    // and brighter top neutral glows (#3E3E40) so white covers look bright/airy rather than flat black, while keeping crisp contrast.
    val solidShade = when {
        meanLuma > 0.62f -> Color(0xFF141414)
        meanLuma < 0.22f -> Color(0xFF0A0A0A)
        else -> Color(0xFF0E0E0E)
    }
    val highGlow = when {
        meanLuma > 0.62f -> Color(0xFF424242)
        meanLuma < 0.22f -> Color(0xFF282828)
        else -> Color(0xFF363636)
    }
    val lowGlow = when {
        meanLuma > 0.62f -> Color(0xFF2C2C2C)
        meanLuma < 0.22f -> Color(0xFF1A1A1A)
        else -> Color(0xFF242424)
    }
    return AlbumTheme(
        accent = AlbumTheme.Neutral.accent,
        accentSoft = AlbumTheme.Neutral.accentSoft,
        onAccent = AlbumTheme.Neutral.onAccent,
        solid = solidShade,
        glows = listOf(highGlow, lowGlow),
        isAchromatic = true,
    )
}

/** The comparison behind [AlbumTheme.sameLook]: one cover instance and one seed. Separate so it can be tested on any objects. */
internal fun sameLook(artA: Any?, seedA: Int, artB: Any?, seedB: Int): Boolean =
    artA != null && artA === artB && seedA == seedB
