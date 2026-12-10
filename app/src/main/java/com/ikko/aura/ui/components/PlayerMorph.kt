package com.ikko.aura.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorizedAnimationSpec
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
    data class Frame(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val radius: Float,
        /** The two lower corners' radius: the screen's own once the card stands on the screen's foot. */
        val bottomRadius: Float = radius,
    ) {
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
        // The foot joins the screen's foot early (by FOOT_JOIN_P) and slows into it: on the straight line it closed the last pixels of a
        // ~25 px strip at the very end of the long arrival, and the strip of the page under it was seen to shut at once.
        val footP = footProgress(clampedP)
        val baseBottom = mix(pill.bottom, screenHeight, footP)
        // Generous rounded corners mid-flight (like the mockup), easing cleanly from pill.radius to screenRadius.
        val baseRadius = mix(pill.radius, screenRadius, clampedP)
        val flightRadius = max(pill.radius * 1.55f, screenRadius)
        val midArc = sin(clampedP * PI).toFloat().coerceIn(0f, 1f)
        val radius = baseRadius + midArc * (flightRadius - baseRadius).coerceAtLeast(0f)
        // On the foot, its corners are the screen's: no corner of the page left showing to fill at the end.
        val bottomRadius = mix(radius, screenRadius, footP)
        if (landing == 0f) {
            return Frame(baseLeft, baseTop, baseRight, baseBottom, radius, bottomRadius)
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
            bottomRadius = bottomRadius,
        )
    }

    /** Where in the opening the card's foot is on the screen's foot. */
    const val FOOT_JOIN_P = 0.4f

    /** How far the foot has gone to the screen's foot at [p]: an ease-out to [FOOT_JOIN_P], then there. */
    fun footProgress(p: Float): Float {
        val t = (p / FOOT_JOIN_P).coerceIn(0f, 1f)
        val r = 1f - t
        return 1f - r * r * r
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
     * The opening's rate, 1/s: the card goes up as 1 - e^(-rate·t), the curve measured on the reference recording (Apple Music, 12-09:
     * 49 % of the way at 50 ms, 68 % at 100, 90 % at 200, 98 % by 350, a time constant of 88 ms). Fast away, a long soft arrival.
     */
    const val OPEN_RATE = 11.36f

    /** Critically damped at [OPEN_RATE]: launched at [openLaunchVelocity], it runs that exponential exactly, and never past the top. */
    fun openSpringSpec(): AnimationSpec<Float> =
        spring(dampingRatio = 1.0f, stiffness = OPEN_RATE * OPEN_RATE, visibilityThreshold = 0.0015f)

    /** The launch (progress a second) that makes [openSpringSpec] the reference's exponential from [startP]. */
    fun openLaunchVelocity(startP: Float): Float = OPEN_RATE * (1f - startP.coerceIn(0f, 1f))

    /**
     * The close, as on the reference: let go, the card gathers speed and falls into the mini player still moving fast (about 170 ms),
     * where it lands. A critically damped spring at rate 13 aimed past the mini player ([closeTarget]), cut where it meets it.
     */
    fun closeSpringSpec(): AnimationSpec<Float> =
        // La carte avance en fraction de la hauteur de l'écran : fini à un demi-pixel près (0,5 y valait la moitié de l'écran, et
        // l'instant d'arrivée au mini lecteur ne tombait juste que par coïncidence).
        spring(dampingRatio = 1.0f, stiffness = 169f, visibilityThreshold = 0.0005f)

    /** The share of the close spring's way at which the card meets the mini player: 0.63 of it, about 165 ms from rest at rate 13. */
    const val CLOSE_REACH = 0.63f

    /** Where the close spring is aimed, past the mini player at [to], from [from]. */
    fun closeTarget(from: Float, to: Float): Float = from + (to - from) / CLOSE_REACH

    /** When the card, falling from [from] at [velocity] px/s on [spring] towards [closeTarget], meets the mini player at [to]. */
    fun closeReachNanos(spring: VectorizedAnimationSpec<AnimationVector1D>, from: Float, to: Float, velocity: Float): Long {
        if (from >= to) return 0L
        val a = AnimationVector1D(from)
        val b = AnimationVector1D(closeTarget(from, to))
        val v = AnimationVector1D(velocity.coerceAtLeast(0f))
        var hi = spring.getDurationNanos(a, b, v)
        var lo = 0L
        repeat(24) {
            val mid = (lo + hi) ushr 1
            if (spring.getValueFromNanos(mid, a, b, v).value >= to) hi = mid else lo = mid
        }
        return hi
    }

    /**
     * Exact press swell of WispJelly (CONTROL_LIFT_DP = 4 dp), faded smoothly to 1.0 over the first 30%
     * of the card's rise so the emerging album card and MorphTravellers align 0.0 px with the jellied pill.
     */
    fun jellyScale(press: Float, pillWidth: Float, pillHeight: Float, density: Float, p: Float): Float {
        if (press <= 0.001f || p >= 0.30f) return 1f
        val weight = 1f - (p / 0.30f).coerceIn(0f, 1f)
        // The mini player's own swell (capped across a wide control since c25c4d69): a copy of the old 4 dp on its height grew the card
        // twice as much as the pill, and its cover was seen off its place at the start of the opening.
        return 1f + press * weight * jellySwellDelta(pillWidth, pillHeight, density)
    }

    /** Scales [frame] around its own center by [s] (used to mirror WispJelly's press swell cleanly). */
    fun scaleFrame(frame: Frame, s: Float): Frame {
        if (kotlin.math.abs(s - 1f) < 0.0005f) return frame
        val cx = (frame.left + frame.right) * 0.5f
        val cy = (frame.top + frame.bottom) * 0.5f
        val hw = frame.width * 0.5f * s
        val hh = frame.height * 0.5f * s
        return Frame(cx - hw, cy - hh, cx + hw, cy + hh, frame.radius * s, frame.bottomRadius * s)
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
                    topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(frame.radius, frame.radius),
                    topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(frame.radius, frame.radius),
                    bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(frame.bottomRadius, frame.bottomRadius),
                    bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(frame.bottomRadius, frame.bottomRadius),
                ),
            )
    }

    /**
     * Traveller motion progress: strictly 1:1 with card/cover progress [p] over 0..1 so text follows
     * the exact same iOS spring curve as the expanding/collapsing cover (zero early clamp at 0.88 on open,
     * zero frozen lag at the start of close).
     */
    // 1:1 with the cover, to the end: the words and the buttons ride the very curve the cover does.
    const val TRAVEL_END_P = 1.0f
    fun travelProgress(p: Float): Float = p.coerceIn(0f, 1f)

    /**
     * Play & Next icons also follow [p] 1:1 with the cover and text so the whole mini-player content
     * moves as one cohesive physical unit on open and close.
     */
    fun iconTravelProgress(p: Float): Float = p.coerceIn(0f, 1f)

    /**
     * Where the copies give way to the player's own title, artist, play and next: in one frame, not a cross-fade. Two half-seen copies
     * a few pixels apart were the words seen merging; at 0.998 a copy riding 1:1 is under a pixel from its place, and swapping the two
     * there shows nothing.
     */
    const val HANDOVER_P = 0.998f

    private fun smoothstep(from: Float, to: Float, x: Float): Float {
        val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Visibility of the player's own controls/content (used for handover timing and tests). */
    fun reveal(p: Float, closing: Boolean): Float =
        if (closing) smoothstep(0.88f, 0.96f, p) else smoothstep(0.92f, 0.96f, p)

    /**
     * Visibility of the player's own controls that do not travel (progress bar, timestamps, ☆ / ⋯, shuffle / previous / repeat, the
     * bars below): 1:1 with the cover, as the travelling ones are, so they come in over the whole rise and settle with it.
     */
    fun chromeReveal(p: Float, @Suppress("UNUSED_PARAMETER") closing: Boolean): Float = p.coerceIn(0f, 1f)

    /**
     * Their rise and growth into place (0 below and smaller, 1 settled): on the cover's own curve, to the end, so they slide in and
     * slow down into place as play and the title do, rather than being settled at a third of the way and stopping short.
     */
    fun chromeMotion(p: Float): Float = p.coerceIn(0f, 1f)

    /** The artist's size in the full-screen player, in design px (the title is 60): read by the player and by the travelling artist. */
    const val PLAYER_ARTIST_SIZE = 46f

    /** How much higher the artist is drawn under the title in the full-screen player, design px (Apple Music's close setting). */
    const val NAMES_CLOSER = 14f

    /** The extra lift of an artist written in another script than Latin, Greek or Cyrillic ([artistNeedsLift]), design px. */
    const val ARTIST_SCRIPT_LIFT = 5f

    /**
     * Whether the artist's line is lifted a little more: written (in part) in another script than Latin, Greek or Cyrillic. Measured,
     * 多田葵 reaches the height of the Latin capitals but its weight sits low, and it read further from the title than the others.
     */
    fun artistNeedsLift(artist: String): Boolean = !closeSet(artist)

    private fun closeSet(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            when (Character.UnicodeScript.of(cp)) {
                Character.UnicodeScript.LATIN, Character.UnicodeScript.GREEK, Character.UnicodeScript.CYRILLIC,
                Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED -> Unit
                else -> return false
            }
            i += Character.charCount(cp)
        }
        return true
    }

    /** Where a control of the player is moved and how much it is scaled while the card grows: see [chromePlace]. */
    data class ChromePlace(val dx: Float, val dy: Float, val scale: Float)

    /**
     * How small a control that does not travel starts, against its size in the player: the title's own start (the mini player's 17 sp
     * against the player's ~22), so the controls grow as the title does and are never a miniature beside it.
     */
    const val CHROME_START_SCALE = 0.78f

    /**
     * A control that does not travel (its centre at [x], [y] in the full-screen player of [width] × [height]) carried by the card [card]
     * at progress [p]: kept in its place between the card's top and foot (so the controls rise with it, in their order), on its own side
     * (the card's edges, not its centre: the star and ⋯ do not slide sideways against the title), and grown as the title grows.
     */
    fun chromePlace(x: Float, y: Float, card: Frame, width: Float, height: Float, p: Float): ChromePlace {
        if (width <= 0f || height <= 0f) return ChromePlace(0f, 0f, 1f)
        val sy = ((card.bottom - card.top) / height).coerceIn(0f, 1f)
        val sx = ((card.right - card.left) / width).coerceIn(0f, 1f)
        val scale = CHROME_START_SCALE + (1f - CHROME_START_SCALE) * p.coerceIn(0f, 1f)
        return ChromePlace(card.left + x * sx - x, card.top + y * sy - y, scale)
    }

    /**
     * Visibility of the 4 travelling destination anchors (TITLE, ARTIST, PLAY, NEXT): swapped with the copies in one frame at
     * [HANDOVER_P], so the words are never seen twice.
     */
    fun handoverAlpha(p: Float, closing: Boolean): Float =
        if (p >= HANDOVER_P) 1f else 0f

    /** Visibility of the travelling copies: stays at 1.0 until HeroPanel is opaque underneath, then dissolves cleanly. */
    fun travellerAlpha(p: Float, closing: Boolean): Float =
        if (p >= HANDOVER_P) 0f else 1f

    /** Visibility of the mini player's small album thumbnail inside the morphing card (fades softly near pill size). */
    fun artAlpha(p: Float): Float = 1f - smoothstep(0.02f, 0.28f, p)

    /** Visibility of the full-bleed cover ground inside the morphing card (cleanly clears before pill height on close). */
    fun coverAlpha(p: Float): Float = smoothstep(0.22f, 0.62f, p)
}
