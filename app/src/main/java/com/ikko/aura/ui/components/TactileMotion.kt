package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private const val PRESS_DELAY_MS = 45L
private const val QUICK_TAP_HOLD_MS = 120L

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
 * Lightweight GPU-only press feedback that cohabits with [clickable], [combinedClickable] and parent
 * scroll containers without consuming events or triggering recomposition during the spring.
 * Delays hold activation briefly so scrolls and edge back-swipes never cause accidental press dips,
 * while quick clean taps still receive a crisp depth pulse.
 */
fun Modifier.pressScale(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    highlightAlpha: Float = 0f,
    highlightRadius: Dp = 18.dp,
    highlightOutset: Dp = 0.dp,
    highlightInsetY: Dp = 0.dp,
): Modifier = if (!enabled) this else composed {
    val reduceMotion = LocalPageMotion.current?.reduceMotion == true
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val glow = remember(highlightAlpha > 0f) { if (highlightAlpha > 0f) Animatable(0f) else null }
    val targetDown = if (reduceMotion) 0.985f else pressedScale
    val pressSpec = remember(reduceMotion) {
        if (reduceMotion) tween<Float>(90) else spring(dampingRatio = 0.82f, stiffness = 540f, visibilityThreshold = 0.001f)
    }
    val releaseSpec = remember(reduceMotion) {
        if (reduceMotion) tween<Float>(90) else spring(dampingRatio = 0.58f, stiffness = 360f, visibilityThreshold = 0.001f)
    }
    val radiusPx = with(LocalDensity.current) { highlightRadius.toPx() }
    val outsetPx = with(LocalDensity.current) { highlightOutset.toPx() }
    val insetYPx = with(LocalDensity.current) { highlightInsetY.toPx() }
    val animJob = remember { arrayOfNulls<Job>(1) }
    val glowJob = remember { arrayOfNulls<Job>(1) }
    fun animatePressed(down: Boolean) {
        animJob[0]?.cancel()
        animJob[0] = scope.launch {
            scale.animateTo(if (down) targetDown else 1f, if (down) pressSpec else releaseSpec)
        }
        if (glow != null) {
            glowJob[0]?.cancel()
            glowJob[0] = scope.launch {
                glow.animateTo(
                    if (down) highlightAlpha else 0f,
                    if (down) tween(60, easing = FastOutSlowInEasing) else tween(240, easing = FastOutSlowInEasing),
                )
            }
        }
    }
    this
        .pointerInput(Unit) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var dx = 0f
                var dy = 0f
                var movedOrMulti = false
                var liftedCleanly = false
                withTimeoutOrNull(PRESS_DELAY_MS) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || event.changes.size > 1) {
                            movedOrMulti = true
                            break
                        }
                        if (!change.pressed) {
                            liftedCleanly = true
                            break
                        }
                        val d = change.positionChange()
                        dx += d.x
                        dy += d.y
                        if (hypot(dx, dy) > slop * 0.45f) {
                            movedOrMulti = true
                            break
                        }
                    }
                }
                if (movedOrMulti) {
                    PillBackdropFreeze.unfreeze()
                    return@awaitEachGesture
                }
                if (liftedCleanly) {
                    PillBackdropFreeze.freezeFor(260L)
                    animJob[0]?.cancel()
                    animJob[0] = scope.launch {
                        scale.animateTo(targetDown, pressSpec)
                        scale.animateTo(1f, releaseSpec)
                    }
                    if (glow != null) {
                        glowJob[0]?.cancel()
                        glowJob[0] = scope.launch {
                            glow.animateTo(highlightAlpha, tween(60, easing = FastOutSlowInEasing))
                            glow.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
                        }
                    }
                    return@awaitEachGesture
                }

                PillBackdropFreeze.freezeFor(260L)
                animatePressed(true)
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed || event.changes.size > 1) break
                        val d = change.positionChange()
                        dx += d.x
                        dy += d.y
                        if (hypot(dx, dy) > slop) {
                            PillBackdropFreeze.unfreeze()
                            break
                        }
                    }
                } finally {
                    animatePressed(false)
                }
            }
        }
        .then(
            if (glow == null) {
                Modifier
            } else {
                Modifier.drawBehind {
                    val a = glow.value
                    if (a > 0.001f) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = a),
                            topLeft = androidx.compose.ui.geometry.Offset(-outsetPx, insetYPx),
                            size = androidx.compose.ui.geometry.Size(
                                size.width + outsetPx * 2f,
                                (size.height - insetYPx * 2f).coerceAtLeast(0f),
                            ),
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                        )
                    }
                }
            },
        )
        .graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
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
    val iconScale = remember { Animatable(1f) }
    val latestAction by rememberUpdatedState(onQueueNext)

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart,
    ) {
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
                    val s = (0.78f + 0.22f * p) * iconScale.value
                    scaleX = s
                    scaleY = s
                },
        )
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
                                        iconScale.snapTo(1.14f)
                                        iconScale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 600f))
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
                            }
                        }
                    }
                }
                .graphicsLayer { translationX = offsetPx.value },
        ) {
            content()
        }
    }
}
