package com.ikko.aura.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Every constant of the navigation motion in one place, so it can be tuned without hunting.
 * Lengths are in dp, times in seconds unless the name says milliseconds.
 */
object PageMotionSpec {
    // The pages' own motion is the lists': see [GlidePhysics].

    /** How close to its page, in pages, the settle runs before it is finished: well under a pixel. */
    const val PAGE_REST_THRESHOLD = 0.0002f

    // --- Tab capsule ---
    const val CAPSULE_HEIGHT_DP = 52f

    /** The touch zone is taller than the drawing, so a thumb does not have to be exact. */
    const val CAPSULE_TOUCH_HEIGHT_DP = 56f
    const val CAPSULE_GAP_TO_PLAYER_DP = 8f
    const val CAPSULE_SHOW_DAMPING = 0.5f
    const val CAPSULE_SHOW_STIFFNESS = 200f
    const val CAPSULE_HIDE_MS = 240
    const val CAPSULE_LEAVE_MS = 90
    val CapsuleHideEasing = CubicBezierEasing(0.36f, 0f, 0.66f, -0.25f)
    const val CAPSULE_RISE_DP = 42f
    const val CAPSULE_SCALE_FROM = 0.88f
    const val CAPSULE_STRETCH_X = 0.03f
    const val CAPSULE_STRETCH_Y = 0.05f
    const val CAPSULE_STRETCH_FULL_AT = 4f
    const val CAPSULE_INTERACTIVE_ABOVE = 0.05f
    const val CAPSULE_APPEARS_AT_PAGE = 0.9f
    const val SCROLL_DOWN_HIDES_DP = 6f
    const val SCROLL_UP_SHOWS_DP = 10f
    const val SHEEN_MS = 900

    // --- Mini player ---
    const val PLAYER_STRETCH_X = 0.012f
    const val PLAYER_STRETCH_Y = 0.010f
    const val PLAYER_STRETCH_FULL_AT_PAGES_S = 3f

    /** How far a page is scrolled before its top fade is complete: it grows with the scroll up to here. */
    const val FADE_TOP_RAMP_DP = 80f
}

/** The page position, shared with whatever should react to it. */
val LocalPageMotion = staticCompositionLocalOf<PageMotionState?> { null }

/**
 * The position of the top-level pages as a single number: 0 is the first, 1 the second, 2 the third,
 * fractions between while a finger drags or a spring settles, and a little past either end while the
 * pages overshoot.
 *
 * It is a plain float state read only inside graphics-layer and draw lambdas, so a moving page costs
 * no recomposition. [velocity] is in pages per second and falls to zero at rest.
 */
@Stable
class PageMotionState(val pageCount: Int, val reduceMotion: Boolean) {
    private val position: MutableFloatState = mutableFloatStateOf(0f)
    val p: Float get() = position.floatValue

    private val speed: MutableFloatState = mutableFloatStateOf(0f)
    val velocity: Float get() = speed.floatValue

    var widthPx: Float = 1f

    /**
     * Whether the pages are swiped between (and slide when switched) or only switched, at once, by a button. Set by the
     * navigation setting; read in the gesture and in [goTo].
     */
    var swipeEnabled by mutableStateOf(false)

    /** A page pushed on one of the pages (a library page): the pages do not answer a swipe until it is gone. */
    var locked by mutableStateOf(false)

    /** A row that keeps its own drags is being dragged: what it cannot use at its ends is not the pager's (see [keepsDragInRow]). */
    var rowKeepsDrag: Boolean = false

    var dragging by mutableStateOf(false)
        internal set

    val inTransit: Boolean get() = dragging || abs(p - p.roundToInt()) > 0.001f

    private var settleJob: Job? = null

    fun stop() {
        settleJob?.cancel()
        settleJob = null
    }

    /** Where the finger has taken the pages, without the resistance past the ends: what the drag adds up to. */
    private var fingerPosition = 0f

    /** The page a drag began on, to feel the turn when it ends on another. */
    private var dragFrom = 0

    /** Called when a swipe turns the page (the container gives it a vibration). */
    var onTurn: (() -> Unit)? = null

    fun dragBy(pages: Float) {
        val last = (pageCount - 1).toFloat()
        if (!dragging) {
            dragFrom = kotlin.math.round(p).toInt().coerceIn(0, pageCount - 1)
            // A new drag starts from where the pages are — which may be past an end, settling back.
            fingerPosition = when {
                p < 0f -> GlidePhysics.pullOf(p, 1f)
                p > last -> last + GlidePhysics.pullOf(p - last, 1f)
                else -> p
            }
        }
        stop()
        dragging = true
        fingerPosition += pages
        // Past an end the pages follow the finger less and less, as the lists do (the background is under them, not black).
        position.floatValue = when {
            fingerPosition < 0f -> GlidePhysics.resisted(fingerPosition, 1f)
            fingerPosition > last -> last + GlidePhysics.resisted(fingerPosition - last, 1f)
            else -> fingerPosition
        }
    }

