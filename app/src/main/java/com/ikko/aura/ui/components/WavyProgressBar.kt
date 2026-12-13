package com.ikko.aura.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.theme.LocalAuraBatterySaver
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

private val IDLE_HEIGHT = 7.dp
private val MIXING_HEIGHT = 9.dp
private val ACTIVE_HEIGHT = 12.dp

/**
 * BitChord-style capsule scrubber: a thin rounded track that thickens under the finger.
 * It has no separate thumb and does not run an animation loop while normal playback continues;
 * only while an Automix transition is actively blending ([isMixing]) does it light up with a
 * luminous flowing shimmer and ambient glow.
 */
@Composable
fun WavyProgressBar(
    positionMs: () -> Long,
    durationMs: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    edgeInset: Dp = 0.dp,
    /** Where the Automix will blend this track into the next one (fractions of the track), or null when it is not known. */
    transitionWindow: () -> com.ikko.aura.player.smart.TransitionWindow? = { null },
    /** True while an active Automix transition is blending the outgoing and incoming tracks. */
    isMixing: Boolean = false,
) {
    val accent = rememberPlayerInk()
    val batterySaver = LocalAuraBatterySaver.current
    // The first touch on the bar is felt as taking it, its two ends as a small step, and letting go as the end of the gesture.
    val haptics = rememberHaptics()
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val safeDuration = durationMs().coerceAtLeast(1L)
    val displayedSec by remember(safeDuration) {
        derivedStateOf {
            val frac = dragFraction ?: (positionMs().toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
            ((frac * safeDuration).toLong() / 1000L)
        }
    }
    val totalSec = safeDuration / 1000L
    // Kept as a State and read in the layout phase below: a spring frame resizes the bar without recomposing it.
    val height = animateDpAsState(
        targetValue = when {
            dragging -> ACTIVE_HEIGHT
            isMixing -> MIXING_HEIGHT
            else -> IDLE_HEIGHT
        },
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 460f,
        ),
        label = "progress-height",
    )
    val scrubEmphasis = animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "progress-scrub-emphasis",
    )
    val mixEnvelope = animateFloatAsState(
        targetValue = if (isMixing) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isMixing) 460 else 640,
            easing = FastOutSlowInEasing,
        ),
        label = "automix-bar-envelope",
    )
    // Driven only while Automix is actively blending (plus the 660 ms fade-out tail); zero frame callbacks when idle.
    val mixPhase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isMixing, batterySaver) {
        if (batterySaver) return@LaunchedEffect
        if (!isMixing && mixEnvelope.value <= 0.001f) return@LaunchedEffect
        var lastNanos = 0L
        val coastUntil = if (isMixing) Long.MAX_VALUE else android.os.SystemClock.uptimeMillis() + 660L
        while (isMixing || android.os.SystemClock.uptimeMillis() < coastUntil) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    mixPhase.floatValue = (mixPhase.floatValue + dt / 2.1f) % 1f
                }
                lastNanos = frameNanos
            }
        }
    }
    val capsulePath = remember { Path() }

    Column(
        modifier = modifier
            .fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(ACTIVE_HEIGHT + 22.dp)
                .systemGestureExclusion()
                .pointerInput(safeDuration, edgeInset) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        dragging = true
                        fun fractionAt(x: Float): Float {
                            val start = edgeInset.toPx()
                            val width = (size.width - 2f * start).coerceAtLeast(1f)
                            return ((x - start) / width).coerceIn(0f, 1f)
                        }
                        var current = fractionAt(down.position.x)
                        var atEdge = current <= 0.001f || current >= 0.999f
                        dragFraction = current
                        haptics.perform(Haptic.SeekStart)

                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!pointer.pressed) {
                                pointer.consume()
                                break
                            }
                            if (pointer.positionChanged()) {
                                current = fractionAt(pointer.position.x)
                                dragFraction = current
                                val nowAtEdge = current <= 0.001f || current >= 0.999f
                                if (nowAtEdge && !atEdge) {
                                    haptics.perform(Haptic.Tick)
                                }
                                atEdge = nowAtEdge
                                pointer.consume()
                            }
                        }
                        haptics.perform(Haptic.SeekEnd)
                        onSeek((current * safeDuration).toLong())
                        dragging = false
                        dragFraction = null
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = edgeInset)
                    // Modifier.height(height.value), read at measure time rather than during composition.
                    .layout { measurable, constraints ->
                        val h = height.value.roundToPx().coerceIn(constraints.minHeight, constraints.maxHeight)
                        val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    },
            ) {
                val value = dragFraction ?: (positionMs().toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                val radius = CornerRadius(size.height / 2f)
                val mix = mixEnvelope.value.coerceIn(0f, 1f)
                val phase = if (mix > 0.001f) mixPhase.floatValue else 0f
                val breath = if (mix > 0.001f) 0.82f + 0.18f * sin(phase * 2f * PI.toFloat()) else 0f
                val glowTint = if (mix > 0.001f) lerp(accent, Color.White, 0.48f) else accent

                // Soft outer ambient halo while Automix is actively blending.
                if (mix > 0.001f && size.width > 1f) {
                    val outerPad = 4.5.dp.toPx()
                    val innerPad = 2.dp.toPx()
                    drawRoundRect(
                        color = glowTint.copy(alpha = 0.11f * mix * breath),
                        topLeft = Offset(-outerPad, -outerPad),
                        size = Size(size.width + outerPad * 2f, size.height + outerPad * 2f),
                        cornerRadius = CornerRadius((size.height + outerPad * 2f) / 2f),
                    )
                    drawRoundRect(
                        color = glowTint.copy(alpha = 0.22f * mix * breath),
                        topLeft = Offset(-innerPad, -innerPad),
                        size = Size(size.width + innerPad * 2f, size.height + innerPad * 2f),
                        cornerRadius = CornerRadius((size.height + innerPad * 2f) / 2f),
                    )
                }

                drawRoundRect(
                    color = accent.copy(alpha = 0.26f + 0.12f * mix),
                    size = size,
                    cornerRadius = radius,
                )

                val window = transitionWindow()
                val filled = (size.width * value).coerceIn(0f, size.width)
                val needsCapsuleClip = mix > 0.001f || window != null

                if (needsCapsuleClip && size.width > 1f) {
                    capsulePath.reset()
                    capsulePath.addRoundRect(RoundRect(Rect(Offset.Zero, size), radius))
                    clipPath(capsulePath) {
                        // Upcoming Automix zone: full capsule height from the mix-out anchor all the way
                        // to the right end of the bar, so it sits cleanly inside the rounded capsule.
                        if (window != null) {
                            val x0 = (size.width * window.start).coerceIn(0f, size.width)
                            val zoneW = (size.width - x0).coerceAtLeast(0f)
                            if (zoneW > 0.5f) {
                                val zoneTint = lerp(accent, Color.White, 0.58f)
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            zoneTint.copy(alpha = 0.44f),
                                            zoneTint.copy(alpha = 0.26f),
                                        ),
                                        startX = x0,
                                        endX = size.width,
                                    ),
                                    topLeft = Offset(x0, 0f),
                                    size = Size(zoneW, size.height),
                                )
                            }
                        }

                        // Filled progress bar: fills full capsule height cleanly right through the Automix zone.
                        if (filled > 0f) {
                            val fillColor = if (mix > 0.001f) lerp(accent, Color.White, 0.18f * mix) else accent
                            drawRoundRect(
                                color = fillColor.copy(alpha = 0.92f + 0.08f * mix),
                                size = Size(filled.coerceAtLeast(size.height).coerceAtMost(size.width), size.height),
                                cornerRadius = radius,
                            )
                            // Subtle luminous highlight over the portion already inside the Automix zone.
                            if (window != null) {
                                val x0 = (size.width * window.start).coerceIn(0f, size.width)
                                val overlap = (filled - x0).coerceAtLeast(0f)
                                if (overlap > 0.5f) {
                                    drawRect(
                                        color = Color.White.copy(alpha = 0.24f),
                                        topLeft = Offset(x0, 0f),
                                        size = Size(overlap, size.height),
                                    )
                                }
                            }
                        }

                        // Crisp subtle marker line at the exact Automix entry point when not yet passed.
                        if (window != null) {
                            val x0 = (size.width * window.start).coerceIn(0f, size.width)
                            if (x0 > 1f && x0 < size.width - 1f) {
                                val markW = 1.5.dp.toPx()
                                drawRect(
                                    color = Color.White.copy(alpha = if (filled >= x0) 0.45f else 0.78f),
                                    topLeft = Offset((x0 - markW / 2f).coerceAtLeast(0f), 0f),
                                    size = Size(markW, size.height),
                                )
                            }
                        }

                        // Liquid luminous shimmer sweeping across the capsule during an active Automix blend.
                        if (mix > 0.001f) {
                            val halfSpan = (size.width * 0.34f).coerceAtLeast(24.dp.toPx())
                            val sweepCenter = (-0.36f + phase * 1.72f) * size.width
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        glowTint.copy(alpha = 0.34f * mix),
                                        Color.White.copy(alpha = 0.74f * mix),
                                        glowTint.copy(alpha = 0.34f * mix),
                                        Color.Transparent,
                                    ),
                                    start = Offset(sweepCenter - halfSpan, 0f),
                                    end = Offset(sweepCenter + halfSpan, size.height),
                                ),
                            )
                            // Secondary counter-phase sheen so the bar feels continuously alive and fluid.
                            val phase2 = (phase + 0.5f) % 1f
                            val sweepCenter2 = (-0.32f + phase2 * 1.64f) * size.width
                            val halfSpan2 = (size.width * 0.26f).coerceAtLeast(18.dp.toPx())
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.32f * mix * breath),
                                        Color.Transparent,
                                    ),
                                    start = Offset(sweepCenter2 - halfSpan2, 0f),
                                    end = Offset(sweepCenter2 + halfSpan2, 0f),
                                ),
                            )
                        }
                    }
                    if (mix > 0.001f) {
                        // Subtle luminous glass rim around the active mixing capsule.
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.34f * mix * breath),
                            size = size,
                            cornerRadius = radius,
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                } else if (filled > 0f) {
                    drawRoundRect(
                        color = accent.copy(alpha = 0.92f),
                        size = Size(filled.coerceAtLeast(size.height).coerceAtMost(size.width), size.height),
                        cornerRadius = radius,
                    )
                }
            }
        }
        ProgressTimes(
            displayedSec = { displayedSec },
            totalSec = totalSec,
            color = accent,
            edgeInset = edgeInset,
            emphasis = { scrubEmphasis.value },
            mixEnvelope = { mixEnvelope.value },
            mixPhase = { mixPhase.floatValue },
        )
    }
}

