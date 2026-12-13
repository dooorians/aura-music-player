package com.ikko.aura

import com.ikko.aura.ui.components.heroRipple
import android.net.Uri
import androidx.navigation.NavBackStackEntry
import com.ikko.aura.ui.theme.AuraMotion
import com.ikko.aura.ui.theme.CupertinoIcons
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.debounce
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.FloatingPlayerPill
import com.ikko.aura.ui.components.AlbumArtBackground
import com.ikko.aura.ui.components.AlbumTheme
import com.ikko.aura.ui.components.LocalAuraBackdrop
import com.ikko.aura.ui.components.backdrop.GlassSettle
import com.ikko.aura.ui.components.backdrop.LocalGlassSettle
import com.ikko.aura.ui.components.backdrop.backdrops.LayerBackdrop
import com.ikko.aura.ui.components.backdrop.backdrops.layerBackdrop
import com.ikko.aura.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.ikko.aura.ui.components.PermissionGate
import com.ikko.aura.ui.screens.album.AlbumScreen
import com.ikko.aura.ui.screens.album.AlbumListScreen
import com.ikko.aura.ui.screens.artist.ArtistScreen
import com.ikko.aura.ui.equalizer.EqualizerScreen
import com.ikko.aura.ui.screens.home.HomeScreen
import com.ikko.aura.ui.screens.library.LibraryScreen
import com.ikko.aura.ui.screens.nowplaying.NowPlayingScreen
import com.ikko.aura.ui.screens.playlist.PlaylistScreen
import com.ikko.aura.ui.screens.search.SearchPanel
import com.ikko.aura.ui.screens.settings.SourceOrderScreen
import com.ikko.aura.ui.screens.ytm.RemoteAlbumScreen
import com.ikko.aura.ui.screens.ytm.RemoteArtistScreen
import com.ikko.aura.ui.screens.ytm.YtmAlbumScreen
import com.ikko.aura.ui.screens.ytm.YtmArtistScreen
import com.ikko.aura.ui.screens.settings.SettingsScreen
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.LocalNowPlayingMesh
import com.ikko.aura.ui.theme.LocalPageTheme
import com.ikko.aura.ui.theme.LocalSearchOpener
import com.ikko.aura.ui.components.LocalPageMotion
import com.ikko.aura.ui.components.PageSwitchPill
import com.ikko.aura.ui.components.LocalTabCapsule
import com.ikko.aura.ui.components.PageMotionSpec
import com.ikko.aura.ui.components.PageMotionState
import com.ikko.aura.ui.components.PagedContainer
import com.ikko.aura.ui.components.TabCapsule
import com.ikko.aura.ui.components.TabCapsuleState
import com.ikko.aura.ui.components.capsuleBottom
import com.ikko.aura.ui.components.capsuleTo
import com.ikko.aura.ui.components.capsuleWanted
import com.ikko.aura.ui.components.rememberPageMotion
import com.ikko.aura.viewmodel.TabCapsuleViewModel
import kotlinx.coroutines.flow.collectLatest
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Routes presented as a sheet over the page, fading in and out, rather than pushed in from the side. */
/** What the navigation transitions have worked out about the player's card, for the screen to read. */
/**
 * The back of a page that the player can be open over: off while the player owns the back (unless, [sideways], the player is stepping aside for
 * a page). It reads the player's card in its own small scope: read by the page itself, every opening and closing of the player recomposed the
 * whole page, on the heaviest frame of the move.
 */
@Composable
fun PageBackHandler(enabled: Boolean = true, sideways: Boolean = true, onBack: () -> Unit) {
    val card = LocalSheetCard.current
    androidx.activity.compose.BackHandler(enabled = enabled && (card.owner == null || (sideways && card.leavingSideways)), onBack = onBack)
}

/**
 * Where the player's card is, and who is driving it.
 *
 * One object, with one owner, because everything else on screen is arranged around it: the page under the
 * card is drawn only above its top edge, and the mini player and the tab capsule stay away while it covers
 * them. Held as separate flags, a cancelled or interrupted transition could leave one of them saying the
 * card was still there after the player had gone — and a page clipped to a card that no longer exists is an
 * empty screen you can still tap.
 *
 * The player claims it on its first composition and gives it back when it leaves, and nothing else writes
 * to it: what it says is true as long as [owner] is not null, and means nothing once it is.
 */
@Stable
class SheetCard {
    /** The card's top edge, as a fraction of the screen's height. 0 is up, 1 is no card. Read in draw. */
    var edge by mutableFloatStateOf(1f)
        internal set

    /**
     * Where the card's top edge rests when the player is closed, and where it starts from: the docked bar's top. With the
     * floating glass pastille the card comes from, and goes back to, the foot of the screen, passing over the pastille.
     */
    var restEdge by mutableFloatStateOf(AuraMotion.SHEET_PILL_TOP_FRACTION)

    /**
     * The finger is on the mini player and pulling the player up with it. The card then sits where the finger puts it
     * ([dragTo]) and the player waits to settle until the finger is let go.
     */
    var holding by mutableStateOf(false)

    /** Where the finger has put the card's top edge, as a fraction of the screen's height; read by the mini player riding with it. */
    var dragEdge by mutableFloatStateOf(1f)
        internal set

    /** The card's speed when the finger let go, in screen heights per second (negative is up); used once, by the next move. */
    var releaseVelocity: Float = 0f

    private var activeJob: kotlinx.coroutines.Job? = null

    fun cancelAnimation() {
        activeJob?.cancel()
        activeJob = null
    }

    fun dragTo(edge: Float) {
        cancelAnimation()
        landing = 0f
        fade = 1f
        dragEdge = edge
        this.edge = edge
    }

    /**
     * The finger is resting on the part of the mini player that opens the player: the player lays itself out and records its picture now,
     * invisibly, so that the frame the tap opens it on does not have to (see NowPlayingScreen). Cleared by the tap, a swipe or a cancel.
     */
    var prewarming by mutableStateOf(false)

    /** The player composition in charge of the card, or null when there is no player on screen. */
    var owner: Any? by mutableStateOf(null)
        internal set

    /**
     * Whether the card has something to show. False from the tap on the mini player until the player has
     * drawn itself, which takes a few frames: until then the card stays hidden and the mini player stays
     * where it is, so what the eye sees is the pill, then the card with the player already in it — never
     * an empty grey card at the pill's place (the blink on opening).
     */
    var ready by mutableStateOf(true)
        internal set

    /** Takes the card over, at [edge]. [ready] is false when the player still has to draw before it shows. */
    fun claim(token: Any, edge: Float, ready: Boolean = true) {
        cancelAnimation()
        owner = token
        this.edge = edge
        this.ready = ready
        sinking = false
        landing = 0f
        pageSettle?.frozen = true
    }

    /**
     * Moves the card, if [token] still holds it. A player that has lost the card to a newer one keeps running its
     * own animation until it is disposed, and it went on writing the card's position under the new player's feet:
     * two animations on one card, which is what a stutter on reopening mid-close was.
     */
    fun move(token: Any, edge: Float) {
        if (owner === token) this.edge = edge
    }

    fun markReady() {
        ready = true
    }

    /**
     * How many pages that can sit under the card are composed right now (see UnderSheet). A closing card waits
     * for one: the page is let go while the player is open, and is composed again by the pop.
     */
    var pagesComposed by androidx.compose.runtime.mutableIntStateOf(0)
        internal set

    /**
     * True while the player is coming back from one of its own pages (the lyrics, an album) by a dissolve.
     * The page under the card is cut out wherever the card is, and a returning player claims the card at the very top
     * in its first frame: the page it was dissolving into vanished at once, and for the frames the player took to
     * fade in there was nothing on screen but the cover's wash — the blink on the way back.
     */
    var passing by mutableStateOf(false)

    /**
     * The player is leaving sideways (for the lyrics, an album) and [topRoute] is where it is going. The pages
     * kept under the player are put away for that time: with the card gone to the edge they were drawn whole, and for a
     * tap soon after the player had opened — before the page under it had been let go — the home page showed through the
     * player as it faded, over the background it was dissolving into.
     */
    var leavingSideways by mutableStateOf(false)
        internal set

    var topRoute: String? by mutableStateOf(null)
        internal set

    /** The NavBackStackEntry.id of the destination sitting directly beneath the open player. */
    var underEntryId: String? by mutableStateOf(null)
        internal set

    /** Optional page-wide GlassSettle synchronized immediately when [frozen] changes. */
    internal var pageSettle: GlassSettle? = null

    /** The glass of the pages and their header: still while the card travels over them (not when the player steps aside for a page). */
    internal var pagesSettle: GlassSettle? = null

    /** Set by the player while its card is going back down to the mini player (its Closing phase). */
    var sinking by mutableStateOf(false)
        internal set

    /** True for 1 pre-close frame at edge=0 while the opaque player card still covers the screen, refreshing all glass at rest. */
    var closeWarmActive by mutableStateOf(false)
        internal set

    /** Suppresses UnderSheet's black dimming overlay while recording the resting un-dimmed pillBackdrop during [closeWarmActive]. */
    @JvmField var capturingRestBackdrop: Boolean = false

    /**
     * How opaque the card is: fully, except on its way down, where it clears over the last of the way (from
     * SHEET_CLEAR_FROM to the mini player) as the pill takes its place. The cover's wash behind it clears with
     * it, and the page under it comes back through it, so nothing is left to appear at once when it has gone.
     */
    val cardAlpha: Float
        // Always opaque while claimed: PlayerPillHost sits above the card and crossfades (1 - fade) over it,
        // avoiding any SrcOver transparency dip where the underlying page would flash through at mid-fade.
        get() = 1f

    /**
     * The full-screen player stands over the pages, at rest: claimed, at the top, not moving, not going sideways. Nothing of the pages
     * shows, so they need not follow the song (see PersistentTabsHost).
     */
    val coversPages: Boolean
        get() = owner != null && ready && !sinking && !holding && !leavingSideways && !passing && !closeWarmActive &&
            edge <= 0.0005f && landing == 0f

    /** Progress of the pill's glass-to-album-color takeover: 0 = glass pill visible above card, 1 = album card fully shown. */
    var fade by mutableFloatStateOf(1f)

    /** True while the sheet card is actively traveling (animating open or closed), so underlying backdrops and glass freeze. */
    private var _frozen by mutableStateOf(false)
    var frozen: Boolean
        get() = _frozen
        internal set(value) {
            _frozen = value
            pageSettle?.frozen = value || owner != null
            pagesSettle?.frozen = value && !leavingSideways
        }

    /** Gives it back, if it is still ours: another player may already have taken it. */
    fun release(token: Any) {
        if (owner === token) {
            cancelAnimation()
            owner = null
            edge = 1f
            ready = true
            sinking = false
            closeWarmActive = false
            capturingRestBackdrop = false
            frozen = false
            landing = 0f
            fade = 1f
        }
    }

    /**
     * Whether a tap or drag on the mini player may open or re-catch the player now: no player holds the card,
     * or the card is currently sinking back down so the user can interrupt and pull it back up immediately.
     */
    val acceptsOpen: Boolean
        get() = owner == null || (sinking && edge >= restEdge - 0.001f)

    /** True while the card is claimed but still hidden, waiting for the player to draw. */
    val waitingToShow: Boolean get() = owner != null && !ready

    /**
     * The mini player's own rectangle, in px of the window, with its corners: where the card grows out of and lands back into (see
     * PlayerMorph). Null until the mini player has been laid out once.
     */
    var pillFrame: com.ikko.aura.ui.components.PlayerMorph.Frame? by mutableStateOf(null)

    /** The landing of a closing card: 0 at rest, about 1 at its deepest (see PlayerMorph.landingSpec). Read in draw. */
    var landing by mutableFloatStateOf(0f)

    /** The corners of the phone's screen, in px: where the card's corners end when it is full screen. */
    var screenRadiusPx = 0f

    /** The screen's dimensions in px, as the card was last drawn: used for landing drop/inset in MorphTravellers. */
    var screenWidthPx = 0f
    var screenHeightPx = 0f

    /** Where the title, the artist, play and next are in the mini player and in the player at rest, in px of the window (see MorphTravellers). */
    val pillAnchors = HashMap<String, androidx.compose.ui.geometry.Rect>()
    val playerAnchors = HashMap<String, androidx.compose.ui.geometry.Rect>()
    var pillAnchorsReady by mutableStateOf(false)

    /** Live WispJelly of the mini player so the emerging card matches its press swell pixel-for-pixel at handover. */
    var pillJelly: com.ikko.aura.ui.components.WispJelly? = null

    /**
     * The card's frame now, in a full-screen box of [width] x [height]: the mini player's rectangle grown to the screen by how far the card
     * is (its top edge, or the finger's while it pulls), and the landing. Before the mini player is measured, the full width at the edge.
     */
    fun frame(width: Float, height: Float): com.ikko.aura.ui.components.PlayerMorph.Frame {
        screenWidthPx = width
        screenHeightPx = height
        val e = if (holding) dragEdge else edge
        val pill = pillFrame ?: com.ikko.aura.ui.components.PlayerMorph.Frame(0f, restEdge * height, width, height, screenRadiusPx)
        val p = com.ikko.aura.ui.components.PlayerMorph.progress(e.coerceAtMost(restEdge), restEdge)
        return com.ikko.aura.ui.components.PlayerMorph.frame(p, pill, width, height, screenRadiusPx, landing)
    }

    /** Where the card's top edge is while it travels, as a fraction of the screen's height; 0 when it is up or absent. */
    val cardTop: Float get() = if (owner == null || edge >= 1f) 0f else edge.coerceIn(0f, 1f)

    /** Progress of opening the player sheet: 0f at mini player or closed, 1f at fullscreen. */
    val openProgress: Float
        // Not while the player is dissolving back over one of its own pages: that page is not under a card, it is
        // being faded into, and shrinking it and darkening it with the card's rise was the dark step of the blink.
        get() = if (owner == null || !ready || passing) 0f else (1f - (edge / restEdge)).coerceIn(0f, 1f)

    /** How dark the page under the card is: none of it when the card is at the mini player, all of it when the card is up. */
    val dim: Float
        get() = if (!PAGE_RECEDES_UNDER_PLAYER || owner == null || !ready) 0f else (AuraMotion.SHEET_DIM * openProgress).coerceIn(0f, 1f)
}

val LocalSheetCard = androidx.compose.runtime.staticCompositionLocalOf { SheetCard() }

/** What the navigation transitions have worked out about the player, for the screen itself to read. */
private class SheetFlags(private val card: SheetCard) {
    var opening = false
    var closing = false

    /**
     * Set when the player leaves for a page of its own (the lyrics, an album), cleared when it is opened
     * from the pill or comes back. `opening` is only written when a transition is worked out, and stays true from the
     * last time the pill opened the player: the player coming back from the lyrics read it, took itself for a player
     * being opened from the pill, and held the card hidden at the pill — drawing the pill — until it had shown.
     */
    var away = false
        set(value) {
            field = value
            card.leavingSideways = value
        }

    /** The player is being opened from the pill, as opposed to coming back from a page it had left for. */
    val fromPill: Boolean get() = opening && !away

    /**
     * Said at the touch that opens the player, before the navigation. The transition says the same thing, but it is
     * worked out a few frames after the route has changed, and in those frames the mini player — whose alpha follows
     * [fromPill] — was drawn as if no player were coming: it went out, came back once the transition had spoken, and
     * went out again under the card. One blink, on every first opening.
     */
    fun openingFromPill() {
        opening = true
        away = false
    }
}

/**
 * How much of the mini player and the tab capsule is left while the search is in: all of it when it is shut, none of it
 * once it is half way in. Going out it follows the search's pull at once; coming back it waits for the page to be nearly
 * itself again ([BACK_FROM], [BACK_TO]) — their glass shows what is behind it, and with the page still blurred and
 * shrunk (and the fade not done) it was see-through for the first moments, the text of the page showing in it.
 */
private const val BACK_FROM = 0.22f
private const val BACK_TO = 0.04f

private fun searchClear(pull: Float, closing: Boolean): Float {
    val out = (1f - pull * 2f).coerceIn(0f, 1f)
    val back = ((BACK_FROM - pull) / (BACK_FROM - BACK_TO)).coerceIn(0f, 1f)
    val u = if (closing) back else out
    return u * u * (3f - 2f * u)
}

/** How dim the page under the player's card is, 0..1. Read in draw only. */
val LocalSheetDim = androidx.compose.runtime.staticCompositionLocalOf<() -> Float> { { 0f } }

/** Whether this page is on its way out because it was called back (not by the player): see [HandsOverTouchWhenLeaving]. */
@Composable
private fun androidx.compose.animation.AnimatedVisibilityScope.rememberLeaving(hero: com.ikko.aura.ui.components.HeroState): Boolean =
    transition.targetState == androidx.compose.animation.EnterExitState.PostExit &&
        hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && !hero.fromPlayer && !hero.lyricsMode

/**
 * A page that is on its way out hands the touch to what is under it. An album's, a playlist's or an artist's page stays on
 * top of the list it came from for the whole of its fade (a third of a second), and kept every swipe and tap for itself: the
 * list could not be scrolled until it was gone. While [leaving] the page stays composed (its state is kept, should the
 * departure be called off) but is not placed - so it takes no touch - and what is seen is the last picture it drew.
 */
@Composable
private fun androidx.compose.animation.AnimatedVisibilityScope.HandsOverTouchWhenLeaving(leaving: Boolean, content: @Composable () -> Unit) {
    val picture = rememberGraphicsLayer()
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val exiting = transition.targetState == androidx.compose.animation.EnterExitState.PostExit
    // How much of the page is still seen. From the moment it is on its way out it can only go down, until it is called back (the transition
    // is again heading for visible). It used to be read off the hero's leaving value on every frame - one value for the whole app, put back
    // to 0 at the start of the next return - so a page that had left, and was still kept alive under that return, came back whole for the
    // length of it, over the page that was returning: the flash.
    val seen = remember { floatArrayOf(1f) }
    androidx.compose.ui.layout.Layout(
        content = content,
        modifier = Modifier.fillMaxSize().drawWithContent {
            if (!leaving) picture.record { this@drawWithContent.drawContent() }
            val wanted = if (leaving) 1f - hero.contentOut.value else 1f
            seen[0] = if (exiting) minOf(seen[0], wanted) else 1f
            picture.alpha = seen[0]
            drawLayer(picture)
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            if (!leaving) placeables.forEach { it.place(0, 0) }
        }
    }
}

