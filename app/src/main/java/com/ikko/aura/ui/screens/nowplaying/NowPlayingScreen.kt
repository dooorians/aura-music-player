package com.ikko.aura.ui.screens.nowplaying

import androidx.compose.animation.core.VectorConverter
import com.ikko.aura.ui.components.morphAnchor
import com.ikko.aura.ui.components.morphChromeMotion
import com.ikko.aura.ui.components.wispGlassButton
import com.ikko.aura.ui.components.pressScale
import androidx.compose.foundation.layout.aspectRatio
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.AuroraRenderer
import com.ikko.aura.ui.components.neutralArt
import com.ikko.aura.ui.components.AURORA_W
import com.ikko.aura.ui.components.AURORA_PIXELS
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.backdrop.GlassSettle
import com.ikko.aura.ui.components.backdrop.LocalGlassSettle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.snapshotFlow
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.toIntSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.lyrics.LyricLine
import com.ikko.aura.data.model.AudioOutput
import com.ikko.aura.data.model.AudioOutputState
import com.ikko.aura.data.model.AudioOutputType
import com.ikko.aura.data.model.Track
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.streamedAlbumRoute
import com.ikko.aura.navigation.streamedArtistRoute
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.backdrop.backdrops.layerBackdrop
import com.ikko.aura.ui.components.backdrop.backdrops.LayerBackdrop
import com.ikko.aura.ui.components.LocalAuraBackdrop
import com.ikko.aura.ui.components.AlbumArtCache
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.ikko.aura.ui.components.AURORA_H
import com.ikko.aura.ui.components.AlbumTheme
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.auraMenuSurface
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.SweepLyricLine
import com.ikko.aura.ui.components.WavyProgressBar
import com.ikko.aura.ui.components.indexAt
import com.ikko.aura.ui.components.rememberLiveLyricClock
import com.ikko.aura.ui.components.LiquidGlassPanel
import com.ikko.aura.ui.components.horizontalEdgeBlur
import com.ikko.aura.ui.components.DesignMenu
import com.ikko.aura.ui.components.DesignMenuDivider
import com.ikko.aura.ui.components.DesignMenuRow
import com.ikko.aura.ui.components.GlassMenuState
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.glassSurface
import com.ikko.aura.ui.components.rememberGlassMenuState
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.components.rememberPlayerInk
import com.ikko.aura.ui.components.SkipGlyph
import com.ikko.aura.ui.components.HALO_ALPHA
import com.ikko.aura.ui.components.HALO_FADE_MS
import com.ikko.aura.ui.components.CHASE_MS
import com.ikko.aura.ui.theme.AuraMotion
import com.ikko.aura.ui.components.FillableIcon
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.LyricsUiState
import com.ikko.aura.viewmodel.LyricsViewModel
import com.ikko.aura.viewmodel.PlayerUiState
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.keyAt
import com.ikko.aura.viewmodel.RepeatMode
import kotlin.math.abs
import kotlin.math.hypot
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture

private val PanelShape = RoundedCornerShape(24.dp)
private val ButtonShape = RoundedCornerShape(20.dp)
private val ChipShape = RoundedCornerShape(50)

private val SCREEN_PADDING = 16.dp

/** The gap between the groups of the player's controls: the bar and its lyric, the transport, the utility row. */
private val GROUP_GAP = 6.dp

/**
 * The touch area of the playback controls, made for a thumb: as tall as the glyphs' neighbourhood allows, side by side with no
 * gap between them, and reaching down to the bottom edge. The extra is mostly *above* the glyphs, because that is where the
 * finger lands. The glyphs sit 69 design px above the row's bottom, as drawn.
 */
private val TRANSPORT_HEIGHT = 96.dp

/**
 * How much further up the row's top edge is than it was (56 dp tall, 12 dp clear below it). The things above it are drawn
 * that much lower than they are laid out, so the extra touch area grows up over the room under the time labels rather than
 * pushing the bar, the lyrics and the title up.
 */
private val TRANSPORT_EXTRA = TRANSPORT_HEIGHT - 56.dp - 12.dp
/** A flick's speed, in px/s, standing in for "fast enough" when a swipe is counted by its length. */
private const val FLICK_PX_S = 2000f

/** How far the names rise as they leave. */
private val QUEUE_NAMES_RISE = 24.dp

/** How far the lyric line and the bar sink towards the buttons as they leave. */
private val QUEUE_BARS_DROP = 28.dp

/** How far the bar and the buttons sink as they leave for the lyrics' full screen. */
private val LYRICS_FULL_DROP = 36.dp

/** How dark the ground is when the queue is all the way in. */
private const val QUEUE_SCRIM_ALPHA = 0.24f

/** How far a transport button sinks under the finger. */
private const val PRESSED_SCALE = 0.96f

/** What the card is doing: one animation at a time, keyed on this. */
private enum class SheetPhase { Settled, Closing, Away }

/** How visible the card is while it renders unseen before showing: enough to be rendered, not to be seen. */
private const val WARMING_ALPHA = 0.01f

/** The player while prewarmed under the finger: recorded but not rendered (any alpha above 0 rendered the whole player offscreen, 3-5 ms of the GPU on the frames right after the tap). */
private const val PREWARM_ALPHA = 0f

/** How long a prewarm with no tap and no cancel keeps the player drawn. */
private const val PREWARM_TIMEOUT_MS = 1500L

/** The longest a closing card waits for the page under it to be composed again before it goes down anyway. */
private const val PAGE_WAIT_MS = 250L

/** The longest the card waits, hidden, for the player to draw before it shows anyway. */
private const val READY_TIMEOUT_MS = 400L

