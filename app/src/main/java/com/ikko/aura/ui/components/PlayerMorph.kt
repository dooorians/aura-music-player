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

    /** Initial velocity (bounce units/s) feeding [openBounceSpec] so the opening bounce peaks smoothly around ~0.85. */
    const val OPEN_BOUNCE_VELOCITY = 32f

    /** Fraction of [OPEN_MS] at which the opening bounce begins, carrying the card's upward momentum into cover & buttons. */
    const val OPEN_BOUNCE_START_FRACTION = 0.78f

    /** Soft underdamped spring from 0 back to 0: tactile elastic overshoot on player open (~360 ms). */
    fun openBounceSpec(): AnimationSpec<Float> =
        spring(dampingRatio = 0.50f, stiffness = 420f, visibilityThreshold = 0.005f)

    private val ZERO_VEC = androidx.compose.animation.core.AnimationVector1D(0f)
    private val OPEN_BOUNCE_KICK = androidx.compose.animation.core.AnimationVector1D(OPEN_BOUNCE_VELOCITY)

    /**
     * Evaluates the opening bounce spring at [elapsedNs] past bounce start, offset by [staggerNs]
     * so cover → title/actions → progress bar → transport buttons cascade organically.
     */
    fun openBounceAt(
        spec: androidx.compose.animation.core.VectorizedAnimationSpec<androidx.compose.animation.core.AnimationVector1D>,
        elapsedNs: Long,
        staggerNs: Long = 0L,
        durationNs: Long,
    ): Float {
        val t = elapsedNs - staggerNs
        if (t <= 0L || t >= durationNs) return 0f
        return spec.getValueFromNanos(t, ZERO_VEC, ZERO_VEC, OPEN_BOUNCE_KICK).value
    }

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
     * Traveller motion progress: linear in card progress [p] over 0..[TRAVEL_END_P] so shared elements
     * inherit OpenEasing / CloseEasing naturally without double-easing ahead of the card's top edge.
     */
    const val TRAVEL_END_P = 0.84f
    fun travelProgress(p: Float): Float = (p / TRAVEL_END_P).coerceIn(0f, 1f)

    private fun smoothstep(from: Float, to: Float, x: Float): Float {
        val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Visibility of the player's own controls/content (progress bar, secondary buttons, HeroPanel, TransportRow). */
    fun reveal(p: Float, closing: Boolean): Float =
        if (closing) smoothstep(0.74f, 0.94f, p) else smoothstep(0.74f, 0.96f, p)

    /** Visibility of the travelling copies of title, artist, play and next (lockstep handover once stationary at destination). */
    fun travellerAlpha(p: Float, closing: Boolean): Float =
        if (closing) 1f - smoothstep(0.76f, 0.92f, p) else 1f - smoothstep(0.76f, 0.92f, p)

    /** Visibility of the mini player's small album thumbnail inside the morphing card (fades softly near pill size). */
    fun artAlpha(p: Float): Float = 1f - smoothstep(0.02f, 0.28f, p)

    /** Visibility of the full-bleed cover ground inside the morphing card (cleanly clears before pill height on close). */
    fun coverAlpha(p: Float): Float = smoothstep(0.22f, 0.62f, p)
}