/**
 * A destination that can sit under the player's card: recedes with a GPU-clipped top radius and dims as the card rises.
 *
 * The untransformed page content is recorded once into [pageSnapshot] when the sheet begins traveling and retained
 * while the player is open, so both the opening rise and the closing descent blit a single GPU texture without
 * re-drawing the page's list/frosted children or rasterizing CPU clipPaths.
 */
@Composable
private fun UnderSheet(content: @Composable () -> Unit) {
    val dim = LocalSheetDim.current
    val card = LocalSheetCard.current
    androidx.compose.runtime.DisposableEffect(card) {
        card.pagesComposed++
        onDispose { card.pagesComposed-- }
    }
    val myEntry = androidx.lifecycle.compose.LocalLifecycleOwner.current as? androidx.navigation.NavBackStackEntry
    val myRoute = myEntry?.destination?.route
    val myEntryId = myEntry?.id
    val density = androidx.compose.ui.platform.LocalDensity.current
    val maxShiftY = with(density) { 14.dp.toPx() }
    val maxCornerRadius = with(density) { 26.dp.toPx() }
    val pageSnapshot = rememberGraphicsLayer()
    val pageSnapshotState = remember { PageSnapshotState() }
    val isUnderPlayerEntry = if (card.underEntryId != null) {
        myEntryId == card.underEntryId
    } else {
        myRoute != null && myRoute != card.topRoute
    }

    Box(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                // A page under the player, while the player leaves for or returns from another one: not drawn at all.
                if (card.owner != null && isUnderPlayerEntry && (card.leavingSideways || card.passing)) {
                    return@drawWithContent
                }
                val o = card.edge
                if (card.passing || card.owner == null || !card.ready || o >= 1f || card.cardAlpha <= 0f) {
                    if (card.owner == null || card.leavingSideways) {
                        pageSnapshotState.invalidate()
                    }
                    drawContent()
                    return@drawWithContent
                }
                drawContent()
            }
            .graphicsLayer { },
    ) {
        // Subtle depth effect: background page recedes, slides down slightly, and rounds its top corners.
        // Recording pageSnapshot inside this receding layer means content()'s layout coordinates never move
        // during the travel and the GPU scales/shifts the cached snapshot directly.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = if (PAGE_RECEDES_UNDER_PLAYER && isUnderPlayerEntry) card.openProgress else 0f
                    if (t > 0.001f) {
                        val s = 1f - 0.055f * t
                        scaleX = s
                        scaleY = s
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                        translationY = maxShiftY * t
                        val corner = maxCornerRadius * t
                        shape = TopRoundedClip(corner)
                        clip = true
                    }
                }
                .drawWithContent {
                    val snapshotSize = IntSize(size.width.toInt(), size.height.toInt())
                    val holdSnapshot = isUnderPlayerEntry && card.owner != null && !card.leavingSideways && !card.passing && card.ready
                    if (!holdSnapshot) {
                        pageSnapshotState.invalidate()
                        drawContent()
                        return@drawWithContent
                    }
                    if (card.frozen) {
                        if (!pageSnapshotState.isValid(snapshotSize)) {
                            pageSnapshot.record(snapshotSize) {
                                this@drawWithContent.drawContent()
                            }
                            pageSnapshotState.record(snapshotSize)
                        }
                        drawLayer(pageSnapshot)
                    } else {
                        drawContent()
                    }
                },
        ) {
            content()
        }

        // Full-screen dimming overlay: spans the full un-shifted bounds from y=0
        // all the way down to the player card, so the darkening covers
        // the top contours and corners of the screen seamlessly.
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    val d = if (isUnderPlayerEntry && !card.capturingRestBackdrop) dim() else 0f
                    if (d > 0.001f) drawRect(Color.Black, alpha = d)
                },
        )
    }
}

private class PageSnapshotState {
    private var size = IntSize.Zero
    private var valid = false

    fun record(newSize: IntSize) {
        size = newSize
        valid = true
    }

    fun isValid(newSize: IntSize): Boolean = valid && size == newSize

    fun invalidate() {
        valid = false
    }
}

/**
 * Sets [path] to the player's card, [frame] (see SheetCard.frame): the mini player's rectangle grown to the screen. The cover's wash is
 * drawn inside it, so it meets the card exactly, corners included.
 */
private fun setToCard(path: androidx.compose.ui.graphics.Path, frame: com.ikko.aura.ui.components.PlayerMorph.Frame) {
    val radius = androidx.compose.ui.geometry.CornerRadius(frame.radius)
    val footRadius = androidx.compose.ui.geometry.CornerRadius(frame.bottomRadius)
    path.reset()
    path.addRoundRect(
        androidx.compose.ui.geometry.RoundRect(
            left = frame.left,
            top = frame.top,
            right = frame.right,
            bottom = frame.bottom,
            topLeftCornerRadius = radius,
            topRightCornerRadius = radius,
            bottomRightCornerRadius = footRadius,
            bottomLeftCornerRadius = footRadius,
        ),
    )
}

/** A page a trip of the hero ends on: an album, a playlist, an artist (of any source). */
private fun isHeroPageRoute(route: String?): Boolean {
    if (route == null) return false
    return HERO_PAGE_PREFIXES.any { route.startsWith(it) } ||
        com.ikko.aura.navigation.isSettingsPageRoute(route)
}

private val HERO_PAGE_PREFIXES = listOf(
    "album/", "ytm_album/", "remote_album/", "playlist/", "artist/", "ytm_artist/", "remote_artist/",
)

/** An artist's page, of the device or of a source: a list a trip can leave from and come back to. */
private fun isArtistRoute(route: String?): Boolean =
    route != null && (route.startsWith("artist/") || route.startsWith("ytm_artist/") || route.startsWith("remote_artist/"))

private fun isAlbumRoute(entry: NavBackStackEntry): Boolean = isHeroPageRoute(entry.destination.route)

private fun isAlbumKind(route: String?): Boolean =
    route != null && (route.startsWith("album/") || route.startsWith("ytm_album/") || route.startsWith("remote_album/"))

private fun isSheet(entry: NavBackStackEntry) = entry.destination.route == AuraDestination.NowPlaying.route

// Non-hero page transitions (pages opened from menus, links, or scrolled fallback closes): iOS-paced exit-before-enter
// depth relay so the leaving screen clears smoothly before the incoming screen glides in with zero overlap.
private val PageEaseOut = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private fun pageFadeEnter(delayMs: Int = 65) =
    fadeIn(tween(280, delayMillis = delayMs, easing = PageEaseOut)) +
        androidx.compose.animation.scaleIn(tween(330, delayMillis = delayMs, easing = PageEaseOut), initialScale = 0.96f)

private fun pageFadeExit() =
    fadeOut(tween(145, easing = PageEaseOut)) +
        androidx.compose.animation.scaleOut(tween(165, easing = PageEaseOut), targetScale = 0.975f)

private fun pagePopEnter() =
    fadeIn(tween(280, delayMillis = 65, easing = PageEaseOut)) +
        androidx.compose.animation.scaleIn(tween(330, delayMillis = 65, easing = PageEaseOut), initialScale = 0.975f)

private fun pagePopExit() =
    fadeOut(tween(145, easing = PageEaseOut)) +
        androidx.compose.animation.scaleOut(tween(170, easing = PageEaseOut), targetScale = 0.955f)

// A page opened while the player is up: it fades in. No page slides sideways anywhere in the app.
private fun pushEnter() =
    fadeIn(tween(AuraMotion.PUSH_MS, delayMillis = AuraMotion.PUSH_START_DELAY_MS))

/**
 * The player and the full-screen lyrics are the two densest screens in the app and each is mostly
 * text and panels, so cross-fading them printed one over the other for a fifth of a second — lyric
 * lines across the transport buttons. Between these two the outgoing screen clears quickly and
 * the incoming one arrives just behind it, so they overlap for a few frames rather than a
 * hundred milliseconds. The slide is unchanged.
 */
private fun isLyricsOrAlbum(entry: NavBackStackEntry): Boolean {
    val route = entry.destination.route ?: return false
    // Every page the player opens over itself: an album or an artist of any source. Not the settings: the
    // player never opens them, and what is said of these pages' transitions with the player does not apply to them.
    return isHeroPageRoute(route) && !com.ikko.aura.navigation.isSettingsPageRoute(route)
}

// The incoming page's first frame is the heavy one (it is composed there), and the transition's clock runs through it:
// an outgoing fade that began with it was already over when it ended — the screen went blank in a single frame and the
// new one then took twelve to arrive (measured: edge energy 12 -> 2 -> 11). So the incoming page fades in from the
// start, over the outgoing one, which holds until the new one is mostly there and only then clears.
// A dissolve, not a hand-over: the outgoing screen clears while the incoming one is already arriving, so
// at no frame is there only the background. Both fades are linear and their alphas add up to about one
// across the overlap; with a gap between them (out in 90 ms, in after a slow-starting ease) the screen
// showed the bare cover for several frames in the middle — the blink between the player's menus.
// Between the player and one of its pages the two screens trade places in one gesture, the same both ways: the outgoing one
// slides a quarter of the width away and clears while the incoming one slides in from the other side and arrives, over
// the same short window — so going and coming back are mirror images. [startMs] is how long both wait before moving: the
// incoming screen's first frame is the heavy one, and moving anything during it only drops it.
// The outgoing screen clears a little ahead of the incoming one arriving, so the two overlap for a few frames (a
// dissolve) and never leave the bare background between them, and never print two screens' text over each other for long.
@Suppress("UNUSED_PARAMETER")
private fun throughEnter(fromLeft: Boolean, startMs: Int = AuraMotion.PUSH_START_DELAY_MS) =
    fadeIn(tween(THROUGH_IN_MS, delayMillis = startMs + THROUGH_IN_LAG_MS, easing = LinearEasing))

@Suppress("UNUSED_PARAMETER")
private fun throughExit(toLeft: Boolean, startMs: Int = AuraMotion.PUSH_START_DELAY_MS) =
    fadeOut(tween(THROUGH_OUT_MS, delayMillis = startMs, easing = LinearEasing))

/**
 * A page that is only being kept alive for the trip (nothing to see of it changing) used to fade to 99.9 %: an alpha under 1 makes the whole
 * page an offscreen layer, redrawn every frame of the 820 ms with everything on it (the mix videos, the carousels). A scale of 99.9 % is the
 * same nothing to look at (half a pixel at the edge) and costs nothing.
 */
private const val KEEP_ALIVE_SCALE = 0.999f

/** The player stepping aside for a page a trip of the hero goes to, and back over it. */
private const val PLAYER_STEP_ASIDE_MS = 180
private const val PLAYER_RETURN_FADE_MS = 380
private const val PLAYER_LEAVE_MS = 200
private const val PLAYER_WAIT_FOR_PAGE_MS = 700L

private const val THROUGH_OUT_MS = 120
private const val THROUGH_IN_MS = 150
private const val THROUGH_IN_LAG_MS = 30

/** The player's cover wash fading into the lyrics' aurora and back. */
private const val LYRICS_WASH_FADE_MS = 300

private data class CapsuleTrigger(
    val wanted: Boolean,
    val windUp: Boolean,
    val leftTabs: Boolean,
    val isOpening: Boolean,
)