    /** Lets go: a flick turns the page its way, a slow release settles on the nearest. [pagesPerSecond] is the drag's velocity in p. */
    fun release(scope: kotlinx.coroutines.CoroutineScope, pagesPerSecond: Float) {
        dragging = false
        val target = GlidePhysics.pageAfter(p, pagesPerSecond, pageCount)
        if (target != dragFrom) onTurn?.invoke()
        goTo(scope, target, pagesPerSecond)
    }

    /**
     * Moves to [page]. With the button navigation the switch is immediate and nothing slides; with the swipe navigation it
     * settles on a spring, whatever sent it there (a lifted finger, or the pages being put back).
     */
    fun goTo(scope: kotlinx.coroutines.CoroutineScope, page: Int, initialVelocity: Float = 0f) {
        stop()
        dragging = false
        // The same spring whatever sent the pages there (a lifted finger, or the Accueil / Bibliothèque button).
        settleJob = scope.launch {
            if (reduceMotion) {
                position.floatValue = page.toFloat()
                speed.floatValue = 0f
            } else {
                val away = p - page
                val back = GlidePhysics.Back(away, GlidePhysics.pageSpeed(initialVelocity, away), GlidePhysics.PAGE)
                // As if it had begun a frame ago: the pages never stand still for one between the finger and the glide.
                val start = withFrameNanos { it } - ONE_FRAME_NS
                var t = ONE_FRAME_NS / 1e9f
                while (true) {
                    val x = back.at(t)
                    if (abs(x) < PageMotionSpec.PAGE_REST_THRESHOLD && abs(back.speedAt(t)) < 0.02f) break
                    position.floatValue = page + x
                    t = (withFrameNanos { it } - start) / 1e9f
                }
                position.floatValue = page.toFloat()
            }
        }
    }

    internal fun setSpeed(v: Float) {
        speed.floatValue = v
    }
}

@Composable
fun rememberPageMotion(pageCount: Int): PageMotionState {
    val context = LocalContext.current
    val reduce = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val state = remember { PageMotionState(pageCount, reduce) }
    // A frame loop, alive only while the pages are moving, that turns position into velocity.
    // Keyed on `inTransit` rather than every float change of `p` so collectLatest does not cancel and
    // re-launch the coroutine on every single 96 Hz swipe frame.
    LaunchedEffect(state) {
        snapshotFlow { state.inTransit }.collectLatest { moving ->
            if (!moving) {
                state.setSpeed(0f)
                return@collectLatest
            }
            var last = state.p
            var lastNanos = 0L
            while (true) {
                val now = androidx.compose.runtime.withFrameNanos { it }
                val dt = if (lastNanos == 0L) 0f else ((now - lastNanos) / 1e9f).coerceIn(0.001f, 0.1f)
                lastNanos = now
                val instant = if (dt > 0f) (state.p - last) / dt else 0f
                last = state.p
                val smoothed = state.velocity * 0.6f + instant * 0.4f
                state.setSpeed(if (abs(smoothed) < 0.02f) 0f else smoothed)
                if (!state.inTransit && state.velocity == 0f && instant == 0f) break
            }
        }
    }
    return state
}

/**
 * The pages, side by side, sliding with the finger. No card, no scale, no dimming: each page is a
 * full-screen layer translated by its distance from [state]'s position, so the pages stay exactly
 * under the finger and can be pulled a little past either end and spring back.
 *
 * Horizontal drags reach it two ways: directly, where nothing scrolls, and as the scroll a row of
 * covers could not use once it reached its own edge — the hand-over a pager does, done by hand.
 *
 * The direct path is `scrollable`, not `draggable`: `draggable` is a plain gesture detector with no
 * say in orientation arbitration, so a vertical list wrapped inside it simply keeps every drag that
 * is not purely horizontal — including the ones meant for this pager — and `draggable` never gets a
 * look. `scrollable` carries the same orientation-locked touch-slop recognition the vertical lists
 * use, which is what lets the two coexist: whichever axis's slop a drag crosses first is the one
 * that wins, ancestor or descendant. A `draggable` here read as "the page is unresponsive" from
 * anywhere over a plain list — only a horizontal row like Home's carousels ever reached it.
 */
