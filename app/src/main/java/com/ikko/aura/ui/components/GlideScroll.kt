package com.ikko.aura.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.CancellationException

/**
 * The way a list moves, as on an iPhone: once let go it keeps the finger's speed and loses the same share of it every moment, so it slows down
 * for long and softly; quick flicks add up; and past its end it follows the finger less and less, then comes back.
 *
 * Every number of it is in [GlidePhysics]. The edge is every list's and row's already ([GlideEdges], given to the whole app by its theme); the glide is
 * asked for where a list is made: `LazyColumn(flingBehavior = rememberGlideFling())`, `verticalScroll(state, flingBehavior = rememberGlideFling())`.
 */
@Composable
fun rememberGlideFling(): FlingBehavior {
    val density = LocalDensity.current
    return remember(density) {
        with(density) {
            GlideFling(exponentialDecay(GlidePhysics.FRICTION / 4.2f, GlidePhysics.STOP_DP.dp.toPx()), GlidePhysics.MAX_DP.dp.toPx())
        }
    }
}

/** Gives every list and row of the app the edge that follows the finger and comes back, in the place of Android's stretch. */
object GlideEdges : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = GlideEdge()
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = System.identityHashCode(this)
}

internal object GlidePhysics {
    /** The share of its speed the glide loses, per second, as a rate: 0.2 % each millisecond. Lower glides longer. */
    const val FRICTION = 2.0f
    /** Below this speed (dp/s) the glide is over: under a pixel per frame, where it would only tremble and hold back the next tap. */
    const val STOP_DP = 26f
    const val MAX_DP = 9_000f

    /** How much of the finger's way the edge gives at first. Higher is looser. */
    const val GIVE = 0.55f
    /** How fast the edge comes back (the rate of a spring that does not swing). Higher is quicker. */
    const val BACK = 12f
    /** The furthest a glide goes past the edge, as a share of the list. */
    const val MAX_OVER = 0.16f

    const val FLICK_WITHIN_MS = 350L
    const val FLICK_KEEPS = 0.4f

    /** Where the edge is when the finger has pulled [pull] past it, in a list [size] long. */
    fun resisted(pull: Float, size: Float): Float {
        if (size <= 0f) return 0f
        val d = abs(pull)
        return sign(pull) * (1f - 1f / (d * GIVE / size + 1f)) * size
    }

    /** The other way round: how far a finger would have pulled for the edge to be at [shown]. */
    fun pullOf(shown: Float, size: Float): Float {
        if (size <= 0f) return 0f
        val d = abs(shown).coerceAtMost(size * 0.98f)
        return sign(shown) * (1f / (1f - d / size) - 1f) * size / GIVE
    }

    /** The speed a glide hits the edge with, held so that it goes past it by [MAX_OVER] at most (a spring from rest peaks at v / (rate * e)). */
    fun edgeSpeed(v: Float, size: Float): Float {
        val max = size * MAX_OVER * BACK * Math.E.toFloat()
        return v.coerceIn(-max, max)
    }

    /** The speed of a flick of speed [v], [sinceMs] after it cut short a glide that still went at [last]. */
    fun flick(v: Float, last: Float, sinceMs: Long, max: Float): Float {
        val more = sinceMs <= FLICK_WITHIN_MS && v * last > 0f && abs(v) > abs(last) * 0.25f
        return (if (more) v + last * FLICK_KEEPS else v).coerceIn(-max, max)
    }

    /** On its way back to 0, from [x0] at speed [v0]: a spring of rate [rate], just strong enough not to swing. */
    class Back(private val x0: Float, private val v0: Float, private val rate: Float = BACK) {
        private val c = v0 + rate * x0
        fun at(t: Float): Float = (x0 + c * t) * exp(-rate * t)
        fun speedAt(t: Float): Float = (v0 - rate * c * t) * exp(-rate * t)
    }

    // The pages side by side (Accueil and Bibliothèque), in pages and pages per second.

    /** How fast a page comes to rest (the rate of a spring that does not swing). Higher is quicker. */
    const val PAGE = 13f
    /** From this speed the page turns the way the finger went, however little it had moved. */
    const val PAGE_FLICK = 0.45f

    /** The page a finger letting go at [p], moving at [v], leaves on screen. */
    fun pageAfter(p: Float, v: Float, count: Int): Int = when {
        v > PAGE_FLICK -> ceil(p).toInt()
        v < -PAGE_FLICK -> floor(p).toInt()
        else -> p.roundToInt()
    }.coerceIn(0, count - 1)

    /**
     * The speed a page [away] from its place (signed) starts back with: no more than lets it land without going past, and when it was
     * thrown past an end, no more than carries it on by [PAGE_OVER].
     */
    fun pageSpeed(v: Float, away: Float): Float {
        val max = if (v * away < 0f) abs(away) * PAGE else PAGE_OVER * PAGE * Math.E.toFloat()
        return v.coerceIn(-max, max)
    }
    private const val PAGE_OVER = 0.05f
}