@Composable
fun MainLayout() {
    val navController = rememberNavController()
    val pillGlassSettle = remember { GlassSettle() }
    val sheetCard = remember { SheetCard().also { it.pageSettle = pillGlassSettle } }
    sheetCard.pageSettle = pillGlassSettle
    val pagesGlassSettle = remember { GlassSettle() }
    sheetCard.pagesSettle = pagesGlassSettle
    val sheetFlags = remember { SheetFlags(sheetCard) }
    // The dissolve back to the player lasts as long as the outgoing page's own exit (its start delay and its slide).
    LaunchedEffect(sheetCard.passing) {
        if (sheetCard.passing) {
            kotlinx.coroutines.delay((PLAYER_RETURN_FADE_MS + 80).toLong())
            sheetCard.passing = false
        }
    }
    // Every weight of the typeface is built once, off the first frame that would otherwise build it: a
    // variable font makes one instance per weight, and the player's first frame was where several of them
    // were first asked for.
    val fontResolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
    LaunchedEffect(Unit) { runCatching { fontResolver.preload(com.ikko.aura.ui.theme.AuraFontFamily) } }
    // What the mini player refracts: the page itself, recorded once per frame and shared.
    val pillBackdrop = rememberLayerBackdrop()
    val headerSlot = remember { androidx.compose.runtime.mutableStateOf<(@Composable () -> Unit)?>(null) }
    val buttonsSlot = remember { androidx.compose.runtime.mutableStateOf<(@Composable () -> Unit)?>(null) }
    val pageMotion = rememberPageMotion(AuraDestination.topLevelRoutes.size)
    val headerScrimAlpha = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }

    val capsule = remember { TabCapsuleState() }
    val capsuleViewModel: TabCapsuleViewModel = hiltViewModel()
    val selectedFilter by capsuleViewModel.selection.filter.collectAsStateWithLifecycle()
    // Records only the artwork backdrop, not the page on top of it — see LocalAuraBackdrop.
    val glassBackdrop = rememberLayerBackdrop()
    // What the glass buttons of the pages look through: the page's own mesh, and none of what is drawn on it.
    // What the glass looks through: a picture of the background taken apart from it (see MeshSnapshot), and, for what is over the page, the page
    // recorded without the background (pillBackdrop) over it.
    val meshSnapshot = com.ikko.aura.ui.components.rememberMeshSnapshot()
    val pageGlassBackdrop = com.ikko.aura.ui.components.backdrop.backdrops.rememberCombinedBackdrop(meshSnapshot, pillBackdrop)
    // Refresh glass cards sampling meshSnapshot whenever the pager settles onto a tab (PagedContainer shifts
    // pages with graphicsLayer translationX, which doesn't fire onGloballyPositioned on child glass cards).
    LaunchedEffect(pageMotion, meshSnapshot) {
        androidx.compose.runtime.snapshotFlow { pageMotion.inTransit to (pageMotion.p + 0.5f).toInt() }
            .collect { (inTransit, _) ->
                if (!inTransit) meshSnapshot.recorded()
            }
    }
    val playerViewModel: PlayerViewModel = hiltViewModel()
    val lyricsViewModel: com.ikko.aura.viewmodel.LyricsViewModel = hiltViewModel()
    // Makes the player's ground ahead of time, so its opening has nothing to build.
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val amoledBackgroundEnabled by settingsViewModel.amoledBackgroundEnabled.collectAsStateWithLifecycle()
    // The navigation the listener chose: a button beside the mini player, or the pages swiped between.
    val pageSwitchButton by settingsViewModel.pageSwitchButton.collectAsStateWithLifecycle()
    // The mini player as a floating pastille of liquid glass (the setting) instead of the docked black bar.
    val miniPlayerGlass by settingsViewModel.miniPlayerGlass.collectAsStateWithLifecycle()
    val sampleBackdrop: com.ikko.aura.ui.components.backdrop.Backdrop = if (miniPlayerGlass) pageGlassBackdrop else pillBackdrop
    androidx.compose.runtime.SideEffect { pageMotion.swipeEnabled = !pageSwitchButton }
    // Narrowed on purpose. Collecting the whole PlayerUiState here subscribed MainLayout — and so
    // the entire NavHost under it — to `positionMs`, which ticks every 500ms during playback, so
    // the whole tree recomposed four times a second while scrolling. Only the backdrop's inputs
    // are read at this level; everything position-related stays inside PlayerPillHost.
    // Kept as a State and read only where each part of it is used: read here, a change of song (its cover, then its colours) recomposed
    // this whole layout, every page under it included, at each change (about 11 ms of the main thread each time).
    val backdropState = rememberBackdropState(playerViewModel)
    val coverColors = com.ikko.aura.ui.theme.rememberCoverColors { backdropState.value.theme.hue }
    val nowPlayingMesh = remember(backdropState) { derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) { backdropState.value.meshColors } }
    val nowPlayingTheme = remember(backdropState) { derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) { backdropState.value.theme } }
    val backdropHasTrack by remember(backdropState) { derivedStateOf { backdropState.value.hasTrack } }
    // Set by a page that is lit with colours of its own; the playing track's are used otherwise.
    val pageTheme = remember { mutableStateOf<AlbumTheme?>(null) }
    // What a page held while it was on show (an album, an artist, a playlist): on the way back it is still held for a moment, and is not the background's any more.
    val lastPageTheme = remember { arrayOfNulls<AlbumTheme>(1) }
    // The palette a page that is lit with one of its own asks the background for (Home's moods, an album, a card's playlist).
    val immersivePage = remember { mutableStateOf<com.ikko.aura.ui.components.ImmersivePalette?>(null) }
    // Remember the last Album/Playlist immersive palette so that when closing back to AMOLED black,
    // the page's own colours fade directly to black instead of switching to the playing track's palette mid-fade.
    val heldImmersive = remember { mutableStateOf<com.ikko.aura.ui.components.ImmersivePalette?>(null) }
    LaunchedEffect(immersivePage.value) {
        immersivePage.value?.let { heldImmersive.value = it }
    }
    // Held as a ref updated inside derivedStateOf below so pageTheme changes never recompose MainLayout's root body.
    val albumAuroraThemeRef = remember { arrayOfNulls<AlbumTheme>(1) }

    // Persistent player hosting state: opening and closing from the mini player never pushes or pops NavHost,
    // so neither the underlying page (Tabs/Album/Playlist) nor NowPlayingScreen is ever disposed or rebuilt.
    var playerOpen by remember { mutableStateOf(false) }
    com.ikko.aura.ui.screens.nowplaying.PlayerGroundWarmer(playerViewModel, deepAhead = playerOpen)
    var playerFromPill by remember { mutableStateOf(true) }
    var playerClosingToPill by remember { mutableStateOf(false) }
    var playerHostEntryId by remember { mutableStateOf<String?>(null) }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentEntryId = backStackEntry?.id
    sheetCard.topRoute = currentRoute

    val backStack by navController.currentBackStack.collectAsStateWithLifecycle()
    LaunchedEffect(backStack, playerHostEntryId, playerOpen) {
        if (playerOpen && playerHostEntryId != null && backStack.isNotEmpty() && backStack.none { it.id == playerHostEntryId }) {
            playerOpen = false
            playerClosingToPill = false
            playerHostEntryId = null
            sheetCard.underEntryId = null
            sheetFlags.away = false
        }
    }

    val playerLeavingSideways = playerOpen && playerHostEntryId != null && currentEntryId != null && currentEntryId != playerHostEntryId
    val playerBelow = playerLeavingSideways || backStack.any { it.destination.route == AuraDestination.NowPlaying.route }
    val showPill = currentRoute !in AuraDestination.fullScreenRoutes && !playerBelow

    fun openPlayerFromPill() {
        if (playerOpen && !playerClosingToPill && !playerLeavingSideways) return
        if (!sheetCard.acceptsOpen && !playerClosingToPill) return
        val hostId = navController.currentBackStackEntry?.id
        playerHostEntryId = hostId
        sheetCard.underEntryId = hostId
        playerFromPill = true
        playerClosingToPill = false
        playerOpen = true
        sheetFlags.openingFromPill()
    }

    val rootView = androidx.compose.ui.platform.LocalView.current
    val hero = remember { com.ikko.aura.ui.components.HeroState() }
    if (playerOpen && !playerLeavingSideways && hero.fromPlayer && hero.canClose) {
        hero.startClosing()
    }
    val playerSidewaysOffset = remember { Animatable(0f) }
    val playerSidewaysAlpha = remember { Animatable(1f) }
    // Whether anything of the player shows while it steps aside: the host's layout reads this (it changes once), not the fade (every frame).
    val playerSidewaysShows by remember { androidx.compose.runtime.derivedStateOf { playerSidewaysAlpha.value > 0f } }
    // The player steps aside for a page it opens (the lyrics, an album, an artist) and comes back over it.
    // It fades in place: it used to slide a quarter of the width as well, and on the way back that left a quarter of the
    // screen uncovered on the right (a black band) while it came in. When a trip of the hero goes with it (its cover,
    // title, artist travel), it goes and comes at once, on the copy's clock, instead of waiting out the pages' own delay.
    LaunchedEffect(playerOpen, playerLeavingSideways) {
        playerSidewaysOffset.snapTo(0f)
        if (!playerOpen) {
            playerSidewaysAlpha.snapTo(1f)
        } else if (playerLeavingSideways) {
            val withHero = hero.fromPlayer && hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening
            // The page it goes to is built in a few frames: the player stays until the trip is under way (the page has
            // said where things go), or the window's black showed between the two.
            if (withHero) {
                kotlinx.coroutines.withTimeoutOrNull(PLAYER_WAIT_FOR_PAGE_MS) {
                    while (!(hero.running || hero.phase != com.ikko.aura.ui.components.HeroPhase.Opening)) withFrameNanos { }
                }
            }
            playerSidewaysAlpha.animateTo(
                targetValue = 0f,
                animationSpec = if (withHero) {
                    tween(PLAYER_STEP_ASIDE_MS, easing = com.ikko.aura.ui.components.TabMotion.Exit)
                } else {
                    // Out only once the page is coming in under it, and a little slower than it: never the bare window.
                    tween(PLAYER_LEAVE_MS, delayMillis = AuraMotion.PUSH_START_DELAY_MS + THROUGH_IN_LAG_MS, easing = LinearEasing)
                },
            )
        } else if (playerSidewaysAlpha.value < 1f) {
            // Back at once, over the leaving Album/Artist page: velvety iOS deceleration matching HeroRise.
            playerSidewaysAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = PLAYER_RETURN_FADE_MS,
                    easing = androidx.compose.animation.core.CubicBezierEasing(0.19f, 1f, 0.22f, 1f),
                ),
            )
        }
    }
    // The player is all there again (not on its way back over a page): what decides that the page under it is cut for the
    // dock. Cut while the player was still fading in, the page jumped and a black strip showed through at its foot.
    val playerFullyBack by remember { derivedStateOf { playerSidewaysAlpha.value >= 1f } }

    if (!CAPSULE_HIDDEN) {
        LaunchedEffect(capsule, pageMotion, currentRoute, playerOpen, playerClosingToPill) {
            snapshotFlow {
                val isTabs = currentRoute == AuraDestination.Tabs.route && (!playerOpen || playerClosingToPill)
                val isOpening = (playerOpen || sheetCard.owner != null) && !sheetCard.sinking
                val wanted = capsuleWanted(pageMotion.p, pageMotion.dragging, capsule.scrolledAway, isTabs)
                CapsuleTrigger(wanted, !wanted && capsule.scrolledAway && pageMotion.p in 0.95f..1.05f, !isTabs, isOpening)
            }
                .distinctUntilChanged()
                .collectLatest { (wanted, windUp, leftTabs, isOpening) ->
                    if (isOpening) {
                        capsule.shown.stop()
                        capsule.inset.stop()
                    } else if (!playerOpen || playerClosingToPill) {
                        launch { capsule.inset.animateTo(if (wanted) PageMotionSpec.CAPSULE_HEIGHT_DP + PageMotionSpec.CAPSULE_GAP_TO_PLAYER_DP else 0f, tween(300)) }
                        if (leftTabs && !wanted) capsule.shown.snapTo(0f) else capsule.shown.capsuleTo(wanted, windUp)
                    }
                }
        }

        LaunchedEffect(capsule) {
            snapshotFlow { sheetCard.openProgress >= 0.85f && !sheetCard.sinking }
                .distinctUntilChanged()
                .collect { fullyOpen ->
                    if (fullyOpen && capsule.shown.value > 0f) {
                        capsule.shown.snapTo(0f)
                    }
                }
        }
    }
    val density = LocalDensity.current

    // Search: how far the page has receded to make room for it, 0 shut, 1 open.
    // When a page (Album, Artist, Playlist) or Full-Screen Player is opened from Search, Search stays parked
    // on its host back-stack entry so pressing Back smoothly restores Search with its exact query and results.
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchHostEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    val searchPull = remember { Animatable(if (searchOpen) 1f else 0f) }
    val searchPageAlpha = remember { Animatable(1f) }
    val searchBarJelly = com.ikko.aura.ui.components.rememberWispJelly()
    val scope = rememberCoroutineScope()

    LaunchedEffect(backStack, searchHostEntryId, searchOpen) {
        if (searchOpen && searchHostEntryId != null && backStack.isNotEmpty() && backStack.none { it.id == searchHostEntryId }) {
            searchOpen = false
            searchHostEntryId = null
            searchPull.snapTo(0f)
            searchPageAlpha.snapTo(1f)
        }
    }

    val searchCoveredByPage = searchOpen && searchHostEntryId != null && currentEntryId != null && currentEntryId != searchHostEntryId
    val searchCoveredByPlayer = searchOpen && playerOpen && !playerLeavingSideways
    val searchCovered = searchCoveredByPage || searchCoveredByPlayer
    val searchPageShows by remember { derivedStateOf { searchPageAlpha.value > 0f } }
    val searchActiveOnTop = searchOpen && !searchCovered
    fun effectiveSearchPull(): Float = searchPull.value * searchPageAlpha.value

    LaunchedEffect(searchOpen, searchCovered) {
        if (!searchOpen) {
            searchPageAlpha.snapTo(1f)
        } else if (searchCovered) {
            // Keep Search solid for a beat while the target NavHost page composes and covers Home/Library underneath,
            // preventing any background flash when opening a result from Search.
            if (!pageMotion.reduceMotion) kotlinx.coroutines.delay(55L)
            val dur = if (pageMotion.reduceMotion) 110 else 200
            searchPageAlpha.animateTo(0f, tween(dur, easing = PageEaseOut))
        } else if (searchPageAlpha.value < 1f) {
            // Reach full opacity (1f) cleanly before NavHost's 280ms returningToSearch popExit unmounts the leaving page,
            // so Home/Library underneath can never flash through during Back-to-Search.
            val dur = if (pageMotion.reduceMotion) 130 else 240
            searchPageAlpha.animateTo(1f, tween(dur, easing = PageEaseOut))
        }
    }

    fun openSearch() {
        if (searchOpen) return
        searchHostEntryId = navController.currentBackStackEntry?.id
        searchOpen = true
        scope.launch {
            searchPageAlpha.snapTo(1f)
            if (pageMotion.reduceMotion) {
                searchPull.animateTo(1f, tween(160, easing = PageEaseOut))
            } else {
                searchPull.animateTo(
                    1f,
                    androidx.compose.animation.core.spring(
                        dampingRatio = 0.94f,
                        stiffness = 195f,
                        visibilityThreshold = 0.0005f,
                    ),
                )
            }
        }
    }

    fun closeSearch() {
        searchOpen = false
        searchHostEntryId = null
        scope.launch {
            if (pageMotion.reduceMotion) {
                searchPull.animateTo(0f, tween(130, easing = PageEaseOut))
            } else {
                searchPull.animateTo(
                    0f,
                    androidx.compose.animation.core.spring(
                        dampingRatio = 0.96f,
                        stiffness = 240f,
                        visibilityThreshold = 0.0005f,
                    ),
                )
            }
        }
    }

    // Keep Search parked when opening a destination from Search so Back returns directly to Search.
    fun openDestinationFromSearch() {
        if (searchHostEntryId == null) {
            searchHostEntryId = navController.currentBackStackEntry?.id
        }
    }

    BackHandler(enabled = searchOpen && !searchCovered) { closeSearch() }

    // Wisp Deck, the playlist assistant: a sheet over the page, which draws back (smaller, rounded, darker) as the sheet comes up. [deckPull] is how
    // far up the sheet is, [deckDrag] how far it has been pulled down (as a share of its height); the page follows both.
    var deckVisible by rememberSaveable { mutableStateOf(false) }
    val deckPull = remember { Animatable(if (deckVisible) 1f else 0f) }
    val deckDrag = remember { mutableFloatStateOf(0f) }
    fun deckOpenness() = deckPull.value * (1f - deckDrag.floatValue)
    fun openDeck() {
        if (deckVisible) return
        deckDrag.floatValue = 0f
        deckVisible = true
        scope.launch {
            deckPull.snapTo(0f)
            deckPull.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.92f, stiffness = 280f))
        }
    }
    fun closeDeck() {
        if (!deckVisible) return
        scope.launch {
            deckPull.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 340f))
            deckVisible = false
            deckDrag.floatValue = 0f
        }
    }
    BackHandler(enabled = deckVisible) { closeDeck() }

    val navigationBarHeight = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    // The docked mini player: a bar of its own at the foot of the screen (black, with the progress along its bottom edge); the
    // page is cut above it. Its height is not the page's to use, so nothing is reserved on top of the 16 dp of air.
    // No dock while the player is open but not all there (on its way back over a page): the page would be cut at its foot
    // and the dock's black strip show through the player still fading in.
    // The card's rest: the docked bar's top, or (floating glass pastille) the screen's foot: it goes right down, off the screen.
    androidx.compose.runtime.SideEffect {
        // 1 itself means "no card" to the player (it would draw the card in full for a frame as it arrives): a quarter of a pixel short.
        // Once the mini player is measured, its own top: the card grows out of its rectangle and lands back into it (see PlayerMorph).
        val measured = sheetCard.pillFrame?.top?.let { top -> rootView.height.takeIf { it > 0 }?.let { (top / it).coerceIn(0.5f, 0.9998f) } }
        sheetCard.restEdge = measured ?: if (miniPlayerGlass) 0.9998f else AuraMotion.SHEET_PILL_TOP_FRACTION
    }
    val showsMiniPlayer = (showPill || (playerOpen && !playerBelow)) && backdropHasTrack && !(playerOpen && !playerFullyBack)
    val hasMiniPlayerDock = showsMiniPlayer && !miniPlayerGlass
    val dockTotalHeight = if (hasMiniPlayerDock) com.ikko.aura.ui.components.DOCK_HEIGHT + navigationBarHeight else 0.dp
    // The glass pastille floats over the page: the page runs to the screen's foot, and its lists end above the pastille.
    val reservedPillHeight = when {
        hasMiniPlayerDock -> 16.dp
        showsMiniPlayer -> navigationBarHeight + com.ikko.aura.ui.components.DOCK_HEIGHT + 6.dp
        else -> navigationBarHeight
    }

    val miniPlayerTop = when {
        hasMiniPlayerDock -> 0.dp
        showsMiniPlayer -> navigationBarHeight + com.ikko.aura.ui.components.MINI_PLAYER_FOOT_GAP + com.ikko.aura.ui.components.PILL_HEIGHT
        else -> navigationBarHeight
    }

    val sheetDimProvider = remember(sheetCard) { { sheetCard.dim } }
    val openSearchLatest = rememberUpdatedState(::openSearch)
    val openSearchProvider = remember { { openSearchLatest.value() } }
    val openDeckLatest = rememberUpdatedState(::openDeck)
    val openDeckProvider = remember { { openDeckLatest.value() } }

    Surface(color = AuraColors.NonAmoledBlack, modifier = Modifier.fillMaxSize()) {
        PermissionGate {
        CompositionLocalProvider(
            LocalHeaderScrimAlpha provides headerScrimAlpha,
            LocalHeaderSlot provides headerSlot,
            LocalButtonsSlot provides buttonsSlot,
            LocalNowPlayingMesh provides nowPlayingMesh,
            com.ikko.aura.ui.theme.LocalNowPlayingTheme provides nowPlayingTheme,
            com.ikko.aura.ui.theme.LocalAmoledBackgroundEnabled provides amoledBackgroundEnabled,
            LocalPlayerPillHeight provides reservedPillHeight,
            com.ikko.aura.ui.theme.LocalMiniPlayerTop provides miniPlayerTop,
            LocalAuraBackdrop provides glassBackdrop,
            com.ikko.aura.ui.components.LocalWispBackdrop provides meshSnapshot,
            com.ikko.aura.ui.components.LocalMeshBackdrop provides meshSnapshot,
            LocalSearchOpener provides openSearchProvider,
            LocalSearchBarJelly provides searchBarJelly,
            LocalSearchProgress provides remember(searchPull) { { searchPull.value } },
            com.ikko.aura.ui.theme.LocalWispDeckOpener provides openDeckProvider,
            com.ikko.aura.ui.components.LocalHero provides hero,
            LocalPageTheme provides pageTheme,
            com.ikko.aura.ui.theme.LocalCoverColors provides coverColors,
            LocalPageMotion provides pageMotion,
            LocalSheetDim provides sheetDimProvider,
            LocalSheetCard provides sheetCard,
            LocalTabCapsule provides capsule,
        ) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                // Seen, not taken: it only tells the aurora that somebody is using the screen (see AuroraPace).
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        com.ikko.aura.ui.components.AuroraPace.touched()
                        val y = ev.changes.firstOrNull()?.position?.y
                        if (y != null && y < size.height - 130.dp.toPx() && com.ikko.aura.ui.components.PillPageFreeze.active) {
                            com.ikko.aura.ui.components.PillPageFreeze.unfreeze()
                        }
                    }
                }
            },
        ) {
        // Outside the page's recorded layer: the background is its own surface, not something the
        // mini player has to re-process when it changes. The pill loses nothing it could show — what
        // it refracts is the page, and the background under it is smooth colour.
        val isAlbumRoute = currentRoute?.let {
            it.startsWith("album/") || it.startsWith("ytm_album/") || it.startsWith("remote_album/") ||
                it.startsWith("playlist/")
        } == true
        val albumAuroraScrimState = androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (isAlbumRoute) 0f else 1f,
            animationSpec = tween(
                durationMillis = 240,
                delayMillis = if (isAlbumRoute) com.ikko.aura.ui.theme.AuraMotion.PUSH_START_DELAY_MS else 40,
                easing = androidx.compose.animation.core.CubicBezierEasing(0.33f, 0f, 0.15f, 1f),
            ),
            label = "album-aurora-scrim",
        )
        // Read as three yes-or-no answers (they change once a trip, at its ends), and the black is drawn from the value while drawing: read
        // as a number here, it recomposed this whole body (every page) at each frame of the return from an album.
        val scrimBelowOne by remember { androidx.compose.runtime.derivedStateOf { albumAuroraScrimState.value < 1f } }
        val scrimAtZero by remember { androidx.compose.runtime.derivedStateOf { albumAuroraScrimState.value == 0f } }
        val scrimAboveZero by remember { androidx.compose.runtime.derivedStateOf { albumAuroraScrimState.value > 0f } }
        val hasAlbumAuroraTheme by remember {
            derivedStateOf {
                pageTheme.value?.let { albumAuroraThemeRef[0] = it }
                albumAuroraThemeRef[0] != null
            }
        }
        val albumAuroraVisible = !amoledBackgroundEnabled || (hasAlbumAuroraTheme && (isAlbumRoute || scrimBelowOne))
        // The way back to Home or the Library: the page that is being left has not yet let its colours go (it does as it leaves, after the way back has
        // begun), and the background waited for that, then faded for 450 ms. From the first moment of the way back they are the tracks' (see MeshFade).
        val onTabsRoute = currentRoute == AuraDestination.Tabs.route
        val onTabsRouteState = rememberUpdatedState(onTabsRoute)
        val amoledState = rememberUpdatedState(amoledBackgroundEnabled)
        val albumOrScrimGoneState = rememberUpdatedState(isAlbumRoute || scrimAtZero)
        // Derived booleans so pageTheme.value changes (e.g. null -> AlbumTheme on AlbumScreen Frame 1) never
        // recompose MainLayout's 1,500-line root body — only TrackMesh's ectoPaletteState updates.
        val pageThemeStale by remember {
            derivedStateOf {
                val pt = pageTheme.value
                val onTabs = onTabsRouteState.value
                if (!onTabs && pt != null) lastPageTheme[0] = pt
                com.ikko.aura.ui.components.MeshFade.isStale(onTabs, pt, lastPageTheme[0])
            }
        }
        val meshFadeMs = com.ikko.aura.ui.components.MeshFade.of(returning = pageThemeStale)
        val currentThemeState = remember(backdropState) {
            derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
                val pt = pageTheme.value
                if (pt != null) albumAuroraThemeRef[0] = pt
                val onTabs = onTabsRouteState.value
                if (!onTabs && pt != null) lastPageTheme[0] = pt
                val stale = com.ikko.aura.ui.components.MeshFade.isStale(onTabs, pt, lastPageTheme[0])
                val live = if (stale) null else pt
                val b = backdropState.value
                backgroundThemeOf(
                    BackgroundThemeInputs(
                        amoled = amoledState.value,
                        pageTheme = pt,
                        albumAuroraTheme = albumAuroraThemeRef[0],
                        albumOrScrimGone = albumOrScrimGoneState.value,
                        pageThemeStale = stale,
                        livePageTheme = live,
                    ),
                    b.theme,
                    b.hasTrack,
                )
            }
        }
        val ectoPaletteState = remember(currentThemeState) {
            derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) { ectoPaletteOfTheme(currentThemeState.value) }
        }
        // While the player covers the pages the mesh under it keeps its colours: a change of cover would redraw it for
        // nothing, frame after frame, while the player is changing its own. It takes the new ones when the player goes.
        val meshHeld = remember { arrayOf(androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { ectoPaletteState.value }) }
        // A page opened from the player is a page like any other: the player is only under it, so the background takes that page's colours and
        // moves as it does anywhere else. It was held at the colours it had before (and still), which is the grey top the pages opened from the player had.
        val behindPlayer = playerOpen && !playerClosingToPill && !playerLeavingSideways
        val effectiveMeshFadeMs = if (playerClosingToPill) 0 else meshFadeMs
        // Read where the mesh is drawn (see TrackMesh): held while the player is over the pages, the current palette otherwise.
        val meshPalette: () -> com.ikko.aura.ui.components.EctoPalette = {
            if (!behindPlayer) meshHeld[0] = ectoPaletteState.value
            meshHeld[0]
        }
        // With the glass pastille the mesh is drawn inside the page's recorded layer instead (below): it is what the glass refracts.
        if (albumAuroraVisible && !miniPlayerGlass) {
            // One background for every page (the mesh of Home and Library): the colours of the cover it comes from,
            // and a change of page or cover fades them (see EctoMesh).
            TrackMesh(
                meshPalette,
                drifting = !behindPlayer && !searchOpen && currentRoute !in AuraDestination.fullScreenRoutes,
                fadeMs = effectiveMeshFadeMs,
                pauseDrift = { pageMotion.inTransit || hero.phase != com.ikko.aura.ui.components.HeroPhase.Idle },
            )
        }
        if (amoledBackgroundEnabled && scrimAboveZero) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(AuraColors.NonAmoledBlack.copy(alpha = albumAuroraScrimState.value)) }
            )
        }
        val washClip = remember { androidx.compose.ui.graphics.Path() }
        val onPlayerScreen = currentRoute in AuraDestination.fullScreenRoutes
        val routeTrail = remember { object { var last: String? = null; var before: String? = null } }
        if (currentRoute != routeTrail.last) { routeTrail.before = routeTrail.last; routeTrail.last = currentRoute }
        val fadingRoute = currentRoute != null && HERO_PAGE_PREFIXES.any { currentRoute.startsWith(it) }
        // Held as State<Float> and read strictly inside graphicsLayer/drawWithContent so opening/closing an Album or Artist
        // never recomposes the 1,500-line MainLayout root body 25-30 times in a row during the 300ms transition.
        val washFadeState = androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (fadingRoute) 0f else 1f,
            animationSpec = tween(LYRICS_WASH_FADE_MS, easing = LinearEasing),
            label = "lyrics-wash-fade",
        )
        TrackArtBackground(
            backdrop = backdropState,
            forceArtwork = onPlayerScreen || playerOpen,
            settledModifier = Modifier.layerBackdrop(
                glassBackdrop,
                enabled = false,
            ),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val wf = washFadeState.value
                    val comingBack = sheetCard.passing
                    val onOwnScreen = (onPlayerScreen && currentRoute != AuraDestination.NowPlaying.route) || comingBack
                    alpha = if (onOwnScreen) wf else (if (sheetCard.waitingToShow) 0.01f else sheetCard.cardAlpha) * wf
                }
                .drawWithContent {
                    val comingBack = sheetCard.passing
                    // NowPlayingScreen carries its own opaque PlayerCoverGround, and Album/Artist/Tabs use
                    // TrackMesh + AlbumGround. Only draw TrackArtBackground for player sub-screens (lyrics/equalizer)
                    // or when dissolving back from them — never behind Album/Artist transitions.
                    if ((!onPlayerScreen || currentRoute == AuraDestination.NowPlaying.route) && !comingBack) {
                        return@drawWithContent
                    }
                    val edge = sheetCard.cardTop
                    if (edge <= 0f || comingBack || (onPlayerScreen && currentRoute != AuraDestination.NowPlaying.route)) {
                        drawContent()
                        return@drawWithContent
                    }
                    setToCard(washClip, sheetCard.frame(size.width, size.height))
                    clipPath(washClip) { this@drawWithContent.drawContent() }
                },
        )
        // The page ends above the dock with the corners of the phone's own screen (the radius Android reports for it, as on
        // the iKKO's), so the dock and the screen's edge read as one shape.
        val screenCorner = com.ikko.aura.ui.theme.rememberIkkoTopCornerRadius()
        sheetCard.screenRadiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { screenCorner.toPx() }
        val pageCutShape = remember(hasMiniPlayerDock, screenCorner) {
            if (hasMiniPlayerDock) {
                androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = screenCorner, bottomEnd = screenCorner)
            } else {
                androidx.compose.ui.graphics.RectangleShape
            }
        }
        // The dock's own ground: pure black (AMOLED), so its pixels are off. It is the strip under the page plus what the page's
        // rounded bottom corners leave bare, so the page's corners read against it (the page rests on the app's dark navy).
        if (hasMiniPlayerDock) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(dockTotalHeight + screenCorner)
                    // The shape is worked out once per size (three paths and a path operation), not on every frame drawn.
                    .drawWithCache {
                        val corner = screenCorner.toPx()
                        val pageBottom = size.height - dockTotalHeight.toPx()
                        val strip = androidx.compose.ui.graphics.Path().apply { addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)) }
                        val page = androidx.compose.ui.graphics.Path().apply {
                            addRoundRect(
                                androidx.compose.ui.geometry.RoundRect(
                                    0f, -corner * 2f, size.width, pageBottom,
                                    androidx.compose.ui.geometry.CornerRadius.Zero, androidx.compose.ui.geometry.CornerRadius.Zero,
                                    androidx.compose.ui.geometry.CornerRadius(corner), androidx.compose.ui.geometry.CornerRadius(corner),
                                ),
                            )
                        }
                        val bare = androidx.compose.ui.graphics.Path()
                        bare.op(strip, page, androidx.compose.ui.graphics.PathOperation.Difference)
                        onDrawBehind { drawPath(bare, Color.Black) }
                    },
            )
        }
        // With the glass pastille the background is drawn under the page, not inside the page's recorded layer: the glass looks through a picture of it
        // (meshSnapshot), and the layer the page is recorded in has nothing that moves thirty times a second in it, which made every pane of glass
        // over it render again at that rate.
        if (albumAuroraVisible && miniPlayerGlass) {
            TrackMesh(
                meshPalette,
                fadeMs = effectiveMeshFadeMs,
                snapshot = meshSnapshot,
                drifting = !behindPlayer && !searchOpen && currentRoute !in AuraDestination.fullScreenRoutes,
                pauseDrift = { pageMotion.inTransit || hero.phase != com.ikko.aura.ui.components.HeroPhase.Idle },
            )
        }
        val pillBackdropAllowed = rememberUpdatedState(miniPlayerGlass && showPill && (!playerOpen || playerClosingToPill))
        HeroGlassSettleSync(
            hero = hero,
            pageMotion = pageMotion,
            pagesGlassSettle = pagesGlassSettle,
            pillGlassSettle = pillGlassSettle,
            playerSidewaysAnimating = !playerFullyBack,
        )
        val lastFrozenMeshVersion = remember { intArrayOf(-1) }
        val pillBackdropEnabledProvider = remember(sheetCard, pillGlassSettle, hero, meshSnapshot) {
            {
                // Keep TrackMesh (aurora background) 100% live, skip duplicate full-screen pillBackdrop recording
                // during hero trips and Home<->Library swipes, and capture one clean un-dimmed resting frame on
                // [closeWarmActive] before the player card starts descending so glass never resets after landing.
                val warmActive = sheetCard.closeWarmActive
                // Except on the way back from a page: what the glass of the bar and the mini player looks through then is the list coming back,
                // and held, it showed the page that had just been left until the list was still, then jumped to the list (~0.8 s after Back).
                val returning = hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing
                pillBackdropAllowed.value &&
                    (warmActive || (sheetCard.owner == null && !sheetCard.frozen)) &&
                    (!pillGlassSettle.heroFrozen || returning) &&
                    !com.ikko.aura.ui.components.PillBackdropFreeze.isFrozen()
            }
        }
        val wasPillPageFrozen = remember { booleanArrayOf(false) }
        Box(
            Modifier
                .fillMaxSize()
                .padding(bottom = dockTotalHeight)
                .clip(pageCutShape)
                .drawWithContent {
                    val warmActive = sheetCard.closeWarmActive
                    val isPlayerActive = sheetCard.owner != null &&
                        !sheetCard.leavingSideways &&
                        !sheetCard.passing &&
                        playerFullyBack &&
                        sheetCard.ready
                    val coveredByPlayer = !warmActive &&
                        isPlayerActive &&
                        sheetCard.edge <= 0.0005f &&
                        sheetCard.cardAlpha >= 0.999f
                    if (coveredByPlayer) return@drawWithContent
                    // During the player open/close morph OR while the floating mini-player pill animates
                    // its jelly bounce / track slide over a static page, composite the already-recorded
                    // pillBackdrop layer as a single cached GPU texture instead of re-executing Home/Library
                    // covers, Quick-Pick glass cards, ForYou cards, and TopBlur at 96Hz.
                    // Whenever meshSnapshot updates (track colour change), let a single refresh frame pass
                    // immediately so glass cards on the page change colour in lockstep with the aurora.
                    val pillFrozen = !isPlayerActive &&
                        sheetCard.owner == null &&
                        !sheetCard.frozen &&
                        com.ikko.aura.ui.components.PillPageFreeze.active
                    val freezePage = !warmActive &&
                        miniPlayerGlass &&
                        pillBackdrop.version > 0 &&
                        (pillFrozen || (isPlayerActive && !com.ikko.aura.ui.components.PillBackdropFreeze.isFrozen()))
                    if (freezePage) {
                        wasPillPageFrozen[0] = pillFrozen
                        val layer = pillBackdrop.graphicsLayer
                        if (layer.compositingStrategy != androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen) {
                            layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                        }
                        drawLayer(layer)
                    } else {
                        val leavingPillFreeze = wasPillPageFrozen[0] && !pillFrozen && !isPlayerActive
                        if (!pillFrozen) wasPillPageFrozen[0] = false
                        val layer = pillBackdrop.graphicsLayer
                        // Keep Offscreen strategy while pillFrozen is active during a meshColourRefresh
                        // so we update the existing FBO in-place instead of destroying & reallocating 1080x1240.
                        val targetStrategy = if (pillFrozen) {
                            androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                        } else {
                            androidx.compose.ui.graphics.layer.CompositingStrategy.Auto
                        }
                        if (layer.compositingStrategy != targetStrategy) {
                            layer.compositingStrategy = targetStrategy
                        }
                        if (warmActive) {
                            sheetCard.capturingRestBackdrop = true
                            pagesGlassSettle.bypassFreeze = true
                            try {
                                drawContent()
                            } finally {
                                pagesGlassSettle.bypassFreeze = false
                                sheetCard.capturingRestBackdrop = false
                            }
                            pillBackdrop.suppressNextChanged = true
                        } else {
                            if (leavingPillFreeze) {
                                pillBackdrop.suppressNextChanged = true
                            }
                            drawContent()
                        }
                    }
                }
                // What the glass pastille looks through: the page, recorded only while it is on show and nothing moves it.
                .layerBackdrop(
                    pillBackdrop,
                    enabledProvider = pillBackdropEnabledProvider,
                ),
        ) {
        // The page's glass keeps its picture while the player's card travels over it (it is redrawn once the card has landed): the page recedes
        // under the card, so every glass on it had moved and blurred its backdrop again at every frame of the trip, for a page the card covers.
        CompositionLocalProvider(com.ikko.aura.ui.components.backdrop.LocalGlassSettle provides pagesGlassSettle) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // While EctoMesh drifts at 30 fps behind a completely still page, cache the foreground page
                    // in a HWUI hardware texture so HWUI blits 1 cached quad instead of re-executing Home/Library's
                    // entire display list (covers, glass cards, TopBlur, text) 30 times/second. HWUI automatically
                    // re-renders the texture if anything inside the page changes, and drops back to Auto on touch.
                    val d = deckOpenness()
                    val p = effectiveSearchPull()
                    val cacheStaticPage = com.ikko.aura.ui.components.MeshIdleLayer.active.value &&
                        d == 0f &&
                        p == 0f &&
                        sheetCard.owner == null &&
                        !pageMotion.inTransit &&
                        hero.phase == com.ikko.aura.ui.components.HeroPhase.Idle
                    compositingStrategy = if (cacheStaticPage) {
                        androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    } else {
                        androidx.compose.ui.graphics.CompositingStrategy.Auto
                    }
                    // Wisp Deck over it: the page draws back, as the design has it (scaled to 92 % from its top middle, 28 down, corners of 52).
                    if (d > 0f) {
                        val unit = size.width / 1080f
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                        scaleX = 1f - 0.08f * d
                        scaleY = 1f - 0.08f * d
                        translationY = 28f * unit * d
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(52f * unit * d)
                        clip = true
                    }
                    if (p == 0f) return@graphicsLayer
                    val shrink = (1f - PAGE_RECEDE * p) * (1f - 0.08f * d)
                    scaleX = shrink
                    scaleY = shrink
                    val blurPx = SEARCH_BLUR_DP.dp.toPx() * p
                    renderEffect = if (blurPx >= 1f) {
                        androidx.compose.ui.graphics.BlurEffect(blurPx, blurPx, androidx.compose.ui.graphics.TileMode.Clamp)
                    } else {
                        null
                    }
                },
        ) {
            fun isUnderPlayer(entry: NavBackStackEntry): Boolean =
                playerOpen && playerHostEntryId != null && entry.id == playerHostEntryId

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
            // Keep TabPager (Home + Library) alive in memory behind NavHost (unplaced when Tabs is not in visibleEntries)
            // so closing any Album/Artist/Settings page returns to Home/Library in ~1ms instead of rebuilding from scratch (60-140ms hitch).
            PersistentTabsHost(
                navController = navController,
                playerViewModel = playerViewModel,
                pageMotion = pageMotion,
                ectoPaletteState = ectoPaletteState,
                tabsActive = currentRoute == AuraDestination.Tabs.route,
                playerOpen = playerOpen,
                coveredByPlayer = { sheetCard.coversPages },
            ) { content ->
                UnderSheet { content() }
            }

            NavHost(
                navController = navController,
                startDestination = AuraDestination.Tabs.route,
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    val openingFromSearch = searchOpen && searchHostEntryId != null && initialState.id == searchHostEntryId
                    val base: EnterTransition = when {
                        isSheet(targetState) -> { sheetFlags.opening = true; sheetFlags.away = false; AuraMotion.sheetEnter }
                        (isSheet(initialState) || isUnderPlayer(initialState)) && isLyricsOrAlbum(targetState) -> {
                            sheetFlags.closing = false
                            sheetFlags.away = true
                            throughEnter(fromLeft = false)
                        }
                        isUnderPlayer(initialState) -> {
                            sheetFlags.closing = false
                            sheetFlags.away = true
                            pushEnter()
                        }
                        openingFromSearch -> pageFadeEnter(delayMs = 0)
                        else -> pageFadeEnter()
                    }
                    // An album opened from a card or from the player: nothing of the page slides or fades as a whole.
                    // The cover, the title and the artist travel (the hero), what the page brings rises by itself and
                    // its background arrives on its own clock (see AlbumPageContent).
                    if (hero.armed && isAlbumRoute(targetState) && hero.matchesEntry(targetState.destination.route, targetState.arguments)) {
                        EnterTransition.None
                    } else base
                },
                exitTransition = {
                    if (isSheet(initialState)) { sheetFlags.closing = false; sheetFlags.away = true }
                    val base: ExitTransition = when {
                        isSheet(targetState) -> AuraMotion.sheetUnderExit
                        // An album or artist page under the player, left for another one that the player opens: it is gone at once,
                        // not dimmed behind the new page, where its words showed through and mixed with the new page's.
                        isUnderPlayer(initialState) && hero.armed && hero.fromPlayer &&
                            isHeroPageRoute(initialState.destination.route) && isHeroPageRoute(targetState.destination.route) -> {
                            sheetFlags.closing = false
                            sheetFlags.away = true
                            fadeOut(tween(90, easing = LinearEasing))
                        }
                        isUnderPlayer(initialState) -> {
                            sheetFlags.closing = false
                            sheetFlags.away = true
                            AuraMotion.sheetUnderExit
                        }
                        isLyricsOrAlbum(targetState) && isSheet(initialState) -> throughExit(toLeft = true, startMs = AuraMotion.PUSH_START_DELAY_MS)
                        isSheet(initialState) -> fadeOut(tween(com.ikko.aura.ui.theme.AuraMotion.PUSH_MS, delayMillis = com.ikko.aura.ui.theme.AuraMotion.PUSH_START_DELAY_MS))
                        else -> pageFadeExit()
                    }
                    // The list stays composed until it has cleared (the ripple of the hero, 310 ms) and is not dimmed as a
                    // whole: a transparent fade that does nothing but keep the page alive for as long.
                    val fromTabs = initialState.destination.route == AuraDestination.Tabs.route
                    val fromArtist = isArtistRoute(initialState.destination.route)
                    val fromPlaylist = initialState.destination.route.orEmpty().startsWith("playlist/")
                    // An album that opens its artist's page leaves the way an artist's page leaves for an album.
                    val albumToArtist = isAlbumKind(initialState.destination.route) && isArtistRoute(targetState.destination.route)
                    // Any settings-family page (Settings, LibraryPage, Releases, HomeSection, Ranking, Similar) opening
                    // another settings page or any Hero destination (Album, Artist, Playlist) uses the unified Hero exit.
                    val settingsToHero = com.ikko.aura.navigation.isSettingsPageRoute(initialState.destination.route) &&
                        (com.ikko.aura.navigation.isSettingsPageRoute(targetState.destination.route) || isHeroPageRoute(targetState.destination.route))
                    if (hero.armed && isAlbumRoute(targetState) && (fromTabs || fromArtist || fromPlaylist || albumToArtist || settingsToHero) &&
                        hero.matchesEntry(targetState.destination.route, targetState.arguments)
                    ) {
                        if (fromArtist || fromPlaylist || albumToArtist || settingsToHero) {
                            // Delay fadeOut slightly (40ms) so AlbumGround/PlaylistGround never exposes the background
                            // before the incoming page's ground and heroRise begin, eliminating the mid-transition flash.
                            fadeOut(tween(160, delayMillis = 40, easing = PageEaseOut))
                        } else {
                            // clearClock completes in 310ms; unplace Tabs shortly after instead of keeping both screens alive for 820ms.
                            androidx.compose.animation.scaleOut(tween(380, easing = LinearEasing), targetScale = KEEP_ALIVE_SCALE)
                        }
                    } else base
                },
                popEnterTransition = {
                    if (isSheet(targetState)) { sheetFlags.opening = false; sheetFlags.away = false }
                    val returningToSearch = searchOpen && searchHostEntryId != null && targetState.id == searchHostEntryId
                    val base: EnterTransition = when {
                        returningToSearch -> EnterTransition.None
                        isSheet(initialState) -> AuraMotion.sheetUnderEnter
                        isUnderPlayer(targetState) -> {
                            sheetFlags.opening = false
                            sheetFlags.away = false
                            playerFromPill = false
                            if (isLyricsOrAlbum(initialState)) {
                                sheetCard.passing = true
                            }
                            AuraMotion.sheetUnderEnter
                        }
                        isSheet(targetState) && isLyricsOrAlbum(initialState) -> { sheetCard.passing = true; throughEnter(fromLeft = true, startMs = AuraMotion.PUSH_START_DELAY_MS) }
                        isSheet(targetState) -> fadeIn(tween(com.ikko.aura.ui.theme.AuraMotion.PUSH_MS, delayMillis = com.ikko.aura.ui.theme.AuraMotion.POP_START_DELAY_MS))
                        else -> pagePopEnter()
                    }
                    // Back to the list: it is there, and each item comes back by itself from the one that was touched.
                    val toHeroList = targetState.destination.route == AuraDestination.Tabs.route ||
                        isArtistRoute(targetState.destination.route) ||
                        targetState.destination.route.orEmpty().startsWith("playlist/") ||
                        (isArtistRoute(initialState.destination.route) && isAlbumKind(targetState.destination.route)) ||
                        com.ikko.aura.navigation.isSettingsPageRoute(targetState.destination.route)
                    if (returningToSearch) {
                        EnterTransition.None
                    } else if (isAlbumRoute(initialState) && toHeroList &&
                        hero.matchesEntry(initialState.destination.route, initialState.arguments) &&
                        (hero.canClose || hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing) &&
                        !hero.scrolledFallbackClose
                    ) {
                        EnterTransition.None
                    } else base
                },
                popExitTransition = {
                    if (isSheet(initialState)) sheetFlags.closing = !isLyricsOrAlbum(targetState)
                    val returningToSearch = searchOpen && searchHostEntryId != null && targetState.id == searchHostEntryId
                    // An album page opened from another album's (the whole album, from the menu of what is downloaded of it) has no
                    // cover to land on: the trip belongs to the page under it, not to this one.
                    val albumOverAlbum = isAlbumKind(initialState.destination.route) && isAlbumKind(targetState.destination.route)
                    val matchesClosing = !albumOverAlbum && isHeroPageRoute(initialState.destination.route) &&
                        hero.matchesEntry(initialState.destination.route, initialState.arguments)
                    if (!returningToSearch && matchesClosing && hero.canClose) hero.startClosing()
                    // Left before the return of the page above it ended: it is closed as soon as that return is over.
                    else if (!returningToSearch && !matchesClosing && !albumOverAlbum && isHeroPageRoute(initialState.destination.route)) {
                        hero.closeParentAfterReturn(initialState.destination.route, initialState.arguments)
                    }
                    val returningToPlayer = isSheet(targetState) || isUnderPlayer(targetState)
                    val base: ExitTransition = when {
                        isSheet(initialState) -> AuraMotion.sheetExit
                        returningToSearch ->
                            // Stay visually solid (280ms > SearchOverlay's 240ms fade-in) while smoothly shrinking away
                            // behind the rising SearchOverlay so Home/Library never flashes through underneath.
                            androidx.compose.animation.scaleOut(tween(280, easing = PageEaseOut), targetScale = 0.94f)
                        returningToPlayer && isLyricsOrAlbum(initialState) ->
                            androidx.compose.animation.scaleOut(
                                tween(280, easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                                targetScale = 0.95f,
                            ) + androidx.compose.animation.slideOutVertically(
                                tween(280, easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                            ) { (it * 0.025f).toInt() }
                        else -> pagePopExit()
                    }
                    val toHeroList = targetState.destination.route == AuraDestination.Tabs.route ||
                        isArtistRoute(targetState.destination.route) ||
                        targetState.destination.route.orEmpty().startsWith("playlist/") ||
                        (isArtistRoute(initialState.destination.route) && isAlbumKind(targetState.destination.route)) ||
                        com.ikko.aura.navigation.isSettingsPageRoute(targetState.destination.route)
                    if (returningToSearch) {
                        androidx.compose.animation.scaleOut(tween(280, easing = PageEaseOut), targetScale = 0.94f)
                    } else if (returningToPlayer && (matchesClosing || isLyricsOrAlbum(initialState))) {
                        androidx.compose.animation.scaleOut(
                            tween(280, easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                            targetScale = 0.95f,
                        ) + androidx.compose.animation.slideOutVertically(
                            tween(280, easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                        ) { (it * 0.025f).toInt() }
                    } else if (matchesClosing && hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && hero.scrolledFallbackClose && !(toHeroList && hero.hasParentTrip)) {
                        // The target is scrolled off screen: use the tactile depth scale + fade-out back transition.
                        pagePopExit()
                    } else if (matchesClosing && hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing &&
                        toHeroList
                    ) {
                        // contentOut fades the leaving page in 140ms (260ms lyrics); 320ms keeps it alive through fade-out without holding it 820ms.
                        androidx.compose.animation.scaleOut(tween(320, easing = LinearEasing), targetScale = KEEP_ALIVE_SCALE)
                    } else base
                },
            ) {
                composable(AuraDestination.Settings.route) {
                    // The settings take the cover's colours (their switches, their tiles), as Home and Library do.
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { SettingsScreen(navController) }
                    }
                }
                composable(AuraDestination.SettingsPagePattern.route) { backStack ->
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.settings.SettingsPageScreen(navController, backStack.arguments?.getString("page")) }
                    }
                }
                composable(AuraDestination.Tabs.route) {
                    // TabPager is hosted persistently behind NavHost via PersistentTabsHost so Back from Album/Artist is instant.
                    Box(Modifier.fillMaxSize())
                }
                composable(AuraDestination.Equalizer.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { EqualizerScreen(navController) }
                    }
                }
                composable(AuraDestination.RankingPattern.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.settings.RankingScreen(navController, playerViewModel) }
                    }
                }
                composable(AuraDestination.HomeSectionPattern.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.settings.HomeSectionScreen(navController, playerViewModel) }
                    }
                }
                composable(AuraDestination.LibraryPagePattern.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.settings.LibraryPageScreen(navController, playerViewModel) }
                    }
                }
                composable(AuraDestination.ReleasesPattern.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.settings.ReleasesScreen(navController, playerViewModel) }
                    }
                }
                composable(AuraDestination.SimilarPattern.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.settings.SimilarArtistsScreen(navController) }
                    }
                }
                composable(AuraDestination.LikedArtists.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.settings.LikedArtistsScreen(navController) }
                    }
                }
                composable(AuraDestination.BlockedArtists.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.settings.BlockedArtistsScreen(navController) }
                    }
                }
                composable(AuraDestination.TastePicker.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.taste.TastePickerScreen(navController) }
                    }
                }
                composable(AuraDestination.TasteProfile.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { com.ikko.aura.ui.screens.settings.TasteProfileScreen(navController) }
                    }
                }
                composable(AuraDestination.NowPlaying.route) {
                    LaunchedEffect(Unit) {
                        navController.popBackStack()
                        openPlayerFromPill()
                    }
                }
                composable(AuraDestination.AlbumPattern.route) { backStack ->
                    val sliding = transition.currentState != androidx.compose.animation.EnterExitState.Visible ||
                        transition.targetState != androidx.compose.animation.EnterExitState.Visible
                    val returningToSearch = searchOpen && searchHostEntryId != null && currentEntryId == searchHostEntryId
                    // Called back (not by the player): the page gives its touch to the list under it from the start of its fade.
                    val leaving = !returningToSearch && transition.targetState == androidx.compose.animation.EnterExitState.PostExit &&
                        hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && !hero.fromPlayer && !hero.lyricsMode
                    HandsOverTouchWhenLeaving(leaving) {
                    UnderSheet {
                        AlbumScreen(
                            albumId = backStack.arguments?.getString("albumId").orEmpty(),
                            navController = navController,
                            playerViewModel = playerViewModel,
                            isTransitioning = sliding,
                        )
                    }
                    }
                }
                composable(AuraDestination.ArtistPattern.route) { backStack ->
                    val returningToSearch = searchOpen && searchHostEntryId != null && currentEntryId == searchHostEntryId
                    // Called back (not by the player): the page gives its touch to the list under it from the start of its fade.
                    val leaving = !returningToSearch && transition.targetState == androidx.compose.animation.EnterExitState.PostExit &&
                        hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && !hero.fromPlayer && !hero.lyricsMode
                    HandsOverTouchWhenLeaving(leaving) {
                    UnderSheet {
                        ArtistScreen(
                            artistId = backStack.arguments?.getString("artistId").orEmpty(),
                            navController = navController,
                            playerViewModel = playerViewModel,
                        )
                    }
                    }
                }
                composable(AuraDestination.PlaylistPattern.route) { backStack ->
                    val returningToSearch = searchOpen && searchHostEntryId != null && currentEntryId == searchHostEntryId
                    // Called back (not by the player): the page gives its touch to the list under it from the start of its fade.
                    val leaving = !returningToSearch && transition.targetState == androidx.compose.animation.EnterExitState.PostExit &&
                        hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && !hero.fromPlayer && !hero.lyricsMode
                    HandsOverTouchWhenLeaving(leaving) {
                    UnderSheet {
                        PlaylistScreen(
                            playlistId = backStack.arguments?.getString("playlistId").orEmpty(),
                            navController = navController,
                            playerViewModel = playerViewModel,
                        )
                    }
                    }
                }
                composable(
                    AuraDestination.YtmAlbumPattern.route,
                    arguments = listOf(androidx.navigation.navArgument("online") { type = androidx.navigation.NavType.BoolType; defaultValue = false }),
                ) {
                    val sliding = transition.currentState != androidx.compose.animation.EnterExitState.Visible ||
                        transition.targetState != androidx.compose.animation.EnterExitState.Visible
                    val returningToSearch = searchOpen && searchHostEntryId != null && currentEntryId == searchHostEntryId
                    HandsOverTouchWhenLeaving(rememberLeaving(hero) && !returningToSearch) {
                        UnderSheet {
                            YtmAlbumScreen(navController = navController, playerViewModel = playerViewModel, isTransitioning = sliding)
                        }
                    }
                }
                composable(
                    AuraDestination.YtmArtistPattern.route,
                    arguments = listOf(androidx.navigation.navArgument("local") { type = androidx.navigation.NavType.BoolType; defaultValue = false }),
                ) { entry ->
                    val preferLocal = entry.arguments?.getBoolean("local") == true
                    val returningToSearch = searchOpen && searchHostEntryId != null && currentEntryId == searchHostEntryId
                    HandsOverTouchWhenLeaving(rememberLeaving(hero) && !returningToSearch) {
                        UnderSheet {
                            YtmArtistScreen(navController = navController, playerViewModel = playerViewModel, preferLocal = preferLocal)
                        }
                    }
                }
                composable(
                    AuraDestination.RemoteAlbumPattern.route,
                    arguments = listOf(androidx.navigation.navArgument("online") { type = androidx.navigation.NavType.BoolType; defaultValue = false }),
                ) {
                    val sliding = transition.currentState != androidx.compose.animation.EnterExitState.Visible ||
                        transition.targetState != androidx.compose.animation.EnterExitState.Visible
                    val returningToSearch = searchOpen && searchHostEntryId != null && currentEntryId == searchHostEntryId
                    HandsOverTouchWhenLeaving(rememberLeaving(hero) && !returningToSearch) {
                        UnderSheet {
                            RemoteAlbumScreen(navController = navController, playerViewModel = playerViewModel, isTransitioning = sliding)
                        }
                    }
                }
                composable(AuraDestination.RemoteArtistPattern.route) {
                    val returningToSearch = searchOpen && searchHostEntryId != null && currentEntryId == searchHostEntryId
                    HandsOverTouchWhenLeaving(rememberLeaving(hero) && !returningToSearch) {
                        UnderSheet {
                            RemoteArtistScreen(navController = navController, playerViewModel = playerViewModel)
                        }
                    }
                }
                composable(AuraDestination.SourceOrder.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet { SourceOrderScreen() }
                    }
                }
                composable(AuraDestination.AlbumListPattern.route) { backStack ->
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet {
                            AlbumListScreen(
                                mode = backStack.arguments?.getString("mode").orEmpty(),
                                navController = navController,
                                playerViewModel = playerViewModel,
                            )
                        }
                    }
                }
                composable(AuraDestination.Playlists.route) {
                    CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                        UnderSheet {
                            com.ikko.aura.ui.screens.playlist.PlaylistsOverviewScreen(
                                navController = navController,
                                playerViewModel = playerViewModel,
                            )
                        }
                    }
                }
            }
            }
        }
                }
}

            // The Home/Library header, drawn here (above the page's recorded layer, not inside it) so its glass looks through the page as the mini player's does.
            // Off while the player is up, as the page under it is: it came back on as the player faded in over a page (the way back
            // from an album or an artist) and showed through it. Not while the card is still on its way (opening) or leaving (closing):
            // there the page, and so its header, is what shows.
            val headerUnderPlayer by remember {
                derivedStateOf {
                    playerOpen && !playerClosingToPill && (!playerFullyBack || sheetCard.edge <= 0.0005f)
                }
            }
            val headerHostAlphaState = androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (currentRoute == AuraDestination.Tabs.route && !headerUnderPlayer) 1f else 0f,
                animationSpec = tween(160),
                label = "header-host",
            )
            val buttonsHostAlphaState = androidx.compose.animation.core.animateFloatAsState(
                targetValue = if ((currentRoute == AuraDestination.Tabs.route || currentRoute == AuraDestination.Playlists.route) && !headerUnderPlayer) 1f else 0f,
                animationSpec = tween(160),
                label = "buttons-host",
            )
            // The header goes back with the page as the player opens over it (and comes forward as it closes), as everything of the page does
            // (UnderSheet: a 5.5 % shrink from the top middle, 14 dp down, and the card's dimming); drawn here, outside the page, it stayed put.
            val recedeShiftPx = with(androidx.compose.ui.platform.LocalDensity.current) { 14.dp.toPx() }
            // The header's own picture, kept as a layer: drawn into it once, and put on the screen through the card's dimming. The dimming
            // (black at d over the header's own pixels, SrcAtop) used to be drawn inside an offscreen layer as large as the screen, so the
            // whole layer was rendered again at every frame of the player's trip (half the GPU of those frames, from the Morceaux page).
            // As the layer's colour filter it is the same sum on the same pixels, applied as the layer is drawn: the layer is rendered
            // when the header changes, not when the dimming does.
            // One layer per box it is put on (the header, the buttons): with a single layer shared by both, each box recorded its content into
            // it over the other's, and the header (the search bar, the profile picture) was replaced by the buttons.
            val headerRecede: (androidx.compose.ui.graphics.layer.GraphicsLayer, androidx.compose.runtime.State<Float>) -> Modifier = { headerLayer, hostAlphaState -> Modifier
                .graphicsLayer {
                    val warmActive = sheetCard.closeWarmActive
                    val hAlpha = hostAlphaState.value
                    alpha = if (warmActive && (currentRoute == AuraDestination.Tabs.route || currentRoute == AuraDestination.Playlists.route) && hAlpha < 0.01f) 0.01f else hAlpha
                    val t = if (!PAGE_RECEDES_UNDER_PLAYER || sheetCard.leavingSideways) 0f else sheetCard.openProgress
                    if (t > 0.001f) {
                        val s = 1f - 0.055f * t
                        scaleX = s
                        scaleY = s
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                        translationY = recedeShiftPx * t
                    }
                    // Offscreen exactly when it was (the header's own blend modes then blend within it, as before).
                    headerLayer.compositingStrategy = if (t > 0.001f) {
                        androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                    } else {
                        androidx.compose.ui.graphics.layer.CompositingStrategy.Auto
                    }
                    val d = if (sheetCard.leavingSideways) 0f else sheetCard.dim
                    headerLayer.colorFilter = if (d > 0.001f) {
                        androidx.compose.ui.graphics.ColorFilter.tint(Color.Black.copy(alpha = d), androidx.compose.ui.graphics.BlendMode.SrcAtop)
                    } else {
                        null
                    }
                }
                .drawWithContent {
                    val warmActive = sheetCard.closeWarmActive
                    val drawHeader: () -> Unit = {
                        if (headerLayer.colorFilter == null && headerLayer.compositingStrategy == androidx.compose.ui.graphics.layer.CompositingStrategy.Auto) {
                            // Resting state (player closed): skip recording an extra full-screen 1080x1240 offscreen GraphicsLayer every frame.
                            drawContent()
                        } else {
                            headerLayer.record { this@drawWithContent.drawContent() }
                            drawLayer(headerLayer)
                        }
                    }
                    if (warmActive) {
                        pillGlassSettle.bypassFreeze = true
                        try {
                            drawHeader()
                        } finally {
                            pillGlassSettle.bypassFreeze = false
                        }
                    } else {
                        drawHeader()
                    }
                } }
            val headerOwnLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
            val buttonsOwnLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
            IsolatedSlotHost(
                slot = headerSlot,
                modifier = Modifier.fillMaxSize().then(headerRecede(headerOwnLayer, headerHostAlphaState)),
                backdrop = sampleBackdrop,
                glassSettle = pillGlassSettle,
            )
            IsolatedSlotHost(
                slot = buttonsSlot,
                modifier = Modifier.fillMaxSize().then(headerRecede(buttonsOwnLayer, buttonsHostAlphaState)),
                backdrop = sampleBackdrop,
                glassSettle = pillGlassSettle,
            )

            // BitChord progressive top fade scrim at app root: exactly as BitChord's MainActivity (L3715-3721)
            // One single app-level scrim across the entire app so it never superposes, blinks, or pops during page transitions.
            val isTabs = currentRoute == AuraDestination.Tabs.route
            // The root scrim is off: no dark veil over the top of the app. The formula is kept in case it comes back, as a
            // function that nothing calls: evaluated here, its two reads (the header's scrim, which follows every frame of a
            // scroll of Home or Library and of a swipe between them, and the card's travel) recomposed this level of the
            // app on each of those frames, for a value that was then not used.
            @Suppress("UNUSED_VARIABLE") val scrimStrength = {
                val activeTopAlpha = if (isTabs) headerScrimAlpha.floatValue else 1f
                (activeTopAlpha * (1f - sheetCard.openProgress)).coerceIn(0f, 1f)
            }
            val rootTopAlpha = 0f
            com.ikko.aura.ui.screens.album.ProgressiveTopScrim(
                strength = rootTopAlpha,
                modifier = Modifier.align(Alignment.TopCenter),
            )

            // Persistently hosted NowPlayingScreen: sits above the page's LayerBackdrop so its card motion never
            // invalidates pillBackdrop, and remains warm in composition when closed so opening and closing never
            // compose or measure the 1,670-line player or the underlying page from scratch.
            if (backdropHasTrack || playerOpen) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // Keep placed offscreen while a page is over it so HWUI DisplayLists stay warm in memory
                        // (unplacing discarded them and caused a 40ms Main-thread rebuild on Album -> Player Back),
                        // while offscreen placement guarantees invisible player controls never intercept page touches.
                        .layout { measurable, constraints ->
                            val visible = !playerLeavingSideways || playerSidewaysShows
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                if (visible) placeable.place(0, 0)
                                else placeable.place(placeable.width * 2, 0)
                            }
                        }
                        .graphicsLayer {
                            val p = playerSidewaysAlpha.value
                            if (p < 0.999f) {
                                if (playerLeavingSideways) {
                                    // Stepping back into depth as an Album/Artist page opens over the player.
                                    alpha = p
                                    val s = 0.965f + 0.035f * p
                                    scaleX = s
                                    scaleY = s
                                    translationY = -(1f - p) * 14.dp.toPx()
                                } else {
                                    // Returning from Album/Artist: quick clean opacity + cohesive depth scale & upward glide.
                                    alpha = (p / 0.55f).coerceIn(0f, 1f)
                                    val s = 0.945f + 0.055f * p
                                    scaleX = s
                                    scaleY = s
                                    translationY = (1f - p) * 28.dp.toPx()
                                }
                                // Avoid full-screen 1080x1240 Offscreen FBO allocation (~10-20ms RenderThread Issue/frame):
                                // NowPlayingScreen carries its own opaque PlayerCoverGround.
                                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Auto
                            } else {
                                alpha = 1f
                                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Auto
                            }
                        }
                        .drawWithContent {
                            if (playerSidewaysAlpha.value > 0f) {
                                drawContent()
                            }
                        },
                ) {
                    NowPlayingScreen(
                        navController = navController,
                        viewModel = playerViewModel,
                        lyricsViewModel = lyricsViewModel,
                        sheetOpening = playerFromPill,
                        sheetClosing = playerClosingToPill,
                        // A page that is slow to say where the cover goes (an artist from a source, over the network) leaves
                        // the player whole until the copy takes off: it was left half stripped, and still, meanwhile.
                        leavingSideways = playerLeavingSideways && !(
                            hero.fromPlayer && hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening && !hero.running
                            ),
                        sidewaysAnimating = !playerFullyBack,
                        sheetCard = sheetCard,
                        active = playerOpen,
                        onRequestClose = {
                            playerClosingToPill = true
                        },
                        onClosed = {
                            playerOpen = false
                            playerClosingToPill = false
                            playerHostEntryId = null
                            sheetCard.underEntryId = null
                            sheetFlags.opening = false
                            sheetFlags.closing = false
                            sheetFlags.away = false
                        },
                        onNavigateFromPlayer = { route ->
                            val hostId = playerHostEntryId ?: navController.currentBackStackEntry?.id
                            playerHostEntryId = hostId
                            sheetCard.underEntryId = hostId
                            playerFromPill = false
                            sheetFlags.opening = false
                            sheetFlags.closing = false
                            sheetFlags.away = true
                            navController.navigate(route)
                        },
                    )
                }
            }

            // Search, over the tabs page and kept alive (unplaced while covered) when a page is opened from it
            // so pressing Back returns directly to Search with its query, results, and scroll intact.
            val searchVisible by remember {
                derivedStateOf { searchPull.value > 0f }
            }
            if (searchVisible) {
                CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides ectoPaletteState.value) {
                    SearchOverlay(
                        progressProvider = { searchPull.value },
                        pageAlphaProvider = { searchPageAlpha.value },
                        placed = searchPageShows,
                        open = searchOpen,
                        covered = searchCovered,
                        onDismiss = ::closeSearch,
                        onOpenPage = ::openDestinationFromSearch,
                        navController = navController,
                        playerViewModel = playerViewModel,
                        searchBarJelly = searchBarJelly,
                    )
                }
            }

            // Hero overlay sits above Search so trips originating from Search items never render underneath it.
            com.ikko.aura.ui.components.HeroOverlay(hero, reduceMotion = pageMotion.reduceMotion)

            val pillAlpha = remember { Animatable(if (showPill) 1f else 0f) }
            LaunchedEffect(showPill) {
                if (showPill) {
                    if (sheetCard.owner != null) {
                        pillAlpha.snapTo(1f)
                    } else {
                        pillAlpha.animateTo(1f, tween(160, easing = FastOutSlowInEasing))
                    }
                } else {
                    pillAlpha.snapTo(0f)
                }
            }
            val isTabsRoute = currentRoute == AuraDestination.Tabs.route
            // A trip of the hero belongs to the page it ended on. Back to where it left from (the list, or the player over
            // it), even while still on its way out: everything returns. Anywhere else: it is simply over.
            LaunchedEffect(currentRoute, playerOpen, playerLeavingSideways) {
                val onHeroPage = isHeroPageRoute(currentRoute)
                // Only a trip that left from the player comes back to it: a page opened from the list, with the player opened over
                // it, is not being left (the list's return used to play, and the page's content went with it).
                val backToPlayer = playerOpen && !playerLeavingSideways && hero.fromPlayer
                // The trip of a page of the library (Morceaux, Albums...) belongs to that page while it is up: the player opening over it is not
                // the trip's end. Ended here, the page was left with its rows gone (an empty page once the player closed), and its way back had
                // no trip to return by.
                val libraryPageIsUp = currentRoute == AuraDestination.Tabs.route && !backToPlayer && hero.phase == com.ikko.aura.ui.components.HeroPhase.Settled &&
                    hero.key?.startsWith("settings:library/") == true
                if (hero.canClose && !libraryPageIsUp && (!onHeroPage || backToPlayer)) {
                    if (currentRoute == AuraDestination.Tabs.route || backToPlayer) {
                        hero.startClosing()
                    } else {
                        hero.reset()
                    }
                }
            }
            val hasPill = (showPill || (playerOpen && !playerBelow)) && backdropHasTrack
            val arrival = remember { Animatable(if (backdropHasTrack) 1f else 0f) }
            LaunchedEffect(backdropHasTrack) {
                if (backdropHasTrack) arrival.capsuleTo(true) else arrival.capsuleTo(false, windUp = false)
            }
            val capsuleBottomDpState = androidx.compose.animation.core.animateDpAsState(
                targetValue = capsuleBottom(reservedPillHeight, navigationBarHeight, hasPill),
                animationSpec = androidx.compose.animation.core.spring(
                    PageMotionSpec.CAPSULE_SHOW_DAMPING, PageMotionSpec.CAPSULE_SHOW_STIFFNESS,
                ),
                label = "capsule-bottom",
            )

            // How visible the capsule is, from the route, the search and the player's card. Read by its layer and by its
            // drawing, so both follow the same states.
            fun capsuleAlpha(): Float {
                val isTabs = currentRoute == AuraDestination.Tabs.route
                if (CAPSULE_HIDDEN) return 0f
                return searchClear(effectiveSearchPull(), !searchActiveOnTop) * when {
                    !isTabs || playerBelow -> 0f
                    sheetCard.owner == null && playerOpen && sheetFlags.fromPill -> 1f
                    sheetCard.owner == null -> if (isTabs) 1f else 0f
                    sheetCard.waitingToShow || (playerOpen && !sheetCard.ready) -> 1f
                    !sheetCard.sinking -> ((0.22f - sheetCard.openProgress) / 0.05f).coerceIn(0f, 1f)
                    else -> if (sheetCard.edge > 0.72f) 1f else 0f
                }
            }

            CompositionLocalProvider(LocalGlassSettle provides pillGlassSettle) {
                if (!CAPSULE_HIDDEN) {
                    val capsuleEnabled = isTabsRoute && !playerOpen && !searchActiveOnTop
                    TabCapsule(
                        state = capsule,
                        selected = selectedFilter,
                        onSelect = capsuleViewModel.selection::select,
                        backdrop = pillBackdrop,
                        enabled = capsuleEnabled,
                        onSearchClick = openSearchProvider,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(horizontal = 12.dp)
                            .offset { IntOffset(0, -capsuleBottomDpState.value.roundToPx()) }
                            .graphicsLayer {
                                val targetAlpha = capsuleAlpha()
                                if (targetAlpha <= 0f) {
                                    alpha = 0f
                                    return@graphicsLayer
                                }
                                alpha = targetAlpha
                            }
                            .drawWithContent { if (capsuleAlpha() > 0f) drawContent() },
                    )
                }

                fun pillBaseAlpha(): Float {
                    if (!showPill) return 0f
                    if (playerOpen && !playerClosingToPill && !sheetCard.sinking && !sheetCard.holding && !sheetFlags.fromPill && !sheetCard.waitingToShow) {
                        return 0f
                    }
                    val waiting = sheetCard.waitingToShow ||
                        (playerOpen && !playerLeavingSideways && sheetCard.owner == null && sheetFlags.fromPill)
                    return when {
                        waiting -> 1f
                        sheetCard.owner != null -> {
                            // The card grows out of the mini player and lands back into it (see PlayerMorph): the mini player is there
                            // while the card is at its place (taking the cover's colour over it, or landing and clearing), and nowhere
                            // while the card travels: the card is what it became.
                            // Not while it lands: the landing card drops below the mini player's place, and the mini player's names
                            // would show above it, beside the ones travelling down with it. It comes back as the card's colour leaves.
                            // It is drawn over the card: it fades out as the cover's colour comes over its place (opening), and fades
                            // back in as the landed card's colour leaves (closing) - the card's own fade, the other way round.
                            // PlayerPillHost rides the exact same landing drop & squash as the closing card and MorphTravellers,
                            // so the live frosted glass can bloom back immediately on landing impact without any vertical mismatch.
                            val atRest = !sheetCard.holding && sheetCard.edge >= sheetCard.restEdge - 0.001f
                            if (atRest) (1f - sheetCard.fade).coerceIn(0f, 1f) else 0f
                        }
                        playerOpen -> 0f
                        else -> pillAlpha.value
                    }
                }

                if (backdropHasTrack && sheetCard.pillAnchorsReady) {
                    MorphTravellersHost(
                        playerViewModel = playerViewModel,
                        active = sheetCard.owner != null || sheetCard.prewarming || sheetCard.holding,
                    )
                }
                if (backdropHasTrack) {
                    // Also while the finger is pulling the player up from it: the player opens under the finger, and the bar keeps its gesture.
                    val pillInteractive = (showPill && (!playerOpen || playerClosingToPill) && !searchActiveOnTop) || sheetCard.holding
                    PlayerPillHost(
                        playerViewModel = playerViewModel,
                        glass = miniPlayerGlass,
                        glassBackdrop = sampleBackdrop,
                        enabled = pillInteractive,
                        showPageSwitch = pageSwitchButton,
                        onPageSwitch = {
                            if (searchOpen) closeSearch()
                            if (navController.currentBackStackEntry?.destination?.route != AuraDestination.Tabs.route) {
                                navController.popBackStack(AuraDestination.Tabs.route, inclusive = false)
                            }
                        },
                        onPrewarm = { sheetCard.prewarming = true },
                        onPrewarmCancel = { sheetCard.prewarming = false },
                        onOpenNowPlaying = ::openPlayerFromPill,
                        // The player follows the finger up from the mini player, as the other players do: the card is put
                        // where the finger is; let go, it goes on to the top (past a third of the way, or flung) or back.
                        onOpenDragStart = {
                            if (sheetCard.acceptsOpen) {
                                openPlayerFromPill()
                                if (playerOpen) sheetCard.holding = true
                            }
                        },
                        onOpenDrag = { upFraction ->
                            if (sheetCard.holding) {
                                sheetCard.dragTo((sheetCard.restEdge - upFraction).coerceIn(0f, sheetCard.restEdge))
                            }
                        },
                        onOpenDragEnd = { commit, velocityPxS ->
                            if (sheetCard.holding) {
                                // The speed the finger left with goes on into the card's own motion (as a fraction of the
                                // screen's height per second), so letting go does not change the pace.
                                sheetCard.releaseVelocity = velocityPxS / rootView.height.coerceAtLeast(1)
                                sheetCard.holding = false
                                if (!commit) playerClosingToPill = true
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .graphicsLayer {
                                val warmActive = sheetCard.closeWarmActive
                                val a = arrival.value
                                val pAlpha = pillBaseAlpha()
                                val preCloseWarm = warmActive && pAlpha <= 0.001f && a > 0f
                                if (pAlpha <= 0f && !preCloseWarm) {
                                    alpha = 0f
                                    return@graphicsLayer
                                }
                                val landing = if (!preCloseWarm && sheetCard.owner != null) sheetCard.landing else 0f
                                val landingDrop = if (landing != 0f) {
                                    val pillBottom = sheetCard.pillFrame?.bottom ?: sheetCard.screenHeightPx
                                    landing * com.ikko.aura.ui.components.PlayerMorph.safeLandingDropPx(pillBottom, sheetCard.screenHeightPx)
                                } else 0f
                                // The mini player rides the closing landing bounce identically to the card and MorphTravellers.
                                translationY = (1f - a) * PageMotionSpec.CAPSULE_RISE_DP.dp.toPx() + landingDrop
                                if (landing != 0f) {
                                    scaleX = com.ikko.aura.ui.components.PlayerMorph.landingScaleX(landing)
                                    scaleY = com.ikko.aura.ui.components.PlayerMorph.landingScaleY(landing)
                                }
                                // Must be >= 0.01f (matching WARMING_ALPHA) so Android HWUI does not cull the RenderNode draw pass during preCloseWarm.
                                alpha = if (preCloseWarm) 0.01f else pAlpha * (1.6f * a).coerceIn(0f, 1f) * searchClear(effectiveSearchPull(), !searchActiveOnTop)
                            }
                            .drawWithContent {
                                val warmActive = sheetCard.closeWarmActive
                                val a = arrival.value
                                val pAlpha = pillBaseAlpha()
                                if (warmActive && pAlpha <= 0.001f && a > 0f) {
                                    // Record the pill's resting glass sample while hidden at 1/255 alpha before descent starts,
                                    // so the pill blooms in with its final resting refraction and never snaps when sheetCard releases.
                                    pillGlassSettle.bypassFreeze = true
                                    try {
                                        drawContent()
                                    } finally {
                                        pillGlassSettle.bypassFreeze = false
                                    }
                                } else if (pAlpha > 0f && a > 0f) {
                                    drawContent()
                                }
                            },
                    )
                }
            }
            // Wisp Deck, over everything: the page is drawn back (see the deck's pull above), the sheet comes up from the foot.
            if (deckVisible) {
                com.ikko.aura.ui.playlist.ai.WispDeckOverlay(
                    pull = { deckPull.value },
                    openness = { deckOpenness() },
                    drag = deckDrag,
                    palette = meshPalette(),
                    theme = currentThemeState.value,
                    playerViewModel = playerViewModel,
                    onClose = ::closeDeck,
                    onOpenPlaylist = { id ->
                        closeDeck()
                        navController.navigate(AuraDestination.PlaylistPattern.route(id.toString()))
                    },
                )
            }
        }
        }
    }
}
}