@Composable
fun PagedContainer(
    state: PageMotionState,
    modifier: Modifier = Modifier,
    pages: List<@Composable () -> Unit>,
) {
    val scope = rememberCoroutineScope()
    // A swipe that turns the page (Accueil, Bibliothèque) is felt as a step.
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(state, view) {
        state.onTurn = { view.haptic(Haptic.Segment) }
        onDispose { state.onTurn = null }
    }
    val connection = remember(state) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.x != 0f && state.inTransit) {
                    state.dragBy(-available.x / state.widthPx)
                    return Offset(available.x, 0f)
                }
                return Offset.Zero
            }

            // What a row of covers could not use at its edge becomes the pages' drag (swipe navigation only).
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (state.swipeEnabled && !state.locked && source == NestedScrollSource.UserInput && available.x != 0f && !state.rowKeepsDrag) {
                    state.dragBy(-available.x / state.widthPx)
                    return Offset(available.x, 0f)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (state.inTransit) {
                    state.release(scope, -available.x / state.widthPx)
                    return Velocity(available.x, 0f)
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (state.dragging) {
                    state.release(scope, -available.x / state.widthPx)
                    return Velocity(available.x, 0f)
                }
                return Velocity.Zero
            }
        }
    }
    val scrollableState = rememberScrollableState { delta ->
        // A zero delta is a child's drag passing by (a row of covers), not the pager's: it must not start a drag.
        if (state.rowKeepsDrag) return@rememberScrollableState 0f
        if (delta != 0f) state.dragBy(-delta / state.widthPx)
        delta
    }
    // A no-op: `connection.onPreFling` below already turns a release's velocity into a settle, and it
    // sees this scrollable's own fling too, since `.nestedScroll(connection)` wraps it on this same
    // Box. A real `performFling` here raced `onPreFling` for the same velocity and lost — `onPreFling`
    // runs first and hands this one nothing, which is what made every swipe need to cross most of the
    // screen: no flick ever got to push `release()` past where the finger let go.
    val flingBehavior = remember {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float = 0f
        }
    }
    // `scrollable`'s own in-progress flag covers the drag and, since [flingBehavior] above hands the
    // fling to our spring and returns at once, stays true for almost exactly the finger-down span —
    // the same span `dragging` tracked under the old `draggable`.
    LaunchedEffect(scrollableState) {
        snapshotFlow { scrollableState.isScrollInProgress }.collectLatest { inProgress ->
            if (inProgress) {
                // Only halts a settle; `dragging` is set by dragBy once the pager really moves. Setting it here
                // made `inTransit` true while a row of covers was still taking the drag, and onPreScroll stole it.
                state.stop()
            }
        }
    }

    val hero = LocalHero.current
    // Back from an album or an artist, only the page in sight is built with the trip; the one beside it once that is over, or as soon as a
    // finger goes for it.
    val firstShown = remember { state.p.roundToInt() }
    val returned by rememberBuiltAfterReturn(afterMs = 80)
    val allBuilt by remember { androidx.compose.runtime.derivedStateOf { returned || state.inTransit || state.p.roundToInt() != firstShown } }
    // Once built a page stays, whatever the pages do next.
    val everBuilt = remember { booleanArrayOf(false) }
    if (allBuilt) everBuilt[0] = true
    androidx.compose.runtime.CompositionLocalProvider(LocalPageMotion provides state) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onSizeChanged { state.widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .nestedScroll(connection)
                // Off with the button navigation: the pages are only switched with the button (see goTo).
                .scrollable(
                    state = scrollableState,
                    orientation = Orientation.Horizontal,
                    flingBehavior = flingBehavior,
                    enabled = state.swipeEnabled && !state.locked,
                ),
        ) {
            pages.forEachIndexed { index, content ->
                // The page out of sight beside this one is not drawn, at rest as during a trip: it is off the screen and clipped, so nothing of it
                // shows, but drawn it stayed in the tree the render thread walks at every frame of the aurora (~23 a second), for nothing. Left
                // out, that walk went from 3.2 to under 1.5 ms a frame on the iKKO (render thread 212 to 173 ms a second on Accueil at rest). It
                // comes back the moment the pages move (its layers keep their recordings), and a swipe was measured as smooth as before.
                val drawn = remember(state) {
                    androidx.compose.runtime.derivedStateOf { abs(index - state.p) < 0.999f }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = (index - state.p) * state.widthPx
                            clip = true
                        }
                        .drawWithContent { if (drawn.value) drawContent() },
                ) { if (everBuilt[0] || index == firstShown) content() }
            }
        }
    }
}

/** The soft diagonal light that crosses a glass surface while things move: 105 degrees, white at 20% in the middle. */
fun Modifier.sheen(position: () -> Float, strength: () -> Float): Modifier = drawWithCache {
    // The band of light made once per size, around the origin; a frame of the slide moves it to its place with translate
    // and takes its strength as the brush's alpha. The same light, without a new brush and shader on each frame of a
    // change of tab.
    val angle = Math.toRadians(105.0)
    val dir = Offset(sin(angle).toFloat(), -cos(angle).toFloat())
    val half = size.width * 0.24f
    val band = Brush.linearGradient(
        0f to Color.Transparent,
        0.5f to Color.White.copy(alpha = 0.20f),
        1f to Color.Transparent,
        start = -dir * half,
        end = dir * half,
    )
    onDrawWithContent {
        drawContent()
        val s = strength()
        if (s <= 0.001f) return@onDrawWithContent
        val cx = size.width * position()
        val cy = size.height / 2f
        translate(cx, cy) {
            drawRect(band, topLeft = Offset(-cx, -cy), size = size, alpha = s)
        }
    }
}

