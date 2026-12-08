package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private const val PRESS_DELAY_MS = 100L
private const val QUICK_TAP_HOLD_MS = 120L

/** Matches the mini-player pill's 16 dp corner radius so list row press highlights share the same language. */
internal val LIST_ROW_PRESS_RADIUS: Dp = 16.dp
internal const val LIST_ROW_PRESS_ALPHA: Float = 0.10f

// Matches WispJelly's expressive spring on the mini-player (dampingRatio = 0.50, response = 0.45s -> stiffness ≈ 195):
// rows sink smoothly into depth on press and rebound with the same liquid elastic overshoot on release.
private val PRESS_SPRING = spring<Float>(dampingRatio = 0.56f, stiffness = 280f, visibilityThreshold = 0.0005f)
private val TAP_DIP_TWEEN = tween<Float>(durationMillis = 85, easing = FastOutSlowInEasing)
private val RELEASE_SPRING = spring<Float>(dampingRatio = 0.50f, stiffness = 195f, visibilityThreshold = 0.0005f)
private val REDUCED_MOTION_TWEEN = tween<Float>(55)
private val GLOW_IN_TWEEN = tween<Float>(75, easing = FastOutSlowInEasing)
private val GLOW_OUT_TWEEN = tween<Float>(300, easing = FastOutSlowInEasing)
private const val JELLY_BACKDROP_FREEZE_MS = 450L

internal fun pressScaleTargetDown(pressedScale: Float, reduceMotion: Boolean): Float =
    if (reduceMotion) 0.985f else pressedScale

/** Matches Android/Compose clickable touchSlop so thumb roll during a clean tap never cancels the depth pulse. */
internal fun isPressTapCanceledByDrag(distancePx: Float, touchSlopPx: Float): Boolean =
    distancePx > touchSlopPx

/** Tight movement threshold while waiting for a stationary hold; suppresses premature dip as a scroll begins. */
internal fun isHoldDrifted(distancePx: Float, touchSlopPx: Float): Boolean =
    distancePx > touchSlopPx * 0.35f

/**
 * When a finger lifts cleanly after the initial press delay but before the scale has visibly dipped
 * (the common 45-100ms tap window), finish the dip down to [targetDown] before springing back to 1f.
 */
internal fun shouldFinishTapBounceOnRelease(
    liftedCleanly: Boolean,
    currentScale: Float,
    targetDown: Float,
): Boolean = liftedCleanly && currentScale > targetDown + (1f - targetDown) * 0.25f

/**
 * Briefly freezes [pillBackdrop] offscreen re-recording during non-scrolling press/tap bounce
 * animations so rapid track tapping does not force full-screen FBO capture + glass blur at 90Hz.
 * Immediately unfrozen on scroll drag so scrolling under the glass pill always blurs live.
 */
internal object PillBackdropFreeze {
    @Volatile var freezeUntilMs: Long = 0L

    fun freezeFor(durationMs: Long = 260L) {
        val until = android.os.SystemClock.uptimeMillis() + durationMs
        if (until > freezeUntilMs) freezeUntilMs = until
    }

    fun unfreeze() {
        freezeUntilMs = 0L
    }

    fun isFrozen(): Boolean = android.os.SystemClock.uptimeMillis() < freezeUntilMs
}

/**
 * Composites the static underlying page ([pillBackdrop]) from its cached offscreen GPU texture
 * while [GlassPlayerPill] (which floats *above* the page) animates its jelly bounce or track slide,
 * cutting per-frame RenderThread + Mali-G57 GPU work from ~13ms to ~4-5ms (locked 96Hz).
 */
internal object PillPageFreeze {
    private val _active = androidx.compose.runtime.mutableStateOf(false)
    val active: Boolean get() = _active.value
    @Volatile var lastFreezeAtMs: Long = 0L
        private set

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val release = Runnable { _active.value = false }

    fun freezeFor(durationMs: Long = 450L) {
        PillBackdropFreeze.freezeFor(durationMs)
        lastFreezeAtMs = android.os.SystemClock.uptimeMillis()
        handler.removeCallbacks(release)
        if (!_active.value) _active.value = true
        handler.postDelayed(release, durationMs)
    }

    fun unfreeze() {
        handler.removeCallbacks(release)
        if (_active.value) _active.value = false
        PillBackdropFreeze.unfreeze()
    }
}

/**
 * Lightweight GPU-only press feedback that cohabits with [clickable], [combinedClickable] and parent
 * scroll containers without consuming events or triggering recomposition during the spring.
 * Delays hold activation briefly so scrolls and edge back-swipes never cause accidental press dips,
 * while quick clean taps still receive a crisp depth pulse.
 */