/**
 * Everything MainLayout itself needs from the player, and nothing that changes while a track
 * merely plays — so the app-wide tree is only invalidated when the artwork or palette actually
 * changes, not on every position tick.
 */
@Immutable
private data class BackdropState(
    val artworkUri: Uri?,
    val artworkKey: String?,
    val meshColors: List<Color>,
    val primaryColor: Color,
    val theme: AlbumTheme,
    val hasTrack: Boolean,
)

@OptIn(kotlinx.coroutines.FlowPreview::class)
@Composable
private fun rememberBackdropState(playerViewModel: PlayerViewModel): State<BackdropState> {
    val flow = remember(playerViewModel) {
        playerViewModel.uiState
            .map {
                BackdropState(
                    artworkUri = it.currentTrack?.artworkUri,
                    artworkKey = it.currentTrack?.albumId?.toString(),
                    meshColors = it.meshColors,
                    primaryColor = it.primaryColor,
                    theme = it.albumTheme,
                    hasTrack = it.currentTrack != null,
                )
            }
            .distinctUntilChanged()
    }
    return flow.collectAsStateWithLifecycle(
        BackdropState(null, null, AuraColors.DefaultMesh, AuraColors.DefaultPrimary, AlbumTheme.Neutral, false),
    )
}

/**
 * Isolated host for [MorphTravellers] so track/playback/look changes never recompose MainLayout's root body,
 * and skips recomposing hidden travellers while the player is closed and idle during mini-player track skips.
 */