@Composable
fun NowPlayingScreen(
    navController: NavHostController,
    viewModel: PlayerViewModel = hiltViewModel(),
    lyricsViewModel: LyricsViewModel = hiltViewModel(),
    /** True when this screen is being opened from the mini player, so its card should rise into place. */
    sheetOpening: Boolean = false,
    /** True while it is being closed back to the mini player, so its card should sink to it. */
    sheetClosing: Boolean = false,
    /** True while it leaves for a page of its own rather than for the mini player. */
    leavingSideways: Boolean = false,
    /** True while the sideways depth/glide animation is in flight (keeps glass buttons settled). */
    sidewaysAnimating: Boolean = false,
    /** The shared card; see below. */
    sheetCard: com.ikko.aura.SheetCard = remember { com.ikko.aura.SheetCard() },
    /** True when the player is active (open, opening, closing, or under a sideways destination). */
    active: Boolean = true,
    /** Called when the user swipes down or presses Back to close the player to the pill. */
    onRequestClose: () -> Unit = { navController.popBackStack() },
    /** Called once the close-to-pill animation has finished and released the card. */
    onClosed: () -> Unit = {},
    /** Called when navigating from the player to one of its own destinations (Queue, Lyrics, Album, Artist). */
    onNavigateFromPlayer: (String) -> Unit = { navController.navigate(it) },
) {
    val liveActive = active || sheetCard.owner != null || sheetCard.prewarming
    val uiState by viewModel.uiState.collectWhileActive(liveActive)
    val lyricsState by lyricsViewModel.uiState.collectWhileActive(liveActive)
    val isLiked by viewModel.isLiked.collectWhileActive(liveActive)
    val albumScope = androidx.compose.runtime.rememberCoroutineScope()
    val composeView = androidx.compose.ui.platform.LocalView.current
    val albumContext = androidx.compose.ui.platform.LocalContext.current
    val heroState = com.ikko.aura.ui.components.LocalHero.current
    val heroTitleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
    val heroSubAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
    val titleLarge = MaterialTheme.typography.titleLarge
    val bodyLarge = MaterialTheme.typography.bodyLarge
    val heroTitleSize = designSp(60f)
    val heroTitleLine = designSp(68f)
    val heroTitleSpacing = designSp(60f * -0.02f)
    val heroSubSize = designSp(38f)
    val heroSubLine = designSp(46f)
    // Written exactly as the player writes them (no shadow), so that the copy leaves without a seam. And laid out as it lays them: the names are one
    // line, cut at the edge (they scroll), so the copy of a long title does not show on two lines for the moment of the trip.
    val heroTitleStyle = remember(titleLarge, heroTitleSize, heroTitleLine, heroTitleSpacing) {
        titleLarge.copy(
            fontWeight = FontWeight.ExtraBold, fontSize = heroTitleSize, lineHeight = heroTitleLine,
            letterSpacing = heroTitleSpacing,
        )
    }
    val heroSubStyle = remember(bodyLarge, heroSubSize, heroSubLine) {
        bodyLarge.copy(
            fontWeight = FontWeight.Bold, fontSize = heroSubSize, lineHeight = heroSubLine,
        )
    }
    val groundPicture = remember { androidx.compose.runtime.mutableStateOf<GroundPicture?>(null) }
    // Each time the player comes back from a page it opened, the parts that keep changing while it is away (the line
    // being sung, the progress, the toolbar's states) are built again: kept as they were, they came back blank for a third
    // of a second, until their next tick redrew them.
    var backEpoch by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val wasLeavingSidewaysRef = remember { booleanArrayOf(false) }
    if (wasLeavingSidewaysRef[0] && !leavingSideways) {
        backEpoch++
    }
    wasLeavingSidewaysRef[0] = leavingSideways
    // The player is lit the way an album's page is: by the colours of its own cover (its theme), the very ink and accent of those pages, and made in the
    // composition that changes the cover, so nothing is seen in between.
    val playerTheme = remember { mutableStateOf<com.ikko.aura.ui.components.AlbumTheme?>(uiState.albumTheme) }
    playerTheme.value = uiState.albumTheme
    val playerInk = com.ikko.aura.ui.theme.rememberPageVibrantInk(playerTheme, waiting = false)
    // The words that leave for a page start as the player's own: the same ink, not a colour of their own.
    // The ground's cover is a picture of the whole screen; the copy starts as that very picture.
    fun groundCoverRect(): androidx.compose.ui.geometry.Rect {
        val dm = albumContext.resources.displayMetrics
        val top = GROUND_COVER_TOP * (dm.widthPixels / 1080f)
        return androidx.compose.ui.geometry.Rect(0f, top, dm.widthPixels.toFloat(), top + dm.widthPixels)
    }
    fun startAlbumTrip(playing: Track, albumId: Long): Boolean = heroState.beginFromPlayer(
        anyOfKind = YtmLibrary.isStreamed(playing),
        pageTitle = playing.album.takeIf { !it.equals("YouTube Music", ignoreCase = true) && !it.equals("JioSaavn", ignoreCase = true) },
        key = "album:$albumId",
        uri = playing.artworkUri,
        cacheKey = playing.albumId.toString(),
        cover = groundCoverRect(),
        picture = groundPicture.value?.baked,
        // The names do not travel: they run along in the player (a long one scrolls), and a copy of them leaving from where they have got to was never right.
        title = null,
        sub = null,
    )
    // The cover slips into the card of this album among the artist's (or fades towards the name if it is not there).
    fun startArtistTrip(playing: Track, artistId: Long): Boolean = heroState.beginFromPlayer(
        anyOfKind = YtmLibrary.isStreamed(playing),
        key = "artist:$artistId",
        uri = playing.artworkUri,
        cacheKey = playing.albumId.toString(),
        cover = groundCoverRect(),
        picture = groundPicture.value?.baked,
        title = null,
        sub = null,
        coverAlbumId = playing.albumId,
        coverAlbumTitle = playing.album,
    )
    val positionMsState = viewModel.positionMs.collectWhileActive(liveActive)
    val durationMsState = viewModel.durationMs.collectWhileActive(liveActive)
    // Where the Automix will blend into the next song; read while the bar draws, so a new plan does not recompose the player.
    val windowState = com.ikko.aura.player.smart.AutomixSettings.smartTransitionWindow.collectAsStateWithLifecycle()
    val smartMixInProgressState = com.ikko.aura.player.smart.AutomixSettings.smartMixInProgress.collectAsStateWithLifecycle()
    val automixOn = uiState.automixEnabled

    // The queue lives in the player: the names travel up to the head of the page and the list comes in under them (see InlineQueue.kt).
    val queue = rememberQueueSlide()
    val queueBarsGone = remember(queue) { androidx.compose.runtime.derivedStateOf { queue.open && queue.progress >= 1f } }
    // The lyrics live in the player too, as the queue does (see InlineLyrics.kt): the names leave and the page of words takes their room, the bar and the buttons stay.
    // One or the other is up, never both.
    val lyrics = rememberQueueSlide()
    val lyricsUp = remember(lyrics) { androidx.compose.runtime.derivedStateOf { lyrics.open && lyrics.progress >= 1f } }
    // The lyrics' real full screen: the bar and the buttons of the player go (and come back) on one 420 ms curve, read as they are drawn.
    var lyricsFull by remember { mutableStateOf(false) }
    val fullP = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (lyricsFull && lyrics.open) 1f else 0f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = 1f,
            stiffness = 240f,
            visibilityThreshold = 0.001f,
        ),
        label = "lyricsFull",
    )
    // Once they have gone they are not placed at all: nothing of them can take a touch meant for the words.
    val fullGone = remember(fullP) { androidx.compose.runtime.derivedStateOf { fullP.value >= 0.999f } }
    LaunchedEffect(lyrics.open) { if (!lyrics.open) lyricsFull = false }
    // Scrolling down in the queue smoothly tucks the bottom transport controls away; scrolling up brings them back.
    var queueDeckHidden by remember { mutableStateOf(false) }
    val queueDeckP = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (queueDeckHidden && queue.open) 1f else 0f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = 0.90f,
            stiffness = 320f,
            visibilityThreshold = 0.001f,
        ),
        label = "queueDeckHidden",
    )
    val deckHiddenGone = remember(fullP, queueDeckP) {
        androidx.compose.runtime.derivedStateOf { maxOf(fullP.value, queueDeckP.value) >= 0.999f }
    }
    LaunchedEffect(queue.open) { if (!queue.open) queueDeckHidden = false }
    val lyricsGapPx = with(androidx.compose.ui.platform.LocalDensity.current) { (GROUP_GAP * 2).roundToPx() }
    val showLyrics: () -> Unit = {
        queue.snapClosed()
        lyrics.open()
    }
    val toggleQueue: () -> Unit = {
        if (lyrics.open) lyrics.snapClosed()
        queue.toggle()
    }

    LaunchedEffect(uiState.currentTrack?.id, liveActive) {
        if (!liveActive) return@LaunchedEffect
        // Debounce lyrics loading when lyrics are closed so rapid skip spam never triggers
        // extra DB/network fetches and full-screen lyricsState recompositions mid-skip.
        if (!lyrics.open && lyrics.progress <= 0.001f) kotlinx.coroutines.delay(220L)
        lyricsViewModel.loadFor(uiState.currentTrack)
    }

    // The player as a card, in Apple's way (see AuraMotion). [sheetCard] says where the card's top edge is,
    // as a fraction of the screen's height — 0 up, 1 no card — and the rest of the app arranges itself
    // around it: the page under the card is drawn only above that edge, and the mini player and the tab
    // capsule stay away while it covers them.
    //
    // This screen owns it for as long as it is active, and gives it back when it leaves. One animation
    // drives it, keyed on what the card is doing, so a close started while the open was still running
    // cancels the open rather than fighting it for the same number.
    val settle = remember { GlassSettle().apply { allowContentRefresh = true } }
    var cardHeightPx by remember { mutableIntStateOf(0) }
    // Set the first time this screen actually draws. Composing the player takes several frames, and a card
    // that started rising before then was an empty grey rectangle for the first of them, filling in
    // afterwards — which is the blink one sees on opening. Not snapshot state: it is written from the draw.
    val drawnOnce = remember { MutableStateFlow(false) }
    var warmedUp by remember { mutableStateOf(false) }
    // A prewarm that was neither confirmed by the tap nor cancelled (the finger left the pill another way) does not keep the player drawn.
    LaunchedEffect(sheetCard.prewarming, active) {
        if (active) sheetCard.prewarming = false
        else if (sheetCard.prewarming) { kotlinx.coroutines.delay(PREWARM_TIMEOUT_MS); sheetCard.prewarming = false }
    }
    LaunchedEffect(Unit) {
        drawnOnce.first { it }
        withFrameNanos { }
        warmedUp = true
    }
    // Whether the card has arrived at the top. Until then it takes no touches (see the card's pointerInput).
    // Held in a plain array rather than snapshot state so flipping it at the end of the spring never recomposes the player.
    val landedRef = remember { booleanArrayOf(active && !sheetOpening) }
    val activeState = androidx.compose.runtime.rememberUpdatedState(active)
    val leavingSidewaysState = androidx.compose.runtime.rememberUpdatedState(leavingSideways)
    val onRequestCloseState = androidx.compose.runtime.rememberUpdatedState(onRequestClose)
    val onClosedState = androidx.compose.runtime.rememberUpdatedState(onClosed)
    val onNavigateFromPlayerState = androidx.compose.runtime.rememberUpdatedState(onNavigateFromPlayer)
    val frozenPositionState = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val lastLivePositionRef = remember { longArrayOf(0L) }

    val token = remember { Any() }
    val wasActiveRef = remember { booleanArrayOf(false) }
    if (active && !wasActiveRef[0]) {
        wasActiveRef[0] = true
        // Read live ExoPlayer position synchronously on frame 0 so the progress bar never opens on the previous song's timestamp.
        val livePos = viewModel.livePositionMs()
        frozenPositionState.longValue = livePos
        lastLivePositionRef[0] = livePos
        val alreadyWarm = drawnOnce.value
        landedRef[0] = !sheetOpening
        sheetCard.claim(
            token,
            if (sheetOpening) sheetCard.restEdge else 0f,
            ready = !sheetOpening || alreadyWarm,
        )
        // Out of the mini player: the card starts without its colour, which comes over the mini player's place before it grows (see the opening).
        if (sheetOpening) sheetCard.fade = 0f
        if (sheetOpening && alreadyWarm) {
            settle.frozen = true
            sheetCard.frozen = true
        }
    } else if (!active && wasActiveRef[0]) {
        wasActiveRef[0] = false
        landedRef[0] = false
        sheetCard.release(token)
    } else if (sheetCard.prewarming && !active) {
        val livePos = viewModel.livePositionMs()
        frozenPositionState.longValue = livePos
        lastLivePositionRef[0] = livePos
    }
    DisposableEffect(token) { onDispose { sheetCard.release(token) } }

    // Set the moment this screen itself closes the player (the swipe down, the back button), so the card starts
    // going down at once rather than whenever the navigation has worked out what its own pop was.
    var closeRequested by remember { mutableStateOf(false) }
    // The card's edge moves at every frame of a drag or a spring: the screen only needs to know when it passes these marks.
    val edgeAtRest by remember(sheetCard) { androidx.compose.runtime.derivedStateOf { sheetCard.edge >= sheetCard.restEdge } }
    val edgeFull by remember(sheetCard) { androidx.compose.runtime.derivedStateOf { sheetCard.edge >= 1f } }
    if (!active || (!sheetClosing && closeRequested && !sheetCard.sinking && sheetCard.owner === token && edgeAtRest)) {
        closeRequested = false
    }
    LaunchedEffect(active, sheetClosing) {
        if (!active || !sheetClosing) closeRequested = false
    }
    fun close() {
        if (!activeState.value || closeRequested) return
        closeRequested = true
        landedRef[0] = false
        onRequestCloseState.value()
    }
    val phase = when {
        !active -> SheetPhase.Away
        closeRequested || sheetClosing -> SheetPhase.Closing
        // Left for a page of its own (an album, the queue, the lyrics): there is no card any more, and the
        // player leaves whole, by its own sideways transition.
        leavingSideways -> SheetPhase.Away
        else -> SheetPhase.Settled
    }
    if (active && phase == SheetPhase.Settled && !sheetOpening && !sheetCard.holding && edgeFull) {
        sheetCard.edge = 0f
    }
    settle.isClosing = phase == SheetPhase.Closing || phase == SheetPhase.Away
    settle.heroFrozen = sidewaysAnimating
    // The system back button, the same way: without this it went to NavHost's own pop and waited like the swipe.
    BackHandler(enabled = active && phase == SheetPhase.Settled && sheetCard.owner === token) { close() }
    // Back takes the queue away first and the player second (this handler is registered after the player's own, so it is asked first).
    BackHandler(enabled = active && phase == SheetPhase.Settled && queue.open) { queue.close() }
    BackHandler(enabled = active && phase == SheetPhase.Settled && lyrics.open) { lyrics.close() }
    // The full screen is left first: Back brings the bar and the buttons back before it takes the lyrics away.
    BackHandler(enabled = active && phase == SheetPhase.Settled && lyrics.open && lyricsFull) { lyricsFull = false }
    // Ouvert, posé, et plus personne ne tient la carte (une réouverture tombée pile sur la fin d'une fermeture) : le lecteur restait
    // invisible sur l'écran à prendre ses touchers. Ce signal relance la phase ouverte, qui reprend la carte (voir SheetRecovery).
    val cardLost = SheetRecovery.reclaims(active = active && phase == SheetPhase.Settled, ownerIsFree = sheetCard.owner == null)
    LaunchedEffect(active, phase, cardLost) {
        if (!active) {
            landedRef[0] = false
            // The queue is put away once the player is gone, so it opens on the player as it was left, not on a queue.
            queue.snapClosed()
            lyrics.snapClosed()
            return@LaunchedEffect
        }
        if (phase != SheetPhase.Settled) {
            landedRef[0] = false
            // Leaving for a page of its own, the player leaves as it is drawn at rest (the trips measure it there). Closing to the pill, it sinks as it is.
            if (phase == SheetPhase.Away) { queue.snapClosed(); lyrics.snapClosed() }
            sheetCard.markReady()
        }
        sheetCard.sinking = phase == SheetPhase.Closing
        when (phase) {
            SheetPhase.Away -> if (!active) sheetCard.edge = 1f
            SheetPhase.Closing -> {
                // The pictures made ahead stand aside for the close (and the one being made is given up): see GroundPace.
                GroundPace.closedAt = android.os.SystemClock.uptimeMillis()
                // Down only once there is a page under the card to be uncovered. When the underlying page is kept
                // alive (pagesComposed > 0), start the descent immediately with zero frame wait.
                if (sheetCard.pagesComposed <= 0) {
                    withTimeoutOrNull(PAGE_WAIT_MS) {
                        snapshotFlow { sheetCard.pagesComposed }.first { it > 0 }
                        withFrameNanos { }
                    }
                }
                settle.frozen = true
                sheetCard.frozen = true
                sheetCard.pillJelly?.snapToRest()
                if (sheetCard.fade >= 0.999f) {
                    sheetCard.closeWarmActive = true
                    sheetCard.pageSettle?.let { it.warmTick++ }
                    sheetCard.pagesSettle?.let { it.warmTick++ }
                    try {
                        // First withFrameNanos enters Frame N's animation phase; Frame N's draw pass then records
                        // the resting glass; second withFrameNanos resumes at the start of Frame N+1 right after draw.
                        withFrameNanos { }
                        withFrameNanos { }
                    } finally {
                        sheetCard.closeWarmActive = false
                    }
                }
                frozenPositionState.longValue = lastLivePositionRef[0]
                val handedVelocity = sheetCard.releaseVelocity
                sheetCard.releaseVelocity = 0f
                try {
                    // Down to the mini player on the same critically damped iOS spring as the interface swipe
                    // (inheriting the finger's downward velocity directly), then smoothly cushions into the
                    // elastic landing bounce and live glass bloom as the card kisses the pill.
                    val from = sheetCard.edge.coerceAtMost(sheetCard.restEdge)
                    val to = sheetCard.restEdge
                    val closeSpring = com.ikko.aura.ui.components.PlayerMorph.closeSpringSpec()
                        .vectorize(Float.VectorConverter)
                    // Aimed past the mini player and cut where it meets it: the card falls into it at speed, as on the reference.
                    val fromVec = androidx.compose.animation.core.AnimationVector1D(from)
                    val toVec = androidx.compose.animation.core.AnimationVector1D(com.ikko.aura.ui.components.PlayerMorph.closeTarget(from, to))
                    // The finger's speed is in screen heights a second; the spring runs in pixels.
                    val downPxPerS = handedVelocity.coerceIn(0f, 10f) * to
                    val velVec = androidx.compose.animation.core.AnimationVector1D(downPxPerS)
                    val downNs = com.ikko.aura.ui.components.PlayerMorph.closeReachNanos(closeSpring, from, to, downPxPerS)
                    val landStartNs = downNs
                    // One loop, frame by frame, for the critically damped iOS descent, the elastic landing,
                    // and the colour dissolving back into live glass (zero seam frames between stages).
                    val landingSpec = com.ikko.aura.ui.components.PlayerMorph.landingSpec()
                        .vectorize(Float.VectorConverter)
                    val zero = androidx.compose.animation.core.AnimationVector1D(0f)
                    val kick = androidx.compose.animation.core.AnimationVector1D(com.ikko.aura.ui.components.PlayerMorph.LANDING_VELOCITY)
                    val landNs = landingSpec.getDurationNanos(zero, zero, kick)
                    val clearNs = com.ikko.aura.ui.components.PlayerMorph.UNCOLOR_MS * 1_000_000L
                    val clearStartNs = landStartNs
                    val totalNs = maxOf(landStartNs + landNs, clearStartNs + clearNs)
                    var t0 = -1L
                    while (true) {
                        val now = withFrameNanos { it }
                        if (t0 < 0L) t0 = now
                        if (sheetCard.holding || sheetCard.owner !== token) break
                        val t = now - t0
                        if (t < totalNs) {
                            sheetCard.edge = if (t < downNs) {
                                closeSpring.getValueFromNanos(t, fromVec, toVec, velVec).value.coerceIn(0f, to)
                            } else {
                                to
                            }
                            sheetCard.landing = if (t >= landStartNs && t < landStartNs + landNs) {
                                landingSpec.getValueFromNanos(t - landStartNs, zero, zero, kick).value
                            } else {
                                0f
                            }
                            sheetCard.fade = if (t >= clearStartNs) {
                                (1f - (t - clearStartNs) / clearNs.toFloat()).coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                        } else {
                            sheetCard.edge = to
                            sheetCard.landing = 0f
                            sheetCard.fade = 0f
                            break
                        }
                    }
                    if (!sheetCard.holding && sheetCard.owner === token) {
                        sheetCard.release(token)
                        onClosedState.value()
                    }
                } finally {
                    settle.frozen = false
                    sheetCard.frozen = false
                }
            }
            SheetPhase.Settled -> {
                // Rouvert dans l'image même où la fermeture rendait la carte : le lecteur est ouvert, mais personne ne tient la
                // carte. Il restait ouvert sans elle, dessiné à 0 et posé sur l'écran, invisible, à prendre les touchers de la page
                // (l'écran semblait figé, ses boutons répondaient). Il la reprend au mini lecteur et s'ouvre comme d'un appui.
                if (SheetRecovery.reclaims(active = activeState.value, ownerIsFree = sheetCard.owner == null)) {
                    sheetCard.claim(token, sheetCard.restEdge, ready = true)
                    sheetCard.fade = 0f
                }
                // The card has been given back (the player has just closed to the screen's foot): nothing to bring up. Only a
                // card still ours at the edge is one coming back from a sideways page.
                if (sheetCard.edge >= 1f && sheetCard.owner !== token) {
                    landedRef[0] = true
                } else if (sheetCard.edge >= 1f) {
                    // Returning from a sideways destination (Lyrics, Queue, Album, Artist): card is already full screen.
                    sheetCard.edge = 0f
                    sheetCard.markReady()
                    landedRef[0] = true
                } else if (sheetCard.edge > 0f) {
                    if (!drawnOnce.value) {
                        withTimeoutOrNull(READY_TIMEOUT_MS) {
                            drawnOnce.first { it }
                            withFrameNanos { }
                        }
                    }
                    // The finger is still pulling the card up from the mini player: it is shown (the player has drawn)
                    // and left where the finger puts it, and goes on from there once it is let go.
                    if (sheetCard.holding) {
                        sheetCard.markReady()
                        snapshotFlow { sheetCard.holding }.first { !it }
                    }
                    settle.offset = Offset(0f, sheetCard.edge * cardHeightPx)
                    settle.frozen = true
                    sheetCard.frozen = true
                    try {
                        sheetCard.markReady()
                        val handedVelocity = sheetCard.releaseVelocity
                        sheetCard.releaseVelocity = 0f
                        // Opened by a tap: the first two frames after it carry the player's coming to life (its recomposition, its
                        // layout, its picture recorded), 14-16 and 8-10 ms of the main thread, and were the first two frames of the rise:
                        // a stumble at the very start. The card waits them out where it is, under the mini player, and then leaves (as
                        // BitChord's sheet waits to be laid out before it slides). Pulled up by a finger, it goes on at once.
                        // Opened by a tap: the cover's colour comes over the mini player where it is (it also waits out the frames the
                        // player takes to come to life), then the card grows out of it on the measured curve. Pulled up by a finger, it
                        // goes on at once, at the finger's speed.
                        val tapped = handedVelocity == 0f
                        if (tapped) {
                            // One continuous frame loop driven by a single silky iOS .smooth spring (0 -> 1, zero bounce):
                            // card frame, cover, and MorphTravellers all inherit the exact same organic deceleration tail
                            // with 0.0 px handover alignment on title, artist, play and next buttons.
                            val colorNs = com.ikko.aura.ui.components.PlayerMorph.COLOR_MS * 1_000_000L
                            val openSpring = com.ikko.aura.ui.components.PlayerMorph.openSpringSpec()
                                .vectorize(Float.VectorConverter)
                            val zeroVec = androidx.compose.animation.core.AnimationVector1D(0f)
                            val oneVec = androidx.compose.animation.core.AnimationVector1D(1f)
                            // Launched, not from rest: the reference's curve, fast away and a long soft arrival (PlayerMorph.OPEN_RATE).
                            val launchVec = androidx.compose.animation.core.AnimationVector1D(
                                com.ikko.aura.ui.components.PlayerMorph.openLaunchVelocity(0f),
                            )
                            val springDurNs = openSpring.getDurationNanos(zeroVec, oneVec, launchVec)
                            val startEdge = sheetCard.edge.coerceIn(0f, sheetCard.restEdge)
                            var t0 = -1L
                            while (true) {
                                val now = withFrameNanos { it }
                                if (t0 < 0L) t0 = now
                                if (sheetCard.holding || sheetCard.owner !== token) break
                                val t = now - t0
                                if (t < colorNs) {
                                    sheetCard.fade = (t / colorNs.toFloat()).coerceIn(0f, 1f)
                                    sheetCard.edge = startEdge
                                } else if (t < colorNs + springDurNs) {
                                    sheetCard.fade = 1f
                                    val p = openSpring.getValueFromNanos(t - colorNs, zeroVec, oneVec, launchVec).value
                                    sheetCard.edge = (startEdge * (1f - p.coerceIn(0f, 1f))).coerceIn(0f, startEdge)
                                    if (p >= 0.98f) landedRef[0] = true
                                    if (p >= 0.985f && sheetCard.frozen) {
                                        settle.frozen = false
                                        sheetCard.frozen = false
                                    }
                                } else {
                                    sheetCard.fade = 1f
                                    sheetCard.edge = 0f
                                    break
                                }
                            }
                        } else {
                            sheetCard.fade = 1f
                            val rest = sheetCard.restEdge.coerceAtLeast(0.001f)
                            val startP = com.ikko.aura.ui.components.PlayerMorph.progress(sheetCard.edge.coerceAtMost(rest), rest)
                            val velP = (-handedVelocity / rest).coerceIn(0f, 12f)
                            animate(
                                initialValue = startP,
                                targetValue = 1f,
                                // At least the reference's launch: a slow let-go still leaves on its curve.
                                initialVelocity = maxOf(velP, com.ikko.aura.ui.components.PlayerMorph.openLaunchVelocity(startP)),
                                animationSpec = com.ikko.aura.ui.components.PlayerMorph.openSpringSpec(),
                            ) { p, _ ->
                                if (!sheetCard.holding && sheetCard.owner === token) {
                                    val edge = (rest * (1f - p.coerceIn(0f, 1f))).coerceIn(0f, rest)
                                    sheetCard.edge = edge
                                    if (p >= 0.98f) landedRef[0] = true
                                    if (p >= 0.985f && sheetCard.frozen) {
                                        settle.frozen = false
                                        sheetCard.frozen = false
                                    }
                                    if (!sheetCard.ready && edge < rest) {
                                        sheetCard.markReady()
                                    }
                                }
                            }
                        }
                    } finally {
                        settle.frozen = false
                        sheetCard.frozen = false
                        settle.offset = Offset.Zero
                        sheetCard.markReady()
                        landedRef[0] = true
                    }
                } else {
                    sheetCard.markReady()
                    landedRef[0] = true
                }
            }
        }
    }
    val playerTint = remember(uiState.albumTheme.solid) {
        androidx.compose.ui.graphics.lerp(uiState.albumTheme.solid, Color.Black, 0.5f).copy(alpha = 0.34f)
    }
    // What the glass buttons of the player look through: the cover's own picture (the ground), at the place of each button. The player records no
    // layer of the page behind it; the picture it draws is what there is.
    val groundBackdrop = remember(groundPicture, queue) { GroundBackdrop(groundPicture) { maxOf(queue.progress, lyrics.progress) } }
    CompositionLocalProvider(
        LocalGlassSettle provides settle, LocalPlayerGlassTint provides playerTint, LocalGroundPicture provides groundPicture,
        com.ikko.aura.ui.components.LocalWispBackdrop provides groundBackdrop,
        com.ikko.aura.ui.theme.LocalVibrantInk provides playerInk,
        com.ikko.aura.ui.theme.LocalPageTheme provides playerTheme,
    ) {
    Box(
        Modifier
            .fillMaxSize()
            // Keep placed offscreen while closed so HWUI RenderNode DisplayLists stay warm in memory
            // (unplacing via layout(0, 0) discarded them and caused 10-12ms Record View#draw() + 46ms open spikes),
            // while offscreen placement guarantees invisible controls never intercept page touches.
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val visible = activeState.value || !warmedUp || sheetCard.prewarming
                layout(placeable.width, placeable.height) {
                    if (visible) placeable.place(0, 0)
                    else placeable.place(placeable.width * 2, 0)
                }
            }
            // Where the card's content sits when the card is at rest (outside its movement), and the content
            // itself (inside it): what the glass needs to sample where it will rest. See GlassSettle.
            .onGloballyPositioned { settle.restOrigin = it.positionInWindow() }
            .graphicsLayer {
                val isActive = activeState.value
                val isWarmed = warmedUp
                val rawEdge = sheetCard.edge
                val isReady = sheetCard.ready
                val cAlpha = sheetCard.cardAlpha
                if (!isActive || sheetCard.owner !== token) {
                    alpha = when {
                        !isActive && !isWarmed -> WARMING_ALPHA
                        // Prewarmed under the finger: drawn, so that its picture is recorded, but not to be seen.
                        !isActive && sheetCard.prewarming -> PREWARM_ALPHA
                        else -> 0f
                    }
                    return@graphicsLayer
                }
                val o = when {
                    sheetCard.sinking -> rawEdge.coerceIn(0f, sheetCard.restEdge)
                    rawEdge >= 1f -> 0f
                    else -> rawEdge
                }
                // Not moved: drawn where it rests, and cut to the card's frame, the mini player's rectangle grown to the screen (see PlayerMorph).
                // Only the cut changes from frame to frame; what is drawn inside is the player's own layer, not drawn again.
                val landing = sheetCard.landing
                if (o > 0.0005f || landing != 0f) {
                    val p = com.ikko.aura.ui.components.PlayerMorph.progress(o.coerceAtMost(sheetCard.restEdge), sheetCard.restEdge)
                    val baseFrame = sheetCard.frame(size.width, size.height)
                    val press = sheetCard.pillJelly?.press?.value ?: 0f
                    val pillH = sheetCard.pillFrame?.height ?: baseFrame.height
                    val pillW = sheetCard.pillFrame?.width ?: baseFrame.width
                    val js = com.ikko.aura.ui.components.PlayerMorph.jellyScale(press, pillW, pillH, density, p)
                    // Outline.Rounded uses Android HWUI's hardware RenderNode round-rect clip (unlike GenericShape/Path).
                    shape = com.ikko.aura.ui.components.PlayerMorph.RoundedFrameShape(
                        com.ikko.aura.ui.components.PlayerMorph.scaleFrame(baseFrame, js),
                    )
                    clip = true
                } else {
                    clip = false
                }
                val targetAlpha = if (!isReady) WARMING_ALPHA else cAlpha
                alpha = targetAlpha
                // Card alpha only fades at p=0 (COLOR_MS / UNCOLOR_MS) when only the solid background rect is visible:
                // ModulateAlpha avoids allocating a full-screen 1080x1240 offscreen FBO on Mali GPU.
                compositingStrategy = if (targetAlpha < 1f) {
                    androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                } else {
                    androidx.compose.ui.graphics.CompositingStrategy.Auto
                }
            }
            .onSizeChanged { cardHeightPx = it.height }
            .onGloballyPositioned { settle.anchor = it }
            .drawWithContent {
                if (!activeState.value) {
                    if (!drawnOnce.value || sheetCard.prewarming) {
                        drawContent()
                        drawnOnce.value = true
                    }
                    return@drawWithContent
                }
                val cleared = (sheetCard.ready && sheetCard.cardAlpha <= 0f) || sheetCard.owner !== token
                if (!cleared) drawContent()
                if (!drawnOnce.value) drawnOnce.value = true
            },
    ) {
    // Keep the player's full content in its own retained layer. The parent layer above is
    // responsible only for the sheet transform; changing its position, scale or shape no
    // longer invalidates the artwork, text and glass panels inside this layer.
    Box(Modifier.graphicsLayer { }) {
    // The player's own ground: the cover across the top, melting into one flat colour of the record below it.
    // During the open/close morph, anchor the cover's top edge to the growing card's top edge and scale it cleanly
    // with the card so album artwork (and text on covers) expands organically instead of being sliced in half.
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(uiState.albumTheme.solid) },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val e = if (sheetCard.holding) sheetCard.dragEdge else sheetCard.edge
                    val isMorphing = sheetCard.owner === token && (e > 0.0005f || sheetCard.landing != 0f)
                    if (!isMorphing) return@graphicsLayer
                    val baseFrame = sheetCard.frame(size.width, size.height)
                    val p = com.ikko.aura.ui.components.PlayerMorph.progress(e.coerceAtMost(sheetCard.restEdge), sheetCard.restEdge)
                    val press = sheetCard.pillJelly?.press?.value ?: 0f
                    val pillH = sheetCard.pillFrame?.height ?: baseFrame.height
                    val pillW = sheetCard.pillFrame?.width ?: baseFrame.width
                    val js = com.ikko.aura.ui.components.PlayerMorph.jellyScale(press, pillW, pillH, density, p)
                    val f = com.ikko.aura.ui.components.PlayerMorph.scaleFrame(baseFrame, js)
                    // Fill the morphing card 100% edge-to-edge on every frame (zero side/top/bottom solid bars).
                    val coverScale = maxOf(
                        f.width / size.width.coerceAtLeast(1f),
                        f.height / size.height.coerceAtLeast(1f),
                    )
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                    scaleX = coverScale
                    scaleY = coverScale
                    translationY = f.top
                    alpha = com.ikko.aura.ui.components.PlayerMorph.coverAlpha(p)
                    // PlayerCoverGround is a single pre-baked full-screen image: ModulateAlpha skips a
                    // 1080x1240 offscreen FBO allocation on every frame of the open and close morph.
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                },
        ) {
            PlayerCoverGround(
                track = uiState.currentTrack,
                nextTrack = uiState.queue.getOrNull(uiState.queueIndex + 1),
                solid = uiState.albumTheme.solid,
                // Blurred as the queue comes in, by the progress itself (a blurred picture made once and faded up over the sharp one).
                blur = { maxOf(queue.progress, lyrics.progress) },
                isMixing = smartMixInProgressState.value,
            )
        }
    }
    // Uniform soft veil as the queue/lyrics open so text stays legible on any cover without creating a horizontal dark bar.
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val a = maxOf(queue.progress, lyrics.progress) * QUEUE_SCRIM_ALPHA
                if (a > 0f) {
                    drawRect(Color.Black.copy(alpha = a))
                }
            },
    )
    // Player's own controls & chrome fade in seamlessly locked to playerAnchors (zero vertical drift, zero per-frame draw invalidation).
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val e = if (sheetCard.holding) sheetCard.dragEdge else sheetCard.edge
                val p = if (sheetCard.owner !== token || e >= 1f) 1f else com.ikko.aura.ui.components.PlayerMorph.progress(e.coerceAtMost(sheetCard.restEdge), sheetCard.restEdge)
                alpha = com.ikko.aura.ui.components.PlayerMorph.chromeReveal(p, closing = sheetCard.sinking)
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
            .drawWithContent {
                val e = if (sheetCard.holding) sheetCard.dragEdge else sheetCard.edge
                val p = if (sheetCard.owner !== token || e >= 1f) 1f else com.ikko.aura.ui.components.PlayerMorph.progress(e.coerceAtMost(sheetCard.restEdge), sheetCard.restEdge)
                if (com.ikko.aura.ui.components.PlayerMorph.chromeReveal(p, closing = sheetCard.sinking) > 0.001f) {
                    drawContent()
                }
            },
    ) {
    // A swipe across the player changes the song: it is felt as the next and previous buttons are.
    val swipeHaptics = com.ikko.aura.ui.components.rememberHaptics()
    MediaContextHost(navController = navController, playerViewModel = viewModel) { queueMenu ->
    GradientScreenScaffold(applyContentInsets = true) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Mirrors the pill: the same swipes keep working once the player is open, so the
                // gesture you used to get here is the one that gets you back. Swipe down closes,
                // left/right move through the queue. The mockup has no close button and neither
                // does this — the gesture and the system back are how it is dismissed.
                .pointerInput(Unit) {
                    val threshold = 56.dp.toPx()
                    val flickVelX = 450.dp.toPx()
                    val flickMinX = 12.dp.toPx()
                    awaitEachGesture {
                        // A touch that begins on a control, or on the seek bar, is theirs: they have already taken its press,
                        // and this skips it. Taken as a swipe instead, a thumb that rolled a few millimetres while pressing a
                        // button had its press cancelled from here — the button seemed to work one time in two.
                        val down = awaitFirstDown(requireUnconsumed = true)
                        sheetCard.cancelAnimation()
                        var dx = 0f
                        var dy = 0f
                        var started = false
                        // Set once a vertical drag has taken hold of the queue: the names follow the finger up (or back down),
                        // and what the gesture means is then decided by the queue, not by the swipe-down-to-close below.
                        var queueDrag = false
                        var queueStart = 0f
                        // Where the queue stood when the finger came down: a swipe down closes it when it is up, the player when it is not.
                        val queueWasOpen = queue.open || queue.progress > 0.001f
                        val lyricsWasOpen = lyrics.open || lyrics.progress > 0.001f
                        // Set once a swipe down has started the close (see below): the rest of the gesture is ignored.
                        var followClose = false
                        val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                        val slop = viewConfiguration.touchSlop
                        val lifted = drag(down.id) { change ->
                            val delta = change.positionChange()
                            dx += delta.x
                            dy += delta.y
                            tracker.addPointerInputChange(change)
                            if (!started && hypot(dx, dy) > slop) started = true
                            if (started) {
                                change.consume()
                                if (!queueDrag && !followClose && !lyricsWasOpen && abs(dy) > abs(dx) && (dy < 0f || queueWasOpen) && activeState.value && !closeRequested) {
                                    queueDrag = true
                                    queueStart = queue.progress
                                    queue.beginDrag()
                                }
                                if (queueDrag) {
                                    // From where the slop was crossed, so the names do not jump by it at the first pixel.
                                    val pulled = -(dy - Math.signum(dy) * slop)
                                    queue.dragTo(queueProgressAfterDrag(queueStart, pulled, queue.travelPx))
                                }
                                // A swipe down closes the player, at once and on its own: the card does not follow the finger (followed, a short
                                // swipe let go too soon sent it back up). It leaves with the finger's speed, downwards only.
                                if (!queueDrag && !followClose && dy > 0f && dy > abs(dx) && activeState.value && !closeRequested) {
                                    followClose = true
                                    val downward = tracker.calculateVelocity().y.coerceAtLeast(0f)
                                    sheetCard.releaseVelocity = downward / composeView.height.coerceAtLeast(1)
                                    swipeHaptics.perform(com.ikko.aura.ui.components.Haptic.Threshold)
                                    close()
                                }
                            }
                        }
                        if (queueDrag) {
                            // Up is positive here: the queue opens when the finger was going up.
                            val upward = -tracker.calculateVelocity().y
                            queue.endDrag(
                                toOpen = if (lifted) queueSettlesOpen(queue.progress, upward, queueWasOpen) else queueWasOpen,
                                upwardVelocityPxPerS = upward,
                            )
                            return@awaitEachGesture
                        }
                        // The close has already been started by the swipe itself (see above): the rest of the gesture is the player's to ignore.
                        if (followClose) return@awaitEachGesture
                        if (!started) return@awaitEachGesture
                        val vx = tracker.calculateVelocity().x
                        when {
                            !lifted -> Unit
                            abs(dx) > abs(dy) && (dx <= -threshold || (vx <= -flickVelX && dx <= -flickMinX)) -> { swipeHaptics.perform(com.ikko.aura.ui.components.Haptic.Skip); viewModel.skipNext() }
                            abs(dx) > abs(dy) && (dx >= threshold || (vx >= flickVelX && dx >= flickMinX)) -> { swipeHaptics.perform(com.ikko.aura.ui.components.Haptic.Skip); viewModel.skipPrevious() }
                            dy >= threshold -> close()
                        }
                    }
                }
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(if (queue.open) "Fermer la file d'attente" else "Ouvrir la file d'attente") { queue.toggle(); true },
                    )
                }
                // The side margin is on each block rather than here, so the seek bar alone can span the screen's
                // full width to catch a thumb at the edge (it draws itself inset by the same margin).
                // Nothing under the playback controls: their touch area itself reaches down to the system bar's inset.
                .padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(GROUP_GAP),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    // The room the names and the queue share (the page's margin is on each of them: the queue's rows run wider than it, see QUEUE_ROW_INSET). The queue has all of it, from just under the status bar to just above the buttons.
                    .onSizeChanged { queue.regionPx = it.height }
                    // Where it is with the card at rest, not where the travelling card has it: read off the screen, the number changed at
                    // every frame of an opening or a closing, and the queue and the lyrics (hidden, built ahead) were measured and placed
                    // again for it at each one (and Compose walked their whole subtree again). At rest the two are the same number.
                    .onGloballyPositioned {
                        val anchor = settle.anchor
                        val rest = if (anchor != null && anchor.isAttached) {
                            settle.restOrigin.y + anchor.localPositionOf(it, androidx.compose.ui.geometry.Offset.Zero).y
                        } else {
                            it.positionInRoot().y
                        }
                        val top = rest.toInt().coerceAtLeast(0)
                        lyrics.abovePx = top
                        queue.abovePx = top
                    },
                contentAlignment = Alignment.BottomStart,
            ) {
                androidx.compose.runtime.key(backEpoch) {
                // Wraps the names only (title, artist and the two buttons), so that what moves is the block and not the panel's own layout.
                // Drawn TRANSPORT_EXTRA lower than it is laid out, as the room always was.
                Box(
                    Modifier
                        .padding(horizontal = SCREEN_PADDING)
                        .offset(y = TRANSPORT_EXTRA)
                        .onSizeChanged { queue.namesPx = it.height }
                        // They leave as the queue comes in: faded out (a little ahead of it) and lifted a few dp, and once it is all the way in
                        // they are not placed at all, so nothing of them can take a touch meant for the list.
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                if (!queueBarsGone.value && !lyricsUp.value) {
                                    placeable.placeWithLayer(0, 0) {
                                        val away = maxOf(queue.progress, lyrics.progress)
                                        alpha = (1f - away * 1.45f).coerceIn(0f, 1f)
                                        val s = 1f - away * 0.04f
                                        scaleX = s
                                        scaleY = s
                                        translationY = -away * QUEUE_NAMES_RISE.toPx()
                                    }
                                }
                            }
                        },
                ) {
                    val heroMarqueeActive by remember(active, leavingSideways, sheetCard) {
                        androidx.compose.runtime.derivedStateOf {
                            active && !leavingSideways && !sheetCard.holding && sheetCard.edge <= 0.0005f && sheetCard.landing == 0f && !sheetCard.sinking
                        }
                    }
                    HeroPanel(
                    currentTrack = uiState.currentTrack,
                    queueIndex = uiState.queueIndex,
                    isFavorite = uiState.isFavorite,
                    onFavoriteToggle = viewModel::toggleFavorite,
                    isLiked = isLiked,
                    onLikeToggle = viewModel::toggleLike,
                    onDislike = viewModel::dislikeCurrent,
                    automixEnabled = uiState.automixEnabled,
                    onAutomixToggle = viewModel::toggleAutomix,
                    audioOutput = uiState.audioOutput,
                    onSelectAudioOutput = viewModel::selectAudioOutput,
                    queueOpen = queue.open,
                    marqueeActive = heroMarqueeActive,
                    onQueueToggle = { if (sheetCard.cardTop <= 10f) toggleQueue() },
                    onShowLyrics = { if (sheetCard.cardTop <= 10f) showLyrics() },
                    onOpenAlbum = HeroPanelOpenAlbum@{ albumId ->
                        val playing = uiState.currentTrack
                        // With the queue up, the names are its head: a tap on them takes the queue away (the trips leave from the player at rest).
                        if (queue.open || queue.progress > 0.001f) { queue.close(); return@HeroPanelOpenAlbum }
                        if (sheetCard.cardTop <= 10f) {
                            if (playing != null && YtmLibrary.isStreamed(playing)) {
                                // A streamed song's album is the source's: the one it came through, or else the one found by its name.
                                // Once it is known, the cover, title and artist travel to it as for an album of the device.
                                albumScope.launch {
                                    val route = viewModel.streamedAlbumRouteOf(playing)
                                    if (route != null) {
                                        if (sheetCard.cardTop <= 10f) startAlbumTrip(playing, playing.albumId)
                                        onNavigateFromPlayerState.value(route)
                                    } else {
                                        android.widget.Toast.makeText(albumContext, "Album introuvable", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else {
                                // The cover, title and artist travel to the album page (and back).
                                if (playing != null && !startAlbumTrip(playing, albumId)) return@HeroPanelOpenAlbum
                                onNavigateFromPlayerState.value(AuraDestination.AlbumPattern.route(albumId.toString()))
                            }
                        }
                    },
                    heroTitleAnchor = heroTitleAnchor,
                    heroSubAnchor = heroSubAnchor,
                    heroUiAlpha = { heroState.playerUiAlpha() },
                    onOpenArtistNamed = HeroPanelOpenArtistNamed@{ name ->
                        val playing = uiState.currentTrack
                        if (queue.open || queue.progress > 0.001f) { queue.close(); return@HeroPanelOpenArtistNamed }
                        if (sheetCard.cardTop <= 10f) {
                            val localId = viewModel.localArtistIdByName(name)
                            if (localId != null) {
                                if (playing != null && !startArtistTrip(playing, localId)) return@HeroPanelOpenArtistNamed
                                onNavigateFromPlayerState.value(AuraDestination.ArtistPattern.route(localId.toString()))
                            } else if (viewModel.isYtmEnabled()) {
                                onNavigateFromPlayerState.value(AuraDestination.YtmArtistPattern.route(name))
                            }
                        }
                    },
                    onOpenArtist = HeroPanelOpenArtist@{ artistId ->
                        val playing = uiState.currentTrack
                        if (queue.open || queue.progress > 0.001f) { queue.close(); return@HeroPanelOpenArtist }
                        if (sheetCard.cardTop <= 10f) {
                            if (playing != null && YtmLibrary.isStreamed(playing)) {
                                if (!startArtistTrip(playing, artistId)) return@HeroPanelOpenArtist
                                onNavigateFromPlayerState.value(playing.streamedArtistRoute())
                            } else {
                                if (playing != null && !startArtistTrip(playing, artistId)) return@HeroPanelOpenArtist
                                onNavigateFromPlayerState.value(AuraDestination.ArtistPattern.route(artistId.toString()))
                            }
                        }
                    },
                )
                }
                }
                // The queue, in the whole room the names have left.
                // Freeze QueuePanel's uiState while the queue is closed so tapping Play/Pause or
                // spamming Next/Prev never recomposes the entire offscreen LazyColumn on the UI thread.
                val queueVisible by remember(queue) {
                    androidx.compose.runtime.derivedStateOf { queue.open || queue.progress > 0.001f }
                }
                val frozenQueueUiState = remember { mutableStateOf(uiState) }
                if (queueVisible || frozenQueueUiState.value.queue.isEmpty()) {
                    frozenQueueUiState.value = uiState
                }
                // Fermée, la file garde aussi les couleurs du morceau d'avant tant qu'on enchaîne les « suivant » (voir HeldColoursWhileHidden).
                com.ikko.aura.ui.theme.HeldColoursWhileHidden(hidden = !queueVisible) {
                QueuePanel(
                    slide = queue,
                    uiState = frozenQueueUiState.value,
                    viewModel = viewModel,
                    onRowLongClick = queueMenu::show,
                    // A row's own inset (its highlight is wider than what it holds) comes out of the page's margin: the covers and the heading stand on it.
                    modifier = Modifier.padding(horizontal = SCREEN_PADDING - QUEUE_ROW_INSET),
                    extraBelowPx = { if (queueBarsGone.value) 0 else queue.barsPx },
                    prewarm = active && !leavingSideways,
                    // Behind the buttons: down to the foot of the row they stand in (it is drawn `give` higher than it is laid out once the bar is gone).
                    behindPx = { queue.deckPx + lyricsGapPx },
                    onDeckHiddenChange = { queueDeckHidden = it },
                )
                }
                // Freeze LyricsPanel's state & colours while closed (matching QueuePanel) so reopening
                // the player within PANELS_KEPT_MS after a track skip never recomposes hidden lyrics on Frame 0.
                val lyricsVisible by remember(lyrics) {
                    androidx.compose.runtime.derivedStateOf { lyrics.open || lyrics.progress > 0.001f }
                }
                val frozenLyricsState = remember { mutableStateOf(lyricsState) }
                val frozenLyricsTrack = remember { mutableStateOf(uiState.currentTrack) }
                val frozenLyricsTheme = remember { mutableStateOf(uiState.albumTheme) }
                if (lyricsVisible || frozenLyricsTrack.value == null) {
                    frozenLyricsState.value = lyricsState
                    frozenLyricsTrack.value = uiState.currentTrack
                    frozenLyricsTheme.value = uiState.albumTheme
                }
                com.ikko.aura.ui.theme.HeldColoursWhileHidden(hidden = !lyricsVisible) {
                LyricsPanel(
                    slide = lyrics,
                    lyricsState = frozenLyricsState.value,
                    track = frozenLyricsTrack.value,
                    livePosition = viewModel::livePositionMs,
                    isPlaying = if (lyricsVisible) uiState.isPlaying else false,
                    onSeek = viewModel::seekTo,
                    modifier = Modifier.padding(horizontal = SCREEN_PADDING - QUEUE_ROW_INSET),
                    // As far down as the screen goes: the words run behind the bar and the buttons, on a dark that deepens towards them.
                    extraBelowPx = { lyrics.barsPx + lyrics.deckPx + lyricsGapPx },
                    prewarm = active && !leavingSideways,
                    fullscreen = lyricsFull,
                    onToggleFullscreen = { lyricsFull = !lyricsFull },
                    immersive = { fullP.value },
                    albumTheme = frozenLyricsTheme.value,
                )
                }
            }

            // Above the playback row in the stacking order: where their touch areas overlap — the transport reaches up under
            // the bar — the bar wins, so a touch on the seek bar can never press pause, next or previous.
            androidx.compose.runtime.key(backEpoch) {
            Column(
                Modifier
                    // With the queue all the way in, the lyric line and the bar are gone and take no room: the list has it. Decided once,
                    // when the names have arrived and nothing moves, never frame by frame.
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        queue.barsPx = placeable.height
                        lyrics.barsPx = placeable.height
                        // Once the queue is all the way in the lyric line and the bar take no room, and are not placed: laid out over the buttons' place (as they were), their invisible line took the tap meant for a button.
                        layout(placeable.width, if (queueBarsGone.value) 0 else placeable.height) { if (!fullGone.value && !queueBarsGone.value) placeable.place(0, 0) }
                    }
                    .zIndex(1f)
                    // A touch on the bar's room is not the list's, behind it.
                    .blockTouchesBehind(queue.open || lyrics.open)
                    .offset(y = TRANSPORT_EXTRA)
                    // Carried by the card while it grows, as the other controls are (see morphChromeMotion).
                    .morphChromeMotion()
                    .graphicsLayer {
                        // They leave with the queue's own progress: faded out, and sunk a little towards the buttons (and the same way for the lyrics' full screen).
                        val a = heroState.playerUiAlpha() * (1f - queue.progress) * (1f - fullP.value)
                        alpha = a
                        // Offscreen only while partly faded, where the bar and its text must fade as one; whole or gone, the extra buffer drew the same.
                        compositingStrategy = if (a > 0.001f && a < 0.999f) {
                            androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                        } else {
                            androidx.compose.ui.graphics.CompositingStrategy.Auto
                        }
                        translationY = heroState.playerUiRise() * 12.dp.toPx() + queue.progress * QUEUE_BARS_DROP.toPx() + fullP.value * LYRICS_FULL_DROP.toPx()
                    },
            ) {
                WavyProgressBar(
                    // Providers, read inside the bar: the column around it no longer recomposes on every tick.
                    // While the card is frozen (traveling) or parked, return the frozen timestamp without subscribing
                    // to positionMsState so 1-second boundary crossings never trigger TextStringSimpleNode::measure mid-flight.
                    positionMs = {
                        if (!activeState.value || sheetCard.frozen || leavingSidewaysState.value) {
                            frozenPositionState.longValue
                        } else {
                            positionMsState.value.also { lastLivePositionRef[0] = it }
                        }
                    },
                    durationMs = { durationMsState.value },
                    isPlaying = false,
                    onSeek = viewModel::seekTo,
                    // The full width of the screen, drawn inset by the page's margin: its touch area reaches the edges
                    // and is kept out of Android's back gesture — grabbing the bar from the side went back instead.
                    edgeInset = SCREEN_PADDING,
                    transitionWindow = { if (automixOn) windowState.value else null },
                    isMixing = smartMixInProgressState.value,
                )
            }
            }

            // 8 dp less on the sides: the shuffle and repeat glyphs sit ~13 dp inside their 48 dp touch areas, so they then
            // line up with the page margin.
            Box(
                Modifier
                    // The queue and the lyrics run on behind the buttons (see their panels), so the box is the buttons' own, whole: their touch areas
                    // lie inside it, and what is not a button is not taken through to the list behind.
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        lyrics.deckPx = placeable.height
                        queue.deckPx = placeable.height
                        layout(placeable.width, placeable.height) { if (!deckHiddenGone.value) placeable.place(0, 0) }
                    }
                    // Nor is a touch between the buttons: it would play the row, or seek the line, that is behind it (disabled when hidden on queue scroll).
                    .blockTouchesBehind((queue.open && !queueDeckHidden) || (lyrics.open && !lyricsFull))
                    .padding(horizontal = designUnit() * 40f)
                    .graphicsLayer {
                        val deckHide = maxOf(fullP.value, queueDeckP.value)
                        alpha = heroState.playerUiAlpha() * (1f - deckHide)
                        val s = 1f - deckHide * 0.05f
                        scaleX = s
                        scaleY = s
                        translationY = heroState.playerUiRise() * 12.dp.toPx() + deckHide * LYRICS_FULL_DROP.toPx()
                    },
                contentAlignment = Alignment.Center,
            ) {
                TransportRow(
                    isPlaying = uiState.isPlaying,
                    shuffleEnabled = uiState.shuffleEnabled,
                    repeatMode = uiState.repeatMode,
                    onShuffleToggle = viewModel::toggleShuffle,
                    onPrevious = viewModel::skipPrevious,
                    onPlayPause = viewModel::togglePlayPause,
                    onNext = viewModel::skipNext,
                    onRepeatCycle = viewModel::cycleRepeatMode,
                )
            }

        }
    }
    }
    }
        }
    }
    }
}

