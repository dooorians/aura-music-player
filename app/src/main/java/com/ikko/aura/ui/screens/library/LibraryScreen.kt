package com.ikko.aura.ui.screens.library

import com.ikko.aura.ui.screens.home.underHeaderScrim
import com.ikko.aura.ui.components.tabFade
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.heroPageOut
import com.ikko.aura.ui.components.heroSideLine
import com.ikko.aura.ui.components.heroAnchor
import androidx.compose.foundation.layout.fillMaxHeight
import com.ikko.aura.ui.components.TabMotion
import com.ikko.aura.ui.components.tabStagger
import com.ikko.aura.ui.components.tabTextRise
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.toArgb
import com.ikko.aura.ui.theme.LocalSearchOpener
import com.ikko.aura.ui.components.frosted
import com.ikko.aura.ui.components.AuraMenu
import com.ikko.aura.ui.theme.AuraMotion
import androidx.compose.animation.togetherWith
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.MediaContextHost
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.rememberCoroutineScope
import com.ikko.aura.ui.components.AlphabetIndex
import com.ikko.aura.ui.components.indexLetterOf
import com.ikko.aura.ui.components.rememberScrollTarget
import com.ikko.aura.ui.components.LocalIndexStripShift
import com.ikko.aura.ui.components.ScrollTarget
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.data.TrackLayoutMode
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.route
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.collapsingHeight
import com.ikko.aura.ui.components.rememberCollapseOffset
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.SquircleCard
import com.ikko.aura.ui.components.TrackListItem
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.LibraryFilter
import com.ikko.aura.viewmodel.LibrarySort
import com.ikko.aura.viewmodel.LibraryViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.PlaylistsViewModel
import kotlin.math.roundToInt
import com.ikko.aura.ui.theme.CoverText
import com.ikko.aura.ui.theme.LocalCoverColors
import com.ikko.aura.ui.theme.LibraryTypography
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import com.ikko.aura.ui.components.libraryTabIndex
import com.ikko.aura.ui.components.rememberCapsuleScrollConnection
import com.ikko.aura.ui.components.TabCapsuleState
import com.ikko.aura.ui.components.LocalTabCapsule
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.lazy.grid.itemsIndexed
import com.ikko.aura.ui.components.LocalPageMotion
import com.ikko.aura.ui.components.PageMotionSpec
import com.ikko.aura.ui.components.scrollTopBlur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import com.ikko.aura.ui.components.AuraChip
import com.ikko.aura.ui.components.AuraIconButton
import com.ikko.aura.ui.components.AuraIconGroup
import com.ikko.aura.ui.components.AuraGroupIcon
import com.ikko.aura.ui.components.GlassMenu
import com.ikko.aura.ui.components.GlassMenuItem
import com.ikko.aura.ui.components.GlassMenuState
import androidx.compose.animation.core.VisibilityThreshold
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rememberGlassMenuState
import com.ikko.aura.ui.components.ButtonTone
import androidx.compose.foundation.layout.width

private val STRIP_RELATIVE_TOP = 78.dp