@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectWhileActive(active: Boolean): State<T> {
    val state = remember(this) { mutableStateOf(value) }
    LaunchedEffect(this, active) {
        if (active) {
            collect { state.value = it }
        }
    }
    return state
}

@Composable
private fun MorphTravellersHost(
    playerViewModel: PlayerViewModel,
    active: Boolean,
) {
    val travelTrack by playerViewModel.currentTrack.collectWhileActive(active)
    val travelPlayback by playerViewModel.playback.collectWhileActive(active)
    val travelLook by playerViewModel.look.collectWhileActive(active)
    travelTrack?.let { t ->
        com.ikko.aura.ui.components.MorphTravellers(
            track = t,
            isPlaying = travelPlayback.isPlaying,
            credits = com.ikko.aura.ui.components.rememberCredits(t),
            albumTheme = travelLook.albumTheme,
        )
    }
}

/**
 * Owns the docked mini-player's subscription to the player state.
 */
@Composable
private fun PlayerPillHost(
    playerViewModel: PlayerViewModel,
    glass: Boolean,
    glassBackdrop: com.ikko.aura.ui.components.backdrop.Backdrop,
    onOpenNowPlaying: () -> Unit,
    onPrewarm: () -> Unit,
    onPrewarmCancel: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showPageSwitch: Boolean = false,
    onPageSwitch: () -> Unit = {},
    onOpenDragStart: () -> Unit = {},
    onOpenDrag: (Float) -> Unit = {},
    onOpenDragEnd: (Boolean, Float) -> Unit = { _, _ -> },
) {
    val currentTrack by playerViewModel.currentTrack.collectAsStateWithLifecycle()
    val track = currentTrack ?: return
    val queueState by playerViewModel.queueState.collectAsStateWithLifecycle()
    val playback by playerViewModel.playback.collectAsStateWithLifecycle()
    // Direct undebounced theme from PlayerViewModel.look so track-change ink updates on frame 0 (matching NowPlayingScreen).
    val playerLook by playerViewModel.look.collectAsStateWithLifecycle()

    if (glass) {
        // The same slot as the docked bar (so the card's top edge and the pastille rise together as before), with the
        // pastille floating in it: clear of the screen's foot, and no bar behind it.
        CompositionLocalProvider(
            LocalAuraBackdrop provides glassBackdrop,
            com.ikko.aura.ui.components.LocalWispBackdrop provides glassBackdrop,
        ) {
            androidx.compose.foundation.layout.Row(
                modifier = modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = com.ikko.aura.ui.components.MINI_PLAYER_FOOT_GAP),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.ikko.aura.ui.components.GlassPlayerPill(
                    track = track,
                    queueIndex = queueState.index,
                    isPlaying = playback.isPlaying,
                    albumTheme = playerLook.albumTheme,
                    onTogglePlay = playerViewModel::togglePlayPause,
                    onNext = playerViewModel::skipNext,
                    onPrevious = playerViewModel::skipPrevious,
                    onOpen = onOpenNowPlaying,
                    onPrewarm = onPrewarm,
                    onPrewarmCancel = onPrewarmCancel,
                    onOpenDragStart = onOpenDragStart,
                    onOpenDrag = onOpenDrag,
                    onOpenDragEnd = onOpenDragEnd,
                    modifier = Modifier.weight(1f).reportPillFrame(PILL_GLASS_RADIUS),
                    enabled = enabled,
                )
                if (showPageSwitch) {
                    PageSwitchPill(enabled = enabled, beforeSwitch = onPageSwitch)
                }
            }
        }
        return
    }

    val positionState = playerViewModel.positionMs.collectAsStateWithLifecycle()
    val durationState = playerViewModel.durationMs.collectAsStateWithLifecycle()
    val dockAccent = com.ikko.aura.ui.components.rememberPlayerAccentState(followPage = false)

    Box(
        modifier = modifier
            .fillMaxWidth()
            // An opaque bar, navigation bar included: it rides over the card as its handle and hides the card at rest.
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        FloatingPlayerPill(
            track = track,
            queueIndex = queueState.index,
            isPlaying = playback.isPlaying,
            onTogglePlay = playerViewModel::togglePlayPause,
            onNext = playerViewModel::skipNext,
            onPrevious = playerViewModel::skipPrevious,
            onOpen = onOpenNowPlaying,
            onPrewarm = onPrewarm,
            onPrewarmCancel = onPrewarmCancel,
            onOpenDragStart = onOpenDragStart,
            onOpenDrag = onOpenDrag,
            onOpenDragEnd = onOpenDragEnd,
            enabled = enabled,
            accentColor = { dockAccent.value },
            progressProvider = {
                val dur = durationState.value
                if (dur > 0L) (positionState.value.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
            },
            onSeek = { f ->
                val dur = durationState.value
                if (dur > 0L) playerViewModel.seekTo((dur * f).toLong())
            },
            hasRightButton = showPageSwitch,
            endSlot = {
                if (showPageSwitch) {
                    PageSwitchPill(
                        enabled = enabled,
                        beforeSwitch = onPageSwitch,
                    )
                }
            },
            // The docked bar is square-cornered: the card grows out of its rectangle.
            modifier = Modifier.reportPillFrame(0.dp),
        )
    }
}