/**
 * The player's ground, the "F" immersive one: the cover across the top, melting into the record's flat colour, with soft
 * pools of the cover's own colours under the controls and a grain over it all (see [bakeGround]). Drawn once as a still
 * picture per record.
 *
 * Nothing in the player looks through glass: the buttons' frosted look is drawn over this picture (tint, gradient, rim),
 * not blurred from it, so the ground is not recorded for them.
 *
 * The next track's picture is made ahead of time, while this one plays, so a change of track finds it ready; the old one
 * dissolves away over the new.
 */
@Composable
private fun PlayerCoverGround(
    track: Track?,
    nextTrack: Track?,
    solid: Color,
    blur: () -> Float,
    isMixing: Boolean = false,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val batterySaver = com.ikko.aura.ui.theme.LocalAuraBatterySaver.current
    // The picture is baked at the size of the screen, once per record, so that drawing it is one image and nothing else.
    val metrics = context.resources.displayMetrics
    val groundW = metrics.widthPixels
    val groundH = metrics.heightPixels
    val key = track?.albumId?.toString()
    val nextKey = nextTrack?.albumId?.toString()

    var current by remember { mutableStateOf(groundCache.get(key)) }
    var currentKey by remember { mutableStateOf(key) }
    // Instant hit when pre-baked in groundCache; if we spammed past the warmed window,
    // NEVER freeze on a stale cover from 10 tracks ago — show the current track's cover immediately
    // while loadGround bakes the full progressive frosted ground in the background.
    val shown = groundCache.get(key) ?: if (currentKey == key) current else null

    // Automix cover transition: keep the outgoing track's pre-baked ground alive while Automix
    // blends into the incoming track so the artwork morphs smoothly in sync with the audio fade.
    val mixProgressState = com.ikko.aura.player.smart.AutomixSettings.smartMixProgress.collectAsStateWithLifecycle()
    var outgoing by remember { mutableStateOf<GroundPicture?>(null) }
    val lastShownRef = remember { arrayOfNulls<GroundPicture>(1) }
    val lastKeyRef = remember { arrayOfNulls<String>(1) }
    val smoothMixProgress = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }

    if (key != lastKeyRef[0]) {
        val prev = lastShownRef[0]
        if (isMixing && prev != null) {
            outgoing = prev
            smoothMixProgress.floatValue = mixProgressState.value.coerceIn(0f, 1f)
        } else if (!isMixing) {
            outgoing = null
            smoothMixProgress.floatValue = 0f
        }
        lastKeyRef[0] = key
    }
    if (shown != null) {
        lastShownRef[0] = shown
    }

    LaunchedEffect(isMixing, batterySaver) {
        if (isMixing) {
            if (batterySaver) {
                // Still follow the blend cleanly in battery-saver mode without a 96 fps frame loop.
                snapshotFlow { mixProgressState.value }.collect { p ->
                    smoothMixProgress.floatValue = p.coerceIn(0f, 1f)
                }
            } else {
                var lastNanos = 0L
                while (true) {
                    withFrameNanos { frameNanos ->
                        val target = mixProgressState.value.coerceIn(0f, 1f)
                        if (lastNanos != 0L) {
                            val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                            val alphaStep = 1f - kotlin.math.exp(-dt * 14f)
                            smoothMixProgress.floatValue =
                                smoothMixProgress.floatValue + (target - smoothMixProgress.floatValue) * alphaStep
                        } else {
                            smoothMixProgress.floatValue = target
                        }
                        lastNanos = frameNanos
                    }
                }
            }
        } else if (outgoing != null) {
            val start = smoothMixProgress.floatValue.coerceIn(0f, 1f)
            if (start < 0.995f && !batterySaver) {
                animate(
                    initialValue = start,
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                ) { v, _ ->
                    smoothMixProgress.floatValue = v
                }
            }
            outgoing = null
            smoothMixProgress.floatValue = 0f
        } else {
            smoothMixProgress.floatValue = 0f
        }
    }

    LaunchedEffect(key) {
        if (track == null) return@LaunchedEffect
        val picture = groundCache.get(key) ?: loadGround(context, track, groundW, groundH) ?: return@LaunchedEffect
        if (blur() > 0f && picture.blurred == null) {
            ensureBlurred(picture)
        }
        current = picture
        currentKey = key
    }
    // While this one plays: after the change has settled, so the work is not done in the middle of it.
    LaunchedEffect(nextKey) {
        if (nextTrack == null || groundCache.get(nextKey) != null) return@LaunchedEffect
        kotlinx.coroutines.delay(GROUND_PREFETCH_DELAY_MS)
        GroundPace.awaitSettled()
        loadGround(context, nextTrack, groundW, groundH, ahead = true)
    }

    // The blurred version the queue fades in is made as soon as the picture is the one shown (a few milliseconds, off the main thread), well
    // before anyone pulls the queue in.
    LaunchedEffect(shown) { shown?.let { ensureBlurred(it) } }
    // Update GroundBackdrop synchronously during composition (not deferred to SideEffect) so glass buttons
    // (⋮ / ☆) immediately see the new song's GroundPicture.serial on frame 0 when opening or switching tracks.
    val holder = LocalGroundPicture.current
    if (holder != null && holder.value !== shown) holder.value = shown
    // A trip from the player that is still out (on a page it opened) goes back as the player's ground of now.
    val heroForGround = com.ikko.aura.ui.components.LocalHero.current
    androidx.compose.runtime.SideEffect { heroForGround.updatePlayerPicture(shown?.baked, track?.artworkUri, track?.albumId?.toString()) }
    // During a trip from the player the ground's cover is the copy that travels: the ground gives way to the record's
    // flat colour (the album page's own ground) while it is away, and is back as it lands.
    val hero = com.ikko.aura.ui.components.LocalHero.current
    Box(
        Modifier
            .fillMaxSize()
            .then(if (shown == null && outgoing == null && !hero.lyricsMode) Modifier.background(solid) else Modifier)
            .drawBehind { if (hero.playerGroundAlpha() < 1f && !hero.lyricsMode) drawRect(solid) },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = hero.playerGroundAlpha() }) {
            if (shown != null) {
                GroundLayer(
                    picture = shown,
                    blur = blur,
                    outgoing = outgoing,
                    mixActive = isMixing || outgoing != null,
                    mixProgress = { smoothMixProgress.floatValue },
                )
            } else if (outgoing != null) {
                // Keep the outgoing cover seamlessly on screen for the ~10 ms while the incoming ground finishes baking.
                GroundLayer(
                    picture = outgoing!!,
                    blur = blur,
                )
            } else if (track != null) {
                // Fast-path frosted cover during rapid spam past the pre-baked window:
                // renders the sharp cover on top + a real GPU-blurred mirrored lower half (never a solid flat bar)
                // on frame 0 while loadGround finishes baking in ~10 ms.
                val u = designUnit()
                val blurEffect = remember {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        android.graphics.RenderEffect.createBlurEffect(
                            54f,
                            54f,
                            android.graphics.Shader.TileMode.MIRROR,
                        ).asComposeRenderEffect()
                    } else null
                }
                Box(Modifier.fillMaxSize().background(solid)) {
                    // Full-height GPU-blurred cover fill so the lower half stays vibrantly frosted (never flat solid).
                    AlbumArt(
                        uri = track.artworkUri,
                        contentDescription = null,
                        shape = RoundedCornerShape(0.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleY = -1.15f
                                scaleX = 1.15f
                                if (blurEffect != null) renderEffect = blurEffect
                            },
                        targetSizeDp = u * 220f,
                        cacheKey = track.albumId.toString(),
                        keepLoading = true,
                        allowDerive = true,
                    )
                    // Sharp top square fading smoothly into the frosted lower half via DstIn alpha mask
                    // (never a hard horizontal cut between cover and blurred lower half).
                    val topMask = remember {
                        Brush.verticalGradient(
                            0.00f to Color.Black,
                            0.52f to Color.Black,
                            1.00f to Color.Transparent,
                        )
                    }
                    AlbumArt(
                        uri = track.artworkUri,
                        contentDescription = null,
                        shape = RoundedCornerShape(0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .offset(y = u * GROUND_COVER_TOP)
                            .graphicsLayer {
                                // Respect queue/lyrics blur on Frame 0 so changing tracks while in the queue
                                // shows the full-screen GPU-blurred backdrop immediately (never flashing the sharp cover).
                                val sharpAlpha = (1f - blur()).coerceIn(0f, 1f)
                                alpha = sharpAlpha
                                compositingStrategy = if (sharpAlpha > 0.001f) {
                                    androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                                } else {
                                    androidx.compose.ui.graphics.CompositingStrategy.Auto
                                }
                            }
                            .drawWithContent {
                                if (blur() < 0.999f) {
                                    drawContent()
                                    drawRect(topMask, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                                }
                            },
                        // 540: a size a copy already in memory answers at once while songs are skipped fast. At 1000 (cc82ef1a) it was decoded
                        // on its own almost every time, and the empty cover's grey showed over the top until it came: a veil, then the cover.
                        // This stand-in only shows until the ground is baked, at full resolution.
                        targetSizeDp = u * 540f,
                        cacheKey = track.albumId.toString(),
                        keepLoading = true,
                        allowDerive = true,
                    )
                    // Soft translucent charcoal veil matching bakeGroundWithBlurred (never an opaque solid bar).
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.00f to Color.Black.copy(alpha = 0.42f),
                                    0.22f to Color.Transparent,
                                    0.46f to Color.Transparent,
                                    0.74f to Color(0xFF1C1C1E).copy(alpha = 0.24f),
                                    1.00f to Color(0xFF1C1C1E).copy(alpha = 0.48f),
                                ),
                            ),
                    )
                }
            }
        }
    }
}

