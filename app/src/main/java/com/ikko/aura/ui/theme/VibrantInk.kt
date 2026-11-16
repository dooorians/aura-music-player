package com.ikko.aura.ui.theme

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.ikko.aura.ui.components.hslColor
import com.ikko.aura.ui.components.hslOf
import com.ikko.aura.ui.components.hueChoiceOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The colours of the type of a page lit by a cover (its title, its artist or sub-line, its small print): a pale pastel of the cover's own
 * colours, in three strengths of one translucent ink, so the page's ground shows faintly through the letters (the vibrancy of Apple Music).
 * A change of cover fades from one to the next.
 *
 * They are read from states that move: a leaf that reads [title] (or the others) is redrawn for the length of the fade and nothing above it is.
 */
@Stable
class VibrantInk internal constructor(initial: Targets) {
    private val titleAnim = Animatable(initial.title)
    private val subtitleAnim = Animatable(initial.subtitle)
    private val metaAnim = Animatable(initial.meta)

    /** The strongest line: a title. */
    val title: Color get() = titleAnim.value

    /** The second line: an artist, a credit. */
    val subtitle: Color get() = subtitleAnim.value

    /** The small print: a count, a date, a duration. */
    val meta: Color get() = metaAnim.value

    suspend fun animateTo(target: Targets) = coroutineScope {
        val spec = tween<Color>(FADE_MS)
        launch { titleAnim.animateTo(target.title, spec) }
        launch { subtitleAnim.animateTo(target.subtitle, spec) }
        launch { metaAnim.animateTo(target.meta, spec) }
        Unit
    }

    class Targets(val title: Color, val subtitle: Color, val meta: Color)

    companion object {
        private const val FADE_MS = 300

        const val TITLE_ALPHA = 0.88f
        const val SUBTITLE_ALPHA = 0.68f
        const val META_ALPHA = 0.48f

        /** The pastel's tone (the L* of HCT) and its chroma: light enough to read on the page's dark ground, coloured enough to be a colour and no more. */
        private const val TONE = 90.0
        private const val CHROMA = 32.0

        /** How far the hue of a cover with no second colour is moved on, so that the type is not the very colour of its ground. */
        private const val HUE_SHIFT = 8.0

        /** WCAG contrast of the faintest line, over the ground, under which the type is set in neutral white instead. */
        private const val MIN_CONTRAST = 3.0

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
         * has one, else of the ground's own hue, moved on a little; white when the cover is grey or the faintest line would not read on the ground.
         */
        fun targetsFor(swatches: List<Color>, ground: Color): Targets {
            if (swatches.isEmpty()) return Neutral
            // A cover with no colour (black and white, or nearly) is not given one.
            val vivid = swatches.maxOf { c -> hslOf(c)[1] }
            if (vivid < 0.12f) return Neutral
            val choice = hueChoiceOf(swatches)
            val hue = if (choice.secondaryColor != null) {
                Hct.of(choice.secondaryColor).hue
            } else {
                Hct.of(hslColor(choice.bgHue, 0.6f, 0.5f)).hue + HUE_SHIFT
            }
            for (tone in doubleArrayOf(TONE, 94.0)) {
                val t = targetsAt(hue, CHROMA, tone)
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
 * The ink of a page lit by an album: from the colours of that album ([page], an album's page, a playlist's, an artist's: its [LocalPageTheme] state), or,
 * until it has any, from the track playing ([LocalNowPlayingMesh]). Hand it to the page's providers as `LocalVibrantInk provides ink`.
 */
@Composable
fun rememberPageVibrantInk(page: androidx.compose.runtime.State<com.ikko.aura.ui.components.AlbumTheme?>): VibrantInk {
    val theme = page.value?.takeIf { it !== com.ikko.aura.ui.components.AlbumTheme.Neutral }
    val mesh = LocalNowPlayingMesh.current
    return rememberVibrantInk(theme, mesh)
}

/** The ink of the track playing (the player's own page): from its mesh. */
@Composable
fun rememberMeshVibrantInk(): VibrantInk = rememberVibrantInk(null, LocalNowPlayingMesh.current)

@Composable
private fun rememberVibrantInk(theme: com.ikko.aura.ui.components.AlbumTheme?, mesh: List<Color>): VibrantInk {
    val swatches = remember(theme, mesh) { if (theme != null) listOf(theme.accent) + theme.glows else mesh }
    val ground = remember(theme, mesh) { theme?.solid ?: meshGround(mesh) }
    // The first colours are made in place (a few hundredths of a millisecond of arithmetic): a page that opens already coloured does not fade from white.
    val ink = remember { VibrantInk(VibrantInk.targetsFor(swatches, ground)) }
    LaunchedEffect(swatches, ground) {
        val target = withContext(Dispatchers.Default) { VibrantInk.targetsFor(swatches, ground) }
        ink.animateTo(target)
    }
    return ink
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

/**
 * The blend of the pastel type: it is added to the page under it (Plus), so the ground lights the letters and they glow a little, as the vibrancy
 * of Apple Music does. A layer of its own for each line.
 */
fun Modifier.vibrantBlend(): Modifier = this.graphicsLayer { blendMode = androidx.compose.ui.graphics.BlendMode.Plus }
