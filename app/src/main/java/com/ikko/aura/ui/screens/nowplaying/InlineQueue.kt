package com.ikko.aura.ui.screens.nowplaying

import androidx.compose.ui.draw.drawWithCache
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.model.Track
import com.ikko.aura.ui.components.DoubleRim
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.rememberPlayerInk
import com.ikko.aura.ui.components.wispGlassButton
import com.ikko.aura.ui.screens.album.rememberAlbumButtonColors
import com.ikko.aura.ui.theme.vibrantSubtitle
import com.ikko.aura.ui.theme.vibrantTitle
import com.ikko.aura.ui.components.DesignMenu
import com.ikko.aura.ui.components.DesignMenuDivider
import com.ikko.aura.ui.components.DesignMenuRow
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.rememberGlassMenuState
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.screens.queue.QueueList
import com.ikko.aura.ui.screens.queue.scrollTargetForNowPlaying
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.PlayerUiState
import com.ikko.aura.viewmodel.PlayerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What a song's row holds back from its own edge: TrackListItem's 4 dp and the queue row's 8 dp, inside the highlight of the playing one. The list is as
 * much wider than the page's margin, so that the covers start on it, as the heading and the names do.
 */
internal val QUEUE_ROW_INSET = 12.dp

/** How long after the player is up the queue's panel is built ahead, and how far off the screen it waits. */
private const val QUEUE_PREWARM_MS = 1_500L
private const val QUEUE_AWAY_PX = 100_000

/** Room the list leaves right below the header bar before its first resting row. */
private val LIST_FADE_TOP = 4.dp

/** How long the names take to travel the whole way between the player and the queue's head; a part of the way takes that part. */
internal const val QUEUE_TRAVEL_MS = 420

/**
 * How far up the names have to have been dragged for a release to go on and open the queue. Well under half: the gesture is only ever
 * started on purpose (nothing else an upward drag on the player means), so the doubt a halfway line is for is not there.
 */
internal const val QUEUE_CARRY = 0.3f

/** The same, the other way: a queue that is open stays so unless it was pulled most of the way back down. */
internal const val QUEUE_KEEP_OPEN = 0.7f

/** A release this fast (px/s) decides on its own, up or down, whatever the distance. */
internal const val QUEUE_FLICK_PX_S = 450f

/**
 * Where the queue stands (0 the player, 1 the queue) after a finger has pulled it [pulledPx] up from [startProgress] (a pull down is
 * negative). A queue with nowhere to travel (the player not measured yet) does not move: dividing by nothing would open it on the
 * first pixel.
 */
internal fun queueProgressAfterDrag(startProgress: Float, pulledPx: Float, travelPx: Float): Float =
    if (travelPx < 1f) startProgress else (startProgress + pulledPx / travelPx).coerceIn(0f, 1f)

/**
 * What a released drag settles on: the queue open (true) or the player. A flick decides alone, up or down; slower, it is the end the
 * drag got nearest to — measured from where it started, so a queue that was open needs a real pull to close ([QUEUE_KEEP_OPEN]).
 */
internal fun queueSettlesOpen(progress: Float, upwardPxPerS: Float, wasOpen: Boolean): Boolean = when {
    upwardPxPerS >= QUEUE_FLICK_PX_S -> true
    upwardPxPerS <= -QUEUE_FLICK_PX_S -> false
    else -> progress >= if (wasOpen) QUEUE_KEEP_OPEN else QUEUE_CARRY
}

/**
 * Where the queue is in the player: one number from 0 (the player as it is) to 1 (the names at the top of the page, the list under
 * them), and everything that moves reads it — the names, the scrim over the ground, the list. A finger sets it outright and a toggle
 * animates it, so the two never write it at once ([dragging] parks the animation).
 *
 * Read [progress] only inside layout, draw and graphics-layer lambdas: it changes at every frame of the travel, and read in composition
 * it would rebuild the whole player at each of them.
 */
@Stable
class QueueSlide(private val scope: CoroutineScope, private val animations: () -> Boolean) {
    /** 0 the player, 1 the queue. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** Where it is going (or has got to): the queue open. */
    var open by mutableStateOf(false)
        private set

    /** A finger is on it right now. */
    var dragging by mutableStateOf(false)
        private set