/**
 * One picture of the ground: a single, already-composed image, and over it, as far as [blur] says (0 to 1), its blurred twin.
 * When an Automix transition is active ([mixActive]), organically morphs [outgoing] into [picture] with subtle depth zoom,
 * mid-transition soft focus (reusing the pre-baked blurred twins — zero extra GPU blur), and a delicate luminous sheen.
 */
@Composable
private fun GroundLayer(
    picture: GroundPicture,
    blur: () -> Float,
    outgoing: GroundPicture? = null,
    mixActive: Boolean = false,
    mixProgress: () -> Float = { 0f },
) {
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val to = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
                val queueBlur = blur().coerceIn(0f, 1f)
                if (!mixActive && outgoing == null) {
                    drawImage(picture.baked, dstSize = to, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
                    // Faded up over the sharp one by the queue's progress: a progressive blur for the price of one more textured quad.
                    val blurred = picture.blurred
                    if (queueBlur > 0f && blurred != null) {
                        drawImage(blurred, dstSize = to, alpha = queueBlur, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
                    }
                    return@drawBehind
                }

                val p = mixProgress().coerceIn(0f, 1f)
                val t = p * p * (3f - 2f * p)
                val midPeak = kotlin.math.sin(p * kotlin.math.PI.toFloat()).coerceIn(0f, 1f)
                val pivot = Offset(size.width * 0.5f, size.width * 0.5f)
                val hasDistinctOutgoing = outgoing != null && outgoing !== picture

                if (hasDistinctOutgoing) {
                    // Outgoing cover underneath at full opacity so the midpoint never dips dark,
                    // gently receding with soft focus as the incoming track emerges over it.
                    if (t < 0.999f) {
                        val outScale = 1f + 0.032f * t
                        withTransform({ scale(outScale, outScale, pivot) }) {
                            drawImage(outgoing!!.baked, dstSize = to, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
                            val outBlur = maxOf(queueBlur, midPeak * 0.36f)
                            val outBlurred = outgoing.blurred
                            if (outBlur > 0.001f && outBlurred != null) {
                                drawImage(outBlurred, dstSize = to, alpha = outBlur, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
                            }
                        }
                    }
                    // Incoming cover settling gently forward into crisp focus.
                    if (t > 0.001f) {
                        val inScale = 1.036f - 0.036f * t
                        withTransform({ scale(inScale, inScale, pivot) }) {
                            drawImage(picture.baked, dstSize = to, alpha = t, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
                            val inBlur = maxOf(queueBlur, midPeak * 0.42f) * t
                            val inBlurred = picture.blurred
                            if (inBlur > 0.001f && inBlurred != null) {
                                drawImage(inBlurred, dstSize = to, alpha = inBlur.coerceAtMost(1f), filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
                            }
                        }
                    }
                } else {
                    // Same-album Automix: subtle organic breath and soft mid-transition focus pulse.
                    val breathScale = 1f + 0.020f * midPeak
                    withTransform({ scale(breathScale, breathScale, pivot) }) {
                        drawImage(picture.baked, dstSize = to, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
                        val softBlur = maxOf(queueBlur, midPeak * 0.16f)
                        val blurred = picture.blurred
                        if (softBlur > 0.001f && blurred != null) {
                            drawImage(blurred, dstSize = to, alpha = softBlur, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
                        }
                    }
                }

                // Delicate diagonal liquid-light sheen gliding across the cover area during the blend.
                val sheenAlpha = 0.13f * midPeak * (1f - queueBlur)
                if (sheenAlpha > 0.002f && size.width > 1f) {
                    val span = size.width * 0.55f
                    val cx = (-0.30f + p * 1.60f) * size.width
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = sheenAlpha),
                                Color.Transparent,
                            ),
                            start = Offset(cx - span, 0f),
                            end = Offset(cx + span, size.width),
                        ),
                    )
                }
            },
    )
}

/** The picture a tenth of its size and blurred, which drawn up to the screen's size is a blur of tens of pixels (see [boxBlur]). */
private const val GROUND_BLUR_DIVISOR = 10
private const val GROUND_BLUR_RADIUS = 3

/** Makes [GroundPicture.blurred] once, off the main thread. */
private suspend fun ensureBlurred(picture: GroundPicture) {
    if (picture.blurred != null) return
    val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val source = picture.baked.asAndroidBitmap()
        val w = (source.width / GROUND_BLUR_DIVISOR).coerceAtLeast(1)
        val h = (source.height / GROUND_BLUR_DIVISOR).coerceAtLeast(1)
        // Halved step by step: one jump of ten times, even filtered, skips most of the pixels it should average.
        var small = source
        while (small.width / 2 >= w && small.height / 2 >= h) {
            val next = android.graphics.Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
            if (small !== source) small.recycle()
            small = next
        }
        val fitted = android.graphics.Bitmap.createScaledBitmap(small, w, h, true)
        if (small !== source && small !== fitted) small.recycle()
        val pixels = IntArray(w * h)
        fitted.getPixels(pixels, 0, w, 0, 0, w, h)
        if (fitted !== source) fitted.recycle()
        com.ikko.aura.util.boxBlur(pixels, w, h, GROUND_BLUR_RADIUS)
        android.graphics.Bitmap.createBitmap(pixels, w, h, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    picture.blurred = made
}

/**
 * The ground of one record, composed once into a single image: the aurora over the whole screen with its veil, the cover
 * across the top erased from the bottom up so that it melts into it. Drawn as a loose stack — an image, a gradient, an
 * offscreen layer with an erasing pass — it was several full-screen passes per frame of the card's travel, and that is what
 * made opening and closing the player stutter. As one bitmap it is a single textured quad.
 */
@androidx.compose.runtime.Stable
internal class GroundPicture(
    val baked: androidx.compose.ui.graphics.ImageBitmap,
    val fullWidth: Int,
    val fullHeight: Int,
) {
    /** Which picture this is, for [GroundBackdrop.version]: every picture made has a number of its own. */
    val serial: Int = groundSerials.incrementAndGet() and Int.MAX_VALUE
    /**
     * The picture a tenth of its size and blurred (see [ensureBlurred]); null until it is made. State, so that what draws it is redrawn
     * the moment it arrives: a picture that came in while the queue was up stayed sharp until something else moved.
     */
    var blurred by androidx.compose.runtime.mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
}

/** The player's ground picture as a backdrop: drawn at the window's origin, so a glass surface looks through the piece of it that is behind it. */
private class GroundBackdrop(
    private val picture: androidx.compose.runtime.State<GroundPicture?>,
    /** How far the ground is blurred (0 to 1): what the glass looks through is blurred with it. */
    private val blur: () -> Float = { 0f },
) : com.ikko.aura.ui.components.backdrop.Backdrop {
    override val isCoordinatesDependent: Boolean = true

    /**
     * Another number only when what is drawn changes (another picture, its blurred twin arriving, the blur moving by a step of alpha): with none,
     * every glass button over the player recorded and blurred the ground again on every frame it drew, for the very same picture. A move of the
     * button itself is seen by the glass on its own (it records again when it is placed elsewhere).
     */
    override val version: Int
        get() {
            val shown = picture.value ?: return groundBackdropVersion(0, false, 0f)
            return groundBackdropVersion(shown.serial, shown.blurred != null, blur())
        }

    override fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBackdrop(
        density: androidx.compose.ui.unit.Density,
        coordinates: androidx.compose.ui.layout.LayoutCoordinates?,
        layerBlock: (androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit)?,
    ) {
        val shown = picture.value ?: return
        val image = shown.baked
        val at = coordinates?.takeIf { it.isAttached }?.positionInWindow() ?: return
        val fullDst = androidx.compose.ui.unit.IntSize(shown.fullWidth, shown.fullHeight)
        val dstOff = androidx.compose.ui.unit.IntOffset(-at.x.toInt(), -at.y.toInt())
        drawImage(
            image,
            dstOffset = dstOff,
            dstSize = fullDst,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
        )
        val amount = blur()
        val blurred = shown.blurred
        if (amount > 0f && blurred != null) {
            drawImage(
                blurred,
                dstOffset = dstOff,
                dstSize = fullDst,
                alpha = amount.coerceAtMost(1f),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
            )
        }
    }
}

/** Numbers the ground pictures, for [GroundPicture.serial]. */
private val groundSerials = java.util.concurrent.atomic.AtomicInteger(0)

/**
 * What the ground backdrop draws, as one number: the picture, and how much of its blurred twin is laid over it, counted in the steps of alpha a
 * paint has (finer steps draw the same). Without the twin, or at no blur, the twin is not drawn and counts for nothing. Never negative, so never
 * [com.ikko.aura.ui.components.backdrop.BackdropRecording.UNKNOWN].
 */
internal fun groundBackdropVersion(serial: Int, blurredReady: Boolean, blur: Float): Int {
    val level = if (blurredReady && blur > 0f) kotlin.math.round(blur.coerceAtMost(1f) * 255f).toInt() + 1 else 0
    return ((serial shl 9) or level) and Int.MAX_VALUE
}

/** One bake per record whoever asks: the player, for its next song, and the warmer ask for the same picture at the same moment. */
private val groundFlights = com.ikko.aura.util.SingleFlight<String, GroundPicture>()

private suspend fun loadGround(
    context: android.content.Context,
    track: Track,
    width: Int,
    height: Int,
    /** Made ahead, for a song not shown: given up if the player starts closing while it is made (see [GroundPace]). */
    ahead: Boolean = false,
): GroundPicture? {
    val key = track.albumId.toString()
    groundCache.get(key)?.let { return it }
    return groundFlights.run(key) {
        // Whoever waited behind another caller finds the picture here.
        groundCache.get(key) ?: run {
            val cover = AlbumArtCache.peek(key, GROUND_COVER_PX, derive = true)
                ?: AlbumArtCache.load(context, track.artworkUri, GROUND_COVER_PX, key, shrink = true)
            // Only load the 192 px fallback art when no cover exists at all (avoids a redundant second decode/lookup).
            val art = if (cover == null) AlbumArtCache.load(context, track.artworkUri, AURORA_ART_PX, key) else null
            val bw = (width * GROUND_BAKE_SCALE).toInt().coerceAtLeast(1)
            val bh = (height * GROUND_BAKE_SCALE).toInt().coerceAtLeast(1)
            // Already made for this album, this screen and this very cover (a previous run): read back, the same pixels (GroundDiskCache).
            val diskKey = cover?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { GroundDiskCache.keyOf(key, bw, bh, it) } }
            val kept = diskKey?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { GroundDiskCache.read(context, it) } }
            val (baked, preBlurred) = kept ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val startedAt = android.os.SystemClock.uptimeMillis()
                bakeGroundWithBlurred(art, cover, bw, bh) {
                    if (ahead && (GroundPace.closedSince(startedAt) || GroundPace.openedSince(startedAt))) {
                        throw kotlinx.coroutines.CancellationException("Le lecteur bouge : l'image d'avance attendra.")
                    }
                }
            }.also { (made, twin) -> if (diskKey != null) GroundDiskCache.writeLater(context, diskKey, made, twin) }
            // Handed to the GPU now, off the main thread, rather than at the first frame that draws it — inside the opening.
            baked.prepareToDraw()
            preBlurred?.prepareToDraw()
            GroundPicture(baked.asImageBitmap(), width, height).also { pic ->
                if (preBlurred != null) {
                    pic.blurred = preBlurred.asImageBitmap()
                } else {
                    ensureBlurred(pic)
                }
                groundCache.put(key, pic)
            }
        }
    }
}

