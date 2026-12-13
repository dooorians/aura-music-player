package com.ikko.aura.ui.screens.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ikko.aura.data.lyrics.LyricLine
import com.ikko.aura.data.model.Track
import android.view.HapticFeedbackConstants
import androidx.compose.ui.platform.LocalView
import com.ikko.aura.ui.components.DoubleRim
import com.ikko.aura.ui.screens.album.rememberAlbumButtonColors
import com.ikko.aura.ui.components.SweepLyricLine
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.indexAt
import com.ikko.aura.ui.components.rememberLiveLyricClock
import com.ikko.aura.ui.components.rememberPlayerInk
import com.ikko.aura.ui.components.wispGlassButton
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.vibrantSubtitle
import com.ikko.aura.ui.theme.vibrantTitle
import com.ikko.aura.viewmodel.LyricsUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

/*
 * The lyrics inside the big player, the way BitChord opens them (github.com/kushagrasinghx/BitChord, PlayerLyrics.kt and NowPlayingScreen.kt):
 *  - the panel is not composed while the page is moving: it is built ahead, out of sight, and shown (a short fade) once the travel has arrived;
 *  - the page follows the singing with one duration and one curve for everything that moves (the scroll, the dimming, the blur, the scale), and
 *    starts a beat before the line is sung (the run-up), so the words are under the eye when they land;
 *  - the three rows after the one being scrolled to set off a little later than the row before them, so the spacing opens as the page leaves
 *    and closes as it arrives;
 *  - each row is blurred and dimmed by its distance from the line being sung.
 */

/** How long after the player is up the lyrics' panel is built ahead, and how far off the screen it waits. */
private const val LYRICS_PREWARM_MS = 1_800L

/**
 * How long the panels built ahead (the lyrics, the queue) stay built after the player is closed. Taken down on the first frame of the closing they cost one
 * frame of tens of milliseconds in the middle of the animation, and put up again by the next opening they cost the same a moment after it: the player is
 * opened again and again, so they wait a while for the next time.
 */
internal const val PANELS_KEPT_MS = 12_000L
private const val LYRICS_AWAY_PX = 100_000

/** What the panel's margin leaves between it and the screen's edge (the page's margin less the rows' own inset): the ground behind it runs over it. */
internal val PANEL_SIDE_BLEED = 4.dp

/**
 * Strictly 2 coherent text states across the entire lyrics screen:
 *  - Sung ("lu"): full vibrant `accent` ink (1.0f), past lines receding gently with blur & distance.
 *  - Unsung ("pas lu"): unified `accent` at [UNREAD_ALPHA] (0.36f) — identical on both the unread words
 *    of the active line and upcoming lines below, so there is never a 3rd greyed tint or brightness jump.
 */
private val PAST_FALLOFF_ALPHA = floatArrayOf(1f, 0.62f, 0.48f, 0.40f, 0.34f, 0.30f)

/** Unified opacity for all unread lyrics ("pas lu"): same accent hue, zero desaturation mismatch. */
private const val UNREAD_ALPHA = 0.36f

/** How much a row is blurred by its distance (dp): none on the sung line, a little on its neighbours. */
private val FALLOFF_BLUR = floatArrayOf(0f, 1f, 1f, 1.7f, 2.4f)

/** What a row reads at while the page is scrolled by hand: no row is pointed at, no blur. */
private const val BROWSING_ALPHA = 0.78f

/**
 * A line the source only stamped as a whole, given words so the sweep can cross it: its length of singing is its own end when the source
 * says one, else what a line this long takes to sing, held within the room before the next line. An estimate - the sweep may end a little
 * early or late - but better than a whole line lit at once.
 */
private fun LyricLine.withEstimatedWords(slotMs: Long): LyricLine {
    if (isWordSynced || isGap) return this
    val parts = Regex("\\S+").findAll(text).toList()
    if (parts.isEmpty()) return this
    val span = (sungUntilMs?.minus(timeMs) ?: minOf((slotMs * 0.9f).toLong(), maxOf(1500L, text.length * 80L))).coerceAtLeast(600L)
    val weight = parts.sumOf { it.value.length + 1 }.toFloat()
    var seen = 0
    val timed = parts.map { part ->
        val start = timeMs + (span * seen / weight).toLong()
        seen += part.value.length + 1
        com.ikko.aura.data.lyrics.LyricWord(start, timeMs + (span * (seen - 1) / weight).toLong(), part.value)
    }
    return copy(words = timed)
}

