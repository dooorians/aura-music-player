package com.ikko.aura.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Resolves the top-left corner radius of the physical iKKO screen (API 31+),
 * falling back to [IKKO_SCREEN_CORNER] where the system gives none (as on the iKKO).
 */
@Composable
fun rememberIkkoTopCornerRadius(): Dp {
    val view = LocalView.current
    val density = LocalDensity.current
    return remember(view, density) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val roundedCorner = view.rootWindowInsets?.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT)
            if (roundedCorner != null && roundedCorner.radius > 0) {
                with(density) { roundedCorner.radius.toDp() }
            } else {
                IKKO_SCREEN_CORNER
            }
        } else {
            IKKO_SCREEN_CORNER
        }
    }
}

/**
 * The iKKO MindOne reports no rounded corner to Android (every radius reads 0) and publishes none. Set by eye against the
 * panel's own corners, from 23.2 dp (the height of its decoration overlay) down to this; measured on a photo of the lit panel: about 2 % of its width.
 */
private val IKKO_SCREEN_CORNER = 8.dp

/**
 * One motion vocabulary for the whole app, so a transition's shape tells you what kind of move it
 * was rather than which screen happened to implement it.
 *
 * Two categories, and only two:
 *
 * - **Peers** — anything you switch *between* without a hierarchy: the five top tabs, and the
 *   library's Playlists/Albums/Artistes/Titres filters. New content fades in while rising a
 *   little; the old one only fades. It looks identical whichever peer you pick, because there is
 *   no ordering between them to convey. A plain crossfade was tried first and read as *no*
 *   animation at all, since consecutive screens share the same blurred backdrop and only the
 *   foreground text swapped.
 *
 * - **Push** — opening something *inside* the current context (an album, the queue, the player).
 *   Horizontal slide, forward from the right and back from the left, so the gesture matches where
 *   the screen sits relative to what it covers.
 */
object AuraMotion {
    const val PUSH_MS = 260

    /**
     * How long a push waits before moving: the new page's first frame, which is where it is built (~70 ms for
     * an album page, measured).
     */
    const val PUSH_START_DELAY_MS = 80

    /**
     * The same for going back, which gives the page underneath enough time to lay out its frame without freezing.
     */
    const val POP_START_DELAY_MS = 90

    /** Where it ends when it closes: the mini player's top edge. */
    const val SHEET_PILL_TOP_FRACTION = 0.863f

    const val SHEET_EXIT_MS = 320

    /**
     * The cover's wash comes in at once rather than fading: it is clipped to the card (see MainLayout), so
     * there is nothing for it to flash over, and fading it in left the card darker than what it was about to
     * become — a dip in brightness in the middle of the rise. Going, it leaves on the card's own clock.
     */
    const val SHEET_ARTWORK_IN_MS = 0

    /** From where the card starts to clear on its way down, into the mini player. */
    const val SHEET_CLEAR_FROM = 0.70f

    /** How long the navigation transition holds the page under the card (and the card itself, on the way out) in place. */
    const val SHEET_HOLD_MS = 800
    // How long the navigation keeps the closing player: its card's whole way down (SHEET_EXIT_MS), after waiting
    // up to 250 ms for the page under it to be composed again, with room to spare. At 380 the player was
    // removed part-way down whenever the close started late — the card vanished before reaching the pill.
    const val SHEET_EXIT_HOLD_MS = 650

    /** How dim the page behind goes, and how quickly. */
    const val SHEET_DIM = 0.45f

    // Placeholders for the navigation transition: they change nothing that can be seen, and only keep the
    // transition alive — and so the page under the card drawn — for as long as the card takes.
    //
    // A scale of 0.9999, not a fade: a fade puts the screen in a layer of its own with an alpha, and on the
    // player — six glass panels — that is a re-render of all of them when the alpha reaches 1 and the layer
    // goes away, which showed as a flicker. And a placeholder whose two ends are equal is not animated at
    // all, so a transition with nothing in it ends at once and takes the page under the card with it.
    // The player itself, coming in, has none: the page under it holds the transition open.
    val sheetEnter: EnterTransition = EnterTransition.None
    val sheetUnderExit: ExitTransition = scaleOut(tween(SHEET_HOLD_MS), targetScale = 0.9999f)
    val sheetUnderEnter: EnterTransition = EnterTransition.None
    val sheetExit: ExitTransition = scaleOut(tween(SHEET_EXIT_HOLD_MS), targetScale = 0.9999f)

}