/**
 * Any change to what this draws (or to GroundFrost): GroundDiskCache.VERSION + 1, or the grounds kept on disk keep the old look.
 *
 * The "F" immersive ground, composed once into one image: the cover sharp across the top, then melting
 * continuously downward through a 6-stage progressive frosted blur matching the pop-up menus
 * ([com.ikko.aura.ui.wispmenu.render.FrostStill]: vibrant saturation lift + wide Gaussian frost
 * + progressive charcoal veil), with the cover's lower edge mirrored seamlessly to the foot of the screen.
 *
 * All 6 progressive blur stages are computed incrementally in-place on a single 1/3-res buffer (~12-18 ms total,
 * only ONE top-half saveLayer for the sharp cover) and also yield the queue's small blurred twin in <1 ms.
 */
private fun bakeGroundWithBlurred(
    art: android.graphics.Bitmap?,
    cover: android.graphics.Bitmap?,
    w: Int,
    h: Int,
    /** Skip what the opaque cover hides (see below). False only to check that it changes no pixel. */
    lean: Boolean = true,
    /** Called between the steps: throws to give the picture up (a picture made ahead, when the player starts closing). */
    checkpoint: () -> Unit = {},
): Pair<android.graphics.Bitmap, android.graphics.Bitmap?> {
    val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val smooth = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    val u = w / 1080f
    var preBlurred: android.graphics.Bitmap? = null

    if (cover != null) {
        val side = minOf(cover.width, cover.height)
        val src = android.graphics.Rect(
            (cover.width - side) / 2,
            (cover.height - side) / 2,
            (cover.width + side) / 2,
            (cover.height + side) / 2,
        )
        val top = GROUND_COVER_TOP * u
        val square = android.graphics.RectF(0f, top, w.toFloat(), top + w.toFloat())
        val fullDst = android.graphics.Rect(0, 0, w, h)

        // Single 1/3-resolution canvas carrying the cover + mirrored bottom edge so all 6 progressive blur stages run incrementally in-place
        // (zero per-stage Bitmap allocations). A quarter and 4 stages (7d4a44f0) left the frost visibly pixelated and stepped: kept at a third.
        val divisor = 3
        val sw = (w / divisor).coerceAtLeast(1)
        val sh = (h / divisor).coerceAtLeast(1)
        val sSource = android.graphics.Bitmap.createBitmap(sw, sh, android.graphics.Bitmap.Config.ARGB_8888)
        val sCanvas = android.graphics.Canvas(sSource)
        val sTop = top / divisor.toFloat()
        val sSquare = android.graphics.RectF(0f, sTop, sw.toFloat(), sTop + sw.toFloat())
        sCanvas.drawBitmap(cover, src, sSquare, smooth)
        if (sSquare.bottom < sh) {
            sCanvas.save()
            sCanvas.clipRect(0f, sSquare.bottom, sw.toFloat(), sh.toFloat())
            sCanvas.scale(1f, -1f, 0f, sSquare.bottom)
            sCanvas.drawBitmap(cover, src, sSquare, smooth)
            sCanvas.restore()
        }

        val n = sw * sh
        val srcPixels = IntArray(n)
        sSource.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)
        sSource.recycle()

        val stages = 6
        val rampStartY = top + 0.48f * w
        val rampEndY = h.toFloat()
        val rampSpan = (rampEndY - rampStartY).coerceAtLeast(1f)
        val rowDepth = FloatArray(sh)
        val rowSat = FloatArray(sh)
        for (sy in 0 until sh) {
            val y = (sy + 0.5f) * divisor
            val t = ((y - rampStartY) / rampSpan).coerceIn(0f, 1f)
            rowDepth[sy] = stages * Math.pow(t.toDouble(), 1.45).toFloat()
            rowSat[sy] = 1f + 0.80f * Math.pow(t.toDouble(), 1.15).toFloat()
        }

        val stageRadii = intArrayOf(
            kotlin.math.round(1f * u).toInt().coerceAtLeast(1),
            kotlin.math.round(2f * u).toInt().coerceAtLeast(1),
            kotlin.math.round(4f * u).toInt().coerceAtLeast(1),
            kotlin.math.round(6f * u).toInt().coerceAtLeast(1),
            kotlin.math.round(9f * u).toInt().coerceAtLeast(1),
            kotlin.math.round(13f * u).toInt().coerceAtLeast(1),
        )
        val stagePasses = intArrayOf(1, 2, 2, 2, 2, 2)

        // The six stages, each only on the rows that show it or feed the next: the same pixels, a fraction of the work (see GroundFrost).
        val outPixels = GroundFrost.progressive(srcPixels, sw, sh, rowDepth, rowSat, stageRadii, stagePasses, checkpoint)

        // Compute lower-half brightness directly from outPixels (zero extra getPixels copy).
        var lumaSum = 0.0
        var lumaCount = 0
        var li = (sh / 2) * sw
        while (li < n) {
            val p = outPixels[li]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            lumaSum += (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
            lumaCount++
            li += 4
        }
        val lowerLuma = if (lumaCount > 0) (lumaSum / lumaCount).toFloat() else 0f

        checkpoint()
        val frostComposite = android.graphics.Bitmap.createBitmap(outPixels, sw, sh, android.graphics.Bitmap.Config.ARGB_8888)
        // Down to where the cover starts to melt, the cover is drawn whole over the frost (its mask is opaque there) and hides it: the
        // frost is only enlarged below (the rows it fills are sampled the same; a cover with transparency hides nothing, so not then).
        val hiddenRows = if (lean && !cover.hasAlpha()) (kotlin.math.floor(rampStartY).toInt() - 1).coerceIn(0, h) else 0
        if (hiddenRows > 0) {
            canvas.save()
            canvas.clipRect(0, hiddenRows, w, h)
            canvas.drawBitmap(frostComposite, null, fullDst, smooth)
            canvas.restore()
        } else {
            canvas.drawBitmap(frostComposite, null, fullDst, smooth)
        }

        // Build the small blurred twin for the Queue screen directly from the 1/3-res composite (<1 ms).
        val bw = (w / GROUND_BLUR_DIVISOR).coerceAtLeast(1)
        val bh = (h / GROUND_BLUR_DIVISOR).coerceAtLeast(1)
        val small = android.graphics.Bitmap.createScaledBitmap(frostComposite, bw, bh, true)
        frostComposite.recycle()
        val bPixels = IntArray(bw * bh)
        small.getPixels(bPixels, 0, bw, 0, 0, bw, bh)
        small.recycle()
        com.ikko.aura.util.boxBlur(bPixels, bw, bh, GROUND_BLUR_RADIUS)
        preBlurred = android.graphics.Bitmap.createBitmap(bPixels, bw, bh, android.graphics.Bitmap.Config.ARGB_8888)

        // Single top-half saveLayer for the crisp 1080 px cover fading smoothly into stage 1 (depth 0 -> 1).
        val y1 = rampStartY + Math.pow(1.0 / stages, 1.0 / 1.45).toFloat() * rampSpan
        val layerBottom = (kotlin.math.ceil(y1) + 12f).coerceAtMost(h.toFloat())
        val stopsCount = 10
        val maskColors = IntArray(stopsCount + 1)
        val maskPositions = FloatArray(stopsCount + 1)
        for (i in 0..stopsCount) {
            val frac = i / stopsCount.toFloat()
            val y = rampStartY + frac * (y1 - rampStartY)
            val t = ((y - rampStartY) / rampSpan).coerceIn(0f, 1f)
            val d = stages * Math.pow(t.toDouble(), 1.45).toFloat()
            val alpha = (1f - d).coerceIn(0f, 1f)
            maskColors[i] = ((alpha * 255f).toInt() shl 24) or 0x00FFFFFF
            maskPositions[i] = frac
        }
        // Above the melt the mask lets the whole cover through: it is drawn straight onto the picture there, and only the melt goes
        // through the masked layer (a layer, a cover and a mask over 450 rows less).
        if (hiddenRows > 0) {
            canvas.save()
            canvas.clipRect(0, 0, w, hiddenRows)
            canvas.drawBitmap(cover, src, square, smooth)
            canvas.restore()
        }
        // The layer itself is where it always was: moved, the mask's gradient came out a few levels apart in the melt. Only what is drawn
        // in it is cut to the rows below the hidden ones.
        val layer = canvas.saveLayer(0f, 0f, w.toFloat(), layerBottom, null)
        if (hiddenRows > 0) canvas.clipRect(0, hiddenRows, w, kotlin.math.ceil(layerBottom).toInt())
        canvas.drawBitmap(cover, src, square, smooth)
        val mask = android.graphics.Paint().apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
            shader = android.graphics.LinearGradient(
                0f, rampStartY, 0f, y1,
                maskColors, maskPositions,
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), layerBottom, mask)
        canvas.restoreToCount(layer)

        // Pop-up menu charcoal veil (#1C1C1E) deepening smoothly along the same long ramp.
        val brightBoost = ((lowerLuma - 0.38f) / 0.52f).coerceIn(0f, 1f) * 0.24f
        fun charcoal(alpha: Float): Int = (((alpha + brightBoost).coerceIn(0f, 0.82f) * 255f).toInt() shl 24) or 0x001C1C1E
        val veil = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(
                0f, rampStartY, 0f, rampEndY,
                intArrayOf(0x001C1C1E, charcoal(0.06f), charcoal(0.20f), charcoal(0.42f)),
                floatArrayOf(0f, 0.30f, 0.66f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, rampStartY, w.toFloat(), rampEndY, veil)
    } else {
        // Fallback when a track has no artwork at all: neutral aurora + gentle dark veil.
        val aurora = stillAurora(art)
        canvas.drawBitmap(aurora, null, android.graphics.Rect(0, 0, w, h), smooth)
        aurora.recycle()
        val veil = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(0x00000000, 0x22000000, 0x55000000), floatArrayOf(0f, 0.5f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), veil)
    }

    // The dark fade at the top: the clock, the battery and the first row of buttons read over any cover.
    val scrim = android.graphics.Paint().apply {
        shader = android.graphics.LinearGradient(
            0f, 0f, 0f, 260f * u, 0x6B000000, 0x00000000, android.graphics.Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, w.toFloat(), 260f * u, scrim)
    return out to preBlurred
}