/** The glass pastille's corners (GlassPlayerPill's PillShape): the card's corners where it grows out of it. */
private val PILL_GLASS_RADIUS = 16.dp

/** Tells the player's card where the mini player is, in px of the window, and its corners: where the card grows out of and lands into. */
@Composable
private fun Modifier.reportPillFrame(radius: androidx.compose.ui.unit.Dp): Modifier {
    val card = LocalSheetCard.current
    val radiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { radius.toPx() }
    return this.onGloballyPositioned { c ->
        // Never overwrite resting pill bounds while a sheet morph or landing bounce is active.
        if (card.owner != null && card.landing != 0f) return@onGloballyPositioned
        val w = c.size.width.toFloat()
        val h = c.size.height.toFloat()
        if (w > 0f && h > 0f) {
            val p = c.positionInWindow()
            val f = com.ikko.aura.ui.components.PlayerMorph.Frame(p.x, p.y, p.x + w, p.y + h, radiusPx)
            if (card.pillFrame != f) card.pillFrame = f
        }
    }
}

/**
 * The five spaces, swiped between rather than tapped between.
 *
 * A pager rather than five navigation destinations, and that is what lets the icon row go: with
 * destinations, moving between them needs something to tap, and the row that provided it cost
 * 64dp of a 496dp-tall screen permanently. Held as pages, the gesture *is* the navigation.
 *
 * A pager also nests properly with what is inside it — the library's filter chips, Home's
 * carousels — because Compose's nested scrolling gives those the drag first and hands the pager
 * whatever they could not use at their own edge. A screen-wide drag detector would have fought
 * them for every gesture.
 *
 * One page either side is kept composed. At zero the page being swiped to is blank until it
 * composes, which is exactly the frame the gesture makes you look at.
 */
