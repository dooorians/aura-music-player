package com.ikko.aura.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.spring
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The mini player morphing into the full-screen player and landing back into it.
 *
 * Designed from Dorian's mockup (`wisp-lecteur-ouverture-fermeture.mp4`) and adapted cleanly to
 * the Mind One Pro (96 Hz, 1080x1240, 10 dp bottom gap under the floating pill):
 *
 *  - Opening: the pill's glass dissolves cleanly into the album's rich color (45 ms, zero alpha dip),
 *    then expands seamlessly in one continuous frame loop over 330 ms on a brisk-start / silky-settle
 *    curve. The cover grows anchored to the card's top edge so artwork is never sliced in half.
 *  - Closing: descends smoothly in 230 ms on an accelerating-then-gliding curve, lands with a soft
 *    elastic squash-and-bounce that stays strictly inside the screen bounds (never clipping the pill
 *    or artist text below the bottom edge), and dissolves back into the live glass pill as it settles.
 */
object PlayerMorph {
    /** A rounded rectangle, in px of the window. */
    data class Frame(val left: Float, val top: Float, val right: Float, val bottom: Float, val radius: Float) {
        val width: Float get() = (right - left).coerceAtLeast(1f)
        val height: Float get() = (bottom - top).coerceAtLeast(1f)
    }

    /** How far the card is from the pill (0) to the full screen (1), from its top edge [edge] and the pill's [restEdge]. */
    fun progress(edge: Float, restEdge: Float): Float =
        if (restEdge <= 0f) 1f else (1f - edge / restEdge).coerceIn(0f, 1f)

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    /**
     * Maximum safe vertical drop (in px) during the closing landing bounce so the pill and its text
     * never clip below the bottom edge of the screen.
     */
    fun safeLandingDropPx(pillBottom: Float, screenHeight: Float): Float {
        val desired = LANDING_DROP_FRACTION * screenHeight
        val room = (screenHeight - pillBottom).coerceAtLeast(0f)
        return if (room > 1f) min(desired, room * 0.85f) else min(desired, screenHeight * 0.008f)
    }

    /** Shared horizontal squash factor during the closing landing bounce (applied identically to card, travellers, and glass pill). */
    fun landingScaleX(landing: Float): Float = 1f - (landing * LANDING_SCALE_X).coerceIn(-0.06f, 0.06f)

    /** Shared vertical squash factor during the closing landing bounce (applied identically to card, travellers, and glass pill). */
    fun landingScaleY(landing: Float): Float = 1f - (landing * LANDING_SCALE_Y).coerceIn(-0.05f, 0.05f)

    /**
     * The card's rounded frame at [p] (0 = pill, 1 = full screen), with generous rounded corners in flight
     * and a bounded elastic landing squash/drop when [landing] != 0.
     */
    fun frame(p: Float, pill: Frame, screenWidth: Float, screenHeight: Float, screenRadius: Float, landing: Float = 0f): Frame {
        val clampedP = p.coerceIn(0f, 1f)
        val baseLeft = mix(pill.left, 0f, clampedP)
        val baseTop = mix(pill.top, 0f, clampedP)
        val baseRight = mix(pill.right, screenWidth, clampedP)
        val baseBottom = mix(pill.bottom, screenHeight, clampedP)
        // Generous rounded corners mid-flight (like the mockup), easing cleanly from pill.radius to screenRadius.
        val baseRadius = mix(pill.radius, screenRadius, clampedP)
        val flightRadius = max(pill.radius * 1.55f, screenRadius)
        val midArc = sin(clampedP * PI).toFloat().coerceIn(0f, 1f)
        val radius = baseRadius + midArc * (flightRadius - baseRadius).coerceAtLeast(0f)
        if (landing == 0f) {
            return Frame(baseLeft, baseTop, baseRight, baseBottom, radius)
        }
        val drop = landing * safeLandingDropPx(pill.bottom, screenHeight)
        val sx = landingScaleX(landing)
        val sy = landingScaleY(landing)
        val cx = (baseLeft + baseRight) * 0.5f
        val cy = (baseTop + baseBottom) * 0.5f + drop
        val hw = (baseRight - baseLeft) * 0.5f * sx
        val hh = (baseBottom - baseTop) * 0.5f * sy
        val bottom = (cy + hh).coerceAtMost(screenHeight)
        val top = bottom - hh * 2f
        return Frame(
            left = cx - hw,
            top = top,
            right = cx + hw,
            bottom = bottom,
            radius = radius,
        )
    }