/** The aurora of a cover as one still picture, the way the app's background makes it (see [AuroraRenderer]). */
private fun stillAurora(art: android.graphics.Bitmap?): android.graphics.Bitmap {
    val renderer = AuroraRenderer(art ?: neutralArt(AlbumTheme.Neutral))
    renderer.render(AURORA_STILL_S)
    val pixels = IntArray(AURORA_PIXELS) { i ->
        (0xFF shl 24) or
            ((renderer.outR[i] shr 8).coerceIn(0, 255) shl 16) or
            ((renderer.outG[i] shr 8).coerceIn(0, 255) shl 8) or
            (renderer.outB[i] shr 8).coerceIn(0, 255)
    }
    return android.graphics.Bitmap.createBitmap(pixels, AURORA_W, AURORA_H, android.graphics.Bitmap.Config.ARGB_8888)
}

/**
 * Makes the player's ground for the playing record, and the next, while nobody is looking: so that when the player opens
 * it is already there, and the opening carries none of the decoding, the aurora, the composing or the upload. Lives with
 * the app's layout, not with the player (which does not exist yet at that point).
 */
@Composable
fun PlayerGroundWarmer(playerViewModel: PlayerViewModel, deepAhead: Boolean = true) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val metrics = context.resources.displayMetrics
    val tracks by remember(playerViewModel) {
        // Which way the listener is going, kept from one state to the next: the pictures are made nearest first along that way, and then the other (both
        // sides as deep, since "previous" pressed again and again goes as fast as "next" does, and a picture made when it is wanted takes 80 to 100 ms).
        var backwards = false
        var lastIndex = -1
        playerViewModel.uiState
            .map { s ->
                if (s.queueIndex != lastIndex) {
                    if (lastIndex >= 0) backwards = s.queueIndex < lastIndex
                    lastIndex = s.queueIndex
                }
                val ahead = (1..GROUND_AHEAD).mapNotNull { s.queue.getOrNull(s.queueIndex + it) }
                val behind = (1..GROUND_AHEAD).mapNotNull { s.queue.getOrNull(s.queueIndex - it) }
                GroundTargets(
                    current = s.currentTrack,
                    next = s.queue.getOrNull(s.queueIndex + 1),
                    ordered = if (backwards) interleaved(behind, ahead) else interleaved(ahead, behind),
                )
            }
            .distinctUntilChanged { a, b ->
                a.current?.albumId == b.current?.albumId && a.ordered.map { it.albumId } == b.ordered.map { it.albumId }
            }
    }.collectAsStateWithLifecycle(GroundTargets(null, null, emptyList()))
    LaunchedEffect(tracks, deepAhead) {
        // Warm tracks.current quickly once a tap/skip settles (~400ms) so opening the fullscreen player
        // right after a skip hits groundCache instead of falling back to a full-screen 54px GPU blur.
        // Keep the longer 2.5s quiet gate only for tracks.next while the player is closed.
        kotlinx.coroutines.delay(GROUND_PREFETCH_DELAY_MS)
        while (!deepAhead && android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 400L) {
            kotlinx.coroutines.delay(100)
        }
        tracks.current?.let { loadGround(context, it, metrics.widthPixels, metrics.heightPixels) }
        if (!deepAhead) kotlinx.coroutines.delay(1_800L)
        while (!deepAhead && android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 2_500L) {
            kotlinx.coroutines.delay(250)
        }
        GroundPace.awaitSettled()
        tracks.next?.let { loadGround(context, it, metrics.widthPixels, metrics.heightPixels, ahead = true) }
    }
    // While the player is open, the pictures of the songs the next skips may land on, nearest first: a skip, even a run of them, finds its picture made,
    // where a picture made when it is wanted takes 80 to 100 ms. Not in the effect above, which each skip cancels: a run of skips would never let it
    // get to the end. (A picture, at the size of the screen, is a few megabytes: they are given up when the system is short of memory.)
    LaunchedEffect(deepAhead) {
        if (!deepAhead) {
            // The player has closed: the pictures made for the skips ahead are given up (this one, the next and the one before are kept).
            kotlinx.coroutines.delay(GROUND_TRIM_DELAY_MS)
            groundCache.trimTo(GROUND_KEPT_CLOSED)
            return@LaunchedEffect
        }
        // Not while the player is opening: with the cache emptied by a run of skips behind it, the eight pictures made at once took the cores the
        // opening animation needs (a tenth of its frames late, against one in fifty with them ready).
        GroundPace.openedAt = android.os.SystemClock.uptimeMillis()
        GroundPace.awaitSettled()
        androidx.compose.runtime.snapshotFlow { tracks }.conflate().collectLatest { (_, _, ahead) ->
            // Single background worker so deep pre-warming never fights UI/RenderThread or triggers
            // 1,000-object LOS GC storms during long spam sessions inside the fullscreen player.
            val limiter = kotlinx.coroutines.sync.Semaphore(1)
            kotlinx.coroutines.coroutineScope {
                ahead.forEachIndexed { i, track ->
                    if (groundCache.get(track.albumId.toString()) != null) return@forEachIndexed
                    launch {
                        limiter.acquire()
                        try {
                            if (i >= 2) {
                                while (true) {
                                    val touchAge = android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt
                                    if (touchAge >= 350L) break
                                    kotlinx.coroutines.delay((350L - touchAge).coerceAtLeast(60L))
                                }
                            }
                            GroundPace.awaitSettled()
                            if (groundCache.get(track.albumId.toString()) == null) {
                                loadGround(context, track, metrics.widthPixels, metrics.heightPixels, ahead = true)
                            }
                            if (i >= 2) kotlinx.coroutines.delay(GROUND_WARM_GAP_MS)
                        } finally {
                            limiter.release()
                        }
                    }
                }
            }
        }
    }
}

/** The last few pictures, by album: the next one made ahead, and the ones just left, so going back is free. */
private val groundCache = object {
    private val map = object : LinkedHashMap<String, GroundPicture>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GroundPicture>?) = size > GROUND_KEPT
    }
    init {
        com.ikko.aura.util.MemoryTrim.register(
            onHidden = { clear() },
            onPressure = { clear() },
        )
    }
    @Synchronized fun get(key: String?): GroundPicture? = key?.let { map[it] }
    @Synchronized fun put(key: String, picture: GroundPicture) { map[key] = picture }
    @Synchronized fun clear() { map.clear() }
    /** Gives up the pictures least lately used until [keep] are left. */
    @Synchronized fun trimTo(keep: Int) {
        val it = map.entries.iterator()
        while (map.size > keep && it.hasNext()) { it.next(); it.remove() }
    }
}

/** Long enough that the work is not done in the middle of a track change. */
private const val GROUND_PREFETCH_DELAY_MS = 60L

/**
 * How long the player has been open before the pictures ahead are made, the next one included: the opening lasts ~620 ms (colour 45 ms, then the
 * spring at rate 11.36 down to 0.0015). At 400 ms, and the next one at 60 ms, the bakes (80-100 ms of a core each) ran inside it: after a run of
 * « suivant », a tenth of its frames were late. This one's picture is not held back: it is the one shown.
 */
internal const val GROUND_OPEN_SETTLE_MS = 650L

/**
 * How long after the close starts the pictures ahead wait: the close lasts ~400 ms (the fall ~170 ms, then the landing and the colour leaving).
 * Until the player had gone (`playerOpen` false, at the end), the warmer went on making them all through it: a run of « suivant » in the player,
 * then Back, and the close ran beside two or three bakes.
 */
internal const val GROUND_CLOSE_SETTLE_MS = 500L

/** When the player last opened and last started closing: the pictures made ahead wait for either to be over. */
internal object GroundPace {
    @Volatile var openedAt: Long = Long.MIN_VALUE / 2
    @Volatile var closedAt: Long = Long.MIN_VALUE / 2

    /** How long to wait, at [now], for an opening started at [openedAt] and a close started at [closedAt] to be over. */
    fun waitLeft(now: Long, openedAt: Long = this.openedAt, closedAt: Long = this.closedAt): Long =
        maxOf(openedAt + GROUND_OPEN_SETTLE_MS - now, closedAt + GROUND_CLOSE_SETTLE_MS - now, 0L)

    /** Whether the player has started closing since [time] (a picture ahead begun then is given up). */
    fun closedSince(time: Long, closedAt: Long = this.closedAt): Boolean = closedAt >= time

    /** Whether the player has started opening since [time] (a picture ahead begun then is given up). */
    fun openedSince(time: Long, openedAt: Long = this.openedAt): Boolean = openedAt >= time

    suspend fun awaitSettled() {
        val left = waitLeft(android.os.SystemClock.uptimeMillis())
        if (left > 0L) kotlinx.coroutines.delay(left)
    }
}
private const val GROUND_WARM_GAP_MS = 16L

