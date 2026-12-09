package com.ikko.aura.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ikko.aura.data.model.Track
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraMotion
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.ikko.aura.ui.theme.LibraryTypography
import com.ikko.aura.ui.theme.LocalCoverColors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlinx.coroutines.launch

// Corners about a quarter of the pill's height, as in the reference: a rounded rectangle, not a stadium.
private const val RIM_STRENGTH = 0.55f

private val PillShape = RoundedCornerShape(16.dp)

// Proportions taken from iOS's mini player, scaled to this screen's width (the two are the same
// width once the screen margins are the same fraction of it, which is what makes the ratios carry
// over): a capsule 46dp tall, artwork 30dp, text set at 12sp.
internal val PILL_HEIGHT = 64.dp
/** How far above the screen's foot (over the navigation bar's inset) the floating mini player stands. */
internal val MINI_PLAYER_FOOT_GAP = 10.dp
private val ART_SIZE = 50.dp
private val ART_SHAPE = RoundedCornerShape(12.dp)
// 7 dp rather than the spec's 5: at 5 the cover's corners ran into the curve of the pill's end and were
// clipped by it, most of all at the bottom-left, where the pill's rim highlight also lies over them.
private val START_INSET = 7.dp
private val ART_TEXT_GAP = 10.dp
private val END_INSET = 17.7.dp

// The transport glyphs are drawn in a 22dp box, centred, so play and pause sit on the same axis.
private val GLYPH_SIZE = 30.dp
private val GLYPH_GAP = 22.dp

// The two glyphs are drawn apart, but the taps are not: each keeps a zone as wide as the glyph
// plus its share of the gap on either side, and the boundary between them is the midpoint.
private val NEXT_ZONE = END_INSET + GLYPH_SIZE + GLYPH_GAP / 2
private val PLAY_ZONE = NEXT_ZONE + GLYPH_SIZE + GLYPH_GAP

/**
 * The pill is made of the player's own liquid glass (see [LiquidGlassPanel]): what scrolls beneath it
 * is refracted at its edge, blurred and lifted in colour, and its rim is the same lit edge the
 * player's tiles have. Its darkening matches theirs, so it reads as one of them.
 *
 * What it samples is the page's own content, not the background — the background lives on a surface
 * of its own behind the window, out of reach of any effect — so over an empty stretch of page it is
 * clear glass with its rim, and over rows and covers it bends them.
 */
// Neutral: black, no hue (it was a navy), over what is behind it at its own colours (see [LiquidGlassPanel]'s vibrant).
private val PillGlassTint = Color.Black
private const val PILL_GLASS_ALPHA = 0.18f

/**
 * Deeper than the player's own 8dp: the player's panels sit over a smooth backdrop, the pill over
 * rows of text and covers, and white type on top of those has to stay readable when a pale cover
 * scrolls beneath it.
 */
private const val PILL_BLUR_DP = 16f

private const val HALO_MS = 720
private const val PRESSED_SCALE = 1.045f
private const val GLYPH_SWAP_MS = 120

/**
 * The mini player. Two buttons sit at the right — play/pause, then next — and **everywhere else opens the player**.
 * Swipe left/right moves through the queue, swipe up opens the player too.
 *
 * Zones are derived from the laid-out width inside the gesture handler rather than from clickable
 * children, so a single pointer handler owns taps and drags and the two can't fight over a gesture
 * that starts as a press and becomes a swipe.
 */