/** The sung line rests at full size; the rest sit a little back from it. */
private const val INACTIVE_SCALE = 0.97f

/** Where the sung line rests, as a fraction of the page's height from the top. */
private const val ANCHOR = 0.42f

/** How long the page stays where the finger left it before it goes back to following the singing. */
private const val RESUME_AFTER_MS = 2_500L

/** The curve every handover runs on: away quickly, in slowly and softly. One for the dimming, the blur, the scale and the scroll. */
private val LYRIC_EASING = CubicBezierEasing(0.41f, 0f, 0.12f, 0.99f)
private const val LYRIC_SETTLE_MS = 300

/** How the rows fan out as the page moves between lines: up to three rows after the one being scrolled to arrive a little behind it. */
private const val STAGGER_STEPS = 3
private const val STAGGER_FRACTION = 0.06f

/** How long before a line lands the page starts moving to it (and how long the move takes), bounded either side. */
private const val SCROLL_LEAD_MIN_MS = 350L
private const val SCROLL_LEAD_MAX_MS = 500L

private val GAP_DOT_SIZE = 12.dp
private val GAP_DOT_GAP = 8.dp
private const val GAP_DOTS = 3
private const val GAP_DOT_REST = 0.28f

/** One handover: how far the page is going, and how long it is taking. */
private class ScrollRun(val id: Int, val delta: Float, val durationMs: Int) {
    /** The last row to arrive does so this long after the page sets off. */
    val spanMs: Float get() = durationMs * (1f + STAGGER_FRACTION * STAGGER_STEPS)
}

/** The silence between the last word of the line being sung and the first of the next, bounded: how long the page takes to go to the next line. */
internal fun scrollLead(lines: List<LyricLine>, positionMs: Long): Long {
    val current = lines.indexAt(positionMs)
    if (current < 0) return SCROLL_LEAD_MIN_MS
    val next = lines.getOrNull(current + 1) ?: return SCROLL_LEAD_MIN_MS
    return (next.timeMs - lines[current].endMs).coerceIn(SCROLL_LEAD_MIN_MS, SCROLL_LEAD_MAX_MS)
}

/**
 * The lyrics' own part of the player: the page of words, with a way out on top of it (the words run behind its button). Opened in the room the names leave, the
 * progress bar and the buttons staying under it.
 *
 * Built once the names have arrived (or ahead of time, off the screen) and faded up over 200 ms, for the reason the queue's panel is: the list is the heaviest
 * thing this page composes, and composed on the frame the travel starts it landed on the one animation the eye is following.
 */