    /**
     * The queue was pulled in or out by a finger and has not yet got back to the player: the list is then built and shown by the progress
     * itself (up with it, down with it), and not held back until the names have arrived. Dropping out when the finger lets go, and coming back
     * when the travel ends, was a blink.
     */
    var follows by mutableStateOf(false)
        private set

    /** The room the names and the list share, and what the names take of it. What is left is the distance the names travel. */
    var regionPx by mutableIntStateOf(0)
    var namesPx by mutableIntStateOf(0)

    val travelPx: Float get() = (regionPx - namesPx).coerceAtLeast(0).toFloat()

    /**
     * What the lyric line and the bar take, and what the buttons give up above them: the room the list gains the moment they are gone.
     * Plain numbers, written by the layout that measures them and read by the list's own layout (see [QueuePanel]'s `extraBelowPx`).
     */
    var barsPx = 0

    /** How far the room is from the top of the screen: the lyrics run up through it, behind the status bar. */
    var abovePx by mutableIntStateOf(0)

    /** What the row of buttons takes (the lyrics and the queue run behind it). */
    var deckPx by mutableIntStateOf(0)

    private var job: Job? = null

    fun toggle() = if (open) close() else open()

    fun open() {
        open = true
        settle()
    }

    fun close() {
        open = false
        settle()
    }

    /** Gone at once, for when the player itself is leaving. */
    fun snapClosed() {
        job?.cancel()
        dragging = false
        follows = false
        open = false
        progress = 0f
    }

    fun beginDrag() {
        job?.cancel()
        dragging = true
        follows = true
    }

    fun dragTo(value: Float) {
        progress = value.coerceIn(0f, 1f)
    }

    /** The finger let go: on to [toOpen] from wherever it left off, carrying its release velocity. */
    fun endDrag(toOpen: Boolean, upwardVelocityPxPerS: Float = 0f) {
        dragging = false
        open = toOpen
        val velocityFraction = if (travelPx > 1f) upwardVelocityPxPerS / travelPx else 0f
        settle(initialVelocity = velocityFraction, fromGesture = true)
    }

    private fun settle(initialVelocity: Float = 0f, fromGesture: Boolean = false) {
        job?.cancel()
        val target = if (open) 1f else 0f
        val from = progress
        if (from == target) {
            if (target == 0f) follows = false
            return
        }
        job = scope.launch {
            if (animations()) {
                val spec = if (fromGesture) {
                    androidx.compose.animation.core.spring(
                        dampingRatio = 0.88f,
                        stiffness = 420f,
                        visibilityThreshold = 0.001f,
                    )
                } else {
                    androidx.compose.animation.core.spring(
                        dampingRatio = 1f,
                        stiffness = 500f,
                        visibilityThreshold = 0.001f,
                    )
                }
                animate(
                    initialValue = from,
                    targetValue = target,
                    initialVelocity = initialVelocity,
                    animationSpec = spec,
                ) { value, _ -> progress = value.coerceIn(0f, 1f) }
            }
            progress = target
            if (target == 0f) follows = false
        }
    }
}

@Composable
fun rememberQueueSlide(): QueueSlide {
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    // The system's own "remove animations": the queue then jumps between its two places.
    return remember(scope) {
        QueueSlide(scope) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
    }
}

/** How far the list has faded up while sliding in (both gesture and button opening run in parallel with travel). */
private fun pullAlpha(progress: Float): Float = ((progress - 0.25f) / 0.75f).coerceIn(0f, 1f)

/**
 * The queue's own part of the player: a line of titles and two actions, then the whole queue, opened on what comes next (what was
 * played is above it, greyed).
 *
 * The list is composed only once the names have arrived (or while a finger is pulling it in): a lazy list with a drag state per row
 * is the heaviest thing this page can compose, and composed on the frame the travel starts it landed on the one animation the eye is
 * following. Held back, it is built while nothing moves, and fades up over 200 ms.
 */
