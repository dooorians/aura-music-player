package com.ikko.aura.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/**
 * The inks of the lists of Home and of the Library: a title in white, and below it two strengths of the ground's own colour, lightened.
 *
 * Each is the colour of the ground with a part of white *added* to every channel (not a translucent white laid over it): the same
 * amount on each channel keeps the hue of the ground, so a violet ground gives lavender type and a deep red one a pink, where a
 * translucent white gave a grey on any of them. This is what a translucent ink blended by addition draws (the vibrancy of Apple Music),
 * made here as a plain colour: a blend needs a layer for every row of a list that scrolls, and the words that fly to a page when a cover is
 * pressed are drawn apart, with a colour that has to be the very one of the list.
 *
 * The pages lit by a cover (an album, an artist, a playlist, the player) have their own, see [VibrantInk].
 */
@Immutable
class ListInk private constructor(val title: Color, val secondary: Color, val meta: Color) {
    companion object {
        /** A title: almost white. */
        const val TITLE = 0.97f

        /** A sub-line, a caption, an icon, a count. */
        const val SECONDARY = 0.47f

        /** The small print: a chevron. */
        const val META = 0.27f

        /** The inks over [ground], the colour behind the type. */
        fun over(ground: Color): ListInk = ListInk(add(ground, TITLE), add(ground, SECONDARY), add(ground, META))

        /** [ground] with [amount] of white added to each channel, at most white. */
        internal fun add(ground: Color, amount: Float): Color =
            Color(minOf(1f, ground.red + amount), minOf(1f, ground.green + amount), minOf(1f, ground.blue + amount), 1f)

        /**
         * The colour that is behind the lists: the animated background's own ground and its drifting colours, taken together (what shows
         * through is a mix of them, none of them alone).
         */
        fun groundOf(ground: Color, mesh: List<Color>): Color {
            val all = listOf(ground) + mesh
            val n = all.size.toFloat()
            return Color(all.sumOf { it.red.toDouble() }.toFloat() / n, all.sumOf { it.green.toDouble() }.toFloat() / n, all.sumOf { it.blue.toDouble() }.toFloat() / n, 1f)
        }
    }
}

/** The inks of Home's and the Library's lists, from the background that is behind them (it changes with the cover of the track playing). */
@Composable
fun rememberListInk(): ListInk {
    val palette = com.ikko.aura.ui.components.LocalEctoPalette.current
    return remember(palette.ground, palette.mesh) { ListInk.over(ListInk.groundOf(palette.ground, palette.mesh)) }
}