private class GlideFling(private val decay: DecayAnimationSpec<Float>, private val maxSpeed: Float) : FlingBehavior {
    /** The speed the last glide still had when a finger stopped it, and when. */
    private var cutSpeed = 0f
    private var cutAtMs = 0L

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val from = GlidePhysics.flick(initialVelocity, cutSpeed, SystemClock.uptimeMillis() - cutAtMs, maxSpeed)
        cutSpeed = 0f
        if (abs(from) < 1f) return initialVelocity
        // As if it had begun a frame ago: from a fresh start its first frame would not move, and the list stood still for one as the finger left.
        val glide = AnimationState(initialValue = 0f, initialVelocity = from, lastFrameTimeNanos = System.nanoTime() - ONE_FRAME_NS)
        var last = 0f
        var blocked = false
        try {
            glide.animateDecay(decay, sequentialAnimation = true) {
                val step = value - last
                last = value
                val taken = scrollBy(step)
                // The end of the list: what is left of the speed is the edge's.
                if (abs(step - taken) > 0.5f) {
                    blocked = true
                    cancelAnimation()
                }
            }
        } catch (e: CancellationException) {
            cutSpeed = glide.velocity
            cutAtMs = SystemClock.uptimeMillis()
            throw e
        }
        // Never more than came in: the caller counts what was used of it.
        return if (blocked) glide.velocity.let { if (abs(it) > abs(initialVelocity)) initialVelocity else it } else 0f
    }
}

/** One frame of the iKKO's screen, about. */
internal const val ONE_FRAME_NS = 10_000_000L

/** One list's edge. A list moves one way only: which one is learnt from its first movement. */
private class GlideEdge : OverscrollEffect {
    private var vertical by mutableStateOf(true)
    /** How far past its end the list is shown. Read where the layer is placed, so a pull composes and measures nothing. */
    private var shown by mutableFloatStateOf(0f)
    private var returning by mutableStateOf(false)
    private var run = 0
    private var measured = IntSize.Zero
    private val size: Float get() = (if (vertical) measured.height else measured.width).toFloat()

    private fun Offset.main() = if (vertical) y else x
    private fun Velocity.main() = if (vertical) y else x
    private fun offset(main: Float, from: Offset) = if (vertical) Offset(from.x, main) else Offset(main, from.y)
    private fun velocity(main: Float, from: Velocity) = if (vertical) Velocity(from.x, main) else Velocity(main, from.y)

    override val isInProgress: Boolean get() = shown != 0f || returning

    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
        if (shown == 0f && delta != Offset.Zero) vertical = abs(delta.y) >= abs(delta.x)
        // Only a finger pulls the edge; a glide that reaches it hands over its speed (below).
        if (source != NestedScrollSource.UserInput || size <= 0f) return performScroll(delta)
        if (returning) {
            run++
            returning = false
        }
        var rest = delta.main()
        if (shown != 0f && rest * shown < 0f) {
            // Back the other way: the edge first, then the list with what is left.
            val pull = GlidePhysics.pullOf(shown, size)
            val after = pull + rest
            if (after * pull > 0f) {
                shown = GlidePhysics.resisted(after, size)
                return delta
            }
            shown = 0f
            rest = after
        }
        val taken = performScroll(offset(rest, delta))
        val left = rest - taken.main()
        if (abs(left) > 0.5f) shown = GlidePhysics.resisted(GlidePhysics.pullOf(shown, size) + left, size)
        return offset(delta.main(), taken)
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        var speed = velocity.main()
        if (shown != 0f) {
            // The gesture ends for whoever else follows it (the pages, the header) now, not once the edge is back.
            performFling(velocity(0f, velocity))
            speed = comeBack(speed)
            if (speed == 0f) return
        }
        val used = performFling(velocity(speed, velocity))
        val left = speed - used.main()
        if (abs(left) > 1f && size > 0f) comeBack(GlidePhysics.edgeSpeed(left, size))
    }

    /** Brings the edge back from where it is; returns the speed left when it was thrown back into the list, 0 when it came to rest. */
    private suspend fun comeBack(speed: Float): Float {
        val mine = ++run
        val from = shown
        // Pulled further as it is let go: no further than a glide would go. Thrown back: all of its speed.
        val back = GlidePhysics.Back(from, if (speed * from < 0f) speed else GlidePhysics.edgeSpeed(speed, size))
        returning = true
        try {
            // As if it had begun a frame ago: the first frame moves already, where it would stand still for one at the edge.
            val start = withFrameNanos { it } - ONE_FRAME_NS
            shown = back.at(ONE_FRAME_NS / 1_000_000_000f)
            while (true) {
                val t = (withFrameNanos { it } - start) / 1_000_000_000f
                if (run != mine) return 0f
                val x = back.at(t)
                val v = back.speedAt(t)
                if (from != 0f && x * from < 0f) {
                    shown = 0f
                    return v
                }
                if (abs(x) < 0.5f && abs(v) < 30f) {
                    shown = 0f
                    return 0f
                }
                shown = x
            }
        } finally {
            if (run == mine) returning = false
        }
    }

    override val node: DelegatableNode = object : Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val placeable = measurable.measure(constraints)
            measured = IntSize(placeable.width, placeable.height)
            return layout(placeable.width, placeable.height) {
                placeable.placeWithLayer(0, 0) {
                    if (vertical) translationY = shown else translationX = shown
                }
            }
        }
    }
}