@Composable
internal fun QueuePanel(
    slide: QueueSlide,
    uiState: PlayerUiState,
    viewModel: PlayerViewModel,
    onRowLongClick: (Track) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * How much taller than its room the list is laid out, while the room is still to grow (the lyric line and the bar are leaving): its
     * final height from the first frame. Laid out at the room it has, the two rows that the growth brings in came in all at once at the end.
     */
    extraBelowPx: () -> Int = { 0 },
    /** The player is up (or about to be): the panel is built ahead then, out of sight, so that opening the queue builds nothing. */
    prewarm: Boolean = false,
    /** How far the list runs on, once the lyric line and the bar are gone, behind the buttons of the player (on a ground that deepens towards them). */
    behindPx: () -> Int = { 0 },
) {
    val fade = remember { Animatable(0f) }
    // Built a moment after the player is up, and then kept: a lazy list with a drag state per row is the heaviest thing this page composes, and built on the
    // frame the queue starts to come in it was a frame of 65 ms in the middle of the one animation the eye follows. Out of sight (placed far off the screen,
    // where nothing is drawn or touched) it costs nothing but the recompositions of the rows it shows.
    var prewarmed by remember { mutableStateOf(false) }
    LaunchedEffect(prewarm) {
        if (prewarm) {
            kotlinx.coroutines.delay(QUEUE_PREWARM_MS)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 650L) {
                kotlinx.coroutines.delay(150L)
            }
            prewarmed = true
        } else {
            // Not taken down on the first frame of the closing (see [PANELS_KEPT_MS]), and never mid-touch/animation.
            kotlinx.coroutines.delay(PANELS_KEPT_MS)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 650L) {
                kotlinx.coroutines.delay(150L)
            }
            prewarmed = false
        }
    }
    LaunchedEffect(slide) {
        snapshotFlow { pullAlpha(slide.progress) }.collect { fade.snapTo(it) }
    }
    val shown by remember(slide) {
        derivedStateOf {
            slide.dragging || slide.progress > 0.01f
        }
    }
    if (!shown && !prewarmed) return
    // What the heading takes: the rows begin under it, and run up behind it (and the status bar) as they scroll.
    var headingPx by remember { mutableIntStateOf(0) }

    Box(
        modifier
            // Far off the screen while it is only built ahead, and skipped in draw so its glass buttons
            // and LazyColumn never run on the RenderThread during player open/close transitions.
            .offset { if (shown) IntOffset.Zero else IntOffset(QUEUE_AWAY_PX, 0) }
            .drawWithContent { if (shown) drawContent() }
            .layout { measurable, constraints ->
                // Taller than its room at both ends: up to the top of the screen (behind the status bar and the heading) and down to the foot (behind the buttons).
                val above = slide.abovePx
                val height = constraints.maxHeight + above + extraBelowPx() + behindPx()
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, constraints.maxHeight) { placeable.place(0, -above) }
            }
            .fillMaxSize()
            // Rises the last few dp as it fades up. No alpha here: the heading and the list each fade in their own layer (the list in the one its fade
            // already needs), where this made a third full pass over everything for every frame of the travel.
            .graphicsLayer { translationY = (1f - slide.progress) * 26.dp.toPx() }
            .semantics { paneTitle = "À suivre" },
    ) {
    if (uiState.queue.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Rien en cours de lecture", style = MaterialTheme.typography.bodyLarge, color = AuraColors.TextSecondary)
        }
    } else {
        // Opens directly on the "EN LECTURE" header to maximize visible "À SUIVRE" tracks;
        // "DÉJÀ ÉCOUTÉS" sits directly above and reveals naturally when scrolling up.
        val initialTarget = scrollTargetForNowPlaying(uiState.queueIndex, uiState.queue.size)
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = initialTarget,
        )
        // Follows the playing track when resting on "EN LECTURE" OR whenever the user taps a track in the list
        // after scrolling through history or upcoming tracks — bringing the new "EN LECTURE" card right back to the top.
        var lastIndex by remember { mutableIntStateOf(uiState.queueIndex) }
        var pendingScrollToIndex by remember { mutableStateOf<Int?>(null) }
        var scrollToTopNonce by remember { mutableIntStateOf(0) }
        LaunchedEffect(uiState.queueIndex, uiState.queue.size, scrollToTopNonce) {
            val prevTarget = scrollTargetForNowPlaying(lastIndex, uiState.queue.size)
            val atNowPlaying = listState.firstVisibleItemIndex == prevTarget && listState.firstVisibleItemScrollOffset == 0
            val selectedByUser = pendingScrollToIndex == uiState.queueIndex
            if (selectedByUser) pendingScrollToIndex = null
            lastIndex = uiState.queueIndex
            val target = scrollTargetForNowPlaying(uiState.queueIndex, uiState.queue.size)
            if (atNowPlaying || selectedByUser) {
                val jumpDistance = abs(target - listState.firstVisibleItemIndex)
                if (shown && jumpDistance <= 10) {
                    listState.animateScrollToItem(target)
                } else {
                    listState.scrollToItem(target)
                }
            }
        }
        // Each time the queue opens, anchor cleanly on "En lecture" so the user sees the active card + maximum upcoming tracks.
        LaunchedEffect(shown) {
            if (shown) {
                pendingScrollToIndex = null
                lastIndex = uiState.queueIndex
                listState.scrollToItem(scrollTargetForNowPlaying(uiState.queueIndex, uiState.queue.size))
            } else {
                pendingScrollToIndex = null
            }
        }
        val coroutineScope = rememberCoroutineScope()
        val nowPlayingTarget = scrollTargetForNowPlaying(uiState.queueIndex, uiState.queue.size)
        val scrolledAwayFromPlaying by remember(nowPlayingTarget) {
            derivedStateOf {
                abs(listState.firstVisibleItemIndex - nowPlayingTarget) >= 2
            }
        }
        val scrolledBelowPlaying by remember(nowPlayingTarget) {
            derivedStateOf { listState.firstVisibleItemIndex > nowPlayingTarget }
        }
        // Taking touches only once it has arrived: the finger that pulled the queue in is still on it, and the list, built under that finger,
        // scrolled with the pull.
        val arrived by remember(slide) { derivedStateOf { !slide.dragging && slide.open && slide.progress >= 1f } }
        val density = LocalDensity.current
        val dismissConnection = remember(slide) {
            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                    if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput && slide.dragging) {
                        slide.dragTo(queueProgressAfterDrag(slide.progress, -available.y, slide.travelPx))
                        return androidx.compose.ui.geometry.Offset(0f, available.y)
                    }
                    return androidx.compose.ui.geometry.Offset.Zero
                }

                override fun onPostScroll(
                    consumed: androidx.compose.ui.geometry.Offset,
                    available: androidx.compose.ui.geometry.Offset,
                    source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
                ): androidx.compose.ui.geometry.Offset {
                    if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput && available.y > 0f) {
                        if (!slide.dragging) slide.beginDrag()
                        slide.dragTo(queueProgressAfterDrag(slide.progress, -available.y, slide.travelPx))
                        return androidx.compose.ui.geometry.Offset(0f, available.y)
                    }
                    return androidx.compose.ui.geometry.Offset.Zero
                }

                override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                    if (slide.dragging) {
                        val upward = -available.y
                        slide.endDrag(queueSettlesOpen(slide.progress, upward, true), upward)
                        return androidx.compose.ui.unit.Velocity(0f, available.y)
                    }
                    return androidx.compose.ui.unit.Velocity.Zero
                }
            }
        }
        QueueList(
            uiState = uiState,
            playerViewModel = viewModel,
            listState = listState,
            userScrollEnabled = arrived,
            // The list is as tall as the screen: its first row rests under the heading, and what scrolls up passes behind it, to the top.
            contentPadding = PaddingValues(
                start = 0.dp,
                end = 0.dp,
                top = with(density) { (slide.abovePx + headingPx).toDp() } + LIST_FADE_TOP,
                bottom = 56.dp + with(density) { behindPx().toDp() },
            ),
            onRowLongClick = onRowLongClick,
            // The rows thin out as they climb: nothing left of them at the very top, whole again from the middle of the heading down (where the first row rests, under it).
            // Completely erase scrolled rows behind the status bar & "File d'attente" header so nothing ever overlaps the title or buttons.
            modifier = Modifier
                .nestedScroll(dismissConnection)
                .queueFadingEdges(
                    clearTopPx = { slide.abovePx + headingPx - 4.dp.roundToPx() },
                    fadeTopBand = 8.dp,
                    bottom = 86.dp,
                    fadeAlpha = { if (shown) fade.value else 0f },
                ),
            dimPlayed = true,
            waveformActive = shown,
            onSelectTrack = { index ->
                pendingScrollToIndex = index
                if (index == uiState.queueIndex) {
                    scrollToTopNonce++
                } else {
                    viewModel.jumpToQueueIndex(index)
                }
            },
        )
        // Floating clear Liquid Glass jump pill when scrolled far away from the playing track.
        val pillEase = remember { androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
        val topOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
        androidx.compose.animation.AnimatedVisibility(
            visible = shown && arrived && scrolledAwayFromPlaying,
            enter = androidx.compose.animation.fadeIn(tween(200, easing = pillEase)) +
                androidx.compose.animation.scaleIn(
                    androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 380f),
                    initialScale = 0.92f,
                    transformOrigin = topOrigin,
                ),
            exit = androidx.compose.animation.fadeOut(tween(150, easing = pillEase)) +
                androidx.compose.animation.scaleOut(tween(150, easing = pillEase), targetScale = 0.94f, transformOrigin = topOrigin),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, slide.abovePx + headingPx + 10.dp.roundToPx()) },
        ) {
            val u = designUnit()
            val accent = rememberPlayerInk()
            Row(
                modifier = Modifier
                    .wispGlassButton(
                        androidx.compose.foundation.shape.RoundedCornerShape(50),
                        onClick = {
                            coroutineScope.launch { listState.animateScrollToItem(nowPlayingTarget) }
                        },
                        clear = true,
                    )
                    .padding(horizontal = u * 28f, vertical = u * 14f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(u * 10f),
            ) {
                Icon(
                    imageVector = CupertinoIcons.ChevronDown,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .size(u * 30f)
                        .graphicsLayer { rotationZ = if (scrolledBelowPlaying) 180f else 0f },
                )
                Text(
                    text = "En lecture",
                    fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(28f),
                    color = vibrantTitle(Color.White),
                )
            }
        }
    }
    // The ground at the head: the rows melt into it behind the heading and the status bar.
    TopGround(
        Modifier.align(Alignment.TopCenter),
        { slide.abovePx + headingPx + 18.dp.roundToPx() },
        strength = 0.56f,
    ) { if (shown) fade.value else 0f }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(feedbackBanner) {
        if (feedbackBanner != null) {
            kotlinx.coroutines.delay(2_200L)
            feedbackBanner = null
        }
    }
    // The heading, in the room's own corner (the box is taller than the room, up to the top of the screen).
    Box(
        Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset(0, slide.abovePx) }
            .onSizeChanged { headingPx = it.height }
            .graphicsLayer {
                // Each glyph and glass button faded as it is drawn, with no layer of its own around the heading (they do not overlap).
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                alpha = if (shown) fade.value else 0f
            },
    ) { QueueHeading(uiState, viewModel, onClose = slide::close, onFeedback = { feedbackBanner = it }) }
    // Subtle inline Liquid Glass confirmation pill (replaces raw Android Toast).
    val bannerEase = remember { androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val bannerOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
    androidx.compose.animation.AnimatedVisibility(
        visible = shown && feedbackBanner != null,
        enter = androidx.compose.animation.fadeIn(tween(200, easing = bannerEase)) +
            androidx.compose.animation.scaleIn(
                androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 380f),
                initialScale = 0.92f,
                transformOrigin = bannerOrigin,
            ),
        exit = androidx.compose.animation.fadeOut(tween(150, easing = bannerEase)) +
            androidx.compose.animation.scaleOut(tween(150, easing = bannerEase), targetScale = 0.94f, transformOrigin = bannerOrigin),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset { IntOffset(0, slide.abovePx + headingPx + 10.dp.roundToPx()) },
    ) {
        val u = designUnit()
        Box(
            modifier = Modifier
                .wispGlassButton(androidx.compose.foundation.shape.RoundedCornerShape(50), onClick = { feedbackBanner = null }, clear = true)
                .padding(horizontal = u * 30f, vertical = u * 14f),
        ) {
            Text(
                text = feedbackBanner.orEmpty(),
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = designSp(28f),
                color = vibrantTitle(Color.White),
            )
        }
    }
    // Progressive dark scrim behind the 5 pill-less transport controls so icons stay razor-crisp while rows scroll behind them.
    QueueBottomScrim(Modifier.align(Alignment.BottomCenter), { behindPx() }) { if (shown) fade.value else 0f }
    }
}

