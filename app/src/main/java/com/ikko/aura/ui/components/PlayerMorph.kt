package com.ikko.aura.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.spring

/**
 * The mini player that becomes the player, and back: one rounded frame, from the pill's own rectangle to the full screen. Measured frame by
 * frame on Dorian's mockup (60 fps, 720 x 826 px):
 *
 *  - opening: the pill takes the cover's colour where it is (2 frames), then grows, its foot staying in place, its top rising at full speed
 *    from the first frame (about 70 px a frame) and braking all the way (62, 54, 46 ... 7, 1): an easeOutQuad over 270 ms, with no bounce;
 *  - closing (a tap, Back): its top goes down faster and faster (12, 42, 58, 70, 80) and slows without stopping (78, 70, 60, 56) over about
 *    170 ms, and the frame lands: it drops about 5.4 % of the screen below the pill, a little narrower, and is back two frames later;
 *  - then the colour goes back to the pill's glass, in about 5 frames.
 */
object PlayerMorph {
    /** A rounded rectangle, in px of the window. */
    data class Frame(val left: Float, val top: Float, val right: Float, val bottom: Float, val radius: Float)

    /** How far the card is from the pill (0) to the full screen (1), from its top edge [edge] and the pill's [restEdge] (fractions of the screen). */
    fun progress(edge: Float, restEdge: Float): Float =
        if (restEdge <= 0f) 1f else (1f - edge / restEdge).coerceIn(0f, 1f)

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    /**
     * The frame at [p], each side and the corners mixed from [pill] to the screen; [landing] (0 at rest, about 1 at the landing's deepest)
     * moves it down by 5.4 % of the screen's height and narrows it by 1 % of its width on each side.
     */
    fun frame(p: Float, pill: Frame, screenWidth: Float, screenHeight: Float, screenRadius: Float, landing: Float = 0f): Frame {
        val drop = landing * LANDING_DROP * screenHeight
        val inset = landing * LANDING_NARROW * screenWidth
        return Frame(
            left = mix(pill.left, 0f, p) + inset,
            top = mix(pill.top, 0f, p) + drop,
            right = mix(pill.right, screenWidth, p) - inset,
            bottom = mix(pill.bottom, screenHeight, p) + drop,
            radius = mix(pill.radius, screenRadius, p),
        )
    }

    /** The opening's curve: an easeOutQuad, at full speed from its first frame. */
    val OpenEasing: Easing = CubicBezierEasing(0.25f, 0.46f, 0.45f, 0.94f)
    const val OPEN_MS = 270

    /** The cover's colour coming over the pill where it is, before the frame grows. */
    const val COLOR_MS = 33

    /** The closing's curve: slow off the line, fastest in the middle, still moving at its end (the landing takes that speed). */
    val CloseEasing: Easing = CubicBezierEasing(0.45f, 0.05f, 0.7f, 0.75f)
    const val CLOSE_MS = 170

    /** The colour going back to the pill's glass, once landed. */
    const val UNCOLOR_MS = 80

    /** How far down and how much narrower the landing takes the frame at its deepest, in screen heights and widths. */
    private const val LANDING_DROP = 0.054f
    private const val LANDING_NARROW = 0.01f

    /** The speed the landing starts with (landing units a second): it peaks near 1 in under two frames. */
    const val LANDING_VELOCITY = 100f

    /** The landing: an underdamped spring from 0 back to 0, started at [LANDING_VELOCITY]; down, back within a few frames, a trace of rebound. */
    fun landingSpec(): AnimationSpec<Float> = spring(dampingRatio = 0.6f, stiffness = 2500f, visibilityThreshold = 0.002f)

    private fun smoothstep(from: Float, to: Float, x: Float): Float {
        val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** How visible the player's own content is (its ground apart): it comes in over the last third of the opening, goes in the first fifth of the close. */
    fun reveal(p: Float, closing: Boolean): Float = if (closing) smoothstep(0.8f, 1f, p) else smoothstep(0.66f, 1f, p)
}
