package com.ikko.aura.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The colours of the type of a page lit by a cover (its title, its artist or sub-line, its small print): a pale pastel of the cover's own
 * colours, in three strengths of one translucent ink, so the page's ground shows faintly through the letters (the vibrancy of Apple Music).
 *
 * Uses perceptual CAM16 / HCT chroma instead of HSL saturation so pure white, grey, and black sleeves (even with slight compression noise)
 * stay cleanly achromatic, tinted monochrome sleeves (cream paper, cool slate, sepia) receive a delicate proportional tint, and colourful
 * covers keep accurate hue and saturation while guaranteeing legibility over dark and glowing backdrops alike.
 */
@androidx.compose.runtime.Immutable
class VibrantInk internal constructor(private val targets: Targets) {
    /** The strongest line: a title. */
    val title: Color get() = targets.title

    /** The second line: an artist, a credit. */
    val subtitle: Color get() = targets.subtitle

    /** The small print: a count, a date, a duration. */
    val meta: Color get() = targets.meta

    class Targets(val title: Color, val subtitle: Color, val meta: Color) {
        override fun equals(other: Any?): Boolean =
            other is Targets && title == other.title && subtitle == other.subtitle && meta == other.meta

        override fun hashCode(): Int = ((title.hashCode() * 31) + subtitle.hashCode()) * 31 + meta.hashCode()
    }