/**
 * Unified Aura queue header:
 *  - Left: pure clear Liquid Glass dismiss chevron + ExtraBold "File d'attente" title + live count & duration subtitle
 *  - Right: Autoplay (similar music) toggle (Album Play/Check filled DoubleRim when active, clear Liquid Glass when off)
 *           + clear Liquid Glass overflow menu (Save as playlist, Shuffle up next, Deduplicate, Clear up next, Clear history)
 */
@Composable
private fun QueueHeading(
    uiState: PlayerUiState,
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val u = designUnit()
    val autoplay = uiState.autoplaySimilar
    val accent = rememberPlayerInk()
    val buttonColors = rememberAlbumButtonColors()
    val actionsMenu = rememberGlassMenuState()

    val cur = uiState.queueIndex.coerceAtLeast(0)
    val upNextCount = (uiState.queue.size - cur - 1).coerceAtLeast(0)
    val historyCount = cur.coerceAtLeast(0)
    val totalRemainingMs = remember(uiState.queue, cur) {
        if (cur !in uiState.queue.indices) 0L
        else (cur until uiState.queue.size).sumOf { uiState.queue[it].durationMs.coerceAtLeast(0L) }
    }
    // Hors du fil de l'interface : il normalise le titre et l'artiste de toute la file (1 695 titres dans « Morceaux »), et compté en
    // composition à chaque changement de file ou de chanson, il prenait ~7 % de ce fil pendant l'ouverture qui suit un « Aléatoire ». Il
    // ne sert qu'à une ligne du menu ⋯, qui le reçoit dès qu'il est prêt.
    val duplicateCount by androidx.compose.runtime.produceState(initialValue = 0, uiState.queue, cur) {
        val queue = uiState.queue
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { countQueueDuplicates(queue, cur) }
    }
    val subtitle = remember(upNextCount, totalRemainingMs) {
        val countLabel = when (upNextCount) {
            0 -> "Dernier titre"
            1 -> "1 titre à suivre"
            else -> "$upNextCount titres à suivre"
        }
        val durLabel = formatQueueDuration(totalRemainingMs)
        if (durLabel.isNotEmpty()) "$countLabel · $durLabel" else countLabel
    }

    val headerButtonSize = u * 82f
    val headerIconSize = u * 38f

    Row(
        // Room above and at the sides so WispJelly press swells never clip against parent bounds.
        Modifier
            .fillMaxWidth()
            .padding(horizontal = QUEUE_ROW_INSET)
            .padding(top = 2.dp, bottom = 6.dp)
            .height(u * 92f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(headerButtonSize).wispGlassButton(CircleShape, onClick = onClose, clear = true),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CupertinoIcons.ChevronDown,
                contentDescription = "Fermer la file d'attente",
                tint = accent,
                modifier = Modifier.size(headerIconSize),
            )
        }
        androidx.compose.foundation.layout.Spacer(Modifier.size(u * 22f))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "File d'attente",
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = designSp(48f),
                lineHeight = designSp(54f),
                color = vibrantTitle(Color.White),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = designSp(26f),
                lineHeight = designSp(32f),
                color = vibrantSubtitle(Color.White.copy(alpha = 0.68f)),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        androidx.compose.foundation.layout.Spacer(Modifier.size(u * 14f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 14f),
        ) {
            // "Lecture automatique de musique similaire": Album Play/Check filled DoubleRim when active, pure clear Liquid Glass when off.
            Box(
                Modifier
                    .size(headerButtonSize)
                    .wispGlassButton(
                        CircleShape,
                        onClick = { viewModel.toggleAutoplaySimilar() },
                        flat = autoplay,
                        flatFill = buttonColors.primaryFill,
                        clear = !autoplay,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (autoplay) DoubleRim(buttonColors.primaryFill)
                Icon(
                    CupertinoIcons.Radio,
                    contentDescription = "Titres similaires : " + if (autoplay) "activés" else "désactivés",
                    tint = if (autoplay) buttonColors.primaryInk else accent,
                    modifier = Modifier.size(headerIconSize),
                )
            }
            // Queue actions menu: Save as playlist, Shuffle up next, Deduplicate, Refresh similar, Clear up next, Clear history.
            Box(
                Modifier
                    .glassMenuAnchor(actionsMenu)
                    .size(headerButtonSize)
                    .wispGlassButton(CircleShape, onClick = { actionsMenu.open() }, clear = true),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    CupertinoIcons.MoreVertical,
                    contentDescription = "Options de la file d'attente",
                    tint = accent,
                    modifier = Modifier.size(headerIconSize),
                )
            }
        }
    }

    DesignMenu(state = actionsMenu, width = 278.dp, shade = 0.24f) {
        val go: (() -> Unit) -> () -> Unit = { action -> { actionsMenu.close(); action() } }
        if (uiState.queue.isNotEmpty()) {
            DesignMenuRow(
                label = "Enregistrer en playlist",
                subtitle = "${(uiState.queue.size - cur).coerceAtLeast(1)} titres",
                icon = CupertinoIcons.PlaylistAdd,
                onClick = go {
                    val seedArtist = uiState.currentTrack?.artist?.substringBefore(',')?.trim().orEmpty()
                    val name = if (seedArtist.isNotEmpty()) "File · $seedArtist" else "File d'attente"
                    viewModel.saveQueueAsPlaylist(name) { savedId ->
                        onFeedback(if (savedId != null) "Playlist « $name » enregistrée" else "Impossible d'enregistrer")
                    }
                },
            )
        }
        if (upNextCount > 1) {
            DesignMenuRow(
                label = "Mélanger la suite",
                icon = CupertinoIcons.Shuffle,
                onClick = go {
                    viewModel.shuffleUpcoming()
                    onFeedback("Suite mélangée")
                },
            )
        }
        if (autoplay) {
            DesignMenuRow(
                label = "Renouveler les similaires",
                icon = CupertinoIcons.Refresh,
                accent = accent,
                onClick = go { viewModel.refreshAutoplaySimilar() },
            )
        }
        if (duplicateCount > 0) {
            DesignMenuRow(
                label = "Supprimer les doublons",
                subtitle = if (duplicateCount == 1) "1 doublon" else "$duplicateCount doublons",
                icon = CupertinoIcons.Check,
                onClick = go {
                    val removed = viewModel.removeDuplicatesInUpcoming()
                    if (removed > 0) onFeedback(if (removed == 1) "1 doublon retiré" else "$removed doublons retirés")
                },
            )
        }
        if (upNextCount > 0 || historyCount > 0) {
            DesignMenuDivider()
        }
        if (upNextCount > 0) {
            DesignMenuRow(
                label = "Vider la suite",
                icon = CupertinoIcons.Delete,
                onClick = go { viewModel.clearUpcoming() },
            )
        }
        if (historyCount > 0) {
            DesignMenuRow(
                label = "Effacer l'historique",
                subtitle = if (historyCount == 1) "1 titre" else "$historyCount titres",
                icon = CupertinoIcons.ClockFilled,
                onClick = go { viewModel.clearHistory() },
            )
        }
    }
}