/** Runs an [Animatable] to [target] the capsule's way in (a bouncy spring) or out (a wind-up, then away). */
suspend fun Animatable<Float, androidx.compose.animation.core.AnimationVector1D>.capsuleTo(show: Boolean, windUp: Boolean = true) {
    if (show) {
        animateTo(1f, spring(PageMotionSpec.CAPSULE_SHOW_DAMPING, PageMotionSpec.CAPSULE_SHOW_STIFFNESS, PageMotionSpec.PAGE_REST_THRESHOLD))
    } else if (!windUp) {
        // Leaving the library: a plain, quick sink — no wind-up, so nothing rises while the page is leaving.
        animateTo(0f, tween(PageMotionSpec.CAPSULE_LEAVE_MS, easing = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)))
    } else {
        animateTo(0f, tween(PageMotionSpec.CAPSULE_HIDE_MS, easing = PageMotionSpec.CapsuleHideEasing))
    }
}

/**
 * For a row of cards or covers that must not hand a drag over to the pager at its ends. Where the row itself cannot
 * scroll any further it does not claim the drag, so it would fall to the pager: this claims it instead (a horizontal
 * drag nobody took) and feeds it to [effect], the row's own overscroll effect, which stretches. Pass the same
 * [effect] to the row.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.keepsDragInRow(
    effect: androidx.compose.foundation.OverscrollEffect?,
    maxDragY: Float = Float.POSITIVE_INFINITY,
): Modifier {
    val state = LocalPageMotion.current ?: return this
    val scope = rememberCoroutineScope()
    val connection = remember(state) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.x != 0f) state.rowKeepsDrag = true
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity = Velocity.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                // The row's fling is over: nothing of it is left to turn into a page change.
                state.rowKeepsDrag = false
                return Velocity.Zero
            }
        }
    }
    // A gesture that starts in the row (within maxDragY) is the row's, from the first touch to the last: the pages never
    // see it, whether the row can still scroll or is at its end. Touches below maxDragY (e.g. on text labels under covers)
    // are consumed in the Initial pass so the row cannot scroll from them, and handed to the page switcher instead.
    val guard = Modifier.pointerInput(state, maxDragY) {
        var generation = 0
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val pressedChange = event.changes.firstOrNull { it.pressed }
                if (pressedChange != null) {
                    if (pressedChange.position.y <= maxDragY) {
                        generation++
                        state.rowKeepsDrag = true
                    }
                } else if (state.rowKeepsDrag) {
                    val mine = generation
                    scope.launch {
                        kotlinx.coroutines.delay(RELEASE_GRACE_MS)
                        if (mine == generation) state.rowKeepsDrag = false
                    }
                }
            }
        }
    }
    return nestedScroll(connection).then(guard).pointerInput(effect, state, maxDragY) {
        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial,
            )
            if (down.position.y > maxDragY) {
                state.rowKeepsDrag = false
                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                tracker.addPointerInputChange(down)
                down.consume()
                var total = Offset.Zero
                var claimed = false
                while (true) {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    tracker.addPointerInputChange(change)
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    val d = change.positionChange()
                    change.consume()
                    total += d
                    if (state.swipeEnabled && !state.locked) {
                        if (!claimed && abs(total.x) > viewConfiguration.touchSlop && abs(total.x) > abs(total.y)) {
                            claimed = true
                            state.stop()
                        }
                        if (claimed && d.x != 0f) {
                            state.dragBy(-d.x / state.widthPx)
                        }
                    }
                }
                if (claimed && state.swipeEnabled && !state.locked) {
                    val vx = tracker.calculateVelocity().x
                    state.release(scope, -vx / state.widthPx)
                }
                return@awaitEachGesture
            }

            var total = Offset.Zero
            var claimed = false
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                if (change.isConsumed) continue
                val d = change.positionChange()
                total += d
                if (!claimed && abs(total.x) > viewConfiguration.touchSlop && abs(total.x) > abs(total.y)) claimed = true
                if (claimed) {
                    change.consume()
                    effect?.applyToScroll(Offset(d.x, 0f), NestedScrollSource.UserInput) { Offset.Zero }
                }
            }
            if (claimed) scope.launch { effect?.applyToFling(Velocity.Zero) { Velocity.Zero } }
        }
    }
}

/** How long a row keeps a gesture after the finger is up, when its fling does not end it sooner. */
private const val RELEASE_GRACE_MS = 1200L