private val ITEM_FADE_IN_SPEC = tween<Float>(180)
private val ITEM_FADE_OUT_SPEC = tween<Float>(140)
private val ITEM_PLACEMENT_SPEC = androidx.compose.animation.core.spring(
    dampingRatio = 0.88f,
    stiffness = 460f,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

@Composable
fun LibraryScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    playlistsViewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val genres by libraryViewModel.genres.collectAsStateWithLifecycle()
    val playlists by playlistsViewModel.playlists.collectAsStateWithLifecycle()
    val isLoaded by playlistsViewModel.isLoaded.collectAsStateWithLifecycle()
    val customArtworks by playlistsViewModel.customArtworks.collectAsStateWithLifecycle()
    val tracksById by libraryViewModel.tracksById.collectAsStateWithLifecycle()
    val homeViewModel: com.ikko.aura.viewmodel.HomeWidgetsViewModel = hiltViewModel()
    val profileUri by homeViewModel.profileImageUri.collectAsStateWithLifecycle()
    val statsViewModel: com.ikko.aura.viewmodel.ListeningStatsViewModel = hiltViewModel()
    val statsUi by statsViewModel.uiState.collectAsStateWithLifecycle()

    val density = LocalDensity.current
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    // The header folds away with the status bar's height included: the page runs under the bar (see HomeScreen),
    // so once folded the list goes on up beneath it and melts into it. At rest the list starts where it did.
    val headerHeight = com.ikko.aura.ui.components.designUnit() * 236f
    val headerHeightPx = with(density) { headerHeight.toPx() }
    var headerOffsetPx by rememberCollapseOffset()
    val sharedHeaderOffset = com.ikko.aura.LocalLibraryHeaderOffsetPx.current
    androidx.compose.runtime.SideEffect {
        sharedHeaderOffset?.floatValue = headerOffsetPx
    }

    val scope = rememberCoroutineScope()
    val hero = com.ikko.aura.ui.components.LocalHero.current
    // Where each row of the menu is, for the trip a page starts from it.
    val rowAnchors = remember { HashMap<LibraryFilter, com.ikko.aura.ui.components.HeroAnchor>() }
    // Shared by the sort button and the menu laid over the page: the menu grows out of the button, and the button
    // empties while it does.
    val sortMenu = rememberGlassMenuState()
    val reduceMotion = LocalPageMotion.current?.reduceMotion == true
    val tracksGridState = rememberLazyGridState()
    val albumsGridState = rememberLazyGridState()
    val artistsListState = rememberLazyGridState()
    val playlistsListState = rememberLazyGridState()

    // The 4 sub-menus' header goes (up and out) on a scroll down and comes back on a slight scroll up, and is always there at the very top of the list.
    // Built again after an album (the library is not kept while one is on screen), with its lists where they were left.
    val subMenuHeaderVisible = remember {
        val listsScrolled = androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
            tracksGridState.firstVisibleItemIndex > 0 || albumsGridState.firstVisibleItemIndex > 0 ||
                artistsListState.firstVisibleItemIndex > 0 || playlistsListState.firstVisibleItemIndex > 0
        }
        androidx.compose.animation.core.Animatable(if (listsScrolled) 0f else 1f)
    }
    val subMenuScrollAccumulator = remember { floatArrayOf(0f) }
    val densityFactor = density.density
    val subMenuScrollConnection = remember(densityFactor) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy < -4f) {
                    // Scrolling down (finger moves up, list moves down) -> hide header
                    if (subMenuScrollAccumulator[0] > 0f) subMenuScrollAccumulator[0] = 0f
                    subMenuScrollAccumulator[0] += dy
                    if (subMenuScrollAccumulator[0] < -10f * densityFactor && subMenuHeaderVisible.targetValue > 0f) {
                        scope.launch {
                            subMenuHeaderVisible.animateTo(
                                0f,
                                androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 400f),
                            )
                        }
                    }
                } else if (dy > 2f) {
                    // Scrolling up (finger moves down, scrolling back to top) -> instantly reappear on very slight scroll
                    if (subMenuScrollAccumulator[0] < 0f) subMenuScrollAccumulator[0] = 0f
                    subMenuScrollAccumulator[0] += dy
                    if (subMenuScrollAccumulator[0] > 4f * densityFactor && subMenuHeaderVisible.targetValue < 1f) {
                        scope.launch {
                            subMenuHeaderVisible.animateTo(
                                1f,
                                androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 400f),
                            )
                        }
                    }
                }
                return Offset.Zero
            }
        }
    }

    // The library is a menu; its four pages (Titres, Albums, Artistes, Playlists) grow out of the pastille they open
    // from. `shown` is the page that is up (kept with the screen, so coming back from an album finds it where it was),
    // `clip` how far open it is: 0 at the pastille, 1 as a whole page.
    var shown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val page = shown?.let { name -> LibraryFilter.values().firstOrNull { it.name == name } }
    // What is typed in the page's own search bar: the page's list keeps only what answers it. Kept with the page (back from an album, the
    // search is still there), emptied when a page is opened or closed.
    var pageQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val clip = remember { androidx.compose.animation.core.Animatable(if (page != null) 1f else 0f) }
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var closing by remember { mutableStateOf(false) }
    val containerOrigin = remember { arrayOf(Offset.Zero) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    val deckReady by playlistsViewModel.wispDeckReady.collectAsStateWithLifecycle()
    val openDeck = com.ikko.aura.ui.theme.LocalWispDeckOpener.current
    fun ms(v: Int) = if (reduceMotion) (v * 0.2f).toInt().coerceAtLeast(1) else v

    // Where each row of the menu is, for a page asked for from elsewhere (Home's "Tout voir") to open from its row.
    val rowBounds = remember { HashMap<LibraryFilter, androidx.compose.ui.geometry.Rect>() }
    // Each page is opened from its top: what was scrolled before is forgotten, as it would be for any new screen.
    fun resetScrolls() {
        tracksGridState.requestScrollToItem(0)
        albumsGridState.requestScrollToItem(0)
        artistsListState.requestScrollToItem(0)
        playlistsListState.requestScrollToItem(0)
    }
    fun openPage(filter: LibraryFilter, bounds: androidx.compose.ui.geometry.Rect) {
        if (shown != null) return
        if (filter == LibraryFilter.RECENT || filter == LibraryFilter.GENRES) {
            // A page that is a screen of its own: the same trip from the row, then the route.
            // What it shows is handed to it, as the artist's page hands its releases to the page of all of them.
            com.ikko.aura.ui.screens.settings.LibraryPageData.recent = uiState.recentlyAdded
            com.ikko.aura.ui.screens.settings.LibraryPageData.genres = genres
            val route = AuraDestination.LibraryPagePattern.route(if (filter == LibraryFilter.RECENT) "recent" else "genres")
            val rowAnchor = rowAnchors[filter]
            if (rowAnchor == null || hero.begin(
                    key = libraryTripKey(filter), uri = null, cacheKey = null, cover = rowAnchor, radiusPx = 0f,
                    title = null, sub = null, drawCover = false,
                )
            ) navController.navigate(route) { launchSingleTop = true }
            return
        }
        // The page opens as the settings' pages do: a trip from the touched row. What is on the menu steps back and clears from
        // it, and the page rises in its place. A second tap while it opens is ignored.
        val rowAnchor = rowAnchors[filter]
        if (rowAnchor != null && !hero.begin(
                key = libraryTripKey(filter), uri = null, cacheKey = null, cover = rowAnchor, radiusPx = 0f,
                title = null, sub = null, drawCover = false,
            )
        ) return
        resetScrolls()
        pageQuery = ""
        libraryViewModel.setFilter(filter)
        origin = bounds.translate(-containerOrigin[0])
        headerOffsetPx = 0f
        sharedHeaderOffset?.floatValue = 0f
        closing = false
        shown = filter.name
        scope.launch { subMenuHeaderVisible.snapTo(1f) }
        subMenuScrollAccumulator[0] = 0f
    }
    // The page was closed while another trip (an album's return) was still running: when that trip ends, the library's own is put back at
    // rest under a page that is no longer there. It is let go, or it would be pushed under the next one.
    androidx.compose.runtime.LaunchedEffect(shown, hero.phase, hero.key) {
        if (shown == null && hero.phase == com.ikko.aura.ui.components.HeroPhase.Settled && hero.key?.startsWith("settings:library/") == true) hero.reset()
    }
    androidx.compose.runtime.LaunchedEffect(shown) {
        if (shown != null && clip.value < 1f) {
            if (ms(PUSH_MS) < PUSH_MS) {
                clip.animateTo(1f, tween(ms(PUSH_MS), easing = PushEasing))
            } else {
                clip.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 240f, visibilityThreshold = 0.001f))
            }
        }
    }
    val openRequest by libraryViewModel.openRequest.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(openRequest) {
        val wanted = openRequest ?: return@LaunchedEffect
        libraryViewModel.clearOpenRequest()
        if (shown == null) openPage(wanted, rowBounds[wanted] ?: androidx.compose.ui.geometry.Rect.Zero)
    }
    fun closePage() {
        if (shown == null || closing) return
        closing = true
        // Its trip is closed: the page leaves in a breath, and the menu comes back from the row it left from.
        // Pressed while the return of an element (an album, an artist, a playlist) is still running: that return is cut short and the
        // page's own trip, put back under it, is the one that closes. Without this the page had no return of its own, and went in one frame.
        if (page != null && hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && !hero.fromPlayer &&
            !hero.matchesTarget(libraryTripKey(page))
        ) hero.reset()
        if (page != null && hero.canClose && hero.matchesTarget(libraryTripKey(page))) hero.startClosing()
        // The page leaves as it is (scrolled, its header folded): what is put back to the top is put back once it is gone.
        // Except the common header's fold (shared with the page's), which it has no reason to keep: the header is on its way
        // back as the page goes, and must not wait for the end of it, slid up and faded, to appear.
        sharedHeaderOffset?.floatValue = 0f
        scope.launch {
            if (ms(PUSH_MS) < PUSH_MS) {
                clip.animateTo(0f, tween(ms(PUSH_MS), easing = PushEasing))
            } else {
                clip.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 280f, visibilityThreshold = 0.001f))
            }
            shown = null
            headerOffsetPx = 0f
            sharedHeaderOffset?.floatValue = 0f
            resetScrolls()
            closing = false
            creatingPlaylist = false
            pageQuery = ""
        }
    }
    /**
     * Puts the header where the new scroll position says it should be, after a jump the nested
     * scroll never saw. At the top the header belongs open; anywhere else it belongs out of the
     * way, which is the whole reason the strip and the back-to-top button exist.
     */
    fun settleHeaderAfterJump(atTop: Boolean) {
        val next = if (atTop) 0f else -headerHeightPx
        headerOffsetPx = next
        sharedHeaderOffset?.floatValue = next
    }
    // The player opened over the page owns the back; a page of the library is closed by it otherwise.
    val tabsActive = com.ikko.aura.LocalTabsActive.current
    com.ikko.aura.PageBackHandler(enabled = shown != null && tabsActive, sideways = false) {
        closePage()
    }
    // The common header (search, profile) gives way to the page's own while it is up.
    val pageProgress = com.ikko.aura.LocalLibraryPageProgress.current
    // How far a page of the library is up is known from the very first composition, not a moment after it: the page is built anew when it
    // comes back from an album (the library is not kept while the album is on screen), and for the frames before an effect had said so, the
    // common header ("Bibliothèque") showed over the page's own.
    androidx.compose.runtime.SideEffect { pageProgress?.floatValue = clip.value }
    androidx.compose.runtime.LaunchedEffect(clip) {
        androidx.compose.runtime.snapshotFlow { clip.value }.collect { pageProgress?.floatValue = it }
    }
    // Left while a page is up (an album opened from it is on top): the header stays hidden for the length of the album, as the page is
    // still the one it comes back to. Only a page that was closed gives the header back.
    val pageUp = androidx.compose.runtime.rememberUpdatedState(shown != null)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (!pageUp.value) pageProgress?.floatValue = 0f } }

    // Pre-warm the top 9 visible Artist portraits & Album covers while resting on the Library root menu
    // so tapping "Artistes" or "Albums" hits AlbumArtCache synchronously on Frame 0 (zero JPEG decodes or fade-ins mid-open).
    val prewarmContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val prewarmUnit = com.ikko.aura.ui.components.designUnit()
    val prewarmDensity = LocalDensity.current
    androidx.compose.runtime.LaunchedEffect(page, uiState.artists, uiState.albums, uiState.artistLayoutMode, uiState.albumLayoutMode) {
        if (page != null) return@LaunchedEffect
        kotlinx.coroutines.delay(700L)
        val artistArtDp = when (uiState.artistLayoutMode) {
            com.ikko.aura.data.ArtistLayoutMode.LIST -> prewarmUnit * 112f
            com.ikko.aura.data.ArtistLayoutMode.GRID_2 -> prewarmUnit * 487f
            com.ikko.aura.data.ArtistLayoutMode.GRID_3 -> prewarmUnit * 316f
        }
        val albumArtDp = when (uiState.albumLayoutMode) {
            AlbumLayoutMode.LIST -> prewarmUnit * 116f
            AlbumLayoutMode.GRID_2 -> prewarmUnit * 487f
            AlbumLayoutMode.GRID_3 -> prewarmUnit * 316f
        }
        val artistPx = with(prewarmDensity) { artistArtDp.toPx().toInt().coerceAtLeast(1) }
        val albumPx = with(prewarmDensity) { albumArtDp.toPx().toInt().coerceAtLeast(1) }
        val images = dagger.hilt.EntryPoints.get(prewarmContext, com.ikko.aura.data.ArtistImagesEntryPoint::class.java).artistImages()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            for (artist in uiState.artists.take(9)) {
                while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 400L) {
                    kotlinx.coroutines.delay(80L)
                }
                val photo = images.peek(artist.name)?.let(android.net.Uri::parse) ?: continue
                if (com.ikko.aura.ui.components.AlbumArtCache.peek(photo.toString(), artistPx) == null) {
                    com.ikko.aura.ui.components.AlbumArtCache.load(prewarmContext, photo, artistPx, photo.toString(), shrink = true)
                }
            }
            for (album in uiState.albums.take(9)) {
                while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 400L) {
                    kotlinx.coroutines.delay(80L)
                }
                val uri = album.artworkUri ?: continue
                val key = album.id.toString()
                if (com.ikko.aura.ui.components.AlbumArtCache.peek(key, albumPx) == null) {
                    com.ikko.aura.ui.components.AlbumArtCache.load(prewarmContext, uri, albumPx, key, shrink = true)
                }
            }
        }
    }

    val counts = remember(uiState.tracks.size, uiState.albums.size, uiState.artists.size, playlists.size, uiState.recentlyAdded.size, genres.size) {
        listOf(
            LibraryFilter.TRACKS to uiState.tracks.size,
            LibraryFilter.ALBUMS to uiState.albums.size,
            LibraryFilter.ARTISTS to uiState.artists.size,
            LibraryFilter.PLAYLISTS to playlists.size,
            // Two pages that are screens of their own (the albums added last, the genres of the files): they open by their route.
            LibraryFilter.RECENT to uiState.recentlyAdded.size,
            LibraryFilter.GENRES to genres.size,
        )
    }
    MediaContextHost(
        navController = navController,
        playerViewModel = playerViewModel,
        onLibraryChanged = libraryViewModel::rescan,
    ) { context ->
    val stripTopPx = with(density) { (statusBarTop + STRIP_RELATIVE_TOP).toPx() }
    val listTopBasePx = headerHeightPx
    val downloadedIds by libraryViewModel.downloadedIds.collectAsStateWithLifecycle()
    val albumDevice by libraryViewModel.albumDeviceState.collectAsStateWithLifecycle()
    val offDevice = remember(downloadedIds, albumDevice) { OffDevice(downloadedIds, albumDevice.off, albumDevice.whole) }
    androidx.compose.runtime.CompositionLocalProvider(
        // The strip holds still on the screen while the header above the list folds.
        LocalIndexStripShift provides { stripTopPx - (listTopBasePx + headerOffsetPx) },
        LocalOffDevice provides offDevice,
    ) {
    Box(Modifier.fillMaxSize()) {
    GradientScreenScaffold(
        applyStatusBarInset = false,
    ) {
        val rootScrollState = androidx.compose.foundation.rememberScrollState()
        val sharedLibScroll = com.ikko.aura.LocalLibraryScrollPx.current
        val tracksScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        val albumsScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        val artistsScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        val playlistsScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        androidx.compose.runtime.LaunchedEffect(page, rootScrollState, tracksGridState, albumsGridState, artistsListState, playlistsListState) {
            androidx.compose.runtime.snapshotFlow {
                if (page == null) {
                    rootScrollState.value.toFloat()
                } else {
                    when (page) {
                        LibraryFilter.TRACKS -> tracksScrolled.of(tracksGridState)
                        LibraryFilter.ALBUMS -> albumsScrolled.of(albumsGridState)
                        LibraryFilter.ARTISTS -> artistsScrolled.of(artistsListState)
                        LibraryFilter.PLAYLISTS -> playlistsScrolled.of(playlistsListState)
                        // Screens of their own (see openPage): never the page that is up here.
                        LibraryFilter.RECENT, LibraryFilter.GENRES -> 0f
                    }
                }
            }.collect { px ->
                sharedLibScroll?.floatValue = px
                if (px <= 2f && subMenuHeaderVisible.targetValue < 1f) {
                    scope.launch {
                        subMenuHeaderVisible.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 400f))
                    }
                }
            }
        }
        val scanning = uiState.isScanning && uiState.tracks.isEmpty()
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { containerOrigin[0] = it.positionInRoot() },
        ) {
            // Back from an album to the page that is over it, the menu (out of sight) is built once that trip is over, and not with it.
            val menuReturned by com.ikko.aura.ui.components.rememberBuiltAfterReturn(afterMs = 200)
            val menuBuilt = remember { booleanArrayOf(false) }
            if (menuReturned || page == null || closing) menuBuilt[0] = true
            // The menu stays composed under the page (taken out it would have to be rebuilt as the page leaves, one frame
            // late). Material's shared axis: it goes 30 dp to the left as the page comes in, and fades back - not all the way:
            // it stays in sight under the page.
            run {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // Only while the page's own trip opens or closes it: any other trip (an album's return, say) leaves the slide to
                            // the page's clock, so a page closed in the middle of it still goes out as a page does, not in one frame.
                            if (libraryTripRunning(hero)) return@graphicsLayer
                            val c = clip.value
                            // Settled under its page the menu is covered by the page's own ground (opaque): it is not drawn at all (below), and
                            // so not drawn through a layer at a fraction of its opacity, which cost two full-screen passes at every frame.
                            alpha = if (c >= 0.999f) 1f else 1f - (1f - AXIS_MENU_REST) * c
                        }
                        .drawWithContent {
                            if (!(page != null && clip.value >= 0.999f && !libraryTripRunning(hero))) drawContent()
                        },
                ) {
                    if (!menuBuilt[0]) Unit
                    else if (scanning) {
                        ScanningState()
                    } else {
                        val favoriteAlbums by libraryViewModel.favoriteAlbums.collectAsStateWithLifecycle()
                        val favoritePlaylistIds by playlistsViewModel.favoritePlaylistIds.collectAsStateWithLifecycle()
                        val favoritePlaylists = remember(playlists, favoritePlaylistIds) {
                            playlists.filter { !it.isFavorites && it.id in favoritePlaylistIds }
                        }
                        if (LIBRARY_STYLE == LibraryStyle.FOLDERS) {
                            val favorites = remember(playlists) { playlists.firstOrNull { it.isFavorites } }
                            val menuAnchors = remember(rowBounds, rowAnchors) { LibraryMenuAnchors(rowBounds, rowAnchors) }
                            val latestOpenPage by androidx.compose.runtime.rememberUpdatedState(::openPage)
                            val stableOpenPage: (LibraryFilter, androidx.compose.ui.geometry.Rect) -> Unit = remember {
                                { filter, bounds -> latestOpenPage(filter, bounds) }
                            }
                            val latestOpenStats by androidx.compose.runtime.rememberUpdatedState {
                                navController.navigate(AuraDestination.LibraryPagePattern.route("stats")) { launchSingleTop = true }
                            }
                            val stableOpenStats: () -> Unit = remember { { latestOpenStats() } }
                            val latestAlbumLongPress by androidx.compose.runtime.rememberUpdatedState { album: Album ->
                                context.show(LibraryContextTarget.AlbumTarget(album, albumTracksInOrder(uiState.tracks, album.id)))
                            }
                            val stableAlbumLongPress: (Album) -> Unit = remember { { album -> latestAlbumLongPress(album) } }
                            LibraryFoldersRoot(
                                counts = counts,
                                favorites = favorites,
                                statsWeek = statsUi.week,
                                playlists = playlists,
                                customArtworks = customArtworks,
                                tracksById = tracksById,
                                tracks = uiState.tracks,
                                artists = uiState.artists,
                                albums = uiState.recentlyAdded,
                                favoriteAlbums = favoriteAlbums,
                                favoritePlaylists = favoritePlaylists,
                                genres = genres,
                                onOpen = stableOpenPage,
                                onOpenStats = stableOpenStats,
                                menuAnchors = menuAnchors,
                                scrollState = rootScrollState,
                                navController = navController,
                                onAlbumLongPress = stableAlbumLongPress,
                            )
                        } else if (LIBRARY_STYLE == LibraryStyle.TILES) {
                            val favorites = playlists.firstOrNull { it.isFavorites }
                            LibraryTilesRoot(
                                counts = counts,
                                favorites = favorites,
                                playlists = playlists,
                                customArtworks = customArtworks,
                                tracksById = tracksById,
                                artists = uiState.artists,
                                albums = uiState.recentlyAdded,
                                onOpen = ::openPage,
                                // The Favoris page: the favourite albums and the favourite songs, there before the first heart too.
                                onOpenFavorites = { navController.navigate(AuraDestination.LibraryPagePattern.route("favorites")) { launchSingleTop = true } },
                                rowBounds = rowBounds,
                                rowAnchors = rowAnchors,
                                scrollState = rootScrollState,
                            )
                        } else {
                            LibraryRoot(
                                counts = counts,
                                favoriteAlbums = favoriteAlbums,
                                favoritePlaylists = favoritePlaylists,
                                customArtworks = customArtworks,
                                tracksById = tracksById,
                                navController = navController,
                                onAlbumLongPress = { album ->
                                    context.show(LibraryContextTarget.AlbumTarget(album, albumTracksInOrder(uiState.tracks, album.id)))
                                },
                                onOpen = ::openPage,
                                rowBounds = rowBounds,
                                rowAnchors = rowAnchors,
                                scrollState = rootScrollState,
                            )
                        }
                    }
                }
            }

            if (page != null) {
                // A page of the library opens and closes by the trip of the row it came from (the page rises, the menu clears): it never
                // slides. Where no trip runs (a page asked for from elsewhere with no row to leave) it only fades. [clip] is how far in
                // it is, 0 gone, 1 in place.
                val pageGround = com.ikko.aura.ui.components.rememberHeroGround()
                val settledOnPage by remember {
                    androidx.compose.runtime.derivedStateOf { clip.value >= 0.999f && !libraryTripRunning(hero) }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // With a trip the page does not slide: its ground comes in and leaves with it, its parts rise.
                            if (libraryTripRunning(hero)) return@graphicsLayer
                            alpha = clip.value
                        },
                ) {
                    // Only draw a page-local ground while transitioning over the Library menu underneath.
                    // Once settled, LibraryFoldersRoot is not drawn and MainLayout's root EctoMesh sits directly
                    // behind pillBackdrop — omitting this duplicate EctoMesh stops it from invalidating
                    // pillBackdrop and re-blurring GlassPlayerPill/CommonHeader 30 times a second!
                    if (!settledOnPage) {
                        Box(Modifier.fillMaxSize().graphicsLayer { if (libraryTripRunning(hero)) alpha = pageGround.value }) {
                            com.ikko.aura.ui.components.EctoMesh(com.ikko.aura.ui.components.LocalEctoPalette.current, drifting = false)
                        }
                    }
                    androidx.compose.runtime.CompositionLocalProvider(LocalLibraryPageKey provides libraryTripKey(page)) {
                    Box(Modifier.fillMaxSize().heroPageOut()) {
                    LibraryPageArrival {
                        // Only the page that is up is filtered, and only while something is typed: otherwise its list is handed as it is.
                        val q = pageQuery
                        val shownTracks = remember(uiState.tracks, q, page) {
                            if (page != LibraryFilter.TRACKS || q.isBlank()) uiState.tracks
                            else uiState.tracks.filter { matchesLibraryQuery(q, it.title, it.artist) }
                        }
                        val shownAlbums = remember(uiState.albums, q, page) {
                            if (page != LibraryFilter.ALBUMS || q.isBlank()) uiState.albums
                            else uiState.albums.filter { matchesLibraryQuery(q, it.title, it.artist) }
                        }
                        val shownArtists = remember(uiState.artists, q, page) {
                            if (page != LibraryFilter.ARTISTS || q.isBlank()) uiState.artists
                            else uiState.artists.filter { matchesLibraryQuery(q, it.name) }
                        }
                        val shownPlaylists = remember(playlists, q, page) {
                            if (page != LibraryFilter.PLAYLISTS || q.isBlank()) playlists
                            else playlists.filter { matchesLibraryQuery(q, it.name) }
                        }
                        val pageCount = when (page) {
                            LibraryFilter.PLAYLISTS -> shownPlaylists.size
                            LibraryFilter.ALBUMS -> shownAlbums.size
                            LibraryFilter.ARTISTS -> shownArtists.size
                            LibraryFilter.TRACKS -> shownTracks.size
                            LibraryFilter.RECENT, LibraryFilter.GENRES -> 0
                        }
                        // A new search starts the list from its top (a new sort, below, leaves it where it is).
                        val lastSearched = remember { arrayOf(q) }
                        if (q != lastSearched[0]) {
                            lastSearched[0] = q
                            androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
                                when (page) {
                                    LibraryFilter.TRACKS -> tracksGridState.requestScrollToItem(0)
                                    LibraryFilter.ALBUMS -> albumsGridState.requestScrollToItem(0)
                                    LibraryFilter.ARTISTS -> artistsListState.requestScrollToItem(0)
                                    LibraryFilter.PLAYLISTS -> playlistsListState.requestScrollToItem(0)
                                    LibraryFilter.RECENT, LibraryFilter.GENRES -> Unit
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(subMenuScrollConnection),
                        ) {
                            com.ikko.aura.ui.components.EndTabEntryWhenScrolled {
                                when (page) {
                                    LibraryFilter.TRACKS -> tracksGridState.isScrollInProgress
                                    LibraryFilter.ALBUMS -> albumsGridState.isScrollInProgress
                                    LibraryFilter.ARTISTS -> artistsListState.isScrollInProgress
                                    LibraryFilter.PLAYLISTS -> playlistsListState.isScrollInProgress
                                    LibraryFilter.RECENT, LibraryFilter.GENRES -> false
                                }
                            }
                            // The queue is the list as it is shown: a song touched in a search plays from the search's songs.
                            val currentTracksState = androidx.compose.runtime.rememberUpdatedState(shownTracks)
                            val onTrackClick: (Int) -> Unit = remember(playerViewModel) {
                                { index -> playerViewModel.playQueue(currentTracksState.value, index) }
                            }
                            val onTrackLongPress: (Track) -> Unit = remember(context) { { context.show(it) } }
                            val nowPlayingState = remember(playerViewModel) {
                                playerViewModel.uiState.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
                            }.collectAsStateWithLifecycle(
                                initialValue = playerViewModel.uiState.value.let { it.currentTrack?.id to it.isPlaying },
                            )
                            val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }
                            when (page) {
                                LibraryFilter.TRACKS -> TrackList(
                                    tracks = shownTracks,
                                    sort = uiState.sort,
                                    layoutMode = uiState.trackLayoutMode,
                                    gridState = tracksGridState,
                                    nowPlayingProvider = nowPlayingProvider,
                                    onTrackClick = onTrackClick,
                                    onTrackLongPress = onTrackLongPress,
                                    onJumped = ::settleHeaderAfterJump,
                                    filtering = q.isNotEmpty(),
                                )
                                LibraryFilter.ALBUMS -> AlbumGrid(
                                    albums = shownAlbums,
                                    sort = uiState.sort,
                                    layoutMode = uiState.albumLayoutMode,
                                    gridState = albumsGridState,
                                    navController = navController,
                                    onAlbumLongPress = { album ->
                                        context.show(
                                            LibraryContextTarget.AlbumTarget(
                                                album = album,
                                                tracks = albumTracksInOrder(uiState.tracks, album.id),
                                            ),
                                        )
                                    },
                                    onJumped = ::settleHeaderAfterJump,
                                    filtering = q.isNotEmpty(),
                                )
                                LibraryFilter.ARTISTS -> ArtistList(
                                    artists = shownArtists,
                                    sort = uiState.sort,
                                    layoutMode = uiState.artistLayoutMode,
                                    listState = artistsListState,
                                    navController = navController,
                                    onJumped = ::settleHeaderAfterJump,
                                    filtering = q.isNotEmpty(),
                                )
                                LibraryFilter.PLAYLISTS -> PlaylistsList(
                                    playlists = shownPlaylists,
                                    sort = uiState.sort,
                                    layoutMode = uiState.playlistLayoutMode,
                                    customArtworks = customArtworks,
                                    tracksById = tracksById,
                                    listState = playlistsListState,
                                    creating = false,
                                    onCreate = { name -> playlistsViewModel.createPlaylist(name); creatingPlaylist = false },
                                    onCancelCreate = { creatingPlaylist = false },
                                    onOpen = { id -> navController.navigate(AuraDestination.PlaylistPattern.route(id.toString())) },
                                    isLoaded = isLoaded,
                                )
                                LibraryFilter.RECENT, LibraryFilter.GENRES -> Unit
                            }
                            if (q.isNotBlank() && pageCount == 0) {
                                val u = com.ikko.aura.ui.components.designUnit()
                                androidx.compose.material3.Text(
                                    "Aucun résultat",
                                    color = com.ikko.aura.ui.theme.rememberListInk().title.copy(alpha = 0.6f),
                                    style = androidx.compose.ui.text.TextStyle(
                                        fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                        fontSize = com.ikko.aura.ui.components.designSp(40f),
                                    ),
                                    modifier = Modifier.padding(start = u * 40f, top = u * 260f),
                                )
                            }
                        }

                        // The search bar goes up with the list's scroll and leaves, as the first line of the page does (the buttons do not move).
                        val pageScroll = com.ikko.aura.LocalLibraryScrollPx.current
                        LibraryPageHeader(
                            filter = page,
                            count = pageCount,
                            sort = uiState.sort,
                            sortMenu = sortMenu,
                            onBack = ::closePage,
                            query = pageQuery,
                            onQueryChange = { pageQuery = it },
                            onShuffle = {
                                scope.launch {
                                    val queue = libraryViewModel.smartShuffle()
                                    if (queue.isNotEmpty()) playerViewModel.playQueue(queue, 0, shuffle = true, alreadyShuffled = true)
                                }
                            },
                            onCreate = { creatingPlaylist = true },
                            onAi = if (deckReady) openDeck else null,
                            visibleProgress = { subMenuHeaderVisible.value },
                            listScrolled = {
                                when (page) {
                                    LibraryFilter.TRACKS -> tracksGridState.firstVisibleItemIndex > 0 || tracksGridState.firstVisibleItemScrollOffset > 0
                                    LibraryFilter.ALBUMS -> albumsGridState.firstVisibleItemIndex > 0 || albumsGridState.firstVisibleItemScrollOffset > 0
                                    LibraryFilter.ARTISTS -> artistsListState.firstVisibleItemIndex > 0 || artistsListState.firstVisibleItemScrollOffset > 0
                                    LibraryFilter.PLAYLISTS -> playlistsListState.firstVisibleItemIndex > 0 || playlistsListState.firstVisibleItemScrollOffset > 0
                                    LibraryFilter.RECENT, LibraryFilter.GENRES -> false
                                }
                            },
                            onScrollToTop = {
                                scope.launch {
                                    // Fast-path return to top: when deep in a long list, jumping first to ~3 rows below
                                    // the top skips composing/decoding hundreds of intermediate items while the IME slides up,
                                    // then smoothly glides the final 3 rows into item 0 at 96 Hz.
                                    suspend fun smoothToTop(state: androidx.compose.foundation.lazy.grid.LazyGridState, cols: Int) {
                                        val jumpIdx = cols * 3
                                        if (state.firstVisibleItemIndex > jumpIdx) {
                                            state.scrollToItem(jumpIdx)
                                        }
                                        state.animateScrollToItem(0)
                                    }
                                    when (page) {
                                        LibraryFilter.TRACKS -> smoothToTop(tracksGridState, if (uiState.trackLayoutMode == TrackLayoutMode.LIST) 1 else 2)
                                        LibraryFilter.ALBUMS -> smoothToTop(
                                            albumsGridState,
                                            when (uiState.albumLayoutMode) {
                                                AlbumLayoutMode.LIST -> 1
                                                AlbumLayoutMode.GRID_2 -> 2
                                                AlbumLayoutMode.GRID_3 -> 3
                                            },
                                        )
                                        LibraryFilter.ARTISTS -> smoothToTop(
                                            artistsListState,
                                            when (uiState.artistLayoutMode) {
                                                com.ikko.aura.data.ArtistLayoutMode.LIST -> 1
                                                com.ikko.aura.data.ArtistLayoutMode.GRID_2 -> 2
                                                com.ikko.aura.data.ArtistLayoutMode.GRID_3 -> 3
                                            },
                                        )
                                        LibraryFilter.PLAYLISTS -> smoothToTop(
                                            playlistsListState,
                                            when (uiState.playlistLayoutMode) {
                                                AlbumLayoutMode.LIST -> 1
                                                AlbumLayoutMode.GRID_2 -> 2
                                                AlbumLayoutMode.GRID_3 -> 3
                                            },
                                        )
                                        LibraryFilter.RECENT, LibraryFilter.GENRES -> Unit
                                    }
                                    settleHeaderAfterJump(true)
                                    subMenuHeaderVisible.snapTo(1f)
                                }
                            },
                            pageAlpha = { if (libraryTripRunning(hero)) 1f else clip.value },
                        )
                    }
                    }
                    }
                }
            }
        }
    }
    if (creatingPlaylist) {
        com.ikko.aura.ui.components.CreatePlaylistDialog(
            onDismiss = { creatingPlaylist = false },
            onCreate = { name, artworkUri ->
                playlistsViewModel.createPlaylist(name, artworkUri)
                creatingPlaylist = false
            },
        )
    }
    // Over the whole page and outside the header's clip: the glass has to be able to leave the header's bounds.
    // The design's sort menu: a check button above it, three rows, the chosen one on a lit bed in the accent.
    // A new sort leaves each list where it stood: the same place on the page, its contents in the new order. Asked for in the composition that
    // brings the new order, before it is laid out: the lists are keyed, and left to themselves they followed the row that was at their top to
    // wherever the new order put it (a jump into the middle of the albums), and an effect a frame later sent them all back to the top.
    val lastSortedBy = remember { arrayOf(uiState.sort) }
    if (uiState.sort != lastSortedBy[0]) {
        lastSortedBy[0] = uiState.sort
        androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
            tracksGridState.requestScrollToItem(tracksGridState.firstVisibleItemIndex, tracksGridState.firstVisibleItemScrollOffset)
            albumsGridState.requestScrollToItem(albumsGridState.firstVisibleItemIndex, albumsGridState.firstVisibleItemScrollOffset)
            artistsListState.requestScrollToItem(artistsListState.firstVisibleItemIndex, artistsListState.firstVisibleItemScrollOffset)
            playlistsListState.requestScrollToItem(playlistsListState.firstVisibleItemIndex, playlistsListState.firstVisibleItemScrollOffset)
        }
    }
    fun pickSort(target: LibrarySort) {
        libraryViewModel.setSort(target)
        sortMenu.close()
    }
    var menuSubPage by remember { mutableStateOf(0) } // 0 = root, 1 = sort, 2 = filter
    androidx.compose.runtime.LaunchedEffect(sortMenu.isOpen) { if (!sortMenu.isOpen) menuSubPage = 0 }
    val currentSortState = androidx.compose.runtime.rememberUpdatedState(uiState.sort)
    val currentPageState = androidx.compose.runtime.rememberUpdatedState(page)
    val currentOriginState = androidx.compose.runtime.rememberUpdatedState(uiState.originFilter)
    val currentAlbumLayoutState = androidx.compose.runtime.rememberUpdatedState(uiState.albumLayoutMode)
    val currentTrackLayoutState = androidx.compose.runtime.rememberUpdatedState(uiState.trackLayoutMode)
    val currentArtistLayoutState = androidx.compose.runtime.rememberUpdatedState(uiState.artistLayoutMode)
    val currentPlaylistLayoutState = androidx.compose.runtime.rememberUpdatedState(uiState.playlistLayoutMode)

    com.ikko.aura.ui.components.DesignMenu(
        state = sortMenu,
        shade = 0.16f,
        closeIcon = CupertinoIcons.Check,
    ) {
        val currentSort = currentSortState.value
        val currentPage = currentPageState.value
        val currentOrigin = currentOriginState.value
        val hasArtistSort = currentPage == LibraryFilter.TRACKS || currentPage == LibraryFilter.ALBUMS
        val hasOriginFilter = currentPage == LibraryFilter.TRACKS || currentPage == LibraryFilter.ALBUMS || currentPage == LibraryFilter.ARTISTS

        val sortLabel = when {
            currentSort == LibrarySort.DATE_ADDED -> "Ajoutés récemment"
            hasArtistSort && currentSort == LibrarySort.ARTIST -> "Artiste"
            else -> "Nom"
        }
        val originLabel = when (currentOrigin) {
            com.ikko.aura.viewmodel.LibraryOriginFilter.ALL -> null
            com.ikko.aura.viewmodel.LibraryOriginFilter.ON_DEVICE -> "Sur l'appareil"
            com.ikko.aura.viewmodel.LibraryOriginFilter.ONLINE -> "En ligne"
        }

        when (menuSubPage) {
            1 -> {
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = "Trier par",
                    iconName = "chevron_left",
                    keepOpen = true,
                    onClick = { menuSubPage = 0 },
                )
                com.ikko.aura.ui.components.DesignMenuDivider()
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = "Nom",
                    onClick = { pickSort(LibrarySort.NAME) },
                    selected = if (hasArtistSort) currentSort == LibrarySort.NAME else currentSort != LibrarySort.DATE_ADDED,
                )
                if (hasArtistSort) {
                    com.ikko.aura.ui.components.DesignMenuRow(
                        label = "Artiste",
                        onClick = { pickSort(LibrarySort.ARTIST) },
                        selected = currentSort == LibrarySort.ARTIST,
                    )
                }
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = "Ajoutés récemment",
                    onClick = { pickSort(LibrarySort.DATE_ADDED) },
                    selected = currentSort == LibrarySort.DATE_ADDED,
                )
            }
            2 -> {
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = "Filtrer par",
                    iconName = "chevron_left",
                    keepOpen = true,
                    onClick = { menuSubPage = 0 },
                )
                com.ikko.aura.ui.components.DesignMenuDivider()
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = "Tous",
                    onClick = { libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.ALL); sortMenu.close() },
                    selected = currentOrigin == com.ikko.aura.viewmodel.LibraryOriginFilter.ALL,
                )
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = "Sur l'appareil",
                    onClick = { libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.ON_DEVICE); sortMenu.close() },
                    selected = currentOrigin == com.ikko.aura.viewmodel.LibraryOriginFilter.ON_DEVICE,
                )
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = "En ligne",
                    onClick = { libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.ONLINE); sortMenu.close() },
                    selected = currentOrigin == com.ikko.aura.viewmodel.LibraryOriginFilter.ONLINE,
                )
            }
            else -> {
                // Visual layout strip at the top (Liste / Grille 2×2 / Grille 3×3 or Liste / 2 colonnes).
                when (currentPage) {
                    LibraryFilter.ALBUMS -> {
                        val mode = currentAlbumLayoutState.value
                        com.ikko.aura.ui.components.DesignMenuTiles(
                            listOf(
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "album_list",
                                    label = "Liste",
                                    icon = "list",
                                    selected = mode == AlbumLayoutMode.LIST,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setAlbumLayoutMode(AlbumLayoutMode.LIST) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "album_grid2",
                                    label = "Grille 2×2",
                                    icon = "grid",
                                    selected = mode == AlbumLayoutMode.GRID_2,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setAlbumLayoutMode(AlbumLayoutMode.GRID_2) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "album_grid3",
                                    label = "Grille 3×3",
                                    icon = "grid3",
                                    selected = mode == AlbumLayoutMode.GRID_3,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setAlbumLayoutMode(AlbumLayoutMode.GRID_3) },
                                ),
                            ),
                        )
                        com.ikko.aura.ui.components.DesignMenuDivider()
                    }
                    LibraryFilter.TRACKS -> {
                        val mode = currentTrackLayoutState.value
                        com.ikko.aura.ui.components.DesignMenuTiles(
                            listOf(
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "track_list",
                                    label = "Liste",
                                    icon = "list",
                                    selected = mode == TrackLayoutMode.LIST,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setTrackLayoutMode(TrackLayoutMode.LIST) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "track_grid2",
                                    label = "2 colonnes",
                                    icon = "columns2",
                                    selected = mode == TrackLayoutMode.GRID_2,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setTrackLayoutMode(TrackLayoutMode.GRID_2) },
                                ),
                            ),
                        )
                        com.ikko.aura.ui.components.DesignMenuDivider()
                    }
                    LibraryFilter.ARTISTS -> {
                        val mode = currentArtistLayoutState.value
                        com.ikko.aura.ui.components.DesignMenuTiles(
                            listOf(
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "artist_list",
                                    label = "Liste",
                                    icon = "list",
                                    selected = mode == com.ikko.aura.data.ArtistLayoutMode.LIST,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setArtistLayoutMode(com.ikko.aura.data.ArtistLayoutMode.LIST) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "artist_grid2",
                                    label = "Grille 2×2",
                                    icon = "grid",
                                    selected = mode == com.ikko.aura.data.ArtistLayoutMode.GRID_2,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setArtistLayoutMode(com.ikko.aura.data.ArtistLayoutMode.GRID_2) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "artist_grid3",
                                    label = "Grille 3×3",
                                    icon = "grid3",
                                    selected = mode == com.ikko.aura.data.ArtistLayoutMode.GRID_3,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setArtistLayoutMode(com.ikko.aura.data.ArtistLayoutMode.GRID_3) },
                                ),
                            ),
                        )
                        com.ikko.aura.ui.components.DesignMenuDivider()
                    }
                    LibraryFilter.PLAYLISTS -> {
                        val mode = currentPlaylistLayoutState.value
                        com.ikko.aura.ui.components.DesignMenuTiles(
                            listOf(
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "playlist_list",
                                    label = "Liste",
                                    icon = "list",
                                    selected = mode == AlbumLayoutMode.LIST,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setPlaylistLayoutMode(AlbumLayoutMode.LIST) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "playlist_grid2",
                                    label = "Grille 2×2",
                                    icon = "grid",
                                    selected = mode == AlbumLayoutMode.GRID_2,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setPlaylistLayoutMode(AlbumLayoutMode.GRID_2) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "playlist_grid3",
                                    label = "Grille 3×3",
                                    icon = "grid3",
                                    selected = mode == AlbumLayoutMode.GRID_3,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setPlaylistLayoutMode(AlbumLayoutMode.GRID_3) },
                                ),
                            ),
                        )
                        com.ikko.aura.ui.components.DesignMenuDivider()
                    }
                    else -> Unit
                }

                com.ikko.aura.ui.components.DesignMenuRow(
                    label = "Trier par",
                    subtitle = sortLabel,
                    iconName = "sort",
                    chevron = true,
                    keepOpen = true,
                    onClick = { menuSubPage = 1 },
                )

                if (hasOriginFilter) {
                    com.ikko.aura.ui.components.DesignMenuRow(
                        label = "Filtrer par",
                        subtitle = originLabel,
                        iconName = "filter",
                        chevron = true,
                        keepOpen = true,
                        onClick = { menuSubPage = 2 },
                    )
                    if (currentOrigin != com.ikko.aura.viewmodel.LibraryOriginFilter.ALL) {
                        com.ikko.aura.ui.components.DesignMenuDivider()
                        com.ikko.aura.ui.components.DesignMenuRow(
                            label = "Réinitialiser les filtres",
                            iconName = "sliders",
                            onClick = {
                                libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.ALL)
                                sortMenu.close()
                            },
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

private fun countLabel(count: Int, noun: String): String {
    val number = java.text.NumberFormat.getIntegerInstance(java.util.Locale.FRANCE).format(count)
    return "$number $noun" + if (count > 1) "s" else ""
}

@Composable
private fun TrackList(
    tracks: List<Track>,
    sort: LibrarySort,
    layoutMode: TrackLayoutMode,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    nowPlayingProvider: () -> Pair<String?, Boolean>,
    onTrackClick: (Int) -> Unit,
    onTrackLongPress: (Track) -> Unit,
    onJumped: (Boolean) -> Unit,
    filtering: Boolean = false,
) {
    val u = com.ikko.aura.ui.components.designUnit()
    // The setting of the Réglages: a list (one column of rows) or two columns of them.
    val columns = if (layoutMode == TrackLayoutMode.LIST) 1 else 2
    val activePageKey = LocalLibraryPageKey.current
    IndexedList(
        target = rememberScrollTarget(gridState),
        indexKeys = remember(tracks, sort) { tracks.indexKeysFor(sort) { it.title to it.artist } },
        onJumped = onJumped,
    ) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
            contentPadding = PaddingValues(
                start = u * 40f,
                end = u * 40f,
                top = u * 236f,
                bottom = listBottomPadding() + 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(u * 40f),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            gridItemsIndexed(tracks, key = { _, track -> track.id }, contentType = { _, _ -> "track" }) { index, track ->
                Box(
                    Modifier
                        .then(
                            if (filtering) Modifier else Modifier.animateItem(
                                fadeInSpec = ITEM_FADE_IN_SPEC,
                                fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                placementSpec = ITEM_PLACEMENT_SPEC,
                            ),
                        )
                        .heroRipple(pageKey = activePageKey)
                        .heroRise(index, rows = true),
                ) {
                val isCurrentTrack by remember(track.id) { androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == track.id } }
                val isPlayingAudio by remember(track.id) {
                    androidx.compose.runtime.derivedStateOf {
                        val np = nowPlayingProvider()
                        np.first == track.id && np.second
                    }
                }
                LibraryTrackRow(
                    track = track,
                    playing = isCurrentTrack,
                    isPlayingAudio = isPlayingAudio,
                    compact = columns > 1,
                    onClick = remember(onTrackClick, index) { { onTrackClick(index) } },
                    onLongClick = remember(onTrackLongPress, track) { { onTrackLongPress(track) } },
                )
                }
            }
        }
    }
}