private fun formatQueueDuration(totalMs: Long): String {
    val totalMin = (totalMs / 60_000L).toInt()
    if (totalMin <= 0) return ""
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h} h ${m.toString().padStart(2, '0')}" else "$m min"
}

/** Progressive dark gradient behind the 5 pill-less bottom transport controls for high icon contrast during scroll. */
@Composable
private fun QueueBottomScrim(modifier: Modifier, extraBelowPx: () -> Int, alpha: () -> Float) {
    Box(
        modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val h = (extraBelowPx() * 1.95f).toInt().coerceAtMost(constraints.maxHeight + extraBelowPx())
                val bleed = 48.dp.roundToPx()
                val w = constraints.maxWidth + 2 * bleed
                val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h))
                layout(constraints.maxWidth, p.height) { p.place(-bleed, 0) }
            }
            .graphicsLayer { this.alpha = alpha() }
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.28f to Color.Black.copy(alpha = 0.24f),
                    0.62f to Color.Black.copy(alpha = 0.58f),
                    1f to Color.Black.copy(alpha = 0.86f),
                ),
            ),
    )
}

/**
 * Queue-specific edge mask: completely clears everything behind the status bar and the "File d'attente" header
 * (`0..clearTopPx` = transparent), ramps smoothly to full opacity right below the header (`fadeTopBand`), and
 * softly melts rows above the bottom transport controls (`bottom`).
 */