val LocalLibraryHeaderOffsetPx = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableFloatState?> { null }

/** How far a page of the library (Titres, Albums...) has opened over its menu: the common header gives way to the page's own. */
val LocalLibraryPageProgress = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableFloatState?> { null }

val LocalHomeScrollPx = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableFloatState?> { null }
val LocalLibraryScrollPx = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableFloatState?> { null }
val LocalHeaderScrimAlpha = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableFloatState?> { null }

/**
 * Where the Home/Library header is drawn: the page composes its content (it needs the page's own state), but it is drawn by the app's root, above the page's
 * recorded layer, so that its glass can look through the page as the mini player's does (inside that layer it would be looking at itself).
 */
val LocalHeaderSlot = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<(@Composable () -> Unit)?>?> { null }

/** The same, for the buttons of the library's four pages (Morceaux, Albums, Artistes, Playlists): their glass looks through the page too. */
val LocalButtonsSlot = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<(@Composable () -> Unit)?>?> { null }

/** Shared jelly physics between CommonHeader's search bar and SearchScreen's SearchField so the tap bounce never cuts off on handoff. */
val LocalSearchBarJelly = androidx.compose.runtime.staticCompositionLocalOf<com.ikko.aura.ui.components.WispJelly?> { null }

/** Live search overlay open progress (0..1) so CommonHeader's profile orb recedes as the search bar expands into its slot. */
val LocalSearchProgress = androidx.compose.runtime.staticCompositionLocalOf<() -> Float> { { 0f } }

/** Whether the root Tabs route (Home / Library) is currently the top route (used to guard BackHandlers while TabPager stays alive). */
internal val LocalTabsActive = androidx.compose.runtime.compositionLocalOf { true }

/**
 * Keeps TabPager (Home + Library) alive in composition behind NavHost and unplaces it when covered by a settled
 * Album/Artist/Settings page, eliminating the 60-140ms full-rebuild hitch on Back and preventing Album theme changes
 * from recomposing Home/Library while covered.
 */
@Composable
private fun PersistentTabsHost(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    pageMotion: PageMotionState,
    ectoPaletteState: androidx.compose.runtime.State<com.ikko.aura.ui.components.EctoPalette>,
    tabsActive: Boolean,
    playerOpen: Boolean,
    /** The full-screen player stands over the pages, still: nothing of them shows. */
    coveredByPlayer: () -> Boolean = { false },
    underSheet: @Composable (@Composable () -> Unit) -> Unit,
) {
    val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
    val hero = com.ikko.aura.ui.components.LocalHero.current
    // When navigating from the full-screen Player to an Album/Artist/Lyrics page (and back), Home/Library
    // sits underneath NavHost and must NEVER draw behind the fading player or semi-transparent album ground.
    val hideForPlayer = (playerOpen && !tabsActive) ||
        (hero.fromPlayer && hero.phase != com.ikko.aura.ui.components.HeroPhase.Idle)
    val isHeroActive = hero.phase != com.ikko.aura.ui.components.HeroPhase.Idle
    val inHeroTransit = !hideForPlayer && (
        hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening ||
            hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing
        )
    // Only top-level Tabs <-> Page hero transitions (including in-Tabs Library subpages like Albums/Artists/Playlists)
    // need PersistentTabsHost visible; nested NavHost transitions (Genres -> Genre, Settings -> SubPage, Artist -> Album,
    // Album -> Artist) must NEVER reveal Tabs underneath.
    val tabsHeroTransit = inHeroTransit && (!hero.hasParentTrip || hero.parentIsLibraryInTabs)
    val tabsVisible = !hideForPlayer && (
        tabsActive ||
            tabsHeroTransit ||
            (!isHeroActive && visibleEntries.any { it.destination.route == AuraDestination.Tabs.route })
        )
    // For non-Hero transitions (e.g. Tabs -> Equalizer), fade PersistentTabsHost smoothly instead of
    // snapping drawContent off on the exact frame visibleEntries drops Tabs. During Hero transitions,
    // snap immediately so heroRipple drives the animation without a 220ms whole-screen transparency ghost.
    val nonHeroAlphaState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (!hideForPlayer && (tabsActive || tabsHeroTransit)) 1f else 0f,
        animationSpec = if (isHeroActive) androidx.compose.animation.core.snap() else tween(220, easing = FastOutSlowInEasing),
        label = "persistent-tabs-fade",
    )
    val heldPalette = remember { mutableStateOf(androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { ectoPaletteState.value }) }
    // Sous le lecteur ouvert, l'Accueil et la Bibliothèque ne se voient pas : ils ne prennent les couleurs du morceau qu'une fois qu'il ne
    // change plus. À chaque « suivant » d'un enchaînement, toutes leurs lignes se recomposaient pour rien (~5 ms par appui). Dès que le
    // lecteur bouge (fermeture, glisser), ils les prennent dans l'image même.
    val covered by remember { androidx.compose.runtime.derivedStateOf { coveredByPlayer() } }
    if (tabsActive && !covered) heldPalette.value = ectoPaletteState.value
    LaunchedEffect(tabsActive, covered) {
        if (tabsActive && covered) {
            androidx.compose.runtime.snapshotFlow { ectoPaletteState.value }.collectLatest {
                kotlinx.coroutines.delay(HIDDEN_COLOURS_SETTLE_MS)
                heldPalette.value = it
            }
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val a = when {
                    hideForPlayer -> 0f
                    isHeroActive -> if (tabsActive || tabsHeroTransit) 1f else 0f
                    else -> nonHeroAlphaState.value
                }
                if (a < 1f) alpha = a
            }
            // Keep TabPager placed so HWUI RenderNode DisplayLists stay warm in memory (unplacing discarded them and
            // caused a 21ms Record View#draw() spike on frame 1 of Back), while skipping draw when fully covered.
            .drawWithContent {
                val shouldDraw = !hideForPlayer && (
                    if (isHeroActive) (tabsActive || tabsHeroTransit)
                    else (tabsVisible || nonHeroAlphaState.value > 0.001f)
                    )
                if (shouldDraw) drawContent()
            },
    ) {
        CompositionLocalProvider(LocalTabsActive provides tabsActive) {
            underSheet {
                TabPager(
                    navController = navController,
                    playerViewModel = playerViewModel,
                    motion = pageMotion,
                    palette = heldPalette.value,
                )
            }
        }
    }
}