/**
 * The elapsed and remaining times under the bar. Their own restart scope: the second ticking over recomposes these two
 * texts alone, not the bar, its touch area and its canvas.
 */
@Composable
private fun ProgressTimes(
    displayedSec: () -> Long,
    totalSec: Long,
    color: Color,
    edgeInset: Dp,
    emphasis: () -> Float = { 0f },
    mixEnvelope: () -> Float = { 0f },
    mixPhase: () -> Float = { 0f },
) {
    val sec = displayedSec()
    val labelStyle = MaterialTheme.typography.labelMedium
    val style = remember(labelStyle) { labelStyle.copy(fontFeatureSettings = com.ikko.aura.ui.theme.TABULAR_NUMBERS) }
    val leftOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
    val rightOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = edgeInset + 2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = remember(sec) { formatSeconds(sec) },
                style = style,
                color = color,
                modifier = Modifier.graphicsLayer {
                    val e = emphasis().coerceIn(0f, 1f)
                    alpha = 0.70f + 0.28f * e
                    val s = 1f + 0.07f * e
                    scaleX = s
                    scaleY = s
                    transformOrigin = leftOrigin
                },
            )
            Text(
                text = remember(sec, totalSec) { "-${formatSeconds((totalSec - sec).coerceAtLeast(0L))}" },
                style = style,
                color = color,
                modifier = Modifier.graphicsLayer {
                    val e = emphasis().coerceIn(0f, 1f)
                    alpha = 0.70f + 0.28f * e
                    val s = 1f + 0.07f * e
                    scaleX = s
                    scaleY = s
                    transformOrigin = rightOrigin
                },
            )
        }
        // Subtle Apple Music / BitChord centered "Automix" indicator while the blend is running.
        Text(
            text = "Automix",
            style = labelStyle,
            color = color,
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    val m = mixEnvelope().coerceIn(0f, 1f)
                    if (m <= 0.001f) {
                        alpha = 0f
                    } else {
                        val pulse = 0.74f + 0.24f * sin(mixPhase() * 2f * PI.toFloat())
                        alpha = m * pulse
                        val s = 0.94f + 0.06f * m
                        scaleX = s
                        scaleY = s
                        translationY = (1f - m) * 2.dp.toPx()
                    }
                },
        )
    }
}

private fun formatSeconds(totalSeconds: Long): String {
    return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}