@Composable
internal fun LyricsPanel(
    slide: QueueSlide,
    lyricsState: LyricsUiState,
    track: Track?,
    livePosition: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** How much taller than its room the page is laid out: the lyric line's place, which is empty while the lyrics are up. */
    extraBelowPx: () -> Int = { 0 },
    /** The player is up (or about to be): the page is built ahead then, out of sight, so that opening it builds nothing. */
    prewarm: Boolean = false,
    /** The bar and the buttons are put away (a real full screen): the button that does it, and how far they are gone, 0 to 1, read as it is drawn. */
    fullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    immersive: () -> Float = { 0f },
    albumTheme: com.ikko.aura.ui.components.AlbumTheme = com.ikko.aura.ui.components.AlbumTheme.Neutral,
) {
    val fade = remember { Animatable(0f) }
    val adaptiveDimAlpha by animateFloatAsState(
        targetValue = adaptiveGlassDimAlpha(albumTheme),
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "lyricsGlassDim",
    )
    var prewarmed by remember { mutableStateOf(false) }
    LaunchedEffect(prewarm) {
        if (prewarm) {
            delay(LYRICS_PREWARM_MS)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 650L) {
                delay(150L)
            }
            prewarmed = true
        } else {
            delay(PANELS_KEPT_MS)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 650L) {
                delay(150L)
            }
            prewarmed = false
        }
    }
    val shown by remember(slide) { derivedStateOf { slide.dragging || slide.progress > 0.01f } }
    LaunchedEffect(slide) {
        snapshotFlow { ((slide.progress - 0.12f) / 0.88f).coerceIn(0f, 1f) }.collect { fade.snapTo(it) }
    }
    if (!shown && !prewarmed) return

    Box(
        modifier
            // Far off the screen while it is only built ahead, and skipped in draw during player open/close.
            .offset { if (shown) IntOffset.Zero else IntOffset(LYRICS_AWAY_PX, 0) }
            .drawWithContent { if (shown) drawContent() }
            .layout { measurable, constraints ->
                // Taller than its room at both ends: up to the top of the screen (behind the status bar) and down to the foot (behind the buttons).
                val above = slide.abovePx
                val height = constraints.maxHeight + above + extraBelowPx()
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, constraints.maxHeight) { placeable.place(0, -above) }
            }
            .fillMaxSize()
            .semantics { paneTitle = "Paroles" },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = slide.progress
                    val s = 0.968f + 0.032f * p
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 0.35f)
                    translationY = (1f - p) * 18.dp.toPx()
                },
        ) {
            when (lyricsState) {
                is LyricsUiState.Loading -> Box(
                    Modifier.fillMaxSize().graphicsLayer { alpha = if (shown) fade.value else 0f },
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(color = Color.White) }

                is LyricsUiState.Unavailable -> Box(
                    Modifier.fillMaxSize().graphicsLayer { alpha = if (shown) fade.value else 0f },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Paroles indisponibles pour ce titre",
                        style = MaterialTheme.typography.bodyLarge,
                        color = AuraColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }

                is LyricsUiState.Available -> LyricsList(
                    lines = lyricsState.lines,
                    livePosition = livePosition,
                    isPlaying = isPlaying,
                    // Moving only once it is seen: built ahead, it has nothing to follow.
                    active = shown,
                    arrived = shown,
                    fadeAlpha = { if (shown) fade.value else 0f },
                    onSeek = onSeek,
                    abovePx = slide.abovePx,
                    belowPx = extraBelowPx(),
                    immersive = immersive,
                )
            }
        }
        // Pinned TopGround & BottomGround: fade smoothly in place without translating vertically like a moving dark bar.
        TopGround(Modifier.align(Alignment.TopCenter), { slide.abovePx + 90.dp.roundToPx() }, strength = 0.28f) { if (shown) fade.value else 0f }
        BottomGround(Modifier.align(Alignment.BottomCenter), extraBelowPx) { if (shown) fade.value * (1f - immersive() * 0.85f) else 0f }
        // The one thing left of the heading: the way out. The words run behind it, up to the top of the room.
        Box(
            // In the room's own corner, where the heading's buttons were: the box is taller than the room, up to the top of the screen.
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, slide.abovePx) }.graphicsLayer {
                val p = slide.progress
                val s = 0.968f + 0.032f * p
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(1f, 0f)
                translationY = (1f - p) * 14.dp.toPx()
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = if (shown) fade.value else 0f
            },
        ) {
            LyricsClose(
                fullscreen = fullscreen,
                adaptiveDimAlpha = adaptiveDimAlpha,
                onToggleFullscreen = onToggleFullscreen,
                onClose = slide::close,
            )
        }
    }
}

/**
 * The ground the lyrics and the queue run over at their foot, behind the bar and the buttons that stay: clear where those begin, darker towards the foot, so
 * what scrolls under them melts into it instead of being cut. As wide as the screen, whatever margin the panel has.
 */
@Composable
internal fun BottomGround(modifier: Modifier, extraBelowPx: () -> Int, alpha: () -> Float) {
    Box(
        modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val h = (extraBelowPx() * 1.8f).toInt().coerceAtMost(constraints.maxHeight + extraBelowPx())
                val bleed = PANEL_SIDE_BLEED.roundToPx()
                val w = constraints.maxWidth + 2 * bleed
                val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h))
                layout(constraints.maxWidth, p.height) { p.place(-bleed, 0) }
            }
            .graphicsLayer { this.alpha = alpha() }
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.3f to Color.Black.copy(alpha = 0.16f),
                    0.6f to Color.Black.copy(alpha = 0.34f),
                    1f to Color.Black.copy(alpha = 0.5f),
                ),
            ),
    )
}