/**
 * The ground is baked at the screen's own resolution: at 0.75 (9c887483) the sharp cover across the top was enlarged by a third on screen
 * and read soft and jagged. The bake runs off the main thread, once per record.
 */
private const val GROUND_BAKE_SCALE = 1f

/** How long after the player closes the pictures made ahead are given up, and how many are kept then. */
private const val GROUND_TRIM_DELAY_MS = 3_000L
private const val GROUND_KEPT_CLOSED = 3

/** How many songs, on each side of this one (next, previous), have their picture made while the player is open. */
internal const val GROUND_AHEAD = 8

/** How many pictures are kept: those of both sides, this one, and a spare. */
internal const val GROUND_KEPT = 2 * GROUND_AHEAD + 3

/** [first] and [second] taken one after the other, so the nearest of both come first. */
private fun <T> interleaved(first: List<T>, second: List<T>): List<T> =
    (0 until maxOf(first.size, second.size)).flatMap { i -> listOfNotNull(first.getOrNull(i), second.getOrNull(i)) }

/** The songs the pictures are made for: this one, the next, and the ones around it, nearest first along the way being gone. */
private data class GroundTargets(val current: Track?, val next: Track?, val ordered: List<Track>)

/** The size the cover is read at for the ground: matches PlayerViewModel.NOTIFICATION_COVER_PX so the cache hits 100%. */
private const val GROUND_COVER_PX = 1024

/** The size a cover is read at to make its aurora: it is scaled to 64 px and blurred, so no more is needed. */
private const val AURORA_ART_PX = 192

/** Where in its slow drift the still aurora is taken: any moment of it is the same kind of picture. */
private const val AURORA_STILL_S = 12f

/** Where the cover's square starts, in design px: it bleeds off the top, as the design draws it. */
private const val GROUND_COVER_TOP = -70f

/** Cover, title and artist — the mockup's dominant block. */
@Composable
private fun HeroPanel(
    currentTrack: Track?,
    queueIndex: Int,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (Long) -> Unit,
    /** A guest of the song (a feat.), whose page is opened by name. */
    onOpenArtistNamed: (String) -> Unit = {},
    heroTitleAnchor: com.ikko.aura.ui.components.HeroAnchor,
    heroSubAnchor: com.ikko.aura.ui.components.HeroAnchor,
    heroUiAlpha: () -> Float,
    isFavorite: Boolean,
    onFavoriteToggle: () -> Unit,
    isLiked: Boolean,
    onLikeToggle: () -> Unit,
    onDislike: () -> Unit,
    automixEnabled: Boolean,
    onAutomixToggle: () -> Unit,
    audioOutput: com.ikko.aura.data.model.AudioOutputState,
    onSelectAudioOutput: (Int?) -> Unit,
    queueOpen: Boolean,
    marqueeActive: Boolean = true,
    onQueueToggle: () -> Unit,
    onShowLyrics: () -> Unit,
) {
    // The cover, title and artist slide through the queue as one block across the panel's whole width.
    var panelWidthPx by remember { mutableIntStateOf(0) }
    // No glass behind the cover and the names any more: they sit straight on the page, over the dark fade at its top.
    Box(modifier = Modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { panelWidthPx = it.width }
            // No card around it, so no padding of its own: the text starts on the page margin, the same line the
            // progress bar starts on.
            .padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The title and artist sit at the foot of the cover, on the part of it that has melted into the flat colour,
        // the artist right under the title; a title that needs a second line takes it.
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Bottom) {
            // Only the names change with the track, so only they fade: the toolbar beside them stays as it is.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(designUnit() * 25f)) {
            // The names of the next song take the place of the ones before at once. No AnimatedContent: even with no
            // transition it keeps the old names composed for a frame or two, and spamming "next" they showed over the new ones.
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.BottomStart,
            ) {
                val shown = currentTrack
                // The names at the left, the toolbar (Automix, favourite) at the right, centred on the title and the artist together.
                    // On the way to the lyrics or queue (or when returning to the player) the names step aside and settle with the controls.
                    val namesHero = com.ikko.aura.ui.components.LocalHero.current
                    Column(
                        Modifier.fillMaxWidth().graphicsLayer {
                            if (namesHero.srcTitle == null && namesHero.srcSub == null) {
                                alpha = heroUiAlpha()
                                translationY = namesHero.playerUiRise() * 12.dp.toPx()
                            }
                        },
                    ) {
                        // The title opens nothing. The artist opens a menu: the release (album, EP or single, with its name) or the artist (with theirs).
                        val artistMenu = rememberGlassMenuState()
                        // Who is on the song: the line under the title names them, and the menu opens each one's page.
                        val shownCredits = com.ikko.aura.ui.components.rememberCredits(shown)
                        val shownTitle = remember(shown?.title) {
                            shown?.title?.let { com.ikko.aura.reco.TrackCredits.cleanTitle(it) } ?: "Aucun titre"
                        }
                        val shownArtistLine = remember(shown?.title, shown?.artist, shownCredits) {
                            shown?.let { com.ikko.aura.reco.TrackCredits.libraryLine(it.title, it.artist, shownCredits) } ?: "—"
                        }
                        val artistLift = remember(shownArtistLine) {
                            com.ikko.aura.ui.components.PlayerMorph.NAMES_CLOSER +
                                if (com.ikko.aura.ui.components.PlayerMorph.artistNeedsLift(shownArtistLine)) com.ikko.aura.ui.components.PlayerMorph.ARTIST_SCRIPT_LIFT else 0f
                        }
                        Text(
                            text = shownTitle,
                            style = MaterialTheme.typography.titleLarge.copy(
                                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                            ),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = designSp(60f),
                            lineHeight = designSp(76f),
                            letterSpacing = designSp(60f * -0.02f),
                            color = com.ikko.aura.ui.theme.vibrantTitle(Color.White),
                            // One line, as in the mini player: a longer title is cut and scrolls once to be read in full,
                            // so it never pushes the controls down.
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(Modifier.morphAnchor(com.ikko.aura.ui.components.MorphAnchor.TITLE, inPill = false))
                                // The line is tall enough for Latin descenders (y, g, p, q, j) while still bounding taller fallback scripts.
                                .height(designUnit() * 82f)
                                .clip(RoundedCornerShape(6.dp))
                                .basicMarquee(iterations = if (marqueeActive) 1 else 0),
                        )
                        Spacer(Modifier.height(designUnit() * 2f))
                        Text(
                            text = shownArtistLine,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                            ),
                            fontWeight = FontWeight.Bold,
                            // A little larger than the 42 it was (still well under the title's 60): close under the title it read small.
                            fontSize = designSp(com.ikko.aura.ui.components.PlayerMorph.PLAYER_ARTIST_SIZE),
                            lineHeight = designSp(56f),
                            color = com.ikko.aura.ui.theme.vibrantSubtitle(rememberPlayerAccent().copy(alpha = 0.8f)),
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .fillMaxWidth()
                                // Close under the title, as Apple Music sets it (about 0.6 of the title's capital between the two, from about 1):
                                // drawn higher, the room it takes unchanged, so nothing under it moves; in every script (measured, Japanese reaches
                                // the Latin capitals' height), a little more for those that weigh low (see PlayerMorph.artistNeedsLift). Before the
                                // anchor, so the travelling artist lands where it is drawn.
                                .offset(y = designUnit() * -artistLift)
                                .then(Modifier.morphAnchor(com.ikko.aura.ui.components.MorphAnchor.ARTIST, inPill = false))
                                .height(designUnit() * 60f)
                                .glassMenuAnchor(artistMenu)
                                .clip(RoundedCornerShape(6.dp))
                                .then(if (shown == null) Modifier else Modifier.clickable { artistMenu.open() })
                                .basicMarquee(iterations = if (marqueeActive) 1 else 0),
                        )
                        val kinds = androidx.hilt.navigation.compose.hiltViewModel<com.ikko.aura.viewmodel.ReleaseKindViewModel>()
                        if (shown != null) {
                            // What the release is called under the row: its name; and what it is (album, EP, single) in the row's own words.
                            val albumName = shown.album.trim().takeIf {
                                it.isNotEmpty() && !it.equals("YouTube Music", ignoreCase = true) && !it.equals("JioSaavn", ignoreCase = true) && !it.startsWith("<")
                            }
                            var kind by remember(shown.artist, albumName) { mutableStateOf(com.ikko.aura.viewmodel.ReleaseKindViewModel.fromTitle(albumName)) }
                            // Asked when the menu opens (the first time for an artist it asks the catalogues, the next times it is kept).
                            LaunchedEffect(artistMenu.isOpen, shown.artist, albumName) {
                                if (artistMenu.isOpen && albumName != null && kind == null) kinds.kindOf(shown.artist, albumName)?.let { kind = it }
                            }
                            DesignMenu(state = artistMenu, width = 280.dp, shade = 0.24f, alignStart = true) {
                                val go: (() -> Unit) -> () -> Unit = { action -> { artistMenu.close(); action() } }
                                DesignMenuRow(
                                    label = com.ikko.aura.viewmodel.ReleaseKindViewModel.rowLabel(kind), subtitle = albumName,
                                    icon = CupertinoIcons.AlbumFilled, onClick = go { onOpenAlbum(shown.albumId) },
                                )
                                DesignMenuDivider()
                                // One row an artist, the main one first: it opens as it always did, a guest by its name.
                                val names = remember(shown.title, shown.artist, shownCredits) {
                                    com.ikko.aura.reco.TrackCredits.names(shown.title, shown.artist, shownCredits)
                                }
                                if (names.size <= 1) {
                                    DesignMenuRow(label = "Voir l'artiste", subtitle = shown.artist, icon = CupertinoIcons.PersonFilled, onClick = go { onOpenArtist(shown.artistId) })
                                } else names.forEachIndexed { i, name ->
                                    DesignMenuRow(
                                        label = "Voir l'artiste", subtitle = name, icon = CupertinoIcons.PersonFilled,
                                        // The song's own artist opens as it always did; any other name (a guest, or one of a duet's
                                        // names that the library holds as one artist) opens by its own name.
                                        onClick = go {
                                            if (i == 0 && com.ikko.aura.reco.ArtistNames.key(name) == com.ikko.aura.reco.ArtistNames.key(shown.artist)) onOpenArtist(shown.artistId)
                                            else onOpenArtistNamed(name)
                                        },
                                    )
                                }
                            }
                        }
                    }
            }
                    val toolbarHero = com.ikko.aura.ui.components.LocalHero.current
                    PlayerToolbar(
                        automixEnabled = automixEnabled,
                        onAutomixToggle = onAutomixToggle,
                        isLiked = isLiked,
                        onLikeToggle = onLikeToggle,
                        onDislike = onDislike,
                        isFavorite = isFavorite,
                        onFavoriteToggle = onFavoriteToggle,
                        audioOutput = audioOutput,
                        onSelectAudioOutput = onSelectAudioOutput,
                        queueOpen = queueOpen,
                        onQueueToggle = onQueueToggle,
                        onShowLyrics = onShowLyrics,
                        modifier = Modifier
                            .graphicsLayer {
                                alpha = heroUiAlpha()
                                translationY = toolbarHero.playerUiRise() * 12.dp.toPx()
                            },
                    )
            }
        }

        }    }
}

@Composable
private fun TransportRow(
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onShuffleToggle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onRepeatCycle: () -> Unit,
) {
    // Each its own feel: a song changing, playback starting or stopping, a mode switched on or off.
    val wisp = com.ikko.aura.ui.components.rememberHaptics()
    val u = designUnit()
    // As drawn: the glyphs' centre line 69 design px above the row's foot; shuffle and repeat in 100 px areas, previous and
    // next in 120, the frosted play button 136 across — spread over the width with equal gaps.
    val glyphCenter = u * 69f
    Row(
        modifier = Modifier.fillMaxWidth().height(TRANSPORT_HEIGHT),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        FlankIcon(Modifier.morphChromeMotion(riseDp = 18.dp, minScale = 0.90f)) {
            UtilityIcon(
                icon = CupertinoIcons.Shuffle,
                contentDescription = "Lecture aléatoire",
                active = shuffleEnabled,
                onClick = { wisp.perform(if (shuffleEnabled) com.ikko.aura.ui.components.Haptic.ToggleOff else com.ikko.aura.ui.components.Haptic.ToggleOn); onShuffleToggle() },
                glyphSize = 21.dp,
                touchWidth = u * 100f,
                touchHeight = glyphCenter * 2,
                dot = true,
            )
        }
        TransportTile(
            width = u * 120f,
            glyphCenter = glyphCenter,
            glyphSize = 34.dp,
            icon = CupertinoIcons.SkipPrevious,
            anchor = Modifier.morphChromeMotion(riseDp = 18.dp, minScale = 0.90f),
            contentDescription = "Précédent",
            skipDirection = -1,
            onClick = { wisp.perform(com.ikko.aura.ui.components.Haptic.Skip); onPrevious() },
        )
        TransportTile(
            width = u * 136f,
            glyphCenter = glyphCenter,
            // Larger than previous and next, as Apple Music draws it: the button that matters most stands out a little.
            glyphSize = 44.dp,
            icon = if (isPlaying) CupertinoIcons.Pause else CupertinoIcons.Play,
            playing = isPlaying,
            anchor = Modifier.morphAnchor(com.ikko.aura.ui.components.MorphAnchor.PLAY, inPill = false),
            contentDescription = if (isPlaying) "Pause" else "Lecture",
            onClick = {
                wisp.perform(if (isPlaying) com.ikko.aura.ui.components.Haptic.Pause else com.ikko.aura.ui.components.Haptic.Play)
                onPlayPause()
            },
        )
        TransportTile(
            width = u * 120f,
            glyphCenter = glyphCenter,
            glyphSize = 34.dp,
            icon = CupertinoIcons.SkipNext,
            anchor = Modifier.morphAnchor(com.ikko.aura.ui.components.MorphAnchor.NEXT, inPill = false),
            contentDescription = "Suivant",
            skipDirection = 1,
            onClick = { wisp.perform(com.ikko.aura.ui.components.Haptic.Skip); onNext() },
        )
        FlankIcon(Modifier.morphChromeMotion(riseDp = 18.dp, minScale = 0.90f)) {
            UtilityIcon(
                icon = if (repeatMode == RepeatMode.ONE) CupertinoIcons.RepeatOne else CupertinoIcons.Repeat,
                contentDescription = "Répéter",
                active = repeatMode != RepeatMode.OFF,
                // Off, all, one, then off again: the last step switches it off.
                onClick = { wisp.perform(if (repeatMode == RepeatMode.ONE) com.ikko.aura.ui.components.Haptic.ToggleOff else com.ikko.aura.ui.components.Haptic.ToggleOn); onRepeatCycle() },
                glyphSize = 21.dp,
                touchWidth = u * 100f,
                touchHeight = glyphCenter * 2,
                dot = true,
            )
        }
    }
}

/** The shuffle and repeat icons, with their glyphs on the same line as the main controls' (their areas share the tall row). */
@Composable
private fun FlankIcon(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.fillMaxHeight(),
        contentAlignment = Alignment.BottomCenter,
    ) { content() }
}