private fun Modifier.queueFadingEdges(
    clearTopPx: androidx.compose.ui.unit.Density.() -> Int,
    fadeTopBand: androidx.compose.ui.unit.Dp,
    bottom: androidx.compose.ui.unit.Dp,
    fadeAlpha: () -> Float = { 1f },
): Modifier = this
    .graphicsLayer {
        val a = fadeAlpha()
        alpha = a
        compositingStrategy = if (a > 0f) {
            androidx.compose.ui.graphics.CompositingStrategy.Offscreen
        } else {
            androidx.compose.ui.graphics.CompositingStrategy.Auto
        }
    }
    .drawWithCache {
        val clearTop = clearTopPx().toFloat().coerceAtLeast(0f)
        val topEnd = (clearTop + fadeTopBand.toPx()).coerceAtLeast(clearTop + 1f)
        val fadeBottom = bottom.toPx()
        val clearFrac = (clearTop / topEnd).coerceIn(0f, 0.98f)
        val topMask = androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Color.Transparent,
            clearFrac to Color.Transparent,
            1f to Color.Black,
            startY = 0f,
            endY = topEnd,
        )
        val bottomMask = androidx.compose.ui.graphics.Brush.verticalGradient(
            colors = listOf(Color.Black, Color.Transparent),
            startY = size.height - fadeBottom,
            endY = size.height,
        )
        onDrawWithContent {
            if (fadeAlpha() <= 0f) return@onDrawWithContent
            drawContent()
            drawRect(brush = topMask, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            drawRect(brush = bottomMask, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }
    }

/**
 * Melts the list into the page at its two ends instead of cutting it: the rows fade out over [top] under the heading and over [bottom]
 * above the buttons. An offscreen layer and a mask: the list is composited once and erased towards its edges.
 */
internal fun Modifier.fadingEdges(
    top: androidx.compose.ui.unit.Dp,
    bottom: androidx.compose.ui.unit.Dp,
    /** The whole list's opacity, applied to the layer the fade already needs. */
    fadeAlpha: () -> Float = { 1f },
    /** How much of [bottom] is used, from 0 to 1 (the lyrics' full screen takes the fade at the foot back to a light one). */
    bottomScale: () -> Float = { 1f },
): Modifier = this
    .graphicsLayer {
        val a = fadeAlpha()
        alpha = a
        // No layer of its own while it is not seen (alpha 0): the lyrics and the queue are built ahead, hidden, and their offscreen layer
        // (as tall as the list, which follows the player's card) was rendered again, every row in it, at each frame of the card's trip.
        compositingStrategy = if (a > 0f) {
            androidx.compose.ui.graphics.CompositingStrategy.Offscreen
        } else {
            androidx.compose.ui.graphics.CompositingStrategy.Auto
        }
    }
    // The two masks are made when the size or the foot's fade changes, not on every frame the list draws (it draws on every frame of a scroll).
    .drawWithCache {
        val fadeTop = top.toPx()
        val fadeBottom = bottom.toPx() * bottomScale().coerceIn(0.2f, 1f)
        // Not a straight ramp: all but clear over the first half, so that what shows of the row above the first one (in the room the list leaves) is faint,
        // and whole again at the end of it, where the first row stands.
        val topMask = androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Color.Transparent,
            0.5f to Color.Black.copy(alpha = 0.06f),
            0.8f to Color.Black.copy(alpha = 0.45f),
            1f to Color.Black,
            startY = 0f,
            endY = fadeTop,
        )
        val bottomMask = androidx.compose.ui.graphics.Brush.verticalGradient(
            colors = listOf(Color.Black, Color.Transparent),
            startY = size.height - fadeBottom,
            endY = size.height,
        )
        onDrawWithContent {
            // Not seen: nothing is drawn, so nothing in it is drawn again while it waits.
            if (fadeAlpha() <= 0f) return@onDrawWithContent
            drawContent()
            drawRect(brush = topMask, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            drawRect(brush = bottomMask, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }
    }

/** Les titres après [cur] qui répètent une chanson déjà présente (même id, ou même titre et artiste normalisés). */
internal fun countQueueDuplicates(queue: List<com.ikko.aura.data.model.Track>, cur: Int): Int {
    if (cur < 0 || cur >= queue.lastIndex) return 0
    val seenIds = HashSet<String>()
    val seenCanon = HashSet<String>()
    queue.getOrNull(cur)?.let { c ->
        seenIds += c.id
        seenCanon += com.ikko.aura.reco.TrackIdentity.key(c.title, c.artist)
    }
    var dupes = 0
    for (i in cur + 1 until queue.size) {
        val t = queue[i]
        val canon = com.ikko.aura.reco.TrackIdentity.key(t.title, t.artist)
        if (!seenIds.add(t.id) || !seenCanon.add(canon)) dupes++
    }
    return dupes
}
