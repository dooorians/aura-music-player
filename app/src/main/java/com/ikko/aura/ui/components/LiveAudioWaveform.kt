package com.ikko.aura.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.player.beat.LiveAudioSpectrum
import com.ikko.aura.player.beat.LiveSpectrumBridge
import kotlin.math.exp

/**
 * Shared 5-bar real-time music-reactive audio waveform indicator used across the app
 * (Queue "EN LECTURE" card, Album track rows, Library / Artist / Ranking / Playlist track covers).
 *
 * Driven directly by decoded PCM audio via [LiveSpectrumBridge] (bass on the left -> treble on the right)
 * synchronized to the audio sink's audible clock. Quiet frequency bands, silences, and paused playback
 * fluidly morph each bar into a crisp round dot (`• • • • •`), after which the paused frame loop sleeps at 0% CPU.
 */
@Composable
fun LiveAudioWaveform(
    color: Color,
    modifier: Modifier = Modifier,
    /** Explicit playing state when available; when null, follows [LiveSpectrumBridge.audioActive] automatically. */
    isPlaying: Boolean? = null,
    /** Set false when composed off-screen (e.g. prewarmed hidden panel) to avoid retaining spectrum capture. */
    active: Boolean = true,
    width: Dp = 26.dp,
    height: Dp = 22.dp,
    barWidth: Dp = 3.0.dp,
) {
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var started by remember(lifecycleOwner) {
        androidx.compose.runtime.mutableStateOf(
            lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED),
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            started = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val liveActive = active && started
    DisposableEffect(liveActive) {
        if (!liveActive) return@DisposableEffect onDispose {}
        LiveSpectrumBridge.retain()
        onDispose { LiveSpectrumBridge.release() }
    }

    val effectivePlaying = isPlaying ?: LiveSpectrumBridge.audioActive.collectAsStateWithLifecycle().value

    val sheetCard = com.ikko.aura.LocalSheetCard.current
    val sheetFrozen by remember(sheetCard) { androidx.compose.runtime.derivedStateOf { sheetCard.frozen } }
    val runLoop = liveActive && !sheetFrozen

    val smoothed = remember { FloatArray(LiveAudioSpectrum.BAND_COUNT) }
    val targets = remember { FloatArray(LiveAudioSpectrum.BAND_COUNT) }
    // Read strictly inside Canvas draw so each frame redraws only this tiny isolated layer with zero recomposition.
    var frameTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(runLoop, effectivePlaying) {
        if (!runLoop) {
            if (!active) {
                for (i in smoothed.indices) smoothed[i] = 0f
                frameTick++
            }
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) {
                    1f / 60f
                } else {
                    ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                }
                lastNanos = now

                val hasAudio = effectivePlaying && LiveSpectrumBridge.readBands(targets)
                if (!hasAudio) {
                    for (i in targets.indices) targets[i] = 0f
                }

                // Frame-rate-independent smoothing: snappy attack on beats/transients, fluid collapse into round dots.
                val attackAlpha = 1f - exp(-WAVEFORM_ATTACK_RATE * dt)
                val releaseAlpha = 1f - exp(-WAVEFORM_RELEASE_RATE * dt)
                var anyMoving = false
                for (i in smoothed.indices) {
                    val target = targets[i]
                    val curr = smoothed[i]
                    val alpha = if (target > curr) attackAlpha else releaseAlpha
                    var next = curr + (target - curr) * alpha
                    if (target == 0f && next < 0.004f) next = 0f
                    smoothed[i] = next
                    if (next > 0f) anyMoving = true
                }
                frameTick++

                // Once paused and all 5 bars have smoothly settled into dots, stop ticking until playback resumes.
                if (!effectivePlaying && !anyMoving) {
                    lastNanos = -1L
                }
            }
            if (lastNanos == -1L) break
        }
    }

    // Own graphicsLayer so ticking this tiny glyph never invalidates the enclosing list or page backdrop.
    Canvas(
        modifier = modifier
            .size(width = width, height = height)
            .graphicsLayer(),
    ) {
        if (frameTick < 0) return@Canvas
        val barCount = LiveAudioSpectrum.BAND_COUNT
        val strokeW = barWidth.toPx().coerceAtMost(size.width / (barCount * 1.15f))
        val radius = strokeW * 0.5f
        val usableW = (size.width - strokeW).coerceAtLeast(1f)
        val step = usableW / (barCount - 1)
        val centerY = size.height * 0.5f
        val maxHalf = ((size.height - strokeW) * 0.5f).coerceAtLeast(0f)
        for (i in 0 until barCount) {
            val x = radius + i * step
            val halfH = maxHalf * smoothed[i].coerceIn(0f, 1f)
            if (halfH < 0.25f) {
                drawCircle(
                    color = color,
                    radius = radius,
                    center = Offset(x, centerY),
                )
            } else {
                drawLine(
                    color = color,
                    start = Offset(x, centerY - halfH),
                    end = Offset(x, centerY + halfH),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * High-contrast dark cover veil hosting [LiveAudioWaveform] for track lists that display artwork thumbnails
 * (Morceaux, Playlists, Artist ranking, Genres, Search, Wisp Deck).
 */
@Composable
fun PlayingCoverVeil(
    color: Color,
    isPlaying: Boolean? = null,
    width: Dp = 26.dp,
    height: Dp = 20.dp,
    barWidth: Dp = 2.8.dp,
    modifier: Modifier = Modifier,
) {
    val sheetCard = com.ikko.aura.LocalSheetCard.current
    val covered by remember(sheetCard) { androidx.compose.runtime.derivedStateOf { sheetCard.owner != null } }
    val barTint = remember(color) { lerp(color, Color.White, 0.32f) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f)),
        contentAlignment = Alignment.Center,
    ) {
        LiveAudioWaveform(
            color = barTint,
            isPlaying = isPlaying,
            active = !covered,
            width = width,
            height = height,
            barWidth = barWidth,
        )
    }
}

private const val WAVEFORM_ATTACK_RATE = 32f
private const val WAVEFORM_RELEASE_RATE = 9.5f