    companion object {
        const val TITLE_ALPHA = 0.88f
        const val SUBTITLE_ALPHA = 0.68f
        const val META_ALPHA = 0.48f

        /** Base pastel lightness (CIE L*). */
        private const val TONE = 90.0

        /**
         * Perceptual CAM16 chroma threshold below which a colour is visually neutral grey / white / black.
         * Unlike HSL saturation, CAM16 chroma does not explode near pure black or pure white.
         */
        internal const val ACHROMATIC_CHROMA = 5.5

        /** Retained for compatibility with callers referencing the legacy constant name. */
        internal const val COLOURLESS = 0.03f

        /** Minimum WCAG contrast ratios guaranteed on the backdrop. */
        private const val MIN_TITLE_CONTRAST = 4.5f
        private const val MIN_SUBTITLE_CONTRAST = 3.6f
        private const val MIN_META_CONTRAST = 3.0f

        /** White, translucent as the pastel is: what an achromatic cover wears on a dark ground. */
        val Neutral = Targets(
            Color.White.copy(alpha = TITLE_ALPHA), Color.White.copy(alpha = SUBTITLE_ALPHA), Color.White.copy(alpha = META_ALPHA),
        )

        private fun targetsAt(
            baseColor: Color,
            titleAlpha: Float = TITLE_ALPHA,
            subtitleAlpha: Float = SUBTITLE_ALPHA,
            metaAlpha: Float = META_ALPHA,
        ): Targets = Targets(
            baseColor.copy(alpha = titleAlpha),
            baseColor.copy(alpha = subtitleAlpha),
            baseColor.copy(alpha = metaAlpha),
        )

        private fun contrast(a: Color, b: Color): Float {
            val l1 = a.luminance(); val l2 = b.luminance()
            return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
        }

        private fun minAlphaForContrast(inkOpaque: Color, ground: Color, minRatio: Float, baseAlpha: Float): Float {
            var a = baseAlpha
            while (a < 0.96f && contrast(inkOpaque.copy(alpha = a).compositeOver(ground), ground) < minRatio) {
                a = (a + 0.04f).coerceAtMost(0.98f)
            }
            return a
        }

        /** Readable achromatic white targets over [ground], lifting alphas only if [ground] is lighter (e.g. bright white covers' glows). */
        // Chaque morceau demande les mêmes encres à une vingtaine d'endroits (titre, artiste, boutons, file...) : calculées une fois par
        // jeu de couleurs (conversions HCT et recherche de contraste, ~0,4 ms). Les mêmes valeurs, le même objet.
        private val targetsMemo = com.ikko.aura.util.BoundedCache<InkKey, Targets>(64)
        private val neutralMemo = com.ikko.aura.util.BoundedCache<InkKey, Targets>(64)

        private data class InkKey(val swatches: List<Color>, val ground: Color, val brightestGlow: Color?)

        fun neutralFor(ground: Color, brightestGlow: Color? = null): Targets =
            neutralMemo.getOrPut(InkKey(emptyList(), ground, brightestGlow)) { computeNeutral(ground, brightestGlow) }

        internal fun computeNeutral(ground: Color, brightestGlow: Color? = null): Targets {
            val check = if (brightestGlow != null && brightestGlow.luminance() > ground.luminance()) {
                brightestGlow
            } else ground
            val titleA = minAlphaForContrast(Color.White, check, MIN_TITLE_CONTRAST, TITLE_ALPHA)
            val subA = minAlphaForContrast(Color.White, check, MIN_SUBTITLE_CONTRAST, SUBTITLE_ALPHA)
            val metaA = minAlphaForContrast(Color.White, check, MIN_META_CONTRAST, META_ALPHA)
            if (titleA == TITLE_ALPHA && subA == SUBTITLE_ALPHA && metaA == META_ALPHA) return Neutral
            return Targets(
                Color.White.copy(alpha = titleA),
                Color.White.copy(alpha = subA),
                Color.White.copy(alpha = metaA),
            )
        }

        private fun hueGap(a: Double, b: Double): Double = abs(a - b).let { if (it > 180.0) 360.0 - it else it }

        /**
         * Shared perceptual HCT hue + peak chroma selection used by both [targetsFor] and controls ([playerAccentFor])
         * so typography and buttons always belong to the exact same colour family of the cover.
         * Returns null when the swatches are pure grey, white or black ([ACHROMATIC_CHROMA]).
         */
        internal fun pickHueAndChroma(swatches: List<Color>): Pair<Double, Double>? {
            if (swatches.isEmpty()) return null
            val hcts = swatches.map { Hct.of(it) }
            val maxChroma = hcts.maxOf { it.chroma }
            if (maxChroma < ACHROMATIC_CHROMA) return null

            // Circular mean hue weighted by perceptual chroma.
            var x = 0.0; var y = 0.0
            hcts.forEach { h ->
                val rad = h.hue * (PI / 180.0)
                val w = h.chroma.coerceAtLeast(0.5)
                x += cos(rad) * w; y += sin(rad) * w
            }
            val bgHue = ((atan2(y, x) * 180.0 / PI) + 360.0) % 360.0

            // Strong secondary chromatic swatch (for multi-colour covers) that reads clearly against the backdrop hue.
            val secondary = hcts
                .filter { hueGap(it.hue, bgHue) > 38.0 && it.chroma >= 24.0 }
                .maxByOrNull { hueGap(it.hue, bgHue) * (0.3 + it.chroma / 100.0) }

            val chosenHue = secondary?.hue ?: bgHue
            val peakChroma = secondary?.chroma
                ?: hcts.filter { hueGap(it.hue, chosenHue) <= 36.0 }.maxOfOrNull { it.chroma }
                ?: maxChroma
            return chosenHue to peakChroma
        }

        /**
         * The inks for a page whose colours are [swatches], on a [ground] (and optional [brightestGlow] where the header sits).
         */
        fun targetsFor(swatches: List<Color>, ground: Color, brightestGlow: Color? = null): Targets =
            targetsMemo.getOrPut(InkKey(swatches, ground, brightestGlow)) { computeTargets(swatches, ground, brightestGlow) }

        internal fun computeTargets(swatches: List<Color>, ground: Color, brightestGlow: Color? = null): Targets {
            val checkGround = if (brightestGlow != null && brightestGlow.luminance() > ground.luminance()) {
                brightestGlow
            } else ground
            val (chosenHue, peakChroma) = pickHueAndChroma(swatches) ?: return neutralFor(ground, brightestGlow)

            // Proportional chroma: subtle tinted neutrals (cream paper, slate grey) stay refined (6..16),
            // vivid covers keep faithful saturation (16..36).
            val targetChroma = if (peakChroma < 20.0) {
                6.0 + ((peakChroma - ACHROMATIC_CHROMA) / (20.0 - ACHROMATIC_CHROMA)) * 10.0
            } else {
                16.0 + (((peakChroma - 20.0) / 70.0).coerceIn(0.0, 1.0)) * 20.0
            }

            // Step tone gently up while tapering chroma softly until standard alphas clear contrast.
            val steps = listOf(
                TONE to targetChroma,
                92.0 to targetChroma * 0.90,
                94.0 to targetChroma * 0.78,
                96.5 to targetChroma * 0.58,
            )
            for ((tone, chroma) in steps) {
                val pastel = Hct.color(chosenHue, chroma, tone)
                val t = targetsAt(pastel)
                if (
                    contrast(t.meta.compositeOver(checkGround), checkGround) >= MIN_META_CONTRAST &&
                    contrast(t.subtitle.compositeOver(checkGround), checkGround) >= MIN_SUBTITLE_CONTRAST &&
                    contrast(t.title.compositeOver(checkGround), checkGround) >= MIN_TITLE_CONTRAST
                ) {
                    return t
                }
            }

            // On especially bright backdrops, boost translucent alphas instead of discarding the cover's tint.
            val lightestTint = Hct.color(chosenHue, (targetChroma * 0.60).coerceAtLeast(5.0), 96.0)
            val titleA = minAlphaForContrast(lightestTint, checkGround, MIN_TITLE_CONTRAST, TITLE_ALPHA)
            val subA = minAlphaForContrast(lightestTint, checkGround, MIN_SUBTITLE_CONTRAST, SUBTITLE_ALPHA)
            val metaA = minAlphaForContrast(lightestTint, checkGround, MIN_META_CONTRAST, META_ALPHA)
            if (contrast(lightestTint.copy(alpha = metaA).compositeOver(checkGround), checkGround) >= MIN_META_CONTRAST) {
                return targetsAt(lightestTint, titleA, subA, metaA)
            }
            return neutralFor(ground, brightestGlow)
        }
    }
}

