package com.ikko.aura.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.theme.AuraColors
import java.util.Locale

import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.graphicsLayer

private val IDLE_HEIGHT = 7.dp
private val ACTIVE_HEIGHT = 12.dp

/**
 * BitChord-style capsule scrubber: a thin rounded track that thickens under the finger.
 * It has no separate thumb and does not run an animation loop while playback continues.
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
) {
    val accent = rememberPlayerInk()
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
        targetValue = if (dragging) ACTIVE_HEIGHT else IDLE_HEIGHT,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 460f,
        ),
        label = "progress-height",
    )
    val scrubEmphasis = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "progress-scrub-emphasis",
    )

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
                drawRoundRect(
                    color = accent.copy(alpha = 0.26f),
                    size = size,
                    cornerRadius = radius,
                )
                val filled = size.width * value
                if (filled > 0f) {
                    drawRoundRect(
                        color = accent.copy(alpha = 0.92f),
                        size = Size(filled.coerceAtLeast(size.height).coerceAtMost(size.width), size.height),
                        cornerRadius = radius,
                    )
                }
                // Where the Automix will take over: a bright slot in the middle of the track, as wide as the blend lasts
                // (never thinner than a notch you can see), so the listener knows when the next song starts to come in.
                transitionWindow()?.let { w ->
                    val barH = size.height * 0.46f
                    val x0 = (size.width * w.start).coerceIn(0f, size.width)
                    val x1 = (size.width * w.end).coerceIn(x0, size.width)
                    val wide = (x1 - x0).coerceAtLeast(3.dp.toPx())
                    val left = x0.coerceAtMost(size.width - wide)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.9f),
                        topLeft = androidx.compose.ui.geometry.Offset(left, (size.height - barH) / 2f),
                        size = Size(wide, barH),
                        cornerRadius = CornerRadius(barH / 2f),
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
) {
    val sec = displayedSec()
    val labelStyle = MaterialTheme.typography.labelMedium
    val style = remember(labelStyle) { labelStyle.copy(fontFeatureSettings = com.ikko.aura.ui.theme.TABULAR_NUMBERS) }
    val leftOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
    val rightOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = edgeInset + 2.dp),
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
}

private fun formatSeconds(totalSeconds: Long): String {
    return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}