@Composable
private fun TabPager(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    motion: PageMotionState,
    palette: com.ikko.aura.ui.components.EctoPalette,
) {
    val libraryCollapseOffsetPx = rememberSaveable { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val libraryPageProgress = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val openSearch = LocalSearchOpener.current
    val density = LocalDensity.current
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }

    // Kept across recompositions rather than rebuilt: a new list of new lambdas each time this ran made the pager
    // see three changed pages. It seldom re-runs (its inputs never change identity), so this only keeps the list's
    // identity stable when it does.
    val pages = remember(navController, playerViewModel) {
        AuraDestination.topLevelRoutes.map { destination ->
            @Composable {
                when (destination) {
                    AuraDestination.Home ->
                        HomeScreen(navController = navController, playerViewModel = playerViewModel)
                    AuraDestination.Library ->
                        LibraryScreen(navController = navController, playerViewModel = playerViewModel)
                    else -> Unit
                }
            }
        }
    }
    // The header goes up out of sight when a page is scrolled down, and comes back as soon as it is scrolled up (as on the
    // playlists' page). 1 is shown, 0 hidden; read while drawing only.
    val headerShown = remember { Animatable(1f) }
    val headerScope = androidx.compose.runtime.rememberCoroutineScope()
    val hideConnection = remember(density) {
        val threshold = density.density * 10f
        var run = 0f
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset {
                // While a library sub-page (Artists, Albums, Tracks, Playlists) is open, its own header handles scroll hiding.
                // Ignoring its nested scroll here prevents the root CommonHeader behind it from hiding and then sliding back in alone on return.
                if (libraryPageProgress.floatValue > 0.001f) {
                    run = 0f
                    return androidx.compose.ui.geometry.Offset.Zero
                }
                val dy = available.y
                if (kotlin.math.abs(dy) < 1f || kotlin.math.abs(available.x) > kotlin.math.abs(dy)) return androidx.compose.ui.geometry.Offset.Zero
                // A run in one direction: a change of direction starts it again.
                if ((dy < 0f) != (run < 0f)) run = 0f
                run += dy
                if (run < -threshold && headerShown.targetValue > 0f) {
                    headerScope.launch { headerShown.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 420f)) }
                } else if (run > threshold * 0.4f && headerShown.targetValue < 1f) {
                    headerScope.launch { headerShown.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 420f)) }
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    // Another page, or a page of the library opening or closing: the header is shown again.
    // While a library sub-page is up, snap back to 1f immediately (hidden behind the sub-page) so returning to Library reveals everything together.
    androidx.compose.runtime.LaunchedEffect(motion) {
        androidx.compose.runtime.snapshotFlow { (motion.p + 0.5f).toInt() to (libraryPageProgress.floatValue > 0.001f) }
            .collect { (_, subPageOpen) ->
                if (subPageOpen) {
                    if (headerShown.value < 1f) headerShown.snapTo(1f)
                } else if (headerShown.targetValue < 1f) {
                    headerShown.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 420f))
                }
            }
    }
    // With a page of the library up, the pages hold still: Home is not a swipe away from it.
    androidx.compose.runtime.LaunchedEffect(motion) {
        androidx.compose.runtime.snapshotFlow { libraryPageProgress.floatValue > 0.001f }.collect { motion.locked = it }
    }
    androidx.compose.runtime.DisposableEffect(motion) { onDispose { motion.locked = false } }
    val homeScrollPx = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val libraryScrollPx = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    CompositionLocalProvider(
        LocalLibraryHeaderOffsetPx provides libraryCollapseOffsetPx,
        LocalLibraryPageProgress provides libraryPageProgress,
        LocalHomeScrollPx provides homeScrollPx,
        LocalLibraryScrollPx provides libraryScrollPx,
    ) {
        Box(Modifier.fillMaxSize().nestedScroll(hideConnection)) {
            // The background of both pages (§2), still while they slide over it; in this layer, so the titles over it
            // can be added to it (their vibrancy).
            CompositionLocalProvider(com.ikko.aura.ui.components.LocalEctoPalette provides palette) {
                PagedContainer(
                    state = motion,
                    pages = pages,
                )
            }
            val unitPx = with(density) { com.ikko.aura.ui.components.designUnit().toPx() }
            // One header for Home and Library, outside the pager: it stays put while the pages slide under it.
            val settingsVm: SettingsViewModel = hiltViewModel()
            val profileUri by settingsVm.profileImageUri.collectAsStateWithLifecycle()
            val profileFirstName by settingsVm.profileFirstName.collectAsStateWithLifecycle()
            // The bar's phrase, drawn once when the app opens: it follows the hour, and some times the track last played, or a playful one.
            val barPhraseText = remember(profileFirstName) {
                val cached = com.ikko.aura.ui.components.BarPhrase.text
                if (cached != null && com.ikko.aura.ui.components.BarPhrase.name == profileFirstName) {
                    cached
                } else {
                    com.ikko.aura.ui.components.barPhrase(
                        hour = java.time.LocalTime.now().hour,
                        lastTitle = playerViewModel.uiState.value.currentTrack?.title,
                        random = kotlin.random.Random.Default,
                        firstName = profileFirstName,
                    ).also {
                        com.ikko.aura.ui.components.BarPhrase.text = it
                        com.ikko.aura.ui.components.BarPhrase.name = profileFirstName
                    }
                }
            }
            // At the very top of the page the bar is always there, however the scroll came back.
            androidx.compose.runtime.LaunchedEffect(motion) {
                androidx.compose.runtime.snapshotFlow {
                    val h = homeScrollPx.floatValue
                    val l = libraryScrollPx.floatValue
                    if (h <= 2f && l <= 2f) true
                    else {
                        val p = motion.p.coerceIn(0f, 1f)
                        (h * (1f - p) + l * p) <= 2f
                    }
                }.collect { atTop ->
                    if (atTop && headerShown.targetValue < 1f) {
                        headerShown.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 420f))
                    }
                }
            }
            // It still folds away with the library's scroll, as before: slid up and faded by the same offset the
            // library's header takes, weighted by how much of the Library page is showing (none on Home).
            val fadeSpanPx = (com.ikko.aura.ui.components.PageHeader.SEARCH_TOP +
                com.ikko.aura.ui.components.PageHeader.SEARCH_HEIGHT) * unitPx
            // A page of the library that is up has its own header: this one goes (and stops taking touches) as it opens.
            val headerGone by remember {
                androidx.compose.runtime.derivedStateOf { libraryPageProgress.floatValue * motion.p.coerceIn(0f, 1f) >= 0.5f }
            }
            val profileTripHero = com.ikko.aura.ui.components.LocalHero.current
            val profileAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
            val profileTripKey = com.ikko.aura.navigation.settingsTripKey(AuraDestination.Settings.route)
            val headerSlot = LocalHeaderSlot.current
            val sharedSearchBarJelly = LocalSearchBarJelly.current
            val sharedSearchProgress = LocalSearchProgress.current
            val headerGoneState = rememberUpdatedState(headerGone)
            val barPhraseState = rememberUpdatedState(barPhraseText)
            val profileUriState = rememberUpdatedState(profileUri)
            val openSearchState = rememberUpdatedState(openSearch)
            val headerContent: @Composable () -> Unit = remember(
                profileTripHero, profileAnchor, profileTripKey, sharedSearchBarJelly, sharedSearchProgress,
                navController, motion, libraryCollapseOffsetPx, headerShown, libraryPageProgress,
                unitPx, fadeSpanPx, density,
            ) {
                {
                    com.ikko.aura.ui.components.CommonHeader(
                        enabled = !headerGoneState.value,
                        phrase = barPhraseState.value,
                        profileUri = profileUriState.value,
                        onSearch = { openSearchState.value() },
                        // The picture opens the settings as a row opens its page: a trip from it, what is on Home or the library stepping
                        // back from it, and back from it on the way back.
                        onProfile = {
                            if (profileTripHero.begin(
                                    key = profileTripKey, uri = null, cacheKey = null, cover = profileAnchor, radiusPx = 0f,
                                    title = null, sub = null, drawCover = false,
                                )
                            ) navController.navigate(AuraDestination.Settings.route) { launchSingleTop = true }
                        },
                        profileAnchor = profileAnchor,
                        profileTripKey = profileTripKey,
                        jelly = sharedSearchBarJelly ?: com.ikko.aura.ui.components.rememberWispJelly(),
                        searchProgress = sharedSearchProgress,
                        modifier = Modifier
                            .offset {
                                val libWeight = motion.p.coerceIn(0f, 1f)
                                IntOffset(0, (libraryCollapseOffsetPx.floatValue * libWeight - unitPx * 60f * (1f - headerShown.value)).roundToInt())
                            }
                            .drawWithContent {
                                // Skip drawing CommonHeader (and its wispGlass backdrop pass) completely while scrolled out of sight.
                                if (headerShown.value > 0.005f) drawContent()
                            },
                        // Folded into the header's own layers (the title's is blended into the mesh: a layer above would blank it).
                        groupAlpha = {
                            val libWeight = motion.p.coerceIn(0f, 1f)
                            val dy = libraryCollapseOffsetPx.floatValue * libWeight
                            // A page that opens from a row of the menu is a trip: the header clears and comes back with it, as Home's does, on
                            // the ripple's own clock. The slow fade below is for a page asked for with no trip (nothing else clears the header).
                            val tripOn = libraryOwnTrip(profileTripHero)
                            (1f + dy / fadeSpanPx).coerceIn(0f, 1f) * (if (tripOn) 1f else 1f - libraryPageProgress.floatValue * libWeight) * headerShown.value.coerceIn(0f, 1f)
                        },
                        // With a page pushed on the library, and no trip to clear it, it goes with the menu: 30 dp to the left, and out.
                        shiftX = {
                            if (libraryOwnTrip(profileTripHero)) 0f
                            else -30f * density.density * libraryPageProgress.floatValue * motion.p.coerceIn(0f, 1f)
                        },
                    )
                }
            }
            androidx.compose.runtime.SideEffect {
                if (headerSlot != null && headerSlot.value !== headerContent) {
                    headerSlot.value = headerContent
                }
            }
            androidx.compose.runtime.DisposableEffect(headerSlot) { onDispose { headerSlot?.value = null } }
        }
    }
}

@Composable
private fun IsolatedSlotHost(
    slot: androidx.compose.runtime.MutableState<(@Composable () -> Unit)?>,
    modifier: Modifier,
    backdrop: com.ikko.aura.ui.components.backdrop.Backdrop,
    glassSettle: com.ikko.aura.ui.components.backdrop.GlassSettle,
) {
    slot.value?.let { content ->
        Box(modifier) {
            CompositionLocalProvider(
                LocalAuraBackdrop provides backdrop,
                com.ikko.aura.ui.components.backdrop.LocalGlassSettle provides glassSettle,
            ) { content() }
        }
    }
}

/**
 * The search panel, and the page receding behind it.
 *
 * Modelled on iOS Spotlight: the page blurs, darkens and draws back, and the field arrives over
 * it. The one deliberate difference is the direction — the field comes down from the top edge,
 * because that is the edge the gesture starts from and a panel that arrived from anywhere else
 * would not feel connected to the finger that asked for it.
 *
* It is faded in by alpha rather than by animating a blur radius: a radius that changes rebuilds the
 * whole effect pipeline on every frame, which is the mistake the animated backdrop made before it
 * was measured.
 *
 * [progressProvider] is read in draw and layer blocks only, so dragging repaints and never
 * recomposes the results underneath.
 */
@Composable
private fun SearchOverlay(
    progressProvider: () -> Float,
    pageAlphaProvider: () -> Float,
    placed: Boolean,
    open: Boolean,
    covered: Boolean,
    onDismiss: () -> Unit,
    onOpenPage: () -> Unit,
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    searchBarJelly: com.ikko.aura.ui.components.WispJelly,
) {
    // Kept composed (but unplaced when hidden behind a pushed page/player) so Search preserves its query,
    // results, and scroll position at zero overdraw and zero touch interception until Back returns to it.
    androidx.compose.ui.layout.Layout(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val pa = pageAlphaProvider()
                alpha = pa
                if (pa < 0.999f) {
                    val s = 0.978f + 0.022f * pa
                    scaleX = s
                    scaleY = s
                    translationY = (1f - pa) * 8.dp.toPx()
                }
            }
            .drawWithContent {
                if (pageAlphaProvider() > 0f) drawContent()
            },
        content = {
            Box(Modifier.fillMaxSize()) {
                val searchPalette = com.ikko.aura.ui.components.LocalEctoPalette.current
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = progressProvider() }
                        .background(searchPalette.ground)
                        // Tapping what is left of the page puts it back — the same way the gesture came.
                        .pointerInput(covered) {
                            if (!covered) detectTapGestures { onDismiss() }
                        },
                ) {
                    // The app's own ground under the search, as every page has it (the search's glass reads over it), and not a black plate.
                    com.ikko.aura.ui.components.EctoMesh(searchPalette, drifting = false)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Above the keyboard: the panel is the height that is left, so the prompt is centred in what can be seen
                        // and not under the keys. From the top of the screen: the field is laid out in the design's own units.
                        .imePadding()
                        .graphicsLayer {
                            // The field is the header's own, carried over: it must be there from the first frame, not fade in.
                            alpha = (progressProvider() * 4f).coerceAtMost(1f)
                        },
                ) {
                    // Kept while the search closes: it has its own way out (the board's close is not its open played backwards).
                    SearchPanel(
                        navController = navController,
                        playerViewModel = playerViewModel,
                        onDismiss = onDismiss,
                        onOpenPage = onOpenPage,
                        closing = !open,
                        covered = covered,
                        progressProvider = progressProvider,
                        searchBarJelly = searchBarJelly,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            if (placed) placeables.forEach { it.place(0, 0) }
        }
    }
}

/** How much the page shrinks and slides as it recedes. */
private const val PAGE_RECEDE = 0f

/** The blur of the page behind the search, at full pull. */
private const val SEARCH_BLUR_DP = 0f

/** Rounded at the top only, in appearance — built as a rectangle with equal corners that hangs below the layer. */
private class TopRoundedClip(private val radius: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline = androidx.compose.ui.graphics.Outline.Rounded(
        androidx.compose.ui.geometry.RoundRect(
            left = 0f,
            top = 0f,
            right = size.width,
            bottom = size.height + 2f * radius,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
        ),
    )
}

private const val CAPSULE_HIDDEN = true

/**
 * Whether the trip in progress is the library's own (the menu opening one of its pages, or closing it): the common header then clears
 * and comes back with the menu, as Home's does. An album or a playlist opened from a page of the library is another trip: the page has
 * its own header, and the common one stays hidden under it, as it was, instead of showing through for the length of the trip.
 */
private fun libraryOwnTrip(hero: com.ikko.aura.ui.components.HeroState): Boolean =
    // Only while it opens or closes: at rest (the trip put back under an album that was opened from the page, say) the page is up and has its
    // own header, and the common one stays hidden under it.
    (hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening || hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing) &&
        hero.key?.startsWith("settings:library/") == true

/** What, on MainLayout's level, decides the background's theme besides the track: see [backgroundThemeOf]. */
private data class BackgroundThemeInputs(
    val amoled: Boolean,
    val pageTheme: AlbumTheme?,
    val albumAuroraTheme: AlbumTheme?,
    val albumOrScrimGone: Boolean,
    val pageThemeStale: Boolean,
    val livePageTheme: AlbumTheme?,
)

/** The background's theme: a page's own, an album's aurora, or the track's ([trackTheme]); the app's own colours when nothing played. */
private fun backgroundThemeOf(i: BackgroundThemeInputs, trackTheme: AlbumTheme, hasTrack: Boolean): AlbumTheme {
    val found = if (i.amoled) {
        i.pageTheme ?: i.albumAuroraTheme ?: trackTheme
    } else {
        if (i.albumOrScrimGone && !i.pageThemeStale) {
            i.livePageTheme ?: i.albumAuroraTheme ?: trackTheme
        } else {
            i.livePageTheme ?: trackTheme
        }
    }
    // Nothing played (a fresh start, a profile that was reset) and no page with a cover of its own: the app's own colours, not grey.
    return if (!hasTrack && found === AlbumTheme.Neutral) AlbumTheme.Default else found
}

/** The mesh's palette for a theme (as it was worked out in MainLayout). */
private fun ectoPaletteOfTheme(theme: AlbumTheme): com.ikko.aura.ui.components.EctoPalette {
    val neutral = theme === AlbumTheme.Neutral || theme.hue == null
    val (h, sat) = com.ikko.aura.ui.components.hueAndSaturation(theme.accent)
    val (ground, mesh) = com.ikko.aura.ui.components.meshColoursOf(theme.accent, theme.glows, colourful = !neutral, coverSaturation = theme.coverSaturation)
    return com.ikko.aura.ui.components.ectoPaletteFromCover(if (neutral) null else h, sat).copy(ground = ground, mesh = mesh)
}

/** The background mesh, reading its palette in a scope of its own (see MainLayout's backdrop). */
@Composable
private fun TrackMesh(
    palette: () -> com.ikko.aura.ui.components.EctoPalette,
    drifting: Boolean,
    fadeMs: Int,
    snapshot: com.ikko.aura.ui.components.MeshSnapshot? = null,
    pauseDrift: () -> Boolean = { false },
) {
    if (snapshot != null) {
        com.ikko.aura.ui.components.EctoMesh(palette(), fadeMs = fadeMs, snapshot = snapshot, drifting = drifting, pauseDrift = pauseDrift)
    } else {
        com.ikko.aura.ui.components.EctoMesh(palette(), drifting = drifting, fadeMs = fadeMs, pauseDrift = pauseDrift)
    }
}

/** The cover's wash, reading the track's cover and colours in a scope of its own (see MainLayout's backdrop). */
@Composable
private fun TrackArtBackground(
    backdrop: androidx.compose.runtime.State<BackdropState>,
    forceArtwork: Boolean,
    settledModifier: Modifier,
    modifier: Modifier,
) {
    val b = backdrop.value
    AlbumArtBackground(
        artworkUri = b.artworkUri,
        artworkKey = b.artworkKey,
        fallbackColors = b.meshColors,
        forceArtwork = forceArtwork,
        settledModifier = settledModifier,
        modifier = modifier,
    )
}

/**
 * Isolated observer scope for [HeroState.phase] and [HeroState.openRunning] so hero phase transitions
 * (`Opening -> Settled -> Closing -> Idle`) never recompose [MainLayout]'s root body, and glass surfaces
 * stay settled until the full opening wave finishes.
 */
@Composable
private fun HeroGlassSettleSync(
    hero: com.ikko.aura.ui.components.HeroState,
    pageMotion: PageMotionState,
    pagesGlassSettle: GlassSettle,
    pillGlassSettle: GlassSettle,
    playerSidewaysAnimating: Boolean = false,
) {
    val inHeroTransit = hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening ||
        hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing ||
        hero.openRunning ||
        playerSidewaysAnimating ||
        pageMotion.inTransit
    // Not on the way back from a page: the list grows back in place (96 % to 100 %) and the bar over it with it, and glass held then kept a picture
    // taken a little off, and took it again once the trip was over (~0.8 s after Back), where it showed as a jump.
    val returning = hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing
    val frozen = inHeroTransit && !returning
    LaunchedEffect(frozen) {
        pagesGlassSettle.heroFrozen = frozen
        pillGlassSettle.heroFrozen = frozen
    }
}

/**
 * EXPERIMENT (branch exp/no-page-recede): whether the page under the player recedes (shrinks, moves down, rounds its top) and darkens as the
 * player opens. Off, the page stays exactly as it is under the card, as BitChord's does.
 */
private const val PAGE_RECEDES_UNDER_PLAYER = false

/** How long pages hidden under the player wait for the song to stop changing before they take its colours (a run of « suivant » is ~150 ms a press). */
internal const val HIDDEN_COLOURS_SETTLE_MS = 600L
