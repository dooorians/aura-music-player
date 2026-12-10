package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.ikko.aura.ui.theme.Hct
import com.ikko.aura.ui.theme.LocalNowPlayingMesh
import com.ikko.aura.ui.theme.VibrantInk
import kotlin.math.abs

/**
 * The player's accent as a state. It changes at once, in the very frame the cover (or the page) it comes from changes: no fade, so a control or a
 * line of the lyrics is never seen between two colours.
 */
@Composable
fun rememberPlayerAccentState(onDarkGlass: Boolean = true, followPage: Boolean = true): State<Color> {
    // Read here, where the accent is made: the State is provided once, and only what reads it follows the track playing.
    val mesh = LocalNowPlayingMesh.current.value
    val playing = com.ikko.aura.ui.theme.LocalNowPlayingTheme.current.value
    // A page lit with an album of its own (an album's page, a card's playlist) is coloured by that album, not by the
    // track playing: its controls take that album's soft accent.
    // [followPage] false: the mini player and its pills always wear the colour of the track playing, on every page.
    val pageTheme = if (followPage) com.ikko.aura.ui.theme.LocalPageTheme.current.value else null
    val target = remember(mesh, playing, onDarkGlass, pageTheme) {
        fun themeSwatches(t: AlbumTheme): List<Color> =
            if (t.sourceSwatches.isNotEmpty()) t.sourceSwatches else listOf(t.accent) + t.glows
        when {
            pageTheme != null && !pageTheme.isAchromatic ->
                playerAccentFor(themeSwatches(pageTheme), true)
            pageTheme != null ->
                Color(0xFFDADADA)
            !playing.isAchromatic ->
                playerAccentFor(themeSwatches(playing), true)
            playing !== AlbumTheme.Neutral ->
                Color(0xFFDADADA)
            else ->
                playerAccentFor(mesh, onDarkGlass)
        }
    }
    return androidx.compose.runtime.rememberUpdatedState(target)
}

/** The accent's value now. Reading it recomposes the caller on every frame of a change: call it from a leaf only. */
@Composable
fun rememberPlayerAccent(onDarkGlass: Boolean = true, followPage: Boolean = true): Color =
    rememberPlayerAccentState(onDarkGlass, followPage).value

/**
 * The colour of everything the full-screen player writes or draws in its own ink: the title, the progress bar, the lyrics and every
 * button are ONE colour, the player's vibrant ink (the title's strength). The title and the artist wear that ink (since ca4f741) while the
 * controls were left on [rememberPlayerAccent], a second, more saturated colour computed another way: the two drifted apart.
 * Use this, not [rememberPlayerAccent], for anything inside the player. Where no page holds an ink (the mini player, the pills) it is the accent.
 */
@Composable
fun rememberPlayerInk(): Color = com.ikko.aura.ui.theme.vibrantTitle(rememberPlayerAccent())

/**
 * [onDarkGlass]: the control sits on a dark surface whatever the cover — the mini player's glass, and the foot of the player,
 * where the cover has melted into a dark flat colour — so the colour is always the pale one. (Judged from the cover's
 * swatches, a pale cover made the controls dark on that dark foot, and nothing could be read.)
 */
internal fun playerAccentFor(mesh: List<Color>, onDarkGlass: Boolean = false): Color =
    // Une vingtaine d'endroits la demandent pour les mêmes couleurs à chaque morceau : calculée une fois (conversions HCT, ~0,1 ms).
    accentMemo.getOrPut(mesh to onDarkGlass) { (m, dark) -> computePlayerAccent(m, dark) }

private val accentMemo = com.ikko.aura.util.BoundedCache<Pair<List<Color>, Boolean>, Color>(64)

private fun computePlayerAccent(mesh: List<Color>, onDarkGlass: Boolean): Color {
    if (mesh.isEmpty()) return Color.White
    val bgLum = (mesh.map { it.luminance() }.average()).toFloat()
    val bgIsLight = !onDarkGlass && bgLum > 0.38f
    val picked = VibrantInk.pickHueAndChroma(mesh)
        ?: return hslColor(0f, 0f, if (bgIsLight) 0.20f else 0.85f)
    val (chosenHue, peakChroma) = picked
    val tone = if (bgIsLight) 28.0 else 86.0
    val chroma = if (peakChroma < 20.0) {
        6.0 + ((peakChroma - VibrantInk.ACHROMATIC_CHROMA) / (20.0 - VibrantInk.ACHROMATIC_CHROMA)) * 12.0
    } else {
        18.0 + (((peakChroma - 20.0) / 70.0).coerceIn(0.0, 1.0)) * 24.0
    }
    return Hct.color(chosenHue, chroma, tone)
}

/**
 * What a cover's swatches say of hue: [bgHue], the circular mean of their hues (weighted by saturation, it is the backdrop's), and [secondary] (hue, saturation,
 * lightness) the swatch whose hue is furthest from it (weighted by saturation) when that is a different hue and a coloured one, else null.
 */
internal class HueChoice(val bgHue: Float, val secondary: FloatArray?, val secondaryColor: Color? = null)

internal fun hueChoiceOf(mesh: List<Color>): HueChoice {
    val hsl = mesh.map(::hslOf)
    // The backdrop's hue: the circular mean of the swatches, weighted by saturation.
    var x = 0.0; var y = 0.0
    hsl.forEach { h ->
        val a = Math.toRadians(h[0].toDouble()); val w = h[1].toDouble() + 0.05
        x += Math.cos(a) * w; y += Math.sin(a) * w
    }
    val bgHue = ((Math.toDegrees(Math.atan2(y, x)) + 360) % 360).toFloat()
    fun gap(h: Float): Float = abs(h - bgHue).let { if (it > 180f) 360f - it else it }
    val bestIndex = hsl.indices.maxByOrNull { gap(hsl[it][0]) * (0.3f + hsl[it][1]) }
    val best = bestIndex?.let { hsl[it] }?.takeIf { gap(it[0]) > 40f && it[1] > 0.25f }
    return HueChoice(bgHue, best, if (best != null) mesh[bestIndex] else null)
}

/** The hue (degrees), saturation and lightness of [c] (0 to 1 for the last two): plain arithmetic, the same as the framework's. */
internal fun hslOf(c: Color): FloatArray {
    val r = c.red; val g = c.green; val b = c.blue
    val max = maxOf(r, g, b); val min = minOf(r, g, b)
    val d = max - min
    val l = (max + min) / 2f
    if (d < 1e-6f) return floatArrayOf(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f))
    val h = when (max) {
        r -> ((g - b) / d) % 6f
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    return floatArrayOf((h + 360f) % 360f, s.coerceIn(0f, 1f), l)
}

/** The colour of hue [h] (degrees), saturation [s] and lightness [l]. */
internal fun hslColor(h: Float, s: Float, l: Float): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when ((h / 60f).toInt() % 6) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m)
}