    /** Brisk launch, silky deceleration into full screen without overshoot. */
    val OpenEasing: Easing = CubicBezierEasing(0.18f, 0.90f, 0.24f, 1.0f)
    const val OPEN_MS = 330

    /** Smooth glass-to-album-color takeover at the pill before the card expands. */
    const val COLOR_MS = 45

    /** Smooth accelerating descent that carries natural momentum into the landing spring. */
    val CloseEasing: Easing = CubicBezierEasing(0.32f, 0.05f, 0.58f, 1.0f)
    const val CLOSE_MS = 230
    const val CLOSE_FAST_MS = 165

    /**
     * Modulates close duration smoothly from [CLOSE_MS] (gentle swipe / back press) down to [CLOSE_FAST_MS]
     * on a fast downward flick ([downwardVelocity] in screen-heights/sec), scaled by [remainingFraction].
     */
    fun closeDurationMs(remainingFraction: Float, downwardVelocity: Float): Int {
        val boost = (downwardVelocity / 4.5f).coerceIn(0f, 1f)
        val base = CLOSE_MS - (CLOSE_MS - CLOSE_FAST_MS) * boost
        return (base * remainingFraction.coerceIn(0f, 1f)).toInt().coerceAtLeast(60)
    }

    /** Smooth album-color-to-glass return starting immediately at landing impact so glass blooms during the bounce. */
    const val UNCOLOR_MS = 110

    /** Subtle landing drop as a fraction of screen height (~24 px on 1240 px, clamped to available bottom gap). */
    private const val LANDING_DROP_FRACTION = 0.022f
    private const val LANDING_SCALE_X = 0.030f
    private const val LANDING_SCALE_Y = 0.025f

    /** Initial velocity (landing units/s) feeding [landingSpec] so the bounce peaks around ~0.82 smoothly. */
    const val LANDING_VELOCITY = 42f

    /** Soft underdamped spring from 0 back to 0: tactile elastic dip and clean recovery in ~220 ms. */
    fun landingSpec(): AnimationSpec<Float> = spring(dampingRatio = 0.54f, stiffness = 760f, visibilityThreshold = 0.008f)

    /**
     * Silky iOS `.smooth` opening spring (`response ≈ 0.43s, dampingFraction = 0.92`):
     * zero bounce / zero overshoot, brisk launch and long velvety deceleration into full screen
     * (never stops abruptly, and naturally inherits finger velocity on swipe-up).
     */
    fun openSpringSpec(): AnimationSpec<Float> =
        spring(dampingRatio = 0.92f, stiffness = 210f, visibilityThreshold = 0.002f)

    /**
     * Exact press swell of WispJelly (CONTROL_LIFT_DP = 4 dp), faded smoothly to 1.0 over the first 30%
     * of the card's rise so the emerging album card and MorphTravellers align 0.0 px with the jellied pill.
     */
    fun jellyScale(press: Float, pillHeight: Float, density: Float, p: Float): Float {
        if (press <= 0.001f || p >= 0.30f) return 1f
        val weight = 1f - (p / 0.30f).coerceIn(0f, 1f)
        return 1f + (press * weight * (4f * density)) / pillHeight.coerceAtLeast(1f)
    }