/** Held by a page lit by a cover: the colours of its type. Null where no page does (Home, Library, the lists of the library): the type keeps its own. */
val LocalVibrantInk = compositionLocalOf<VibrantInk?> { null }

/** The ground a mesh of [swatches] gives: their mean, darkened as the page's backdrop is under its type. */
fun meshGround(swatches: List<Color>): Color {
    if (swatches.isEmpty()) return Color(0xFF1A1517)
    val n = swatches.size
    val mean = Color(swatches.sumOf { it.red.toDouble() }.toFloat() / n, swatches.sumOf { it.green.toDouble() }.toFloat() / n, swatches.sumOf { it.blue.toDouble() }.toFloat() / n)
    return lerp(mean, Color.Black, 0.35f)
}

/**
 * The ink of a page lit by an album: from the colours of that album ([page]: an album's page, a playlist's, an artist's, its [LocalPageTheme] state).
 * [waiting]: while the page's colours are still being made the type stays white (the colours of the track playing are not the page's own), then takes
 * them in the very frame they arrive. Hand it to the page's providers as `LocalVibrantInk provides ink`.
 */
@Composable
fun rememberPageVibrantInk(
    page: androidx.compose.runtime.State<com.ikko.aura.ui.components.AlbumTheme?>,
    waiting: Boolean = true,
): VibrantInk {
    val active = page.value?.takeIf { !it.isAchromatic }
    val neutral = page.value?.takeIf { it.isAchromatic }
    val mesh = if (active == null && neutral == null) LocalNowPlayingMesh.current.value else emptyList()
    return rememberVibrantInk(active, neutral, mesh, waiting)
}

@Composable
private fun rememberVibrantInk(
    theme: com.ikko.aura.ui.components.AlbumTheme?,
    achromaticTheme: com.ikko.aura.ui.components.AlbumTheme?,
    mesh: List<Color>,
    waiting: Boolean,
): VibrantInk {
    val swatches = remember(theme, mesh) {
        when {
            theme != null && theme.sourceSwatches.isNotEmpty() -> theme.sourceSwatches
            theme != null -> listOf(theme.accent) + theme.glows
            else -> mesh
        }
    }
    val ground = remember(theme, achromaticTheme, mesh) {
        theme?.solid ?: achromaticTheme?.solid ?: meshGround(mesh)
    }
    val brightestGlow = remember(theme, achromaticTheme) {
        (theme ?: achromaticTheme)?.glows?.maxByOrNull { it.luminance() }
    }
    val holding = theme == null && achromaticTheme == null && waiting
    return remember(swatches, ground, brightestGlow, achromaticTheme, holding) {
        val targets = when {
            holding -> VibrantInk.Neutral
            achromaticTheme != null -> VibrantInk.neutralFor(achromaticTheme.solid, brightestGlow)
            else -> VibrantInk.targetsFor(swatches, ground, brightestGlow)
        }
        VibrantInk(targets)
    }
}

/** The page's title ink where a page is lit by a cover, else [fallback] (the type's own colour). */
@Composable
fun vibrantTitle(fallback: Color): Color = LocalVibrantInk.current?.title ?: fallback

/** The page's sub-line ink (an artist, a credit), else [fallback]. */
@Composable
fun vibrantSubtitle(fallback: Color): Color = LocalVibrantInk.current?.subtitle ?: fallback

/** The page's small-print ink (a count, a date, a duration), else [fallback]. */
@Composable
fun vibrantMeta(fallback: Color): Color = LocalVibrantInk.current?.meta ?: fallback