fun Modifier.pressScale(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    highlightAlpha: Float = 0f,
    highlightRadius: Dp = LIST_ROW_PRESS_RADIUS,
    highlightOutset: Dp = 0.dp,
    highlightInsetY: Dp = 0.dp,
): Modifier = if (!enabled) {
    this
} else {
    this then PressScaleElement(
        pressedScale = pressedScale,
        enabled = enabled,
        highlightAlpha = highlightAlpha,
        highlightRadius = highlightRadius,
        highlightOutset = highlightOutset,
        highlightInsetY = highlightInsetY,
    )
}

internal data class PressScaleElement(
    val pressedScale: Float,
    val enabled: Boolean,
    val highlightAlpha: Float,
    val highlightRadius: Dp,
    val highlightOutset: Dp,
    val highlightInsetY: Dp,
) : ModifierNodeElement<PressScaleNode>() {
    override fun create(): PressScaleNode = PressScaleNode(
        pressedScale = pressedScale,
        enabled = enabled,
        highlightAlpha = highlightAlpha,
        highlightRadius = highlightRadius,
        highlightOutset = highlightOutset,
        highlightInsetY = highlightInsetY,
    )

    override fun update(node: PressScaleNode) {
        node.updateParams(
            pressedScale = pressedScale,
            enabled = enabled,
            highlightAlpha = highlightAlpha,
            highlightRadius = highlightRadius,
            highlightOutset = highlightOutset,
            highlightInsetY = highlightInsetY,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pressScale"
        properties["pressedScale"] = pressedScale
        properties["enabled"] = enabled
        properties["highlightAlpha"] = highlightAlpha
        properties["highlightRadius"] = highlightRadius
        properties["highlightOutset"] = highlightOutset
        properties["highlightInsetY"] = highlightInsetY
    }
}

internal class PressScaleNode(
    var pressedScale: Float,
    var enabled: Boolean,
    var highlightAlpha: Float,
    var highlightRadius: Dp,
    var highlightOutset: Dp,
    var highlightInsetY: Dp,
) : DelegatingNode(), LayoutModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {

    private var scaleAnim: Animatable<Float, *>? = null
    private var glowAnim: Animatable<Float, *>? = null
    private var animJob: Job? = null
    private var glowJob: Job? = null

    internal val currentScale: Float get() = scaleAnim?.value ?: 1f
    internal val hasAllocatedScaleAnimatable: Boolean get() = scaleAnim != null
    internal val hasAllocatedGlowAnimatable: Boolean get() = glowAnim != null

    fun updateParams(
        pressedScale: Float,
        enabled: Boolean,
        highlightAlpha: Float,
        highlightRadius: Dp,
        highlightOutset: Dp,
        highlightInsetY: Dp,
    ) {
        val wasEnabled = this.enabled
        this.pressedScale = pressedScale
        this.enabled = enabled
        this.highlightAlpha = highlightAlpha
        this.highlightRadius = highlightRadius
        this.highlightOutset = highlightOutset
        this.highlightInsetY = highlightInsetY
        if (wasEnabled && !enabled) {
            animatePressed(false)
        }
    }

    private fun ensureScaleAnim(): Animatable<Float, *> {
        scaleAnim?.let { return it }
        val created = Animatable(1f)
        scaleAnim = created
        if (isAttached) invalidatePlacement()
        return created
    }

    private fun ensureGlowAnim(): Animatable<Float, *>? {
        if (highlightAlpha <= 0f) return null
        glowAnim?.let { return it }
        val created = Animatable(0f)
        glowAnim = created
        if (isAttached) invalidateDraw()
        return created
    }

    private fun reduceMotion(): Boolean =
        if (isAttached) currentValueOf(LocalPageMotion)?.reduceMotion == true else false

    private fun animatePressed(down: Boolean) {
        if (!isAttached) return
        if (!down && scaleAnim == null && glowAnim == null) return
        val reduce = reduceMotion()
        val targetDown = pressScaleTargetDown(pressedScale, reduce)
        val pressSpec = if (reduce) REDUCED_MOTION_TWEEN else PRESS_SPRING
        val releaseSpec = if (reduce) REDUCED_MOTION_TWEEN else RELEASE_SPRING
        val scale = if (down) ensureScaleAnim() else scaleAnim
        if (scale != null) {
            animJob?.cancel()
            animJob = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                scale.animateTo(if (down) targetDown else 1f, if (down) pressSpec else releaseSpec)
            }
        }
        val glow = if (down) ensureGlowAnim() else glowAnim
        if (glow != null) {
            glowJob?.cancel()
            glowJob = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                glow.animateTo(
                    if (down) highlightAlpha else 0f,
                    if (down) GLOW_IN_TWEEN else GLOW_OUT_TWEEN,
                )
            }
        }
    }

    private fun runQuickTapBounce() {
        if (!isAttached) return
        val reduce = reduceMotion()
        val targetDown = pressScaleTargetDown(pressedScale, reduce)
        val dipSpec = if (reduce) REDUCED_MOTION_TWEEN else TAP_DIP_TWEEN
        val releaseSpec = if (reduce) REDUCED_MOTION_TWEEN else RELEASE_SPRING
        val scale = ensureScaleAnim()
        animJob?.cancel()
        animJob = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            scale.animateTo(targetDown, dipSpec)
            scale.animateTo(1f, releaseSpec)
        }
        val glow = ensureGlowAnim()
        if (glow != null) {
            val targetGlow = highlightAlpha
            glowJob?.cancel()
            glowJob = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                glow.animateTo(targetGlow, GLOW_IN_TWEEN)
                glow.animateTo(0f, GLOW_OUT_TWEEN)
            }
        }
    }

    @Suppress("unused")
    private val pointerInputNode = delegate(
        SuspendingPointerInputModifierNode {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!enabled || down.isConsumed) return@awaitEachGesture
                var dx = 0f
                var dy = 0f
                var canceled = false
                var liftedCleanly = false
                var drifted = false
                // Wait for a stationary hold (100ms, matching iOS delaysContentTouches / Android tapTimeout)
                // on Final pass so any scroll/swipe consumed by a parent LazyColumn/Pager/SwipeToQueue
                // cancels immediately with zero depth dip. Clean taps fire an instant bounce on release.
                withTimeoutOrNull(PRESS_DELAY_MS) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        // Ignore the same Press event we just received on Initial: clickable consumes
                        // Press on Main, which would otherwise cancel every tap on Final at t=0ms.
                        if (event.type == PointerEventType.Press && event.changes.size == 1) continue
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || event.changes.size > 1) {
                            canceled = true
                            break
                        }
                        if (!change.pressed) {
                            if (!isPressTapCanceledByDrag(hypot(dx, dy), slop)) liftedCleanly = true
                            else canceled = true
                            break
                        }
                        if (event.type == PointerEventType.Move && change.isConsumed) {
                            canceled = true
                            break
                        }
                        val d = change.positionChange()
                        dx += d.x
                        dy += d.y
                        val dist = hypot(dx, dy)
                        if (isPressTapCanceledByDrag(dist, slop)) {
                            canceled = true
                            break
                        }
                        if (isHoldDrifted(dist, slop)) {
                            drifted = true
                        }
                    }
                }
                if (canceled) {
                    PillBackdropFreeze.unfreeze()
                    return@awaitEachGesture
                }
                if (liftedCleanly) {
                    PillBackdropFreeze.freezeFor(JELLY_BACKDROP_FREEZE_MS)
                    runQuickTapBounce()
                    return@awaitEachGesture
                }
                if (drifted) {
                    // Finger moved slightly (between 35% and 100% of touchSlop): do NOT dip while moving,
                    // wait to see if it becomes a scroll (zero dip) or lifts cleanly inside touchSlop (tap bounce).
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        if (event.type == PointerEventType.Press && event.changes.size == 1) continue
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (event.changes.size > 1) break
                        if (!change.pressed) {
                            if (!isPressTapCanceledByDrag(hypot(dx, dy), slop)) {
                                PillBackdropFreeze.freezeFor(JELLY_BACKDROP_FREEZE_MS)
                                runQuickTapBounce()
                            }
                            break
                        }
                        if (event.type == PointerEventType.Move && change.isConsumed) {
                            PillBackdropFreeze.unfreeze()
                            break
                        }
                        val d = change.positionChange()
                        dx += d.x
                        dy += d.y
                        if (isPressTapCanceledByDrag(hypot(dx, dy), slop)) {
                            PillBackdropFreeze.unfreeze()
                            break
                        }
                    }
                    return@awaitEachGesture
                }

                // Stationary hold (>100ms, <35% touchSlop): genuine press-and-hold, dip smoothly.
                PillBackdropFreeze.freezeFor(JELLY_BACKDROP_FREEZE_MS)
                animatePressed(true)
                var liftedCleanlyAfterHold = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        if (event.type == PointerEventType.Press && event.changes.size == 1) continue
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (event.changes.size > 1) break
                        if (!change.pressed) {
                            liftedCleanlyAfterHold = true
                            break
                        }
                        if (event.type == PointerEventType.Move && change.isConsumed) {
                            PillBackdropFreeze.unfreeze()
                            break
                        }
                        val d = change.positionChange()
                        dx += d.x
                        dy += d.y
                        if (isPressTapCanceledByDrag(hypot(dx, dy), slop)) {
                            PillBackdropFreeze.unfreeze()
                            break
                        }
                    }
                } finally {
                    val targetDown = pressScaleTargetDown(pressedScale, reduceMotion())
                    if (shouldFinishTapBounceOnRelease(liftedCleanlyAfterHold, currentScale, targetDown)) {
                        PillBackdropFreeze.freezeFor(JELLY_BACKDROP_FREEZE_MS)
                        runQuickTapBounce()
                    } else {
                        PillBackdropFreeze.freezeFor(JELLY_BACKDROP_FREEZE_MS)
                        animatePressed(false)
                    }
                }
            }
        },
    )

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val anim = scaleAnim
            if (anim == null) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    val s = anim.value
                    scaleX = s
                    scaleY = s
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val g = glowAnim
        if (g != null && highlightAlpha > 0f) {
            val a = g.value
            if (a > 0.001f) {
                val s = scaleAnim?.value ?: 1f
                val radiusPx = highlightRadius.toPx()
                val outsetPx = highlightOutset.toPx()
                val insetYPx = highlightInsetY.toPx()
                val rectW = size.width + outsetPx * 2f
                val rectH = (size.height - insetYPx * 2f).coerceAtLeast(0f)
                withTransform({
                    if (s != 1f) {
                        scale(scaleX = s, scaleY = s, pivot = Offset(size.width * 0.5f, size.height * 0.5f))
                    }
                }) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = a),
                        topLeft = Offset(-outsetPx, insetYPx),
                        size = Size(rectW, rectH),
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                    )
                }
            }
        }
        drawContent()
    }

    override fun onDetach() {
        animJob?.cancel()
        animJob = null
        glowJob?.cancel()
        glowJob = null
        scaleAnim = null
        glowAnim = null
    }
}