/**
 * Which of the library's songs and albums are not on the device: added to it (with the plus) but not downloaded. The lists mark them with the
 * download arrow, so a title that is only a stream is not taken for a file.
 */
internal class OffDevice(private val downloaded: Set<String>, private val offAlbums: Set<Long>, private val wholeAlbums: Set<Long>) {
    fun track(track: Track) = track.id.contains(':') && track.id !in downloaded
    fun trackDownloaded(track: Track) = track.id.contains(':') && track.id in downloaded
    fun album(album: Album) = album.id in offAlbums
    fun albumDownloaded(album: Album) = album.id in wholeAlbums
}

internal val LocalOffDevice = androidx.compose.runtime.compositionLocalOf { OffDevice(emptySet(), emptySet(), emptySet()) }

/** The small download arrow beside a song or an album that is not on the device. */
@Composable
internal fun NotDownloadedMark(modifier: Modifier = Modifier) {
    val u = com.ikko.aura.ui.components.designUnit()
    Icon(
        com.ikko.aura.ui.theme.CupertinoIcons.ArrowDownCircle, contentDescription = "Pas téléchargé",
        tint = LibMuted, modifier = modifier.size(u * 40f),
    )
}

/** The small check beside a song or an album that is downloaded (a file of the device). */
@Composable
internal fun DownloadedMark(modifier: Modifier = Modifier) {
    val u = com.ikko.aura.ui.components.designUnit()
    Icon(
        com.ikko.aura.ui.theme.CupertinoIcons.Check, contentDescription = "Téléchargé",
        tint = LibMuted, modifier = modifier.size(u * 40f),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryTrackRow(
    track: Track, playing: Boolean, isPlayingAudio: Boolean, compact: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit,
) {
    // Worked out once per song, not on each composition of its row.
    val length = remember(track.durationMs) {
        val m = track.durationMs / 1000
        if (track.durationMs > 0) "${m / 60}:${(m % 60).toString().padStart(2, '0')}" else null
    }
    val coverKey = remember(track.albumId) { track.albumId.toString() }
    // The guests under the title ("Angèle feat. Dua Lipa"), from the song's tags, its title, and its page once read.
    val credits = com.ikko.aura.ui.components.rememberCredits(track)
    val title = remember(track.title) { com.ikko.aura.reco.TrackCredits.cleanTitle(track.title) }
    val line = remember(track.title, track.artist, credits) { com.ikko.aura.reco.TrackCredits.libraryLine(track.title, track.artist, credits) }
    LibraryListRow(
        coverUri = track.artworkUri, coverKey = coverKey, coverDescription = track.album,
        title = title, subtitle = line,
        trailingText = length,
        playing = playing, isPlayingAudio = isPlayingAudio, accent = Color.Unspecified, compact = compact,
        onClick = onClick, onLongClick = onLongClick,
        offDevice = LocalOffDevice.current.track(track),
        downloaded = LocalOffDevice.current.trackDownloaded(track),
    )
}

/**
 * A row of the lists (songs, albums): a rounded cover, the title in bold and the line under it paler, a figure on the right
 * (a song's length, an album's count) and three dots that open the menu; a hairline under it starts where the words do
 * and runs to the margin. A song that is playing has its cover veiled with the live 5-band audio waveform in the accent.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryListRow(
    coverUri: android.net.Uri?, coverKey: String, coverDescription: String?,
    title: String, subtitle: String, trailingText: String?,
    playing: Boolean, accent: Color, compact: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit,
    /** Explicit playing state for the cover waveform; when null, follows live audio sink activity. */
    isPlayingAudio: Boolean? = null,
    /** Shown with the download arrow: the song or album is added to the library but is not on the device. */
    offDevice: Boolean = false,
    /** Shown with the check: the song or album is downloaded. */
    downloaded: Boolean = false,
    /** A chevron in place of the menu's three dots: the row opens a page and has no menu. */
    chevron: Boolean = false,
) {
    val u = com.ikko.aura.ui.components.designUnit()
    // Every album cover has Apple Music's small corners, the same everywhere (the Home's four cards and the mini player aside).
    val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    val face = com.ikko.aura.ui.theme.AuraFontFamily
    val hairlineStart = u * (116f + 28f)
    val hairlineHeight = u * 1.5f
    Box(
        Modifier
            .fillMaxWidth()
            .height(u * 138f)
            .drawBehind {
                val startX = hairlineStart.toPx()
                val h = hairlineHeight.toPx()
                drawRect(
                    color = Color.White.copy(alpha = 0.16f),
                    topLeft = Offset(startX, size.height - h),
                    size = androidx.compose.ui.geometry.Size((size.width - startX).coerceAtLeast(0f), h),
                )
            },
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .pressScale(
                    pressedScale = 0.965f,
                    highlightAlpha = com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA,
                    highlightRadius = com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS,
                    highlightOutset = if (compact) 6.dp else 8.dp,
                    highlightInsetY = 2.dp,
                )
                .combinedClickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 28f),
        ) {
            Box(Modifier.size(u * 116f).then(if (playing) Modifier.clip(coverShape) else Modifier)) {
                com.ikko.aura.ui.components.AlbumArt(
                    uri = coverUri, contentDescription = coverDescription, shape = coverShape,
                    modifier = Modifier.fillMaxSize(), targetSizeDp = u * 116f, cacheKey = coverKey,
                )
                if (playing) {
                    PlayingLevelVeil(accent = accent, isPlaying = isPlayingAudio, compact = compact)
                }
            }
            Column(Modifier.weight(1f)) {
                // On a page lit by a cover (the artist's ranking) the type takes that page's pastel; elsewhere it keeps the library's own ink.
                LibraryRowTitle(title = title, playing = playing, accent = accent, face = face)
                Text(
                    subtitle, color = com.ikko.aura.ui.theme.vibrantSubtitle(LibMuted), fontFamily = face, fontWeight = FontWeight.Medium,
                    fontSize = com.ikko.aura.ui.components.designSp(32f), lineHeight = com.ikko.aura.ui.components.designSp(40f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (offDevice) NotDownloadedMark() else if (downloaded) DownloadedMark()
            if (!compact) {
                if (trailingText != null) {
                    Text(
                        trailingText, color = com.ikko.aura.ui.theme.vibrantMeta(LibMuted), fontFamily = face, fontWeight = FontWeight.Medium,
                        fontSize = com.ikko.aura.ui.components.designSp(34f), maxLines = 1,
                        style = TABULAR_STYLE,
                    )
                }
                if (chevron) Box(Modifier.size(u * 76f), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Icon(
                        com.ikko.aura.ui.theme.CupertinoIcons.ChevronRight, contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(u * 40f),
                    )
                } else
                // The menu: three dots in a 76 touch area (a long press does the same).
                Box(
                    Modifier
                        .size(u * 76f)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = onLongClick,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.foundation.Canvas(Modifier.size(width = u * 44f, height = u * 10f)) {
                        val r = size.height / 2f
                        repeat(3) { i -> drawCircle(Color.White.copy(alpha = 0.7f), r, Offset(r + i * (size.width - 2 * r) / 2f, r)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayingLevelVeil(accent: Color, isPlaying: Boolean?, compact: Boolean) {
    val barColor = if (accent != Color.Unspecified) accent else com.ikko.aura.ui.components.rememberPlayerAccent()
    com.ikko.aura.ui.components.PlayingCoverVeil(
        color = barColor,
        isPlaying = isPlaying,
        width = if (compact) 22.dp else 26.dp,
        height = if (compact) 17.dp else 20.dp,
        barWidth = if (compact) 2.4.dp else 2.8.dp,
    )
}

@Composable
private fun LibraryRowTitle(title: String, playing: Boolean, accent: Color, face: androidx.compose.ui.text.font.FontFamily) {
    val color = if (playing) {
        if (accent != Color.Unspecified) accent else com.ikko.aura.ui.components.rememberPlayerAccent()
    } else {
        com.ikko.aura.ui.theme.vibrantTitle(LibInk)
    }
    Text(
        title, color = color, fontFamily = face, fontWeight = FontWeight.Bold,
        fontSize = com.ikko.aura.ui.components.designSp(40f), lineHeight = com.ikko.aura.ui.components.designSp(48f),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun AlbumGrid(
    albums: List<Album>,
    sort: LibrarySort,
    layoutMode: AlbumLayoutMode,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    navController: NavHostController,
    onAlbumLongPress: (Album) -> Unit,
    onJumped: (Boolean) -> Unit,
    filtering: Boolean = false,
) {
    // The setting of the Réglages: two or three columns of covers, or a list of rows.
    val isList = layoutMode == AlbumLayoutMode.LIST
    val columns = when (layoutMode) {
        AlbumLayoutMode.GRID_2 -> 2
        AlbumLayoutMode.GRID_3 -> 3
        AlbumLayoutMode.LIST -> 1
    }
    val u = com.ikko.aura.ui.components.designUnit()
    val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    val titleFontSize = com.ikko.aura.ui.components.designSp(34f)
    val titleLineHeight = com.ikko.aura.ui.components.designSp(42f)
    val artistFontSize = com.ikko.aura.ui.components.designSp(30f)
    val artistLineHeight = com.ikko.aura.ui.components.designSp(38f)
    // The inks follow the background (the cover of the track playing): read here, and a change of them makes the styles anew.
    val libInk = LibInk
    val libMuted = LibMuted
    val titleStyle = remember(titleFontSize, titleLineHeight, libInk) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = libInk,
            fontSize = titleFontSize,
            lineHeight = titleLineHeight,
            fontWeight = FontWeight.ExtraBold,
        )
    }
    val artistStyle = remember(artistFontSize, artistLineHeight, libMuted) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = libMuted,
            fontSize = artistFontSize,
            lineHeight = artistLineHeight,
            fontWeight = FontWeight.SemiBold,
        )
    }
    // Exact 1:1 native screen pixel size for the cell width: ~2.6x faster decode & GPU upload than 260dp/180dp with identical sharpness.
    val targetArtDp = if (columns == 2) u * 487f else u * 316f
    val pageKey = LocalLibraryPageKey.current
    IndexedList(
        target = rememberScrollTarget(gridState),
        onJumped = onJumped,
        indexKeys = remember(albums, sort) {
            albums.indexKeysFor(sort) { it.title to it.artist }
        },
    ) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = u * 40f,
                end = u * 40f,
                top = u * 236f,
                bottom = listBottomPadding() + 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(u * 26f),
            verticalArrangement = Arrangement.spacedBy(u * 32f),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            itemsIndexed(albums, key = { _, album -> album.id }, contentType = { _, _ -> if (isList) "album_row" else "album_cell" }) { albumIndex, album ->
                Box(
                    Modifier
                        .then(
                            if (filtering) Modifier else Modifier.animateItem(
                                fadeInSpec = ITEM_FADE_IN_SPEC,
                                fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                placementSpec = ITEM_PLACEMENT_SPEC,
                            ),
                        )
                        .heroRise(albumIndex, rows = true),
                ) {
                    AlbumGridCell(
                        album = album,
                        isList = isList,
                        columns = columns,
                        navController = navController,
                        onAlbumLongPress = onAlbumLongPress,
                        pageKey = pageKey,
                        hoistedTitleStyle = titleStyle,
                        hoistedArtistStyle = artistStyle,
                        hoistedTargetArtDp = targetArtDp,
                        hoistedLibInk = libInk,
                        hoistedLibMuted = libMuted,
                    )
                }
            }
        }
    }
}

/** One album of the album grid, as the library draws it: a row in the list layout, a cover with its title and artist in the grids. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AlbumGridCell(
    album: Album,
    isList: Boolean,
    columns: Int,
    navController: NavHostController,
    onAlbumLongPress: (Album) -> Unit,
    /** The hero page this grid lives in, when it is not a list of the library's own: its cells then stay while the trip that came to it rests. */
    pageKey: String? = null,
    hoistedTitleStyle: androidx.compose.ui.text.TextStyle? = null,
    hoistedArtistStyle: androidx.compose.ui.text.TextStyle? = null,
    hoistedTargetArtDp: Dp? = null,
    hoistedLibInk: Color = Color.Unspecified,
    hoistedLibMuted: Color = Color.Unspecified,
) {
    val u = com.ikko.aura.ui.components.designUnit()
    val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    val libInk = if (hoistedLibInk != Color.Unspecified) hoistedLibInk else LibInk
    val libMuted = if (hoistedLibMuted != Color.Unspecified) hoistedLibMuted else LibMuted
    val titleStyle = hoistedTitleStyle ?: run {
        val titleFontSize = com.ikko.aura.ui.components.designSp(34f)
        val titleLineHeight = com.ikko.aura.ui.components.designSp(42f)
        remember(titleFontSize, titleLineHeight, libInk) {
            androidx.compose.ui.text.TextStyle(
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                color = libInk,
                fontSize = titleFontSize,
                lineHeight = titleLineHeight,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
    val artistStyle = hoistedArtistStyle ?: run {
        val artistFontSize = com.ikko.aura.ui.components.designSp(30f)
        val artistLineHeight = com.ikko.aura.ui.components.designSp(38f)
        remember(artistFontSize, artistLineHeight, libMuted) {
            androidx.compose.ui.text.TextStyle(
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                color = libMuted,
                fontSize = artistFontSize,
                lineHeight = artistLineHeight,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    val targetArtDp = hoistedTargetArtDp ?: if (columns == 2) u * 487f else u * 316f
                if (isList) {
                    // The list's rows open by a trip like the grid's tiles: the row steps back with the others and comes back by the standard.
                    val hero = com.ikko.aura.ui.components.LocalHero.current
                    val heroKey = "album:${album.id}"
                    val rowAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val rowDensity = androidx.compose.ui.platform.LocalDensity.current
                    AlbumListItem(
                        album = album,
                        onClick = {
                            if (hero.begin(
                                    key = heroKey, uri = album.artworkUri, cacheKey = album.id.toString(), cover = rowAnchor,
                                    radiusPx = with(rowDensity) { 8.dp.toPx() }, title = null, sub = null,
                                    sizeDp = 116.dp, anyOfKind = album.remoteId != null,
                                )
                            ) navController.navigate(album.route())
                        },
                        onLongClick = { onAlbumLongPress(album) },
                        modifier = Modifier.heroRipple(heroKey, pageKey = pageKey).heroAnchor(heroKey, rowAnchor),
                    )
                } else {
                    // The "F" grid: square covers with 32 px corners and a hairline rim, then the title and the artist, in design px.
                    val hero = com.ikko.aura.ui.components.LocalHero.current
                    val heroKey = "album:${album.id}"
                    val coverAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val subAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val tileDensity = androidx.compose.ui.platform.LocalDensity.current
                    Column(
                        modifier = Modifier.pressScale().heroRipple(heroKey, pageKey = pageKey),
                        verticalArrangement = Arrangement.spacedBy(u * 12f),
                    ) { // 316 px cover, 12 px under it
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .heroAnchor(heroKey, coverAnchor)
                                .combinedClickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        if (hero.begin(
                                            key = heroKey,
                                            uri = album.artworkUri,
                                            cacheKey = album.id.toString(),
                                            cover = coverAnchor,
                                            radiusPx = with(tileDensity) { 8.dp.toPx() },
                                            title = titleAnchor to com.ikko.aura.ui.components.HeroText(album.title, androidx.compose.ui.geometry.Rect.Zero, titleStyle, libInk),
                                            sub = subAnchor to com.ikko.aura.ui.components.HeroText(album.artist, androidx.compose.ui.geometry.Rect.Zero, artistStyle, libMuted),
                                            sizeDp = targetArtDp,
                                            anyOfKind = album.remoteId != null,
                                        )) navController.navigate(album.route())
                                    },
                                    onLongClick = { onAlbumLongPress(album) },
                                ),
                        ) {
                            AlbumArt(
                                uri = album.artworkUri,
                                contentDescription = album.title,
                                shape = coverShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = targetArtDp,
                                cacheKey = album.id.toString(),
                            )
                            val deviceMark = LocalOffDevice.current.let { if (it.album(album)) 1 else if (it.albumDownloaded(album)) 2 else 0 }
                            if (deviceMark != 0) {
                                // On the cover's corner, on a veil so it reads on any picture.
                                Box(
                                    Modifier.align(Alignment.BottomEnd).padding(u * 14f).size(u * 64f).clip(CircleShape).background(Color(0x99000000)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (deviceMark == 1) com.ikko.aura.ui.theme.CupertinoIcons.ArrowDownCircle else com.ikko.aura.ui.theme.CupertinoIcons.Check,
                                        if (deviceMark == 1) "Pas téléchargé" else "Téléchargé", tint = Color.White, modifier = Modifier.size(u * 40f),
                                    )
                                }
                            }
                        }
                        Column {
                            Text(
                                text = album.title,
                                style = titleStyle,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                            )
                            Text(
                                text = album.artist,
                                style = artistStyle,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.heroAnchor(heroKey, subAnchor, com.ikko.aura.ui.components.HeroState.ROLE_SUB),
                            )
                        }
                    }
                }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumListItem(
    album: Album,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        LibraryListRow(
            coverUri = album.artworkUri, coverKey = album.id.toString(), coverDescription = album.title,
            title = album.title, subtitle = album.artist,
            trailingText = if (album.trackCount > 0) "${album.trackCount} titre${if (album.trackCount > 1) "s" else ""}" else null,
            playing = false, accent = Color.Unspecified, compact = false,
            onClick = onClick, onLongClick = onLongClick,
            offDevice = LocalOffDevice.current.album(album),
            downloaded = LocalOffDevice.current.albumDownloaded(album),
        )
    }
}

@Composable
private fun ArtistList(
    artists: List<Artist>,
    sort: LibrarySort,
    layoutMode: com.ikko.aura.data.ArtistLayoutMode,
    listState: androidx.compose.foundation.lazy.grid.LazyGridState,
    navController: NavHostController,
    onJumped: (Boolean) -> Unit,
    filtering: Boolean = false,
) {
    val u = com.ikko.aura.ui.components.designUnit()
    val columns = when (layoutMode) {
        com.ikko.aura.data.ArtistLayoutMode.LIST -> 1
        com.ikko.aura.data.ArtistLayoutMode.GRID_2 -> 2
        com.ikko.aura.data.ArtistLayoutMode.GRID_3 -> 3
    }
    val isList = columns == 1
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Exact 1:1 native screen pixel size for the circular portrait: ~2.6x faster decode & GPU upload than 260dp/180dp.
    val targetArtDp = when (columns) {
        1 -> u * 112f
        2 -> u * 487f
        else -> u * 316f
    }
    val photoSizePx = with(density) { targetArtDp.toPx().toInt().coerceAtLeast(1) }
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val pageKey = LocalLibraryPageKey.current
    val libInk = LibInk
    val libMuted = LibMuted
    val titleFontSize = com.ikko.aura.ui.components.designSp(if (isList) 36f else 34f)
    val titleLineHeight = com.ikko.aura.ui.components.designSp(if (isList) 44f else 42f)
    val subFontSize = com.ikko.aura.ui.components.designSp(30f)
    val subLineHeight = com.ikko.aura.ui.components.designSp(38f)
    val nameStyle = remember(titleFontSize, titleLineHeight, libInk) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = libInk,
            fontWeight = FontWeight.ExtraBold,
            fontSize = titleFontSize,
            lineHeight = titleLineHeight,
        )
    }
    val subStyle = remember(subFontSize, subLineHeight, libMuted) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = libMuted,
            fontWeight = FontWeight.SemiBold,
            fontSize = subFontSize,
            lineHeight = subLineHeight,
        )
    }
    val monogramStyle = remember(isList, columns) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = Color(0xFFC4C4CD),
            fontWeight = FontWeight.ExtraBold,
            fontSize = if (isList) 18.sp else if (columns == 2) 42.sp else 30.sp,
        )
    }
    // Warm artist photos & themes strictly AFTER the page open animation has settled (420 ms)
    // and pause whenever the user is scrolling so neither page open nor 96 Hz flings compete for CPU/IO.
    val photoContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    androidx.compose.runtime.LaunchedEffect(artists, photoSizePx) {
        kotlinx.coroutines.delay(420L)
        val images = dagger.hilt.EntryPoints.get(photoContext, com.ikko.aura.data.ArtistImagesEntryPoint::class.java).artistImages()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            for (artist in artists) {
                if (listState.isScrollInProgress) {
                    androidx.compose.runtime.snapshotFlow { !listState.isScrollInProgress }.first { it }
                }
                val photo = images.peek(artist.name)?.let(android.net.Uri::parse) ?: continue
                if (com.ikko.aura.ui.components.AlbumArtCache.peek(photo.toString(), photoSizePx) == null) {
                    com.ikko.aura.ui.components.AlbumArtCache.load(photoContext, photo, photoSizePx, photo.toString(), shrink = true)
                    kotlinx.coroutines.delay(16L)
                }
            }
            for (artist in artists) {
                if (listState.isScrollInProgress) {
                    androidx.compose.runtime.snapshotFlow { !listState.isScrollInProgress }.first { it }
                }
                val photo = images.peek(artist.name)?.let(android.net.Uri::parse) ?: continue
                com.ikko.aura.ui.components.ArtistThemes.of(photoContext, photo)
                kotlinx.coroutines.delay(60L)
            }
        }
    }
    IndexedList(
        target = rememberScrollTarget(listState),
        indexKeys = remember(artists, sort) {
            if (sort == LibrarySort.DATE_ADDED) null else artists.map { it.name }
        },
        onJumped = onJumped,
    ) {
        LazyVerticalGrid(
            state = listState,
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = u * 40f,
                end = u * 40f,
                top = u * 236f,
                bottom = listBottomPadding() + 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(if (isList) 0.dp else u * 26f),
            verticalArrangement = Arrangement.spacedBy(if (isList) 0.dp else u * 32f),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            gridItemsIndexed(
                artists,
                key = { _, a -> a.id },
                contentType = { _, _ -> if (isList) "artist_row" else "artist_cell" },
            ) { index, artist ->
                val heroKey = "artist:${artist.id}"
                val coverAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                val subtitle = remember(artist.trackCount, artist.albumCount) {
                    buildString {
                        if (artist.trackCount > 0) {
                            append(artist.trackCount)
                            append(if (artist.trackCount > 1) " titres" else " titre")
                        }
                        if (artist.albumCount > 0) {
                            if (isNotEmpty()) append(" · ")
                            append(artist.albumCount)
                            append(if (artist.albumCount > 1) " albums" else " album")
                        }
                    }
                }
                val openArtist: () -> Unit = {
                    val radiusPx = with(density) { (targetArtDp / 2f).toPx() }
                    if (hero.begin(
                            key = heroKey,
                            uri = null,
                            cacheKey = null,
                            cover = coverAnchor,
                            radiusPx = radiusPx,
                            title = titleAnchor to com.ikko.aura.ui.components.HeroText(artist.name, androidx.compose.ui.geometry.Rect.Zero, nameStyle, libInk),
                            sub = null,
                            drawCover = false,
                            anyOfKind = artist.id < 0,
                        )
                    ) {
                        navController.navigate(
                            if (artist.id < 0) AuraDestination.YtmArtistPattern.route(artist.name, local = true)
                            else AuraDestination.ArtistPattern.route(artist.id.toString()),
                        )
                    }
                }
                if (isList) {
                    Row(
                        modifier = Modifier
                            .then(
                                if (filtering) Modifier else Modifier.animateItem(
                                    fadeInSpec = ITEM_FADE_IN_SPEC,
                                    fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                    placementSpec = ITEM_PLACEMENT_SPEC,
                                ),
                            )
                            .heroRise(index, rows = true)
                            .height(u * 132f)
                            .heroRipple(heroKey, pageKey = pageKey)
                            .pressScale(
                                pressedScale = 0.965f,
                                highlightAlpha = com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA,
                                highlightRadius = com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS,
                                highlightOutset = 8.dp,
                                highlightInsetY = 2.dp,
                            )
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = openArtist,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(u * 24f),
                    ) {
                        ArtistAvatarCircle(
                            artistName = artist.name,
                            targetArtDp = targetArtDp,
                            photoSizePx = photoSizePx,
                            monogramStyle = monogramStyle,
                            modifier = Modifier.size(u * 112f).heroAnchor(heroKey, coverAnchor),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                artist.name,
                                style = nameStyle,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                            )
                            if (subtitle.isNotEmpty()) {
                                Text(
                                    subtitle,
                                    style = subStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.heroSideLine(heroKey),
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .then(
                                if (filtering) Modifier else Modifier.animateItem(
                                    fadeInSpec = ITEM_FADE_IN_SPEC,
                                    fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                    placementSpec = ITEM_PLACEMENT_SPEC,
                                ),
                            )
                            .heroRise(index, rows = true)
                            .pressScale()
                            .heroRipple(heroKey, pageKey = pageKey)
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = openArtist,
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(u * 12f),
                    ) {
                        ArtistAvatarCircle(
                            artistName = artist.name,
                            targetArtDp = targetArtDp,
                            photoSizePx = photoSizePx,
                            monogramStyle = monogramStyle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .heroAnchor(heroKey, coverAnchor),
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = artist.name,
                                style = nameStyle,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                            )
                            if (subtitle.isNotEmpty()) {
                                Text(
                                    text = subtitle,
                                    style = subStyle,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.heroSideLine(heroKey),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistAvatarCircle(
    artistName: String,
    targetArtDp: Dp,
    photoSizePx: Int,
    monogramStyle: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
) {
    val photo = com.ikko.aura.data.rememberArtistImage(artistName)
    val photoReady = remember(photo, photoSizePx) {
        photo != null && com.ikko.aura.ui.components.AlbumArtCache.peek(photo.toString(), photoSizePx) != null
    }
    Box(
        modifier = modifier
            .then(if (!photoReady) Modifier.clip(CircleShape).background(Color(0xFF1F1F27)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (!photoReady) {
            Text(
                artistName.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                style = monogramStyle,
            )
        }
        photo?.let { uri ->
            com.ikko.aura.ui.components.AlbumArt(
                uri = uri,
                contentDescription = artistName,
                shape = CircleShape,
                modifier = Modifier.fillMaxSize(),
                targetSizeDp = targetArtDp,
                cacheKey = uri.toString(),
            )
        }
    }
}

@Composable
internal fun PlaylistsList(
    playlists: List<PlaylistSummary>,
    sort: LibrarySort = LibrarySort.DATE_ADDED,
    layoutMode: AlbumLayoutMode = AlbumLayoutMode.GRID_3,
    customArtworks: Map<Long, String> = emptyMap(),
    tracksById: Map<String, com.ikko.aura.data.model.Track> = emptyMap(),
    listState: androidx.compose.foundation.lazy.grid.LazyGridState,
    creating: Boolean,
    onCreate: (String) -> Unit,
    onCancelCreate: () -> Unit,
    onOpen: (Long) -> Unit,
    pageKey: String? = null,
    isLoaded: Boolean = true,
) {
    val u = com.ikko.aura.ui.components.designUnit()
    val isList = layoutMode == AlbumLayoutMode.LIST
    val columns = when (layoutMode) {
        AlbumLayoutMode.LIST -> 1
        AlbumLayoutMode.GRID_2 -> 2
        AlbumLayoutMode.GRID_3 -> 3
    }
    var newName by remember { mutableStateOf("") }
    val sortedPlaylists = remember(playlists, sort) {
        val (favs, others) = playlists.partition { it.isFavorites }
        val orderedOthers = when (sort) {
            LibrarySort.NAME, LibrarySort.ARTIST -> others.sortedBy { com.ikko.aura.viewmodel.sortKey(it.name) }
            LibrarySort.DATE_ADDED -> others.sortedWith(
                compareByDescending<PlaylistSummary> { it.createdAtMs }.thenBy { com.ikko.aura.viewmodel.sortKey(it.name) },
            )
        }
        favs + orderedOthers
    }
    val activePageKey = pageKey ?: LocalLibraryPageKey.current
    val titleFontSize = com.ikko.aura.ui.components.designSp(if (isList) 40f else 34f)
    val titleLineHeight = com.ikko.aura.ui.components.designSp(if (isList) 48f else 42f)
    val titleStyle = remember(titleFontSize, titleLineHeight, isList) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            fontWeight = if (isList) FontWeight.Bold else FontWeight.ExtraBold,
            fontSize = titleFontSize,
            lineHeight = titleLineHeight,
        )
    }
    val subFontSize = com.ikko.aura.ui.components.designSp(if (isList) 32f else 30f)
    val subLineHeight = com.ikko.aura.ui.components.designSp(if (isList) 40f else 38f)
    val subStyle = remember(subFontSize, subLineHeight, isList) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            fontWeight = if (isList) FontWeight.Medium else FontWeight.SemiBold,
            fontSize = subFontSize,
            lineHeight = subLineHeight,
        )
    }

    // One item per playlist (1-col list, 2×2 or 3×3 grid), keyed by id so sort and layout changes animate smoothly.
    LazyVerticalGrid(
        state = listState,
        columns = GridCells.Fixed(columns),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = u * 40f, end = u * 40f, top = u * 236f, bottom = listBottomPadding() + 12.dp),
        horizontalArrangement = Arrangement.spacedBy(u * 26f),
        verticalArrangement = Arrangement.spacedBy(if (isList) 0.dp else u * 32f),
        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
    ) {
        if (creating) item(key = "create_playlist", contentType = "create_playlist", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            val accent = com.ikko.aura.ui.components.rememberPlayerAccent()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Nom de la playlist") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AuraColors.TextPrimary,
                        unfocusedTextColor = AuraColors.TextPrimary,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = AuraColors.GlassBorder,
                    ),
                )
                IconButton(onClick = {
                    onCreate(newName)
                    newName = ""
                }) { Icon(CupertinoIcons.Add, contentDescription = "Créer", tint = accent) }
                IconButton(onClick = { newName = ""; onCancelCreate() }) {
                    Icon(CupertinoIcons.Close, contentDescription = "Annuler", tint = LibMuted)
                }
            }
        }

        if (isLoaded && playlists.isEmpty() && !creating) {
            item(key = "no_playlists", contentType = "empty", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Text(
                    text = "Aucune playlist pour le moment",
                    style = MaterialTheme.typography.bodyLarge,
                    color = AuraColors.TextSecondary,
                )
            }
        }

        gridItemsIndexed(sortedPlaylists, key = { _, p -> p.id }, contentType = { _, _ -> if (isList) "playlist_row" else "playlist_cell" }) { index, playlist ->
                    val hero = com.ikko.aura.ui.components.LocalHero.current
                    val heroKey = "playlist:${playlist.id}"
                    val coverAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val subAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val tileDensity = androidx.compose.ui.platform.LocalDensity.current
                    val libInk = LibInk
                    val libMuted = LibMuted
                    val countText = "${playlist.trackCount} titre${if (playlist.trackCount > 1) "s" else ""}"
                    val openPlaylist = {
                        if (hero.begin(
                            key = heroKey,
                            uri = null,
                            cacheKey = null,
                            cover = coverAnchor,
                            radiusPx = with(tileDensity) { 8.dp.toPx() },
                            title = titleAnchor to com.ikko.aura.ui.components.HeroText(playlist.name, androidx.compose.ui.geometry.Rect.Zero, titleStyle, libInk),
                            sub = subAnchor to com.ikko.aura.ui.components.HeroText(countText, androidx.compose.ui.geometry.Rect.Zero, subStyle, libMuted),
                            drawCover = false,
                        )) onOpen(playlist.id)
                    }

                    if (isList) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(u * 138f)
                                .animateItem(
                                    fadeInSpec = ITEM_FADE_IN_SPEC,
                                    fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                    placementSpec = ITEM_PLACEMENT_SPEC,
                                )
                                .heroRise(index, rows = true)
                                .heroRipple(heroKey, pageKey = activePageKey),
                        ) {
                            Row(
                                Modifier
                                    .fillMaxSize()
                                    .pressScale(
                                        pressedScale = 0.965f,
                                        highlightAlpha = com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA,
                                        highlightRadius = com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS,
                                        highlightOutset = 8.dp,
                                        highlightInsetY = 2.dp,
                                    )
                                    .clickable(
                                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                        indication = null,
                                        onClick = openPlaylist,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(u * 28f),
                            ) {
                                Box(
                                    Modifier
                                        .size(u * 116f)
                                        .heroAnchor(heroKey, coverAnchor)
                                        .clip(com.ikko.aura.ui.theme.AuraShapes.AlbumCover),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    com.ikko.aura.ui.components.PlaylistSquareCover(
                                        playlist = playlist,
                                        tracksById = tracksById,
                                        customArtworkUri = customArtworks[playlist.id],
                                        playing = !listState.isScrollInProgress,
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        playlist.name,
                                        color = com.ikko.aura.ui.theme.vibrantTitle(libInk),
                                        style = titleStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                                    )
                                    Text(
                                        countText,
                                        color = com.ikko.aura.ui.theme.vibrantSubtitle(libMuted),
                                        style = subStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heroAnchor(heroKey, subAnchor, com.ikko.aura.ui.components.HeroState.ROLE_SUB),
                                    )
                                }
                                Box(Modifier.size(u * 76f), contentAlignment = Alignment.Center) {
                                    Icon(
                                        CupertinoIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.7f),
                                        modifier = Modifier.size(u * 40f),
                                    )
                                }
                            }
                            // Hairline outside pressScale so separators stay stationary on press.
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(start = u * (116f + 28f))
                                    .fillMaxWidth()
                                    .height(u * 1.5f)
                                    .background(Color.White.copy(alpha = 0.16f)),
                            )
                        }
                    } else {
                        Column(
                            Modifier
                                .animateItem(
                                    fadeInSpec = ITEM_FADE_IN_SPEC,
                                    fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                    placementSpec = ITEM_PLACEMENT_SPEC,
                                )
                                .heroRise(index / columns, rows = true)
                                .heroRipple(heroKey, pageKey = activePageKey)
                                .pressScale()
                                .clickable(onClick = openPlaylist),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .heroAnchor(heroKey, coverAnchor)
                                    .clip(com.ikko.aura.ui.theme.AuraShapes.AlbumCover),
                                contentAlignment = Alignment.Center,
                            ) {
                                com.ikko.aura.ui.components.PlaylistSquareCover(
                                    playlist = playlist,
                                    tracksById = tracksById,
                                    customArtworkUri = customArtworks[playlist.id],
                                    playing = !listState.isScrollInProgress,
                                )
                            }
                            Text(
                                playlist.name,
                                color = libInk,
                                style = titleStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .padding(top = u * 12f)
                                    .heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                            )
                            Text(
                                countText,
                                color = libMuted,
                                style = subStyle,
                                maxLines = 1,
                                modifier = Modifier.heroAnchor(heroKey, subAnchor, com.ikko.aura.ui.components.HeroState.ROLE_SUB),
                            )
                        }
                    }
        }
    }
}

@Composable
private fun ScanningState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = AuraColors.TextPrimary)
            Text(
                "Scan de la bibliothèque…",
                style = MaterialTheme.typography.bodyLarge,
                color = AuraColors.TextSecondary,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

/**
 * The names the alphabet strip files this list under, or null when the strip should not be shown
 * at all.
 *
 * Only an alphabetical ordering has letters to jump to: under "date d'ajout" the list is in no
 * relation to the alphabet, and a strip over it would take you somewhere arbitrary and look
 * broken doing it. Under "artiste" it indexes the artist, because that is what the list is
 * ordered by — indexing the title there would be the same lie.
 */
private inline fun <T> List<T>.indexKeysFor(sort: LibrarySort, keys: (T) -> Pair<String, String>): List<String>? =
    when (sort) {
        LibrarySort.NAME -> map { keys(it).first }
        LibrarySort.ARTIST -> map { keys(it).second }
        LibrarySort.DATE_ADDED -> null
    }

/**
 * Wraps a list in what makes a long one navigable: PowerAmp's alphabet strip down the right edge,
 * invisible, which also takes a double tap back to the top.
 *
 * Both read the scroll position in composition, which is what they are for — but only this
 * wrapper does, so a scroll invalidates this one composable and not the list inside it.
 */
@Composable
private fun IndexedList(
    target: ScrollTarget,
    indexKeys: List<String>?,
    /**
     * Called after a jump that did not come from a finger on the list — a letter, or the double tap
     * back to the top. [atTop] says where it landed.
     *
     * The collapsing header is driven by nested scroll, and a programmatic scroll does not
     * produce any: jumping to the Ms left the header fully open above a list scrolled halfway
     * down, and jumping back to the top left it collapsed with nothing above it to collapse for.
     * Both wasted the space the header is supposed to give back.
     */
    onJumped: (atTop: Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    Box(modifier = Modifier.fillMaxSize()) {
        content()

        if (indexKeys != null && indexKeys.size >= MIN_ITEMS_FOR_INDEX) {
            val available = remember(indexKeys) { indexKeys.map(::indexLetterOf).toSet() }
            val shift = LocalIndexStripShift.current
            AlphabetIndex(
                available = available,
                onLetterPicked = { letter ->
                    val destination = indexKeys.indexOfFirst { indexLetterOf(it) == letter }
                    if (destination >= 0) {
                        scope.launch { target.jumpTo(destination) }
                        onJumped(destination == 0)
                    }
                },
                // A double tap in the (invisible) strip goes back to the top: it replaced the back-to-top button.
                onDoubleTap = {
                    scope.launch { target.animateToTop() }
                    onJumped(true)
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, shift().roundToInt()) },
            )
        }
    }
}

/** Below this a list fits in a couple of flicks and the strip is only in the way. */
private const val MIN_ITEMS_FOR_INDEX = 25

/** The room a list keeps at its end: the player's. */
@Composable
private fun listBottomPadding(): androidx.compose.ui.unit.Dp = LocalPlayerPillHeight.current

/**
 * Material's shared axis on x, as a cross-fade: the pages move this far; the page's alpha is how far in it is and the menu's
 * the rest, so the two always make a whole and nothing dips in between (fading one out and then the other in left a dark moment
 * at the middle, which blinked).
 */
/** Whether the trip in progress is the library's own: the menu opening one of its pages, or closing it. */
internal fun libraryTripRunning(hero: com.ikko.aura.ui.components.HeroState): Boolean =
    (hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening || hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing) &&
        hero.key?.startsWith("settings:library/") == true

private const val AXIS_MENU_REST = 0.3f
private const val PUSH_MS = 300
private val PushEasing = androidx.compose.animation.core.FastOutSlowInEasing

/** A song's length in the rows, in figures of one width; one style, not one per row. */
private val TABULAR_STYLE = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")

/** An album's songs in its own order (disc, then track), not in the library's sort. */
private fun albumTracksInOrder(tracks: List<Track>, albumId: Long): List<Track> =
    tracks.filter { it.albumId == albumId }.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