@Composable
fun GlassPlayerPill(
    track: Track,
    queueIndex: Int,
    isPlaying: Boolean,
    albumTheme: AlbumTheme = com.ikko.aura.ui.theme.LocalNowPlayingTheme.current.value,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /**
     * The finger has been down on the part of the pill that opens the player for [PREWARM_AFTER_MS] and is still there:
     * the player can begin to be built now, while the tap finishes, instead of after it. [onPrewarmCancel] if the
     * gesture turned out to be something else (a swipe to another track, a press let go off the pill).
     */
    onPrewarm: () -> Unit = {},
    onPrewarmCancel: () -> Unit = {},
    /** A pull up on the pill: started, then how far up it has gone as a fraction of the screen's height, then let go ([commit]: carry on up). */
    onOpenDragStart: () -> Unit = {},
    onOpenDrag: (Float) -> Unit = {},
    onOpenDragEnd: (Boolean, Float) -> Unit = { _, _ -> },
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val scope = rememberCoroutineScope()
    // Non-snapshot refs: read strictly inside gesture handlers so press/drag never triggers full pill recompositions.
    val prewarmed = remember { booleanArrayOf(false) }
    val travel = remember { floatArrayOf(0f) }
    val dragging = remember { booleanArrayOf(false) }
    // Direction of the last track switch (+1 = next / swipe left, -1 = previous / swipe right).
    val slideDir = remember { intArrayOf(1) }
    val prevQueueIndex = remember { intArrayOf(queueIndex) }
    if (queueIndex != prevQueueIndex[0]) {
        if (queueIndex > prevQueueIndex[0]) slideDir[0] = 1
        else if (queueIndex < prevQueueIndex[0]) slideDir[0] = -1
        prevQueueIndex[0] = queueIndex
    }

    // The press of every glass control of the app (the buttons, the search bar): it swells and lights up under the finger, leans and
    // stretches towards a finger that drags it, and springs back when let go.
    val jelly = rememberWispJelly()
    val pillSheetCard = com.ikko.aura.LocalSheetCard.current
    androidx.compose.runtime.SideEffect { pillSheetCard.pillJelly = jelly }

    val motion = LocalPageMotion.current
    // The recorded press of the transport glyphs, on the pill's two: a soft round halo under the finger and, on "next", the
    // two triangles running one slot along; the play / pause glyph sinks a little and morphs.
    val playHalo = remember { Animatable(0f) }
    val nextHalo = remember { Animatable(0f) }
    // Felt as on the player: a song changing, playback starting or stopping. The gestures below are set up once: they read these.
    val pillHaptics = rememberHaptics()
    val playingNow = androidx.compose.runtime.rememberUpdatedState(isPlaying)
    val chase = remember { Animatable(1f) }
    val playMorph by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 540f),
        label = "pill-play-morph",
    )
    // Match the full-screen player's vibrant ink immediately (0 ms delay, zero color-fade lag) from the playing track's theme.
    // Keep a single stable MutableState holder so track changes never invalidate rememberPageVibrantInk's cache.
    val liveThemeState = remember { mutableStateOf<AlbumTheme?>(albumTheme) }
    androidx.compose.runtime.SideEffect {
        if (liveThemeState.value != albumTheme) liveThemeState.value = albumTheme
    }
    val pillInk = com.ikko.aura.ui.theme.rememberPageVibrantInk(liveThemeState, waiting = false)
    val accent = pillInk.title
    val subtitleColor = pillInk.subtitle
    // The app's glass (wispGlass), with its press (the jelly): the same as the buttons and the search bar.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(PILL_HEIGHT)
            .graphicsLayer {
                val w = motion?.takeIf { !it.reduceMotion }
                    ?.let { min(abs(it.velocity) / PageMotionSpec.PLAYER_STRETCH_FULL_AT_PAGES_S, 1f) } ?: 0f
                if (w > 0.001f) {
                    scaleX = 1f + PageMotionSpec.PLAYER_STRETCH_X * w
                    scaleY = 1f - PageMotionSpec.PLAYER_STRETCH_Y * w
                }
            }
            .wispGlass(PillShape, jelly = jelly, backdrop = LocalAuraBackdrop.current, resolutionScale = 0.75f)
            .clip(PillShape)
            .sheen(
                // The light slides across as the pages travel between two neighbours: 0 at one, 1 at the other.
                position = { val p = motion?.p ?: 0f; 1.3f - 1.7f * (p - kotlin.math.floor(p)).coerceIn(-0.2f, 1.2f) },
                strength = { val m = motion; if (m == null || m.reduceMotion || !m.inTransit) 0f else 1f },
            )
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(Unit) {
                            // Watches, and takes nothing: the finger's path, for the prewarm decision above.
                            awaitPointerEventScope {
                                while (true) {
                                    val change = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull() ?: continue
                                    when {
                                        change.pressed && !change.previousPressed -> travel[0] = 0f
                                        change.pressed -> travel[0] += (change.position - change.previousPosition).getDistance()
                                    }
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            val nextZoneStart = size.width - NEXT_ZONE.toPx()
                            val playZoneStart = size.width - PLAY_ZONE.toPx()
                            detectTapGestures(
                                onPress = { offset ->
                                    PillPageFreeze.freezeFor(280L)
                                    val zone = when {
                                        offset.x >= nextZoneStart -> 2
                                        offset.x >= playZoneStart -> 1
                                        else -> 0
                                    }
                                    if (zone == 1) {
                                        scope.launch { playHalo.snapTo(HALO_ALPHA) }
                                    }
                                    if (zone == 2) {
                                        scope.launch { nextHalo.snapTo(HALO_ALPHA) }
                                        scope.launch {
                                            chase.snapTo(0f)
                                            chase.animateTo(1f, tween(CHASE_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                                        }
                                    }
                                    // Only on the part that opens the player, and only once the finger has stayed: a press that is
                                    // about to become a swipe has usually moved by then.
                                    val prewarm = if (offset.x < playZoneStart) {
                                        scope.launch {
                                            kotlinx.coroutines.delay(PREWARM_AFTER_MS)
                                            if (!dragging[0] && travel[0] <= PREWARM_MAX_TRAVEL.toPx()) {
                                                prewarmed[0] = true
                                                onPrewarm()
                                            }
                                        }
                                    } else null
                                    // The glass's own press (the jelly) in place of the pill's former shrink and halo: one press, as on
                                    // every glass control.
                                    jelly.down(offset)
                                    val released = tryAwaitRelease()
                                    // Let go here, or (the finger went on into a swipe) by the swipe when it ends.
                                    if (released || !dragging[0]) {
                                        if (zone != 0 || dragging[0]) PillPageFreeze.freezeFor(280L)
                                        jelly.release()
                                    }
                                    prewarm?.cancel()
                                    if (zone == 1) scope.launch { playHalo.animateTo(0f, tween(HALO_FADE_MS)) }
                                    if (zone == 2) scope.launch { nextHalo.animateTo(0f, tween(HALO_FADE_MS)) }
                                },
                                onTap = { offset ->
                                    prewarmed[0] = false // a tap on the opening part confirms what the press began
                                    when {
                                        offset.x >= nextZoneStart -> { pillHaptics.perform(Haptic.Skip); PillPageFreeze.freezeFor(280L); slideDir[0] = 1; onNext() }
                                        offset.x >= playZoneStart -> {
                                            pillHaptics.perform(if (playingNow.value) Haptic.Pause else Haptic.Play)
                                            PillPageFreeze.freezeFor(280L)
                                            onTogglePlay()
                                        }
                                        else -> { PillPageFreeze.unfreeze(); onOpen() }
                                    }
                                },
                            )
                        }
                        .pointerInput(Unit) {
                            // One drag detector for both axes: the horizontal one changes track; the one that goes up pulls the
                            // player up under the finger, exactly as the docked bar does.
                            val threshold = 40.dp.toPx()
                            val flickVelX = 450.dp.toPx()
                            val flickMinX = 12.dp.toPx()
                            val slop = 6.dp.toPx()
                            val commitDistance = 120.dp.toPx()
                            val flickMin = 10.dp.toPx()
                            var dx = 0f
                            var dy = 0f
                            var vertical: Boolean? = null
                            var pulling = false
                            val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                            detectDragGestures(
                                onDragStart = { PillPageFreeze.freezeFor(280L); dx = 0f; dy = 0f; vertical = null; pulling = false; tracker.resetTracking(); dragging[0] = true },
                                onDragEnd = {
                                    dragging[0] = false
                                    if (!pulling) PillPageFreeze.freezeFor(280L)
                                    jelly.release()
                                    val wasPrewarmed = prewarmed[0]
                                    prewarmed[0] = false
                                    if (pulling) {
                                        val vy = tracker.calculateVelocity().y
                                        pulling = false
                                        val up = -dy
                                        val opens = up >= commitDistance || (vy < -FLICK_PX_S && up >= flickMin)
                                        // Pulled far or fast enough to open the player: felt as a threshold crossed.
                                        if (opens) pillHaptics.perform(Haptic.Threshold)
                                        onOpenDragEnd(opens, vy)
                                        return@detectDragGestures
                                    }
                                    val vx = tracker.calculateVelocity().x
                                    when {
                                        vertical == false && (dx <= -threshold || (vx <= -flickVelX && dx <= -flickMinX)) -> {
                                            if (wasPrewarmed) onPrewarmCancel()
                                            PillPageFreeze.freezeFor(280L)
                                            pillHaptics.perform(Haptic.Skip)
                                            slideDir[0] = 1
                                            onNext()
                                        }
                                        vertical == false && (dx >= threshold || (vx >= flickVelX && dx >= flickMinX)) -> {
                                            if (wasPrewarmed) onPrewarmCancel()
                                            PillPageFreeze.freezeFor(280L)
                                            pillHaptics.perform(Haptic.Skip)
                                            slideDir[0] = -1
                                            onPrevious()
                                        }
                                        else -> if (wasPrewarmed) onPrewarmCancel()
                                    }
                                },
                                onDragCancel = {
                                    dragging[0] = false
                                    jelly.release()
                                    if (pulling) { pulling = false; onOpenDragEnd(false, 0f) }
                                    if (prewarmed[0]) { prewarmed[0] = false; onPrewarmCancel() }
                                },
                            ) { change, drag ->
                                dx += drag.x
                                dy += drag.y
                                tracker.addPointerInputChange(change)
                                // The glass leans and stretches towards the finger, whichever way it goes.
                                jelly.move(change.position)
                                if (vertical == null && hypot(dx, dy) > slop) {
                                    vertical = abs(dy) > abs(dx)
                                    // Cancel full-screen player prewarm immediately on horizontal track swipe so NowPlaying never wakes up offscreen.
                                    if (vertical == false && prewarmed[0]) {
                                        prewarmed[0] = false
                                        onPrewarmCancel()
                                    }
                                }
                                if (vertical == true && dy < 0f) {
                                    if (!pulling) {
                                        pulling = true
                                        PillPageFreeze.unfreeze()
                                        onOpenDragStart()
                                    }
                                    onOpenDrag(-dy / view.height.coerceAtLeast(1).toFloat())
                                }
                                change.consume()
                            }
                        }
                } else {
                    Modifier
                },
            ),
    ) {
    Row(
        modifier = Modifier.fillMaxSize().padding(start = START_INSET, end = END_INSET),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Double-buffered persistent 2-slot simultaneous crossfade (150ms):
        // zero empty gap ("trou") between tracks, zero AnimatedContent tear-down/recreation,
        // and pure GPU alpha blending at 96 Hz even during rapid spam.
        var slot0 by remember { mutableStateOf(track) }
        var slot1 by remember { mutableStateOf<Track?>(null) }
        var activeSlot by remember { mutableIntStateOf(0) }
        var outStartAlpha by remember { mutableFloatStateOf(0f) }
        val crossfade = remember { Animatable(1f) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.LaunchedEffect(track.id) {
            val currentShown = if (activeSlot == 0) slot0 else slot1
            if (currentShown?.id == track.id) {
                if (activeSlot == 0) slot0 = track else slot1 = track
                return@LaunchedEffect
            }
            outStartAlpha = crossfade.value
            val nextSlot = 1 - activeSlot
            if (nextSlot == 0) slot0 = track else slot1 = track
            activeSlot = nextSlot
            crossfade.snapTo(0f)
            crossfade.animateTo(1f, tween(150))
        }
        val pillSheet = com.ikko.aura.LocalSheetCard.current
        val pillMarquee by remember(pillSheet) {
            androidx.compose.runtime.derivedStateOf { pillSheet.owner == null && !pillSheet.holding }
        }
        val artTargetDp = with(density) { 192.toDp() }
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(androidx.compose.ui.graphics.RectangleShape),
            contentAlignment = Alignment.CenterStart,
        ) {
            @Composable
            fun TrackSlotRow(shown: Track, slotIndex: Int) {
                val isActive = activeSlot == slotIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val p = crossfade.value
                            val a = if (isActive) p else outStartAlpha * (1f - p)
                            alpha = a
                            val animating = (p < 0.999f && a > 0.001f) || (isActive && jelly.isDeformed)
                            compositingStrategy = if (animating) {
                                androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                            } else {
                                androidx.compose.ui.graphics.CompositingStrategy.Auto
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AlbumArt(
                        uri = shown.artworkUri,
                        contentDescription = shown.album,
                        shape = ART_SHAPE,
                        modifier = Modifier
                            .size(ART_SIZE)
                            .then(if (isActive) Modifier.morphAnchor(MorphAnchor.ART, inPill = true) else Modifier),
                        // Match PlayerViewModel's PALETTE_SIZE_PX (192px) so pill cover & palette extraction
                        // share the exact same SingleFlight + RAM cache entry (zero double-decodes during spam).
                        targetSizeDp = artTargetDp,
                        cacheKey = shown.albumId.toString(),
                        allowDerive = true,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = ART_TEXT_GAP, end = ART_TEXT_GAP),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val shownCredits = rememberCredits(shown)
                        val shownTitle = remember(shown.title) { com.ikko.aura.reco.TrackCredits.cleanTitle(shown.title) }
                        val shownArtistLine = remember(shown.title, shown.artist, shownCredits) {
                            com.ikko.aura.reco.TrackCredits.libraryLine(shown.title, shown.artist, shownCredits)
                        }
                        val runMarquee = isActive && pillMarquee
                        Text(
                            text = shownTitle,
                            style = LibraryTypography.PlayerTitle,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (isActive) Modifier.morphAnchor(MorphAnchor.TITLE, inPill = true) else Modifier)
                                .basicMarquee(iterations = if (runMarquee) 1 else 0),
                        )
                        Text(
                            text = shownArtistLine,
                            style = LibraryTypography.PlayerArtist,
                            color = subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                // An artist in another script than Latin, Greek or Cyrillic weighs low and read further from the title: lifted a
                                // little, before the anchor so the travelling copy starts where it is drawn.
                                .offset(y = if (PlayerMorph.artistNeedsLift(shownArtistLine)) (-2).dp else 0.dp)
                                .then(if (isActive) Modifier.morphAnchor(MorphAnchor.ARTIST, inPill = true) else Modifier)
                                .basicMarquee(iterations = if (runMarquee) 1 else 0),
                        )
                    }
                }
            }
            TrackSlotRow(slot0, 0)
            slot1?.let { TrackSlotRow(it, 1) }
        }

        // Not IconButtons: their own clickable would compete with the pill-wide pointer handler
        // for gestures that start here and turn into a swipe. Their tap zones are handled above;
        // these only draw the glyphs.
        Box(
            modifier = Modifier.size(GLYPH_SIZE).morphAnchor(MorphAnchor.PLAY, inPill = true).drawBehind {
                val a = playHalo.value
                if (a > 0.002f) drawCircle(Color.White.copy(alpha = a), radius = size.minDimension * 0.95f)
            },
            contentAlignment = Alignment.Center,
        ) {
            // The press's sink, read inside the layers below: the halo fading out redraws the glyphs, it does not recompose them.
            val sink = { 1f - 0.12f * (playHalo.value / HALO_ALPHA).coerceIn(0f, 1f) }
            Icon(
                imageVector = CupertinoIcons.Play,
                contentDescription = if (isPlaying) null else "Lecture",
                tint = accent,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val sc = (1f - 0.65f * playMorph) * sink()
                    scaleX = sc; scaleY = sc; alpha = 1f - playMorph
                },
            )
            Icon(
                imageVector = CupertinoIcons.Pause,
                contentDescription = if (isPlaying) "Pause" else null,
                tint = accent,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val sc = (0.35f + 0.65f * playMorph) * sink()
                    scaleX = sc; scaleY = sc; alpha = playMorph
                },
            )
        }
        Spacer(Modifier.width(GLYPH_GAP))
        Box(
            modifier = Modifier.size(GLYPH_SIZE).morphAnchor(MorphAnchor.NEXT, inPill = true).drawBehind {
                val a = nextHalo.value
                if (a > 0.002f) drawCircle(Color.White.copy(alpha = a), radius = size.minDimension * 0.95f)
            },
        ) {
            SkipGlyph(
                forward = true,
                color = accent,
                progress = { chase.value },
                modifier = Modifier.fillMaxSize().semantics { contentDescription = "Titre suivant" },
            )
        }
    }
    }
}

/** A release faster than this is a flick: it goes the way it was thrown, whatever the distance. */
private const val FLICK_PX_S = 350f

/** How long a finger stays on the opening part of the pill before the player starts to be built. */
private const val PREWARM_AFTER_MS = 120L

/** A finger that has moved more than this by then is going somewhere else, and the player is not started. */
private val PREWARM_MAX_TRAVEL = 3.dp