private val SWIPE_QUEUE_THRESHOLD = 72.dp
private val SWIPE_QUEUE_MAX = 112.dp

/**
 * Horizontal right-swipe gesture on a track row to trigger "Lire ensuite" without cluttering the row at rest.
 * Automatically yields to horizontal page swipes when the enclosing pager is unlocked.
 */
@Composable
internal fun SwipeToQueueRow(
    onQueueNext: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val pageMotion = LocalPageMotion.current
    val swipeAllowed = onQueueNext != null && (pageMotion == null || !pageMotion.swipeEnabled || pageMotion.locked)
    if (!swipeAllowed) {
        Box(modifier = modifier.fillMaxWidth()) { content() }
        return
    }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val thresholdPx = with(density) { SWIPE_QUEUE_THRESHOLD.toPx() }
    val maxPx = with(density) { SWIPE_QUEUE_MAX.toPx() }
    val offsetPx = remember { Animatable(0f) }
    val swiping = remember { androidx.compose.runtime.mutableStateOf(false) }
    val iconPop = remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    val latestAction by rememberUpdatedState(onQueueNext)

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Only compose the queue icon when a horizontal swipe is actually active so Album/Playlist opening
        // does not compose/measure/layer 10-20 invisible icons on frame 1.
        if (swiping.value) {
            Icon(
                imageVector = CupertinoIcons.Queue,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .padding(start = 24.dp)
                    .size(22.dp)
                    .graphicsLayer {
                        val x = offsetPx.value
                        val p = (x / thresholdPx).coerceIn(0f, 1f)
                        alpha = p
                        val s = (0.78f + 0.22f * p) * iconPop.floatValue
                        scaleX = s
                        scaleY = s
                    },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(thresholdPx, maxPx) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dx = 0f
                        var dy = 0f
                        var horizontal: Boolean? = null
                        var armed = false
                        val lifted = drag(down.id) { change ->
                            val delta = change.positionChange()
                            dx += delta.x
                            dy += delta.y
                            if (horizontal == null && hypot(dx, dy) > slop) {
                                horizontal = abs(dx) > abs(dy) && dx > 0f
                                if (horizontal == true) swiping.value = true
                            }
                            if (horizontal == true) {
                                change.consume()
                                val raw = (dx - slop).coerceAtLeast(0f)
                                val mapped = if (raw <= thresholdPx) {
                                    raw
                                } else {
                                    val over = raw - thresholdPx
                                    val range = (maxPx - thresholdPx).coerceAtLeast(1f)
                                    thresholdPx + range * (1f - 1f / (1f + over / range))
                                }
                                val nowArmed = raw >= thresholdPx
                                if (nowArmed && !armed) {
                                    armed = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val popAnim = Animatable(1.14f)
                                        popAnim.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 600f)) {
                                            iconPop.floatValue = value
                                        }
                                    }
                                } else if (!nowArmed && armed) {
                                    armed = false
                                }
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    offsetPx.snapTo(mapped)
                                }
                            }
                        }
                        if (horizontal == true) {
                            if (lifted && armed) {
                                latestAction.invoke()
                            }
                            scope.launch {
                                offsetPx.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 500f, visibilityThreshold = 0.5f))
                                swiping.value = false
                                iconPop.floatValue = 1f
                            }
                        } else if (swiping.value) {
                            swiping.value = false
                        }
                    }
                }
                .graphicsLayer { translationX = offsetPx.value },
        ) {
            content()
        }
    }
}