/** The ground at the head of the lyrics and of the queue, behind the status bar (and the heading): [strength] at the very top, melting to nothing over [height]. */
@Composable
internal fun TopGround(modifier: Modifier, height: androidx.compose.ui.unit.Density.() -> Int, strength: Float, alpha: () -> Float) {
    Box(
        modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val h = height()
                val bleed = PANEL_SIDE_BLEED.roundToPx()
                val w = constraints.maxWidth + 2 * bleed
                val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h))
                layout(constraints.maxWidth, p.height) { p.place(-bleed, 0) }
            }
            .graphicsLayer { this.alpha = alpha() }
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = strength),
                    0.55f to Color.Black.copy(alpha = strength * 0.4f),
                    1f to Color.Transparent,
                ),
            ),
    )
}

/** Lets a touch through to nothing behind it, and takes none of it: what is drawn over a list (the bar, the buttons) is not tapped through. */
internal fun Modifier.blockTouchesBehind(enabled: Boolean): Modifier =
    if (!enabled) this else pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }

/**
 * The buttons of the lyrics, where the queue's stand (96 design px glass, 16 apart, in a 112 row raised by 8): the full screen (the bar and the buttons of the
 * player go, or come back) and the one that closes the lyrics.
 */
@Composable
private fun LyricsClose(
    fullscreen: Boolean,
    adaptiveDimAlpha: Float,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
) {
    val u = designUnit()
    val view = LocalView.current
    val tick: () -> Unit = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    val accent = rememberPlayerInk()
    val buttonColors = rememberAlbumButtonColors()
    val buttonSize = u * 100f
    val iconSize = u * 46f
    Row(
        Modifier
            .padding(horizontal = QUEUE_ROW_INSET)
            .padding(top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 14f),
    ) {
        Box(
            Modifier
                .size(buttonSize)
                .wispGlassButton(
                    CircleShape,
                    onClick = {
                        tick()
                        onToggleFullscreen()
                    },
                    flat = fullscreen,
                    flatFill = buttonColors.primaryFill,
                    clear = !fullscreen,
                    tint = if (fullscreen) null else Color.Black,
                    tintAlpha = if (fullscreen) 0f else adaptiveDimAlpha,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (fullscreen) DoubleRim(buttonColors.primaryFill)
            Icon(
                if (fullscreen) CupertinoIcons.Collapse else CupertinoIcons.Expand,
                contentDescription = if (fullscreen) "Afficher la barre et les boutons" else "Plein écran",
                tint = if (fullscreen) buttonColors.primaryInk else accent,
                modifier = Modifier.size(iconSize),
            )
        }
        Box(
            Modifier
                .size(buttonSize)
                .wispGlassButton(
                    CircleShape,
                    onClick = {
                        tick()
                        onClose()
                    },
                    clear = true,
                    tint = Color.Black,
                    tintAlpha = adaptiveDimAlpha,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CupertinoIcons.ChevronDown,
                contentDescription = "Fermer les paroles",
                tint = accent,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * The page of words. One clock reads the player; one list scroll, started a beat early and run on one curve, brings the sung line to its resting place;
 * each row's opacity, blur and size are worked out, as it is drawn, from one number: the fractional index of the line being sung, which animates over
 * the same time. Nothing recomposes while the page moves.
 */
@Composable
private fun LyricsList(
    lines: List<LyricLine>,
    livePosition: () -> Long,
    isPlaying: Boolean,
    active: Boolean,
    arrived: Boolean,
    fadeAlpha: () -> Float,
    onSeek: (Long) -> Unit,
    /** How far the list runs above its room (to the top of the screen) and below it (behind the buttons), in pixels. */
    abovePx: Int,
    belowPx: Int,
    immersive: () -> Float,
) {
    val activeStyle = MaterialTheme.typography.headlineMedium.copy(
        fontSize = 30.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Start,
    )
    val density = LocalDensity.current
    val readPos = rememberUpdatedState(livePosition)
    val accent = rememberPlayerInk()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportHeightDp = maxHeight
        // The sung line rests where it did when the list began at its room's top: a fraction of the room, now counted from the top of the screen.
        val roomPx = (constraints.maxHeight - abovePx - belowPx).coerceAtLeast(1)
        val anchor = ((abovePx + ANCHOR * roomPx) / constraints.maxHeight.coerceAtLeast(1)).coerceIn(0.1f, 0.9f)
        val listState = rememberLazyListState()

        // The line being sung, and the one the page is heading for (a beat ahead). Woken at the next line's stamp, capped at 150 ms to catch a seek.
        val sungIndex = remember(lines) { mutableIntStateOf(lines.indexAt(readPos.value() + com.ikko.aura.ui.components.LYRIC_LEAD_MS)) }
        val leadIndex = remember(lines) { mutableIntStateOf(sungIndex.intValue) }
        LaunchedEffect(lines, active, isPlaying) {
            if (!active) return@LaunchedEffect
            var lastPos = Long.MIN_VALUE
            while (true) {
                var pos = readPos.value() + com.ikko.aura.ui.components.LYRIC_LEAD_MS
                // A jitter of the position must not send the line back and forth across a stamp (see the lyric clock).
                if (isPlaying && pos < lastPos && lastPos - pos < com.ikko.aura.ui.components.BACKSTEP_HOLD_MS) pos = lastPos
                lastPos = pos
                val sung = lines.indexAt(pos)
                if (sungIndex.intValue != sung) sungIndex.intValue = sung
                val ahead = lines.indexAt(pos + scrollLead(lines, pos))
                if (leadIndex.intValue != ahead) leadIndex.intValue = ahead
                val nextStamp = lines.getOrNull(maxOf(sung, ahead) + 1)?.timeMs
                val waitMs = if (isPlaying && nextStamp != null) (nextStamp - pos).coerceIn(16L, 150L) else 150L
                delay(waitMs)
            }
        }
        val activeLine = lines.getOrNull(sungIndex.intValue)
        val needsFrameClock = activeLine != null && (activeLine.isWordSynced || activeLine.isGap || activeLine.background == null)
        val clock = rememberLiveLyricClock(livePosition, isPlaying, active = active && needsFrameClock)

        // The number every row's look is a function of: where the singing is, in rows, moving to each new line on the one curve.
        val focus = remember(lines) { Animatable(sungIndex.intValue.coerceAtLeast(0).toFloat()) }
        LaunchedEffect(lines) {
            snapshotFlow { sungIndex.intValue }.collectLatest { index ->
                focus.animateTo(index.coerceAtLeast(0).toFloat(), tween(LYRIC_SETTLE_MS, easing = LYRIC_EASING))
            }
        }

        // Reading by hand: the page stays where the finger left it, undimmed and unblurred, and goes back to the singing a while after.
        val dragged by listState.interactionSource.collectIsDraggedAsState()
        var browsing by remember(lines) { mutableStateOf(false) }
        LaunchedEffect(dragged) {
            if (dragged) {
                browsing = true
            } else {
                delay(RESUME_AFTER_MS)
                browsing = false
            }
        }
        val browseMix = animateFloatAsState(
            targetValue = if (browsing) 1f else 0f,
            animationSpec = tween(LYRIC_SETTLE_MS, easing = LYRIC_EASING),
            label = "lyricBrowse",
        )

        // The page's own journey, published so each row can work out how far behind it should be running: one value and one frame clock, not an animation per row.
        var run by remember(lines) { mutableStateOf(ScrollRun(0, 0f, LYRIC_SETTLE_MS)) }
        val since = remember(lines) { mutableFloatStateOf(0f) }
        LaunchedEffect(run.id) {
            if (run.id == 0) return@LaunchedEffect
            animate(0f, run.spanMs, animationSpec = tween(run.spanMs.toInt(), easing = LinearEasing)) { value, _ -> since.floatValue = value }
        }

        // Following: set in place at once the first time it is up, then run to each new line (with the run-up as its duration, on the one curve).
        var placed by remember(lines) { mutableStateOf(false) }
        LaunchedEffect(lines, active) { if (!active) placed = false }
        LaunchedEffect(lines, active, browsing) {
            if (!active || browsing) return@LaunchedEffect
            snapshotFlow { leadIndex.intValue }.collectLatest { index ->
                if (index < 0) return@collectLatest
                snapshotFlow { listState.layoutInfo.viewportSize.height }.collectLatest { h ->
                    if (h <= 0) return@collectLatest
                    val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                    when {
                        !placed -> {
                            listState.centerOn(index, anchor, animate = false)
                            placed = true
                        }
                        visible != null -> {
                            val delta = listState.deltaToCenter(visible, anchor)
                            if (abs(delta) >= 1f) {
                                val span = scrollLead(lines, readPos.value() + com.ikko.aura.ui.components.LYRIC_LEAD_MS).toInt()
                                run = ScrollRun(run.id + 1, delta, span)
                                listState.animateScrollBy(delta, tween(span, easing = LYRIC_EASING))
                            }
                        }
                        // Off screen (after a seek, or a long break scrolled past): a jump, then the rest.
                        else -> listState.centerOn(index, anchor, animate = false)
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            userScrollEnabled = arrived,
            modifier = Modifier
                .fillMaxSize()
                .fadingEdges(top = 1.dp, bottom = 150.dp, fadeAlpha = fadeAlpha, bottomScale = { 1f - immersive() * 0.75f }),
            contentPadding = PaddingValues(
                top = viewportHeightDp * anchor,
                bottom = viewportHeightDp * (1f - anchor),
                start = QUEUE_ROW_INSET,
                end = QUEUE_ROW_INSET,
            ),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            itemsIndexed(lines, key = { index, _ -> index }, contentType = { _, line -> if (line.isWordSynced) "line_words" else "line" }) { index, line ->
                val isActive by remember(index) { derivedStateOf { sungIndex.intValue == index } }
                val behind = if (run.delta >= 0f) index - leadIndex.intValue else leadIndex.intValue - index
                val staggerDelay = behind.coerceIn(0, STAGGER_STEPS) * STAGGER_FRACTION * run.durationMs
                // The row's blur of the last frame, kept while its radius is exactly the same (most frames: only the rows next to the one sung move).
                val blurSlot = remember { arrayOfNulls<BlurEffect>(1) }
                val blurSlotPx = remember { floatArrayOf(Float.NaN) }
                val rowEffects = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val signedDist = index - focus.value
                        val distance = abs(signedDist)
                        val mix = browseMix.value
                        // Strictly 2 coherent visual states:
                        // - Upcoming ("pas lu", signedDist > 0): unified UNREAD_ALPHA (matches SweepLyricLine's dimColor exactly).
                        // - Active ("lu" sweeping, signedDist == 0): 1.0f.
                        // - Past ("lu", signedDist < 0): same accent ink receding smoothly with distance + blur.
                        val restAlpha = if (signedDist > 0f) {
                            lerpF(1f, UNREAD_ALPHA, signedDist.coerceIn(0f, 1f))
                        } else {
                            alphaAt(distance)
                        }
                        alpha = lerpF(restAlpha, BROWSING_ALPHA, mix)
                        val s = 1f - (1f - INACTIVE_SCALE) * distance.coerceIn(0f, 1f)
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        // Only the lines already sung are blurred: the ones still to come stay sharp.
                        val blurDp = blurAt(distance) * (1f - mix) * (1f - signedDist.coerceIn(0f, 1f))
                        renderEffect = if (blurDp > 0.05f) {
                            val px = blurDp * density.density
                            blurSlot[0]?.takeIf { blurSlotPx[0] == px }
                                ?: BlurEffect(px, px, TileMode.Decal).also { blurSlot[0] = it; blurSlotPx[0] = px }
                        } else {
                            null
                        }
                        // Held back against the list's own movement: the list has already taken this row part of the way, so giving back what it has not
                        // earned yet leaves it trailing. Rows with nothing to catch up on never read the clock.
                        translationY = if (staggerDelay <= 0f) {
                            0f
                        } else {
                            val elapsed = since.floatValue
                            run.delta * (
                                LYRIC_EASING.transform((elapsed / run.durationMs).coerceIn(0f, 1f)) -
                                    LYRIC_EASING.transform(((elapsed - staggerDelay) / run.durationMs).coerceIn(0f, 1f))
                                )
                        }
                    }
                if (line.isGap) {
                    GapDots(
                        line = line,
                        until = lines.getOrNull(index + 1)?.timeMs ?: line.endMs,
                        clock = { clock.longValue },
                        index = index,
                        focus = focus,
                        color = accent,
                        modifier = rowEffects.clickable(enabled = arrived) { onSeek(line.timeMs) },
                    )
                } else {
                    Column(
                        modifier = rowEffects
                            .padding(vertical = 7.dp)
                            .clickable(
                                enabled = arrived,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onSeek(line.timeMs) },
                    ) {
                        if (isActive && (line.isWordSynced || (!line.isGap && line.background == null))) {
                            val slot = (lines.getOrNull(index + 1)?.timeMs ?: (line.timeMs + 4000L)) - line.timeMs
                            val sweeping = remember(line, slot) { line.withEstimatedWords(slot) }
                            SweepLyricLine(
                                line = sweeping,
                                positionProvider = { clock.longValue },
                                style = activeStyle,
                                litColor = accent,
                                dimColor = accent.copy(alpha = UNREAD_ALPHA),
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = line.background?.let { "${line.text} ${it.text}" } ?: line.text,
                                style = activeStyle,
                                color = accent,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        line.background?.let { backing ->
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = backing.text,
                                style = activeStyle.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
                                color = accent,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** An instrumental break: three dots that fill as it elapses. */
@Composable
private fun GapDots(
    line: LyricLine,
    until: Long,
    clock: () -> Long,
    index: Int,
    focus: Animatable<Float, *>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(contentAlignment = Alignment.CenterStart, modifier = modifier.height(36.dp)) {
        Box(
            modifier = Modifier
                .size(width = GAP_DOT_SIZE * 3 + GAP_DOT_GAP * 2, height = GAP_DOT_SIZE)
                .graphicsLayer {
                    // Seen only on or beside the sung line, and growing into place as it becomes it.
                    val presence = (1f - abs(index - focus.value)).coerceIn(0f, 1f)
                    alpha = presence
                    val grow = 0.85f + 0.15f * presence
                    scaleX = grow
                    scaleY = grow
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .drawBehind {
                    val span = (until - line.timeMs).coerceAtLeast(1L)
                    val through = ((clock() - line.timeMs).toFloat() / span).coerceIn(0f, 1f)
                    val radius = GAP_DOT_SIZE.toPx() / 2f
                    val stride = (GAP_DOT_SIZE + GAP_DOT_GAP).toPx()
                    repeat(GAP_DOTS) { dot ->
                        val lit = (through * GAP_DOTS - dot).coerceIn(0f, 1f)
                        drawCircle(
                            color = color.copy(alpha = GAP_DOT_REST + (1f - GAP_DOT_REST) * lit),
                            radius = radius,
                            center = Offset(radius + dot * stride, size.height / 2f),
                        )
                    }
                },
        )
    }
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun alphaAt(distance: Float): Float = tableAt(PAST_FALLOFF_ALPHA, distance)

private fun blurAt(distance: Float): Float = tableAt(FALLOFF_BLUR, distance)

/** [table] read at a fractional [distance], interpolated between its two entries; past its end it stays on the last. */
private fun tableAt(table: FloatArray, distance: Float): Float {
    val d = distance.coerceIn(0f, table.lastIndex.toFloat())
    val i = d.toInt()
    val next = (i + 1).coerceAtMost(table.lastIndex)
    return table[i] + (table[next] - table[i]) * (d - i)
}

/** How far the list has to move for [item] to stand at [anchor] of its window's height. */
private fun LazyListState.deltaToCenter(item: androidx.compose.foundation.lazy.LazyListItemInfo, anchor: Float): Float {
    val viewport = layoutInfo.viewportSize.height
    // Item offsets count from the end of the content padding: the padding is added back to get a place on the screen.
    val onScreen = item.offset + item.size / 2f - layoutInfo.viewportStartOffset
    return onScreen - viewport * anchor
}

/** Puts [index] at [anchor] at once. Far from the line it first jumps near, since a line that is not laid out has no position to aim at. */
private suspend fun LazyListState.centerOn(index: Int, anchor: Float, animate: Boolean) {
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val delta = deltaToCenter(item, anchor)
    if (abs(delta) < 1f) return
    if (animate) animateScrollBy(delta) else scrollBy(delta)
}