@Composable
private fun RowScope.TransportTile(
    width: Dp,
    /** How far above the row's foot the glyph's centre line is. */
    glyphCenter: Dp,
    glyphSize: Dp,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    glyphColor: Color = rememberPlayerInk(),
    /** 1 for "next", -1 for "previous": the two triangles then chase on a press, as on iOS. 0 for the play button. */
    skipDirection: Int = 0,
    /** For the play / pause tile: whether it is playing. The glyph then morphs between the two instead of swapping. */
    playing: Boolean? = null,
    /** The frosted round button behind the glyph (the play button). */
    framed: Boolean = false,
    /** Where the glyph is, for what travels between the mini player and the player (see MorphTravellers). */
    anchor: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    // Driven 100% by Animatables from interactionSource.interactions (ZERO recompositions on press/release
    // and zero animation delay frames), so Play/Pause and Skip stay locked at 90 FPS.
    val halo = remember { androidx.compose.animation.core.Animatable(0f) }
    val chase = remember { androidx.compose.animation.core.Animatable(1f) }
    val sink = remember { androidx.compose.animation.core.Animatable(1f) }
    val morph = remember { androidx.compose.animation.core.Animatable(if (playing == true) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(playing) {
        if (playing != null) {
            morph.animateTo(
                targetValue = if (playing) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 920f),
            )
        }
    }
    androidx.compose.runtime.LaunchedEffect(interactionSource, skipDirection) {
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is androidx.compose.foundation.interaction.PressInteraction.Press -> {
                    launch { sink.animateTo(0.88f, spring(dampingRatio = 1f, stiffness = 1500f)) }
                    launch { halo.snapTo(HALO_ALPHA) }
                    if (skipDirection != 0) {
                        launch {
                            chase.snapTo(0f)
                            chase.animateTo(1f, tween(CHASE_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                        }
                    }
                }
                is androidx.compose.foundation.interaction.PressInteraction.Release,
                is androidx.compose.foundation.interaction.PressInteraction.Cancel -> {
                    launch { sink.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 860f)) }
                    launch { halo.animateTo(0f, tween(HALO_FADE_MS)) }
                }
            }
        }
    }

    // Just the glyph: no glass, no fill, no outline — the tile is only the touch area around it.
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .clip(ButtonShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        val glyphModifier = Modifier.padding(bottom = glyphCenter - glyphSize / 2).size(glyphSize).then(anchor)
        // The halo is drawn behind the glyph, centred on it, about twice its size.
        Box(
            modifier = glyphModifier.drawBehind {
                val a = halo.value
                if (a > 0.002f) drawCircle(Color.White.copy(alpha = a), radius = size.minDimension * 1.3f / 2f)
            },
            contentAlignment = Alignment.Center,
        ) {
            if (skipDirection != 0) {
                SkipGlyph(
                    forward = skipDirection > 0,
                    color = glyphColor,
                    progress = { chase.value },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = sink.value
                            scaleX = s
                            scaleY = s
                        }
                        .semantics { this.contentDescription = contentDescription },
                )
            } else if (playing != null) {
                Icon(
                    imageVector = CupertinoIcons.Play,
                    contentDescription = if (playing) null else contentDescription,
                    tint = glyphColor,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val m = morph.value
                        val playScale = (1f - 0.65f * m) * sink.value
                        scaleX = playScale; scaleY = playScale
                        alpha = (1f - m).coerceIn(0f, 1f)
                    },
                )
                Icon(
                    imageVector = CupertinoIcons.Pause,
                    contentDescription = if (playing) contentDescription else null,
                    tint = glyphColor,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val m = morph.value
                        val pauseScale = (0.35f + 0.65f * m) * sink.value
                        scaleX = pauseScale; scaleY = pauseScale
                        alpha = m.coerceIn(0f, 1f)
                    },
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = glyphColor,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val s = sink.value
                        scaleX = s
                        scaleY = s
                    },
                )
            }
        }
    }
}

/** The dark wash under the player's frosted buttons: the record's flat colour, taken darker, at about a third. */
// Not static: a static local recomposed the whole player under it at each change of record; this one, only the glass that reads it.
private val LocalPlayerGlassTint = androidx.compose.runtime.compositionLocalOf { Color(0x52081824) }

/** The ground picture now showing, so the two round buttons can look through to a blurred piece of it. */
internal val LocalGroundPicture = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<GroundPicture?>?> { null }

private enum class PlayerMoreMenuPage { ROOT, OUTPUTS, SLEEP_TIMER }

/**
 * The title's two buttons (the favourite star, the ⋯ menu): bare glyphs, as shuffle and repeat are, in the player's ink, with their sink on
 * press. Drawn a little larger than shuffle's 21 dp (their strokes are finer), so they weigh as the title beside them; the touch area is
 * [PLAYER_DISC_U] across.
 */
@Composable
private fun PlayerCircleGlyph(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    @Suppress("UNUSED_PARAMETER") active: Boolean = false,
    iconRotation: Float = 0f,
    /** What a press feels like: a favourite kept, taken back, or a plain tap. */
    haptic: com.ikko.aura.ui.components.Haptic = com.ikko.aura.ui.components.Haptic.Tap,
    /** The glyph's size: the ⋯'s three dots are drawn a little larger than the star, to weigh as much. */
    glyphSize: Dp = PLAYER_TITLE_GLYPH,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val wisp = com.ikko.aura.ui.components.rememberHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val sink = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = if (pressed) spring(dampingRatio = 1f, stiffness = 1200f) else spring(dampingRatio = 0.55f, stiffness = 520f),
        label = "title-button-sink",
    )
    val ink = rememberPlayerInk()
    Box(
        modifier = modifier
            .size(u * PLAYER_DISC_U)
            .clip(CircleShape)
            .clickable(interactionSource = interactionSource, indication = null) {
                wisp.perform(haptic)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.animation.AnimatedContent(
            targetState = icon,
            transitionSpec = {
                val ease = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                androidx.compose.animation.ContentTransform(
                    targetContentEnter = androidx.compose.animation.fadeIn(tween(170, easing = ease)) +
                        androidx.compose.animation.scaleIn(
                            androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 480f),
                            initialScale = 0.84f,
                        ),
                    initialContentExit = androidx.compose.animation.fadeOut(tween(110, easing = ease)) +
                        androidx.compose.animation.scaleOut(tween(110, easing = ease), targetScale = 0.86f),
                    sizeTransform = androidx.compose.animation.SizeTransform(clip = false),
                )
            },
            label = "playerCircleGlyph",
        ) { glyph ->
            Icon(
                imageVector = glyph,
                contentDescription = contentDescription,
                tint = ink,
                modifier = Modifier
                    .size(glyphSize)
                    .graphicsLayer {
                        val k = sink.value
                        scaleX = k
                        scaleY = k
                        rotationZ = iconRotation
                    },
            )
        }
    }
}

/**
 * The star's glyph: measured beside the names (about 85 to 100 px for the title and the artist together), 23 dp drew a 50 px star, too
 * small; at 30 it is about 65, clearly larger and still under the two names.
 */
private val PLAYER_TITLE_GLYPH = 28.dp

/** The title's buttons' touch area across, design px: about the height of the title and the artist together. */
private const val PLAYER_DISC_U = 108f

/** The title's two actions: the favourite star and the ⋯ menu, styled as BitChord's vibrant chrome glass discs. */
@Composable
private fun PlayerToolbar(
    automixEnabled: Boolean,
    onAutomixToggle: () -> Unit,
    isLiked: Boolean,
    onLikeToggle: () -> Unit,
    onDislike: () -> Unit,
    isFavorite: Boolean,
    onFavoriteToggle: () -> Unit,
    audioOutput: com.ikko.aura.data.model.AudioOutputState,
    onSelectAudioOutput: (Int?) -> Unit,
    queueOpen: Boolean,
    onQueueToggle: () -> Unit,
    onShowLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val accent = rememberPlayerInk()
    val moreMenu = rememberGlassMenuState()
    val sleepVm: com.ikko.aura.viewmodel.SleepTimerViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val sleepStatus by sleepVm.status.collectAsStateWithLifecycle()
    val sleepActive = sleepStatus !is com.ikko.aura.viewmodel.SleepTimerViewModel.Status.Off
    val sleepSubtitle = when (val s = sleepStatus) {
        com.ikko.aura.viewmodel.SleepTimerViewModel.Status.Off -> null
        com.ikko.aura.viewmodel.SleepTimerViewModel.Status.EndOfTrack -> "Fin du titre"
        is com.ikko.aura.viewmodel.SleepTimerViewModel.Status.Minutes -> "Dans ${s.left} min"
    }
    // Sub-pages right inside the morphing glass menu; resets to root whenever closed.
    var menuPage by remember { mutableStateOf(PlayerMoreMenuPage.ROOT) }
    LaunchedEffect(moreMenu.isOpen) { if (!moreMenu.isOpen) menuPage = PlayerMoreMenuPage.ROOT }
    Row(
        modifier = modifier
            // Centred on the two names as they are drawn (the artist sits NAMES_CLOSER higher than its room), the same for every song.
            .offset(y = u * -(com.ikko.aura.ui.components.PlayerMorph.NAMES_CLOSER / 2f))
            .morphChromeMotion(riseDp = 30.dp, minScale = 0.92f)
            .height(u * (PLAYER_DISC_U + 8f)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 16f),
    ) {
        PlayerCircleGlyph(
            icon = if (isFavorite) CupertinoIcons.StarFilled else CupertinoIcons.Star,
            contentDescription = "Favori",
            active = isFavorite,
            haptic = if (isFavorite) com.ikko.aura.ui.components.Haptic.ToggleOff else com.ikko.aura.ui.components.Haptic.Confirm,
            onClick = onFavoriteToggle,
        )
        PlayerCircleGlyph(
            icon = CupertinoIcons.MoreVertical,
            contentDescription = "Plus d'options",
            active = moreMenu.isOpen,
            iconRotation = 90f,
            glyphSize = 34.dp,
            onClick = { moreMenu.open() },
            modifier = Modifier.glassMenuAnchor(moreMenu),
        )
    }
    DesignMenu(state = moreMenu, width = 250.dp, shade = 0.24f) {
        val go: (() -> Unit) -> () -> Unit = { action -> { moreMenu.close(); action() } }
        when (menuPage) {
            PlayerMoreMenuPage.OUTPUTS -> {
                DesignMenuRow(label = "Sortie audio", icon = CupertinoIcons.ChevronLeft, keepOpen = true, onClick = { menuPage = PlayerMoreMenuPage.ROOT })
                DesignMenuDivider()
                DesignMenuRow(
                    label = "Automatique",
                    subtitle = audioOutput.deviceName.takeIf { audioOutput.selectedDeviceId == null },
                    icon = CupertinoIcons.Headphones,
                    selected = audioOutput.selectedDeviceId == null,
                    accent = accent,
                    onClick = go { onSelectAudioOutput(null) },
                )
                audioOutput.available.forEach { output ->
                    DesignMenuRow(
                        label = output.name,
                        subtitle = if (output.supportsHiRes) "Haute résolution" else null,
                        icon = if (output.type == AudioOutputType.USB_DAC) CupertinoIcons.MusicNote else CupertinoIcons.Headphones,
                        selected = output.deviceId == audioOutput.selectedDeviceId,
                        accent = accent,
                        onClick = go { onSelectAudioOutput(output.deviceId) },
                    )
                }
            }
            PlayerMoreMenuPage.SLEEP_TIMER -> {
                DesignMenuRow(label = "Minuteur de veille", icon = CupertinoIcons.ChevronLeft, keepOpen = true, onClick = { menuPage = PlayerMoreMenuPage.ROOT })
                DesignMenuDivider()
                listOf(15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "1 heure").forEach { (mins, label) ->
                    DesignMenuRow(
                        label = label,
                        icon = CupertinoIcons.ClockFilled,
                        selected = (sleepStatus as? com.ikko.aura.viewmodel.SleepTimerViewModel.Status.Minutes)?.left == mins,
                        accent = accent,
                        onClick = go { sleepVm.startMinutes(mins) },
                    )
                }
                DesignMenuRow(
                    label = "Fin du titre",
                    icon = CupertinoIcons.MusicNote,
                    selected = sleepStatus is com.ikko.aura.viewmodel.SleepTimerViewModel.Status.EndOfTrack,
                    accent = accent,
                    onClick = go { sleepVm.startEndOfTrack() },
                )
                if (sleepActive) {
                    DesignMenuDivider()
                    DesignMenuRow(
                        label = "Désactiver",
                        subtitle = sleepSubtitle,
                        icon = CupertinoIcons.Close,
                        onClick = go { sleepVm.cancel() },
                    )
                }
            }
            PlayerMoreMenuPage.ROOT -> {
                DesignMenuRow(
                    label = if (isLiked) "Je n'aime plus" else "J'aime bien",
                    icon = if (isLiked) CupertinoIcons.HeartFilled else CupertinoIcons.Heart,
                    selected = isLiked, accent = accent, onClick = go(onLikeToggle),
                )
                DesignMenuRow(
                    label = "Automix", subtitle = if (automixEnabled) "Activé" else "Désactivé",
                    icon = CupertinoIcons.AutoAwesome, selected = automixEnabled, accent = accent, onClick = go(onAutomixToggle),
                )
                DesignMenuDivider()
                DesignMenuRow(
                    label = if (queueOpen) "Masquer la file" else "File d'attente",
                    icon = CupertinoIcons.Queue, onClick = go(onQueueToggle),
                )
                DesignMenuRow(label = "Paroles", icon = CupertinoIcons.MusicNote, onClick = go(onShowLyrics))
                DesignMenuRow(
                    label = "Minuteur de veille",
                    subtitle = sleepSubtitle,
                    icon = CupertinoIcons.ClockFilled,
                    selected = sleepActive,
                    accent = accent,
                    keepOpen = true,
                    onClick = { menuPage = PlayerMoreMenuPage.SLEEP_TIMER },
                )
                DesignMenuRow(
                    label = "Sortie audio",
                    subtitle = audioOutput.deviceName ?: audioOutput.type.label(),
                    icon = CupertinoIcons.Headphones, keepOpen = true, onClick = { menuPage = PlayerMoreMenuPage.OUTPUTS },
                )
                DesignMenuDivider()
                DesignMenuRow(label = "Je n'aime pas", subtitle = "Passe au suivant", icon = CupertinoIcons.Close, onClick = go(onDislike))
            }
        }
    }
}

@Composable
private fun UtilityIcon(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    activeTint: Color = rememberPlayerInk(),
    filledIcon: ImageVector = icon,
    /** The glyph's own size: the touch area stays 48 dp. A little different per icon, to even out how heavy they look. */
    glyphSize: Dp = 21.dp,
    /** The touch area (the glyph is centred in it). */
    touchWidth: Dp = 48.dp,
    touchHeight: Dp = 48.dp,
    /** A small dot under the glyph while the mode is on (shuffle, repeat), as drawn. */
    dot: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val sinkState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = if (pressed) {
            spring(dampingRatio = 1f, stiffness = 1200f)
        } else {
            spring(dampingRatio = 0.55f, stiffness = 520f)
        },
        label = "utility-sink",
    )
    // On, the mode is a filled disc in the player's ink behind the glyph (as Apple Music marks shuffle and repeat), the glyph in the page's
    // deep colour over it; it comes and goes on a small spring.
    val dotState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (dot && active) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 700f),
        label = "utility-disc",
    )
    val ink = rememberPlayerInk()
    val deep = com.ikko.aura.ui.theme.LocalNowPlayingTheme.current.value.solid
    Box(
        modifier = Modifier
            .size(touchWidth, touchHeight)
            .clip(ChipShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .drawBehind {
                val v = dotState.value
                if (v > 0.002f) {
                    // Opaque, it grows and shrinks rather than fading: a fading disc under a glyph changing colour showed a grey between
                    // the two. About 1.7 times the glyph across, inside the 100 wide touch area (which clips).
                    val r = minOf(glyphSize.toPx() * 0.85f * v, size.width / 2f - 1f) * sinkState.value
                    drawCircle(ink, radius = r)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        FillableIcon(
            outline = icon,
            filled = filledIcon,
            active = active,
            contentDescription = contentDescription,
            tint = if (active) activeTint else ink.copy(alpha = 0.64f),
            modifier = Modifier
                .size(glyphSize)
                .graphicsLayer {
                    val s = sinkState.value
                    scaleX = s
                    scaleY = s
                },
        )
        // The same glyph in the page's deep colour, cut to the disc: dark exactly where the disc is, as it grows or shrinks, never a colour
        // in between.
        val onDisc = androidx.compose.ui.graphics.lerp(deep, Color.Black, 0.25f)
        val discClip = remember { androidx.compose.ui.graphics.Path() }
        FillableIcon(
            outline = icon,
            filled = filledIcon,
            active = active,
            contentDescription = null,
            tint = onDisc,
            modifier = Modifier
                .size(glyphSize)
                .graphicsLayer {
                    val s = sinkState.value
                    scaleX = s
                    scaleY = s
                }
                .drawWithContent {
                    val v = dotState.value
                    if (v <= 0.002f) return@drawWithContent
                    val r = (glyphSize.toPx() * 0.85f * v).coerceAtMost(touchWidth.toPx() / 2f - 1f)
                    discClip.reset()
                    discClip.addOval(androidx.compose.ui.geometry.Rect(center, r))
                    clipPath(discClip) { this@drawWithContent.drawContent() }
                },
        )
    }
}

private fun AudioOutputType.label(): String = when (this) {
    AudioOutputType.PHONE_SPEAKER -> "Haut-parleur"
    AudioOutputType.WIRED_HEADSET -> "Casque filaire"
    AudioOutputType.BLUETOOTH -> "Bluetooth"
    AudioOutputType.USB_DAC -> "DAC USB-C"
}

/**
 * Collects a [StateFlow] only while [active] is true (zero recompositions while parked),
 * catching up synchronously to [StateFlow.value] on the exact composition frame [active] becomes true
 * so opening after a background track change never renders a stale pre-close snapshot.
 */
@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectWhileActive(active: Boolean): androidx.compose.runtime.State<T> {
    val state = remember(this) { mutableStateOf(value) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    if (active) {
        val current = value
        if (state.value != current) state.value = current
    }
    LaunchedEffect(this, active, lifecycle) {
        if (active) {
            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                collect { state.value = it }
            }
        }
    }
    return state
}
