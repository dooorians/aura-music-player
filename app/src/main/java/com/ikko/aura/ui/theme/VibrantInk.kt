package com.ikko.aura.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.ikko.aura.ui.components.hslColor
import com.ikko.aura.ui.components.hslOf
import com.ikko.aura.ui.components.hueChoiceOf

/**
 * The colours of the type of a page lit by a cover (its title, its artist or sub-line, its small print): a pale pastel of the cover's own
 * colours, in three strengths of one translucent ink, so the page's ground shows faintly through the letters (the vibrancy of Apple Music).
 *
 * They change at once, with the composition that changes the page's cover (no fade): the type is never seen between two colours.
 */
@androidx.compose.runtime.Immutable
class VibrantInk internal constructor(private val targets: Targets) {
    /** The strongest line: a title. */
    val title: Color get() = targets.title

    /** The second line: an artist, a credit. */
    val subtitle: Color get() = targets.subtitle

    /** The small print: a count, a date, a duration. */
    val meta: Color get() = targets.meta

    class Targets(val title: Color, val subtitle: Color, val meta: Color)

    companion object {
        const val TITLE_ALPHA = 0.88f
        const val SUBTITLE_ALPHA = 0.68f
        const val META_ALPHA = 0.48f

        /** The pastel's tone (the L* of HCT) and its chroma: light enough to read on the page's dark ground, coloured enough to be a colour and no more. */
        private const val TONE = 90.0
        private const val CHROMA = 32.0

        /** How far the hue of a cover with no second colour is moved on, so that the type is not the very colour of its ground. */
        private const val HUE_SHIFT = 8.0

        /** WCAG contrast of the faintest line, over the ground, under which the pastel is made paler still (and, last, white). */
        private const val MIN_CONTRAST = 3.0

        /**
         * The strongest saturation among a cover's colours under which it has no colour at all (a pure grey): its type is white, as its controls are
         * pale grey. Above it, even a cover that looks grey is given the very tint its controls wear (see [com.ikko.aura.ui.components.playerAccentFor]).
         */
        internal const val COLOURLESS = 0.03f

        /** White, translucent as the pastel is: what a grey cover, and a cover whose colours cannot be read on its ground, wear. */
        val Neutral = Targets(
            Color.White.copy(alpha = TITLE_ALPHA), Color.White.copy(alpha = SUBTITLE_ALPHA), Color.White.copy(alpha = META_ALPHA),
        )

        private fun targetsAt(hue: Double, chroma: Double, tone: Double): Targets {
            val pastel = Hct.color(hue, chroma, tone)
            return Targets(pastel.copy(alpha = TITLE_ALPHA), pastel.copy(alpha = SUBTITLE_ALPHA), pastel.copy(alpha = META_ALPHA))
        }

        private fun contrast(a: Color, b: Color): Float {
            val l1 = a.luminance(); val l2 = b.luminance()
            return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
        }

        /**
         * The inks for a page whose colours are [swatches], on a [ground]: the pastel of the swatch of a hue other than the ground's when the cover
         * has one, else of the ground's own hue, moved on a little. The hue is the one the page's controls take (the same choice, [hueChoiceOf]), a
         * grey-looking cover included: type and controls are never of two different colours. White only for a cover with no colour at all.
         */
        fun targetsFor(swatches: List<Color>, ground: Color): Targets {
            if (swatches.isEmpty()) return Neutral
            // A cover with no colour (black and white) is not given one.
            val vivid = swatches.maxOf { c -> hslOf(c)[1] }
            if (vivid < COLOURLESS) return Neutral
            val choice = hueChoiceOf(swatches)
            val hue = if (choice.secondaryColor != null) {
                Hct.of(choice.secondaryColor).hue
            } else {
                Hct.of(hslColor(choice.bgHue, 0.6f, 0.5f)).hue + HUE_SHIFT
            }
            // Paler and paler, always of the same hue, until the faintest line reads on the ground.
            for ((tone, chroma) in listOf(TONE to CHROMA, 94.0 to CHROMA, 98.0 to CHROMA / 2)) {
                val t = targetsAt(hue, chroma, tone)
                if (contrast(t.meta.compositeOver(ground), ground) >= MIN_CONTRAST) return t
            }
            return Neutral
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
    val theme = page.value?.takeIf { it !== com.ikko.aura.ui.components.AlbumTheme.Neutral }
    return rememberVibrantInk(theme, LocalNowPlayingMesh.current, waiting)
}

/** The ink of the track playing (the player's own page): from its mesh. */
@Composable
fun rememberMeshVibrantInk(): VibrantInk = rememberVibrantInk(null, LocalNowPlayingMesh.current, waiting = false)

@Composable
private fun rememberVibrantInk(theme: com.ikko.aura.ui.components.AlbumTheme?, mesh: List<Color>, waiting: Boolean): VibrantInk {
    val swatches = remember(theme, mesh) { if (theme != null) listOf(theme.accent) + theme.glows else mesh }
    val ground = remember(theme, mesh) { theme?.solid ?: meshGround(mesh) }
    val holding = theme == null && waiting
    // Made in the composition itself (a few hundredths of a millisecond of arithmetic): the type has its colours in the very frame the cover has its own.
    return remember(swatches, ground, holding) { VibrantInk(if (holding) VibrantInk.Neutral else VibrantInk.targetsFor(swatches, ground)) }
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