    /** Scales [frame] around its own center by [s] (used to mirror WispJelly's press swell cleanly). */
    fun scaleFrame(frame: Frame, s: Float): Frame {
        if (kotlin.math.abs(s - 1f) < 0.0005f) return frame
        val cx = (frame.left + frame.right) * 0.5f
        val cy = (frame.top + frame.bottom) * 0.5f
        val hw = frame.width * 0.5f * s
        val hh = frame.height * 0.5f * s
        return Frame(cx - hw, cy - hh, cx + hw, cy + hh, frame.radius * s)
    }

    /** Hardware-accelerated round-rect clip shape (Outline.Rounded uses RenderNode.setOutline directly, avoiding slow Path clip). */
    class RoundedFrameShape(private val frame: Frame) : androidx.compose.ui.graphics.Shape {
        override fun createOutline(
            size: androidx.compose.ui.geometry.Size,
            layoutDirection: androidx.compose.ui.unit.LayoutDirection,
            density: androidx.compose.ui.unit.Density,
        ): androidx.compose.ui.graphics.Outline =
            androidx.compose.ui.graphics.Outline.Rounded(
                androidx.compose.ui.geometry.RoundRect(
                    frame.left,
                    frame.top,
                    frame.right,
                    frame.bottom,
                    androidx.compose.ui.geometry.CornerRadius(frame.radius, frame.radius),
                ),
            )
    }

    /**
     * Traveller motion progress: strictly linear in card progress [p] over 0..[TRAVEL_END_P] (0.88) so shared
     * elements inherit the iOS spring's deceleration 1:1 with the rising card (no double-easing ahead of the card)
     * and are 100% arrived before [reveal] begins at 0.88.
     */
    const val TRAVEL_END_P = 0.88f
    fun travelProgress(p: Float): Float = (p / TRAVEL_END_P).coerceIn(0f, 1f)

    /**
     * Calmer S-curve (zero velocity at launch and arrival) for Play & Next icons, which travel a short
     * horizontal distance and scale ~2x: prevents them from shooting across abruptly ahead of the card's settle.
     */
    fun iconTravelProgress(p: Float): Float = smoothstep(0f, 0.90f, p)

    private fun smoothstep(from: Float, to: Float, x: Float): Float {
        val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Visibility of the player's own controls/content (used for handover timing and tests). */
    fun reveal(p: Float, closing: Boolean): Float =
        if (closing) smoothstep(0.84f, 0.94f, p) else smoothstep(0.88f, 0.94f, p)

    /**
     * Gradual, organic visibility of the non-travelling player UI (progress bar, timestamps, ⋮ / ☆,
     * Shuffle / Prev / Repeat) so the whole interface blooms smoothly as the card rises instead of
     * popping in abruptly at the end.
     */
    fun chromeReveal(p: Float, closing: Boolean): Float =
        if (closing) smoothstep(0.55f, 0.92f, p) else smoothstep(0.45f, 0.92f, p)

    /** Smooth spatial motion curve (0 = below/compact, 1 = settled) for non-travelling player controls. */
    fun chromeMotion(p: Float): Float = smoothstep(0.32f, 0.96f, p)

    /** Visibility of the 4 travelling destination anchors (TITLE, ARTIST, PLAY, NEXT): strictly 0 before travel starts/ends. */
    fun handoverAlpha(p: Float, closing: Boolean): Float =
        if (closing) smoothstep(0.88f, 0.94f, p) else smoothstep(0.88f, 0.93f, p)

    /** Visibility of the travelling copies: stays at 1.0 until HeroPanel is opaque underneath, then dissolves cleanly. */
    fun travellerAlpha(p: Float, closing: Boolean): Float =
        if (closing) 1f - smoothstep(0.91f, 0.96f, p) else 1f - smoothstep(0.92f, 0.95f, p)

    /** Visibility of the mini player's small album thumbnail inside the morphing card (fades softly near pill size). */
    fun artAlpha(p: Float): Float = 1f - smoothstep(0.02f, 0.28f, p)

    /** Visibility of the full-bleed cover ground inside the morphing card (cleanly clears before pill height on close). */
    fun coverAlpha(p: Float): Float = smoothstep(0.22f, 0.62f, p)
}
