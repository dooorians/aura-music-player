package com.ikko.aura.ui.screens.home

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.ikko.aura.ui.components.pressScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Album
import com.ikko.aura.navigation.route
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroState
import com.ikko.aura.ui.components.HeroText
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.LocalPageMotion
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.ForYouCard
import com.ikko.aura.viewmodel.HomeWidgetsViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.TabCapsuleViewModel
import com.ikko.aura.viewmodel.rememberAlbumTracks
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit

/** The dark glass of the validated design ("DK"): black at 26 %, a hairline of white at 7 % inside its edge, no blur. */
internal fun Modifier.darkGlass(shape: androidx.compose.ui.graphics.Shape, ring: Dp): Modifier =
    this
        .background(Color.Black.copy(alpha = 0.26f), shape)
        .border(ring, Color.White.copy(alpha = 0.07f), shape)

/**
 * A progressive black scrim under the header: opaque at the very top (status bar and header area),
 * then smoothly transitioning down to transparent so scrolling cards and content slide smoothly
 * under it without hard cuts or blur artifacts, matching the Bitchord behavior.
 */
@Composable
internal fun Modifier.underHeaderScrim(strength: () -> Float = { 1f }): Modifier = this

@Composable
internal fun Modifier.underHeaderBlur(): Modifier = this

/**
 * Where the first cards start: the library's four tiles begin at 212 + 36 under the same header; the cards take that place, so the two
 * pages leave the same room under the header.
 */
private const val HOME_TOP = 248f

/** White at its own alpha, added to the background (the vibrancy of the design's translucent titles). */
internal fun Modifier.vibrant(): Modifier = graphicsLayer { blendMode = BlendMode.Plus }

/**
 * Home, as validated (the brief's §5.1): the four albums played last, as dark-glass rectangles under the header, then
 * the rows made from what is played, and last the new releases of the favourites. A cover goes to its album's page the way it always has (the
 * hero trip); the rest of the page steps back around it and comes back with it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    viewModel: HomeWidgetsViewModel = hiltViewModel(),
) {
    val state by viewModel.homeState.collectAsStateWithLifecycle()
    // What is shown catches up with what was played only out of sight: with the app away, or Library showing.
    // The activity's own lifecycle: this page's (its navigation entry's) stops each time an album is opened over it.
    var host: android.content.Context = androidx.compose.ui.platform.LocalContext.current
    while (host is android.content.ContextWrapper && host !is androidx.lifecycle.LifecycleOwner) host = host.baseContext
    (host as? androidx.lifecycle.LifecycleOwner)?.let { activity ->
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP, activity) { viewModel.refreshCarousels() }
    }
    val pages = LocalPageMotion.current
    pages?.let { motion ->
        LaunchedEffect(motion) {
            androidx.compose.runtime.snapshotFlow { motion.p >= 0.999f }
                .collectLatest { away ->
                    if (away) {
                        // Debounce so rapid back-and-forth swipes between Home and Library never trigger disk snapshot writes mid-gesture.
                        kotlinx.coroutines.delay(600L)
                        viewModel.refreshCarousels()
                    }
                }
        }
    }
    val u = designUnit()
    val tracksOf = rememberAlbumTracks()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val selection = hiltViewModel<TabCapsuleViewModel>().selection
    val recent = remember(state.resumeAlbums) { state.resumeAlbums.take(4) }
    // Drop bottom "En boucle" and "Favoris" rows and normalize "new" title even when restoring cached snapshots.
    val shownSections = remember(state.sections) {
        state.sections
            .filterNot { it.id == "loop" || it.id == "favnew" }
            .map { if (it.id == "new") it.copy(kicker = null, title = "Nouvelles sorties") else it }
    }
    val shownSectionRows = remember(shownSections) {
        shownSections.map { section -> section to section.albums.chunked(com.ikko.aura.data.home.HomeSections.PER_ROW) }
    }
    val recentPairs = remember(recent) { recent.chunked(2) }
    val mixes = remember(state.cards) {
        val wanted = listOf("fav", "disc").mapNotNull { id -> state.cards.firstOrNull { it.id == id } }
        (wanted + state.cards).distinctBy { it.id }.take(2)
    }
    // The covers are decoded ahead at their size, so they are there at once.
    val context = androidx.compose.ui.platform.LocalContext.current
    val coverPx = with(androidx.compose.ui.platform.LocalDensity.current) { (u * 130f).toPx().toInt() }.coerceAtLeast(1)
    val sectionCoverPx = with(androidx.compose.ui.platform.LocalDensity.current) { (u * 316f).toPx().toInt() }.coerceAtLeast(1)
    LaunchedEffect(recent, shownSections, coverPx, sectionCoverPx) {
        // Decode only the immediately visible tiles first (4 recents + first visible section's top 6 tiles)
        // with at most 2 concurrent workers so cold launch never triggers a 100-bitmap NativeAlloc GC storm.
        val gate = kotlinx.coroutines.sync.Semaphore(2)
        kotlinx.coroutines.coroutineScope {
            recent.forEach { album ->
                launch {
                    gate.withPermit {
                        com.ikko.aura.ui.components.AlbumArtCache.load(context, album.artworkUri, coverPx, album.id.toString(), shrink = true)
                    }
                }
            }
            shownSections.take(1).forEach { section ->
                section.albums.take(6).forEach { item ->
                    val uri = item.album?.artworkUri ?: item.effectiveCover()?.let(android.net.Uri::parse)
                    val key = item.album?.id?.toString() ?: "sec:${item.key}"
                    if (uri != null) {
                        launch {
                            gate.withPermit {
                                com.ikko.aura.ui.components.AlbumArtCache.load(context, uri, sectionCoverPx, key, shrink = true)
                            }
                        }
                    }
                }
            }
        }
        // Pre-warm the next few below-the-fold sections softly on low-priority background cores only after
        // startup settles and while the user is not touching/scrolling, avoiding mid-startup GC and RenderThread spikes.
        kotlinx.coroutines.delay(2_200L)
        kotlinx.coroutines.withContext(com.ikko.aura.startup.StartupBackground.dispatcher) {
            shownSections.drop(1).take(4).forEach { section ->
                section.albums.take(6).forEach { item ->
                    while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 700L) {
                        kotlinx.coroutines.delay(200L)
                    }
                    val uri = item.album?.artworkUri ?: item.effectiveCover()?.let(android.net.Uri::parse)
                    val key = item.album?.id?.toString() ?: "sec:${item.key}"
                    if (uri != null) {
                        com.ikko.aura.ui.components.AlbumArtCache.load(context, uri, sectionCoverPx, key, shrink = true)
                        kotlinx.coroutines.delay(35L)
                    }
                }
            }
        }
    }

    MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
        if (!state.loaded) {
            Box(Modifier.fillMaxSize())
            return@MediaContextHost
        }
        val resolveRef: suspend (com.ikko.aura.data.home.SectionAlbum) -> String? = remember(viewModel) {
            { item -> kotlinx.coroutines.withTimeoutOrNull(8_000L) { viewModel.albumRefOf(item) } }
        }
        val prepareRef: suspend (String) -> Unit = remember(viewModel) {
            { ref -> viewModel.prepareAlbum(ref) }
        }
        val resolveSong: suspend (com.ikko.aura.data.home.SectionAlbum) -> com.ikko.aura.data.model.Track? = remember(viewModel) {
            { item -> kotlinx.coroutines.withTimeoutOrNull(8_000L) { viewModel.songFor(item.title, item.artist) } }
        }
        val onMenuLongPress = remember(menu) { { target: LibraryContextTarget -> menu.show(target) } }
        val listInk = com.ikko.aura.ui.theme.rememberListInk()
        val titleFontSize = designSp(34f)
        val titleLineHeight = designSp(42f)
        val titleStyle = remember(titleFontSize, titleLineHeight) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = titleFontSize, lineHeight = titleLineHeight)
        }
        val subFontSize = designSp(30f)
        val subLineHeight = designSp(38f)
        val subStyle = remember(subFontSize, subLineHeight) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = subFontSize, lineHeight = subLineHeight)
        }
        val headFontSize = designSp(46f)
        val headLineHeight = designSp(54f)
        val headLetterSpacing = designSp(46f * -0.02f)
        val headingStyle = remember(headFontSize, headLineHeight, headLetterSpacing) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = headFontSize, lineHeight = headLineHeight, letterSpacing = headLetterSpacing)
        }
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        val openingState = remember { androidx.compose.runtime.mutableStateOf(false) }
        // TabPager lives persistently behind NavHost, so Activity lifecycle stays RESUMED across pushes/pops.
        // Reset openingState whenever NavHost returns to Tabs (as well as on Activity resume).
        LaunchedEffect(navController) {
            navController.currentBackStackEntryFlow.collect { entry ->
                if (entry.destination.route == com.ikko.aura.navigation.AuraDestination.Tabs.route) {
                    openingState.value = false
                }
            }
        }
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { openingState.value = false }
        }

        val homeListState = androidx.compose.foundation.lazy.rememberLazyListState()
        val glassSettle = com.ikko.aura.ui.components.backdrop.LocalGlassSettle.current
        androidx.compose.runtime.LaunchedEffect(homeListState, glassSettle) {
            if (glassSettle == null) return@LaunchedEffect
            try {
                androidx.compose.runtime.snapshotFlow { homeListState.isScrollInProgress }.collect { scrolling ->
                    glassSettle.scrollFrozen = scrolling
                }
            } finally {
                glassSettle.scrollFrozen = false
            }
        }
        val sharedHomeScroll = com.ikko.aura.LocalHomeScrollPx.current
        val homeScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        androidx.compose.runtime.LaunchedEffect(homeListState) {
            androidx.compose.runtime.snapshotFlow { homeScrolled.of(homeListState) }.collect { px ->
                sharedHomeScroll?.floatValue = px
            }
        }
        Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = homeListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = u * HOME_TOP, bottom = LocalPlayerPillHeight.current + u * 24f),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            // The four albums played last, two by two.
            itemsIndexed(recentPairs, key = { _, pair -> "recent_${pair.joinToString("_") { it.id.toString() }}" }, contentType = { _, _ -> "recent_pair" }) { row, pair ->
                if (row > 0) Spacer(Modifier.height(u * 18f))
                Row(Modifier.padding(horizontal = u * 40f), horizontalArrangement = Arrangement.spacedBy(u * 20f)) {
                    pair.forEach { album ->
                        RecentAlbumRect(
                            album = album,
                            ink = listInk.title,
                            modifier = Modifier.weight(1f),
                            // An album opens its page, and nothing else: it is the listener who starts the music from there.
                            onClick = { navController.navigate(album.route()) },
                            onLongClick = { menu.show(LibraryContextTarget.AlbumTarget(album, tracksOf(album.id))) },
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            if (mixes.isNotEmpty()) {
                item(key = "mixes_header_and_row", contentType = "mixes") {
                    Spacer(Modifier.height(u * 54f))
                    val hero = LocalHero.current
                    val allKey = com.ikko.aura.navigation.settingsTripKey(com.ikko.aura.navigation.AuraDestination.Playlists.route)
                    val allAnchor = remember { HeroAnchor() }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = u * 40f)
                            .heroRipple()
                            .heroAnchor(allKey, allAnchor)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                if (hero.begin(
                                        key = allKey, uri = null, cacheKey = null, cover = allAnchor, radiusPx = 0f,
                                        title = null, sub = null, drawCover = false,
                                    )
                                ) navController.navigate(com.ikko.aura.navigation.AuraDestination.Playlists.route) { launchSingleTop = true }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Mixes pour toi",
                            color = listInk.title,
                            maxLines = 1,
                            style = headingStyle,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(CupertinoIcons.ChevronRight, contentDescription = null, tint = listInk.secondary, modifier = Modifier.size(u * 40f))
                    }
                    Spacer(Modifier.height(u * 24f))
                    Row(
                        Modifier.padding(horizontal = u * 40f),
                        horizontalArrangement = Arrangement.spacedBy(u * 20f),
                    ) {
                        mixes.forEach { card ->
                            MixBanner(
                                card = card,
                                modifier = Modifier.weight(1f),
                                onOpen = {
                                    val route = card.content.openRoute
                                    if (route != null) navController.navigate(route)
                                    else playerViewModel.playQueue(card.content.tracks, card.content.startIndex, context = card.id)
                                },
                                onPlay = { playerViewModel.playQueue(card.content.tracks, card.content.startIndex, context = card.id) },
                            )
                        }
                        if (mixes.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            // Granular LazyColumn items (one header + one 3-tile row per item instead of a whole 6..9-tile section block)
            // so composition/layout work stays spread across frames during fast vertical flings.
            shownSectionRows.forEach { (section, albumRows) ->
                item(key = "sec_head_${section.id}", contentType = "section_header") {
                    HomeSectionHeader(
                        section = section,
                        navController = navController,
                        listInk = listInk,
                        headingStyle = headingStyle,
                        subStyle = subStyle,
                    )
                }
                itemsIndexed(
                    albumRows,
                    key = { rowIdx, _ -> "sec_row_${section.id}_$rowIdx" },
                    contentType = { _, _ -> "section_row" },
                ) { rowIdx, pair ->
                    if (rowIdx > 0) Spacer(Modifier.height(u * 32f))
                    // Three by three, as the library's grid: tiles of 316 with 26 between them.
                    Row(
                        Modifier
                            .animateItem(
                                fadeInSpec = androidx.compose.animation.core.tween(220),
                                fadeOutSpec = androidx.compose.animation.core.tween(180),
                                placementSpec = androidx.compose.animation.core.spring(dampingRatio = 0.84f, stiffness = 380f),
                            )
                            .padding(horizontal = u * 40f),
                        horizontalArrangement = Arrangement.spacedBy(u * 26f),
                    ) {
                        for (slot in 0 until com.ikko.aura.data.home.HomeSections.PER_ROW) {
                            val item = pair.getOrNull(slot)
                            if (item != null) {
                                SectionTile(
                                    item = item,
                                    section = section,
                                    modifier = Modifier.weight(1f),
                                    navController = navController,
                                    playerViewModel = playerViewModel,
                                    resolveRef = resolveRef,
                                    onLongPress = onMenuLongPress,
                                    tracksOf = tracksOf,
                                    onBlockArtist = viewModel::blockArtist,
                                    prepareRef = prepareRef,
                                    resolveSong = resolveSong,
                                    onUnopenable = viewModel::markUnopenable,
                                    sharedScope = scope,
                                    sharedListInk = listInk,
                                    sharedTitleStyle = titleStyle,
                                    sharedSubStyle = subStyle,
                                    sharedOpeningState = openingState,
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

/** Heading of a Home section, emitted as its own LazyColumn item so rows compose incrementally. */
@Composable
private fun HomeSectionHeader(
    section: com.ikko.aura.data.home.HomeSection,
    navController: NavHostController,
    listInk: com.ikko.aura.ui.theme.ListInk,
    headingStyle: TextStyle,
    subStyle: TextStyle,
) {
    val u = designUnit()
    val ink = listInk.title
    val soft = listInk.secondary
    Spacer(Modifier.height(u * 54f))
    // "Plus de <artist>" headings jump straight to that artist's page; other rows open the full section grid.
    val hero = LocalHero.current
    val isPlusArtist = section.id.startsWith("artist:")
    val artistTripKey = "artist:${section.title}"
    val allKey = if (isPlusArtist) artistTripKey else com.ikko.aura.navigation.settingsTripKey("homesection/${section.id}")
    val allAnchor = remember { HeroAnchor() }
    val titleAnchor = remember { HeroAnchor() }
    val photo = if (section.id.startsWith("artist:") || section.id.startsWith("similar:")) com.ikko.aura.data.rememberArtistImage(section.title) else null
    val coverAnchor = remember { HeroAnchor() }
    val headingDensity = androidx.compose.ui.platform.LocalDensity.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = u * 40f).heroRipple(key = if (isPlusArtist) artistTripKey else null)
            .heroAnchor(allKey, allAnchor)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (isPlusArtist) {
                    if (hero.begin(
                            key = artistTripKey, uri = null, cacheKey = null,
                            cover = if (photo != null) coverAnchor else allAnchor,
                            radiusPx = with(headingDensity) { (u * 48f).toPx() },
                            title = titleAnchor to HeroText(section.title, Rect.Zero, headingStyle, ink),
                            sub = null, drawCover = false, anyOfKind = true,
                        )
                    ) navController.navigate(com.ikko.aura.navigation.AuraDestination.YtmArtistPattern.route(section.title))
                } else {
                    com.ikko.aura.ui.screens.settings.HomeSectionAll.section = section
                    if (hero.begin(
                            key = allKey, uri = null, cacheKey = null, cover = allAnchor, radiusPx = 0f,
                            title = null, sub = null, drawCover = false,
                        )
                    ) navController.navigate(com.ikko.aura.navigation.AuraDestination.HomeSectionPattern.route(section.id)) { launchSingleTop = true }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 24f),
    ) {
        // "Plus de <artist>": the artist's own photo, round. A row that is not about an artist has none: the first album's cover
        // is right under it, and showing it twice only repeats.
        if (photo != null) {
            val headShape = androidx.compose.foundation.shape.RoundedCornerShape(50)
            Box(Modifier.size(u * 96f).then(if (isPlusArtist) Modifier.heroAnchor(artistTripKey, coverAnchor) else Modifier).clip(headShape)) {
                AlbumArt(
                    uri = photo, contentDescription = null, shape = headShape, modifier = Modifier.fillMaxSize(),
                    targetSizeDp = u * 96f, cacheKey = photo.toString(),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            if (section.kicker != null) {
                Text(
                    section.kicker, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = subStyle,
                )
            }
            Text(
                section.title, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = headingStyle,
                modifier = if (isPlusArtist) Modifier.heroAnchor(artistTripKey, titleAnchor, HeroState.ROLE_TITLE) else Modifier,
            )
            if (section.subtitle != null) {
                Text(
                    section.subtitle, color = soft, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = subStyle,
                )
            }
        }
        // Where the heading leads: to the whole row, at the right edge.
        Icon(CupertinoIcons.ChevronRight, contentDescription = null, tint = soft, modifier = Modifier.size(u * 40f))
    }
    Spacer(Modifier.height(u * 24f))
}

/**
 * One tile of a row of Home (an album of the library, an album of a source, an artist, a radio): its cover, its title and its
 * line, what a tap and a long press do, and the trip of the cover and the words to the page it opens. Shared by the rows of
 * Home and by the page of all the albums of a row ([pageKey]: the hero page the tile lives in, when it is not Home itself).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SectionTile(
    item: com.ikko.aura.data.home.SectionAlbum,
    section: com.ikko.aura.data.home.HomeSection,
    modifier: Modifier,
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    resolveRef: suspend (com.ikko.aura.data.home.SectionAlbum) -> String?,
    onLongPress: (LibraryContextTarget) -> Unit,
    tracksOf: (Long) -> List<com.ikko.aura.data.model.Track>,
    onBlockArtist: (String) -> Unit,
    prepareRef: suspend (String) -> Unit,
    resolveSong: suspend (com.ikko.aura.data.home.SectionAlbum) -> com.ikko.aura.data.model.Track?,
    pageKey: String? = null,
    onUnopenable: (com.ikko.aura.data.home.SectionAlbum) -> Unit = {},
    sharedScope: kotlinx.coroutines.CoroutineScope? = null,
    sharedListInk: com.ikko.aura.ui.theme.ListInk? = null,
    sharedTitleStyle: TextStyle? = null,
    sharedSubStyle: TextStyle? = null,
    sharedOpeningState: androidx.compose.runtime.MutableState<Boolean>? = null,
) {
    val u = designUnit()
    val context = androidx.compose.ui.platform.LocalContext.current
    // The radio of one artist whose long press asked to stop recommending them: confirmed before it is done.
    var artistToBlock by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val scope = sharedScope ?: androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val hero = LocalHero.current
    // The same inks as the section's header, and the very ones the words that fly to the page start from.
    val listInk = sharedListInk ?: com.ikko.aura.ui.theme.rememberListInk()
    val ink = listInk.title
    val soft = listInk.secondary
    val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    val titleStyle = sharedTitleStyle ?: run {
        val titleFontSize = designSp(34f)
        val titleLineHeight = designSp(42f)
        remember(titleFontSize, titleLineHeight) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = titleFontSize, lineHeight = titleLineHeight)
        }
    }
    val subStyle = sharedSubStyle ?: run {
        val subFontSize = designSp(30f)
        val subLineHeight = designSp(38f)
        remember(subFontSize, subLineHeight) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = subFontSize, lineHeight = subLineHeight)
        }
    }
    val local = item.album
    // An album of a source has no page key yet: it is given one of the kind, the page answers to it by its kind.
    val heroKey = if (item.isArtist) "artist:${item.title}" else "album:" + (local?.id?.toString() ?: "ext-${item.key}")
    val coverAnchor = remember { HeroAnchor() }
    val titleAnchor = remember { HeroAnchor() }
    val subAnchor = remember { HeroAnchor() }
    // The finger going down on an album of a source: its page is found and read already, so the tap opens it at once.
    // Only attach pointerInput for remote album tiles; local albums, artists, and stations need no touch listener node.
    val warmOnTouch = if (local == null && !item.isArtist && !item.playsItems) {
        Modifier.pointerInput(item.key) {
            awaitPointerEventScope {
                while (true) {
                    awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    scope.launch { (item.ref ?: resolveRef(item))?.let { prepareRef(it) } }
                    waitForUpOrCancellation(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                }
            }
        }
    } else Modifier
    // One tap opens one page. A tile of a source is looked up before it opens (a second or two), and a finger that taps again meanwhile
    // used to start a second page, and a third, each on top of the other with a trip of its own. Taps are ignored while a page is
    // being opened, and once this page is no longer the one in front.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val myRoute = remember { navController.currentDestination?.route }
    val openingHolder = sharedOpeningState ?: remember { androidx.compose.runtime.mutableStateOf(false) }.also { localOpening ->
        LaunchedEffect(navController, myRoute) {
            navController.currentBackStackEntryFlow.collect { entry ->
                if (myRoute == null || entry.destination.route == myRoute) localOpening.value = false
            }
        }
        LaunchedEffect(lifecycleOwner) {
            // Back in front (the page it opened has been left): it can open another.
            lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { localOpening.value = false }
        }
    }
    var opening by openingHolder
    val onItemClick: () -> Unit = click@{
        if (opening || !lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@click
        if (myRoute != null && navController.currentDestination?.route != myRoute) return@click
        if (item.isArtist) {
            // An artist opens as every page does (the name travels, the list comes back by the standard): the page answers to this very key.
            if (hero.begin(
                    key = heroKey, uri = null, cacheKey = null, cover = coverAnchor,
                    radiusPx = with(density) { 8.dp.toPx() },
                    title = titleAnchor to HeroText(item.title, Rect.Zero, titleStyle, ink),
                    sub = null, drawCover = false,
                )
            ) {
                opening = true
                navController.navigate(com.ikko.aura.navigation.AuraDestination.YtmArtistPattern.route(item.title))
            }
        } else if (local != null) {
            if (hero.begin(
                    key = heroKey, uri = local.artworkUri, cacheKey = local.id.toString(), cover = coverAnchor,
                    radiusPx = with(density) { 8.dp.toPx() },
                    title = titleAnchor to HeroText(local.title, Rect.Zero, titleStyle, ink),
                    sub = subAnchor to HeroText(local.artist, Rect.Zero, subStyle, soft),
                    sizeDp = u * 316f,
                    visibleFromY = with(density) { (u * 236f).toPx() },
                    anyOfKind = local.remoteId != null,
                )
            ) {
                opening = true
                navController.navigate(local.route())
            }
        } else if (item.playsItems) {
            // A radio or a mood: its songs play, there is no page to open.
            val songs = item.items.map { with(com.ikko.aura.reco.RecoItemTracks) { it.toTrack() } }
            val radioOf = item.blockableArtist
            // A radio of one artist is that artist's own songs, with a little of what is close to them.
            if (radioOf != null) playerViewModel.startArtistRadio(radioOf, songs, section.id)
            else playerViewModel.playQueue(songs, 0, context = section.id)
        } else {
            // An album of a source opens its page, and nothing else. Its page is the one the source gave, or found from its title and
            // its artist; either way the trip of the cover and the words goes with it, there and back.
            var went = false
            fun openOnline(ref: String) {
                if (hero.begin(
                        key = heroKey, uri = item.artworkUrl.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse),
                        cacheKey = "sec:${item.key}", cover = coverAnchor,
                        radiusPx = with(density) { 8.dp.toPx() },
                        title = titleAnchor to HeroText(item.title, Rect.Zero, titleStyle, ink),
                        sub = subAnchor to HeroText(item.artist, Rect.Zero, subStyle, soft),
                        sizeDp = u * 316f,
                        visibleFromY = with(density) { (u * 236f).toPx() },
                        anyOfKind = true,
                    )
                ) {
                    went = true
                    navController.navigate(com.ikko.aura.navigation.streamedAlbumRoute(ref, online = true))
                }
            }
            opening = true
            val directRef = item.ref
            if (directRef != null) {
                openOnline(directRef)
                if (!went) opening = false
            } else {
                scope.launch {
                    val ref = resolveRef(item)
                    if (ref != null) {
                        openOnline(ref)
                    } else if (item.items.isNotEmpty()) {
                        // No page exists for it (a source that gives none): its songs are all there is to open.
                        playerViewModel.playQueue(item.items.map { with(com.ikko.aura.reco.RecoItemTracks) { it.toTrack() } }, 0, context = section.id)
                    } else {
                        // No album page on the source and no songs came with the tile: a single or a remix has none. Its song, if the source has
                        // it, is what to open. Failing that it is said, and the tile is not offered again: the artist's page used to open, and
                        // the album is not on it (it is inaccessible there too), which read as the tile leading to the wrong place.
                        val song = resolveSong(item)
                        val songAlbumRef = song?.remoteAlbumId?.takeIf { it.isNotBlank() }
                        if (songAlbumRef != null) {
                            openOnline(songAlbumRef)
                        } else if (song != null) {
                            playerViewModel.playQueue(listOf(song), 0, context = section.id)
                        } else {
                            onUnopenable(item)
                            android.widget.Toast.makeText(context, "Album introuvable sur les sources", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    // Nothing was opened (songs played, or nothing found): the tile can be tapped again.
                    if (!went) opening = false
                }
            }
        }
    }
    val onItemLongClick: () -> Unit = {
        if (item.blockableArtist != null) artistToBlock = item.blockableArtist
        else if (local != null) onLongPress(LibraryContextTarget.AlbumTarget(local, tracksOf(local.id)))
        else if (!item.playsItems && !item.isArtist) scope.launch {
            // An album of a source: the menu acts on its songs, fetched when an action needs them.
            val ref = resolveRef(item)
            val own = item.items.map { with(com.ikko.aura.reco.RecoItemTracks) { it.toTrack() } }
            if (ref != null || own.isNotEmpty()) {
                onLongPress(LibraryContextTarget.RemoteAlbumTarget(ref, item.title, item.artist, item.artworkUrl.takeIf { u -> u.isNotEmpty() }, own))
            }
        }
    }
    Column(
        modifier
            .heroRipple(heroKey, pageKey = pageKey)
            .pressScale()
            .then(warmOnTouch)
            .combinedClickable(onClick = onItemClick, onLongClick = onItemLongClick),
        verticalArrangement = Arrangement.spacedBy(u * 12f),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .heroAnchor(heroKey, coverAnchor)
                .clip(coverShape),
        ) {
            if (item.isArtist) {
                // The artist's own photo, never an album's cover (it would not look like them); a plain disc with
                // their initial while the photo is not known.
                val photo = com.ikko.aura.data.rememberArtistImage(item.title)
                if (photo != null) {
                    AlbumArt(
                        uri = photo, contentDescription = item.title, shape = CircleShape, modifier = Modifier.fillMaxSize(),
                        targetSizeDp = u * 316f, cacheKey = photo.toString(),
                    )
                } else {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                        Text(
                            item.title.take(1).uppercase(), color = Color.White.copy(alpha = 0.5f),
                            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(110f)),
                        )
                    }
                }
            } else if (item.artist == "Station") {
                RadioStationTile(
                    item = item,
                    targetSizeDp = u * 316f,
                    shape = coverShape,
                )
            } else {
                AlbumArt(
                    uri = local?.artworkUri ?: item.effectiveCover()?.let(android.net.Uri::parse),
                    contentDescription = item.title, shape = coverShape, modifier = Modifier.fillMaxSize(),
                    targetSizeDp = u * 316f, cacheKey = local?.id?.toString() ?: "sec:${item.key}",
                )
            }
        }
        Column {
            val isStation = item.artist == "Station"
            Text(
                item.title, color = ink, style = titleStyle,
                maxLines = if (isStation) 2 else 1,
                softWrap = isStation,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
            )
            if (isStation) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(u * 8f),
                    modifier = Modifier.heroAnchor(heroKey, subAnchor, HeroState.ROLE_SUB),
                ) {
                    StationWaveIcon(color = soft, size = u * 28f)
                    Text(
                        "Station", color = soft, style = subStyle,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    item.artist, color = soft, style = subStyle, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.heroAnchor(heroKey, subAnchor, HeroState.ROLE_SUB),
                )
            }
        }
    }
    artistToBlock?.let { artist ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { artistToBlock = null },
            title = { Text("Ne plus recommander $artist ?") },
            text = { Text("$artist ne sera plus proposé nulle part (playlists, Accueil, Automix), ni ceux qui lui ressemblent. Tu peux le débloquer dans Réglages > Recommandations > Artistes bloqués.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { artistToBlock = null; onBlockArtist(artist) }) { Text("Bloquer") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { artistToBlock = null }) { Text("Annuler") } },
        )
    }
}

/** 490 x 150: the cover (138, corners 22) 6 px in, then the title, in the ink, on two lines at most. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentAlbumRect(
    album: Album,
    ink: Color,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val u = designUnit()
    val hero = LocalHero.current
    val heroKey = "album:${album.id}"
    val coverAnchor = remember { HeroAnchor() }
    val titleAnchor = remember { HeroAnchor() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shape = remember { RoundedCornerShape(u * 38f) }
    // The prototype's corner (22): about 16 % of the cover, the proportion every album cover takes (see the library).
    val coverShape = remember { RoundedCornerShape(u * 22f) }
    val recFontSize = designSp(38f)
    val recLineHeight = designSp(46f)
    val recLetterSpacing = designSp(38f * -0.01f)
    val titleStyle = remember(recFontSize, recLineHeight, recLetterSpacing) {
        TextStyle(
            fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
            fontSize = recFontSize, lineHeight = recLineHeight, letterSpacing = recLetterSpacing,
        )
    }
    Row(
        modifier
            .height(u * 150f)
            .heroRipple(heroKey)
            .pressScale()
            // The buttons' glass itself, lit edge and all, as the mini player and the search bar are.
            .wispGlass(shape)
            .clip(shape)
            .combinedClickable(
                onClick = {
                    if (hero.begin(
                            key = heroKey,
                            uri = album.artworkUri,
                            cacheKey = album.id.toString(),
                            cover = coverAnchor,
                            radiusPx = with(density) { (u * 22f).toPx() },
                            title = titleAnchor to HeroText(album.title, Rect.Zero, titleStyle, ink, maxLines = 2),
                            sub = null,
                            sizeDp = u * 130f,
                            visibleFromY = with(density) { (u * 236f).toPx() },
                            anyOfKind = album.remoteId != null,
                        )
                    ) onClick()
                },
                onLongClick = onLongClick,
            )
            .padding(start = u * 10f, end = u * 20f), // 10 around the cover, as in the mock-up
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 24f),
    ) {
        // The cover of the mock-up: its own corners and a fine light ring inside its edge, over the picture.
        Box(
            Modifier.size(u * 130f).heroAnchor(heroKey, coverAnchor).clip(coverShape)
                .border(u * 1f, Color.White.copy(alpha = 0.3f), coverShape),
        ) {
            AlbumArt(
                uri = album.artworkUri,
                contentDescription = album.title,
                shape = coverShape,
                modifier = Modifier.fillMaxSize(),
                targetSizeDp = u * 130f,
                cacheKey = album.id.toString(),
                keepLoading = true,
            )
        }
        Text(
            album.title, color = ink, style = titleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MixBanner(
    card: ForYouCard,
    modifier: Modifier,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val u = designUnit()
    val hero = LocalHero.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shape = remember { RoundedCornerShape(u * 38f) }
    val bigCoverShape = remember { RoundedCornerShape(u * 24f) }
    val smallCoverShape = remember { RoundedCornerShape(u * 18f) }
    val accent = mixWrappedAccent(card.id)
    val tracks = card.content.tracks
    val covers = remember(tracks) {
        tracks.filter { it.artworkUri != null }.distinctBy { it.albumId }.take(3)
            .ifEmpty { tracks.distinctBy { it.albumId }.take(3) }
    }
    val artistsLine = remember(tracks, card.id) {
        tracks.map { it.artist.substringBefore(',').trim() }
            .filter { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
            .distinct()
            .take(3)
            .joinToString(" · ")
            .ifEmpty { mixLine(card) }
    }
    val route = card.content.openRoute
    val heroKey = route?.takeIf { it.startsWith("playlist/") }?.let { "playlist:" + it.substringAfter("playlist/") }
    val coverAnchor = remember { HeroAnchor() }
    val titleAnchor = remember { HeroAnchor() }
    val subAnchor = remember { HeroAnchor() }
    val bannerTitleFontSize = designSp(30f)
    val bannerTitleLineHeight = designSp(35f)
    val bannerTitleLetterSpacing = designSp(30f * -0.025f)
    val titleStyle = remember(bannerTitleFontSize, bannerTitleLineHeight, bannerTitleLetterSpacing) {
        TextStyle(
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Black,
            fontSize = bannerTitleFontSize,
            lineHeight = bannerTitleLineHeight,
            letterSpacing = bannerTitleLetterSpacing,
        )
    }
    val bannerSubFontSize = designSp(24f)
    val bannerSubLineHeight = designSp(29f)
    val subStyle = remember(bannerSubFontSize, bannerSubLineHeight) {
        TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = bannerSubFontSize, lineHeight = bannerSubLineHeight)
    }
    val displayTitle = remember(card.heading) { card.heading.uppercase() }

    Column(
        modifier
            .height(u * 308f)
            .heroRipple(heroKey ?: "mix:${card.id}")
            .pressScale()
            .wispGlass(shape, tint = accent, tintAlpha = 0.14f)
            .clip(shape)
            .clickable {
                if (heroKey == null) onOpen()
                else if (hero.begin(
                        key = heroKey,
                        uri = null,
                        cacheKey = null,
                        cover = coverAnchor,
                        radiusPx = with(density) { (u * 38f).toPx() },
                        title = titleAnchor to HeroText(card.heading, Rect.Zero, titleStyle, Color.White, maxLines = 1),
                        sub = subAnchor to HeroText(artistsLine, Rect.Zero, subStyle, accent, maxLines = 1),
                        drawCover = false,
                        visibleFromY = with(density) { (u * 236f).toPx() },
                    )
                ) onOpen()
            }
            .padding(u * 12f),
        verticalArrangement = Arrangement.spacedBy(u * 12f),
    ) {
        // Bento 1+2 album grid (left hero cover + 2 stacked right covers)
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(if (heroKey != null) Modifier.heroAnchor(heroKey, coverAnchor) else Modifier),
        ) {
            if (covers.isNotEmpty()) {
                val c0 = covers[0]
                val c1 = covers.getOrElse(1) { c0 }
                val c2 = covers.getOrElse(2) { c1 }
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(u * 10f),
                ) {
                    Box(
                        Modifier
                            .weight(1.35f)
                            .fillMaxHeight()
                            .clip(bigCoverShape)
                            .border(u * 1f, Color.White.copy(alpha = 0.24f), bigCoverShape),
                    ) {
                        AlbumArt(
                            uri = c0.artworkUri,
                            contentDescription = c0.album,
                            shape = bigCoverShape,
                            modifier = Modifier.fillMaxSize(),
                            targetSizeDp = u * 220f,
                            cacheKey = c0.albumId.toString(),
                            keepLoading = true,
                        )
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(u * 10f),
                    ) {
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(smallCoverShape)
                                .border(u * 1f, Color.White.copy(alpha = 0.22f), smallCoverShape),
                        ) {
                            AlbumArt(
                                uri = c1.artworkUri,
                                contentDescription = c1.album,
                                shape = smallCoverShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = u * 140f,
                                cacheKey = c1.albumId.toString(),
                                keepLoading = true,
                            )
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(smallCoverShape)
                                .border(u * 1f, Color.White.copy(alpha = 0.22f), smallCoverShape),
                        ) {
                            AlbumArt(
                                uri = c2.artworkUri,
                                contentDescription = c2.album,
                                shape = smallCoverShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = u * 140f,
                                cacheKey = c2.albumId.toString(),
                                keepLoading = true,
                            )
                        }
                    }
                }
            } else {
                val artwork = com.ikko.aura.ui.components.mixArtworkOf(card.id)
                if (artwork != null) {
                    com.ikko.aura.ui.components.MixArtworkView(
                        artwork = artwork,
                        modifier = Modifier.fillMaxSize().clip(bigCoverShape),
                        playing = false,
                    )
                }
            }
        }

        // Bottom editorial bar: bold Wrapped title + real mix artists + crisp accent Play pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = u * 6f, end = u * 2f, bottom = u * 2f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 12f),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 2f)) {
                Text(
                    displayTitle,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = titleStyle,
                    modifier = if (heroKey != null) Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE) else Modifier,
                )
                Text(
                    artistsLine,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = subStyle,
                    modifier = if (heroKey != null) Modifier.heroAnchor(heroKey, subAnchor, HeroState.ROLE_SUB) else Modifier,
                )
            }
            val viewConfiguration = androidx.compose.ui.platform.LocalViewConfiguration.current
            val exactTouch = remember(viewConfiguration) {
                object : androidx.compose.ui.platform.ViewConfiguration by viewConfiguration {
                    override val minimumTouchTargetSize = androidx.compose.ui.unit.DpSize.Zero
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalViewConfiguration provides exactTouch) {
                Box(
                    Modifier
                        .size(u * 64f)
                        .clip(CircleShape)
                        .background(accent)
                        .clickable(onClick = onPlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(CupertinoIcons.Play, "Lire ${card.heading}", tint = Color(0xFF1C1C1C), modifier = Modifier.size(u * 26f))
                }
            }
        }
    }
}

/** Wrapped '26 accent palette per mix category. */
private fun mixWrappedAccent(id: String): Color = when (id) {
    "fav" -> Color(0xFF968EF1)    // Lilac
    "disc" -> Color(0xFFC9F56C)   // Lime
    "energy" -> Color(0xFFEB7D81) // Coral
    "chill" -> Color(0xFF4FC9C3)  // Tier-2 Teal/Mint
    "night" -> Color(0xFF89B6ED)  // Sky
    "daily" -> Color(0xFFE9C572)  // Gold
    "new" -> Color(0xFFEB7D81)    // Coral
    else -> Color(0xFF968EF1)
}

private fun mixLine(card: ForYouCard): String = when (card.id) {
    "fav" -> "Ce que tu aimes"
    "disc" -> "Une sélection pour toi"
    "energy" -> "Pour te donner la pêche"
    "chill" -> "Ambiance calme"
    "night" -> "Pour finir la journée"
    else -> card.kicker
}

private val STATION_PALETTES = listOf(
    18f to 0.86f,  // Warm amber orange
    4f to 0.84f,   // Crimson red
    8f to 0.52f,   // Dusty rose terracotta
    192f to 0.48f, // Slate ocean teal
    205f to 0.64f, // Cerulean blue
    28f to 0.82f,  // Golden copper
    268f to 0.56f, // Deep violet
    158f to 0.54f, // Emerald teal
)

private val STATION_HSV_CACHE = java.util.concurrent.ConcurrentHashMap<String, Pair<Float, Float>>()

@Composable
private fun RadioStationTile(
    item: com.ikko.aura.data.home.SectionAlbum,
    targetSizeDp: Dp,
    shape: androidx.compose.ui.graphics.Shape,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val seedIdx = (item.title.hashCode() and 0x7FFFFFFF) % STATION_PALETTES.size
    val defaultPair = STATION_PALETTES[seedIdx]
    val cachedPair = STATION_HSV_CACHE[item.key] ?: defaultPair
    val hsvState = remember(item.key) { androidx.compose.runtime.mutableStateOf(cachedPair) }
    val hsvPair = hsvState.value

    LaunchedEffect(item.artworkUrl) {
        if (STATION_HSV_CACHE.containsKey(item.key)) return@LaunchedEffect
        val url = item.artworkUrl.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                com.ikko.aura.ui.components.AlbumArtCache.load(context, android.net.Uri.parse(url), 96, "stpal:${item.key}")
            }.getOrNull()
        } ?: return@LaunchedEffect
        val extracted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            var bestH = defaultPair.first
            var bestS = defaultPair.second
            var bestScore = -1f
            val hsv = FloatArray(3)
            val stepX = (bmp.width / 12).coerceAtLeast(1)
            val stepY = (bmp.height / 12).coerceAtLeast(1)
            for (y in 0 until bmp.height step stepY) {
                for (x in 0 until bmp.width step stepX) {
                    android.graphics.Color.colorToHSV(bmp.getPixel(x, y), hsv)
                    val s = hsv[1]
                    val v = hsv[2]
                    if (v in 0.18f..0.92f && s >= 0.22f) {
                        val score = s * (1f - kotlin.math.abs(v - 0.55f))
                        if (score > bestScore) {
                            bestScore = score
                            bestH = hsv[0]
                            bestS = s.coerceIn(0.45f, 0.88f)
                        }
                    }
                }
            }
            bestH to bestS
        }
        STATION_HSV_CACHE[item.key] = extracted
        hsvState.value = extracted
    }

    val hue = hsvPair.first
    val sat = hsvPair.second
    val gradient = remember(hue, sat) {
        val topColor = Color.hsv(hue, (sat * 0.85f).coerceIn(0.38f, 0.82f), 0.34f)
        val midColor = Color.hsv(hue, sat.coerceIn(0.42f, 0.88f), 0.56f)
        val bottomColor = Color.hsv(hue, sat.coerceIn(0.46f, 0.92f), 0.78f)
        Brush.verticalGradient(listOf(topColor, midColor, bottomColor))
    }

    val multi = item.title.endsWith("et autres artistes")
    val leadArtistName = remember(item.title) { item.title.removeSuffix(" et autres artistes").trim() }
    val leadPhoto = com.ikko.aura.data.rememberArtistImage(leadArtistName)
    val c1ArtistName = remember(item.items) { item.items.getOrNull(1)?.artist?.substringBefore(',')?.trim() }
    val c1Photo = c1ArtistName?.let { com.ikko.aura.data.rememberArtistImage(it) }
    val c2ArtistName = remember(item.items) { item.items.getOrNull(2)?.artist?.substringBefore(',')?.trim() }
    val c2Photo = c2ArtistName?.let { com.ikko.aura.data.rememberArtistImage(it) }

    val covers = remember(item.artworkUrl, item.items) {
        (listOf(item.artworkUrl) + item.items.map { it.artworkUrl })
            .filter { it.isNotBlank() }
            .distinct()
            .take(3)
    }

    val w = targetSizeDp
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(gradient, shape)
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
    ) {
        if (multi && covers.size >= 2) {
            val c0 = covers[0]
            val c1 = covers.getOrElse(1) { c0 }
            val c2 = covers.getOrElse(2) { c1 }
            AlbumArt(
                uri = leadPhoto ?: android.net.Uri.parse(c0),
                contentDescription = item.title,
                shape = CircleShape,
                modifier = Modifier
                    .padding(start = w * 0.065f, top = w * 0.055f)
                    .size(w * 0.56f),
                targetSizeDp = targetSizeDp * 0.56f,
                cacheKey = leadPhoto?.toString() ?: "stc0:$c0",
            )
            AlbumArt(
                uri = c1Photo ?: android.net.Uri.parse(c1),
                contentDescription = null,
                shape = CircleShape,
                modifier = Modifier
                    .padding(start = w * 0.605f, top = w * 0.395f)
                    .size(w * 0.31f),
                targetSizeDp = targetSizeDp * 0.31f,
                cacheKey = c1Photo?.toString() ?: "stc1:$c1",
            )
            AlbumArt(
                uri = c2Photo ?: android.net.Uri.parse(c2),
                contentDescription = null,
                shape = CircleShape,
                modifier = Modifier
                    .padding(start = w * 0.325f, top = w * 0.655f)
                    .size(w * 0.255f),
                targetSizeDp = targetSizeDp * 0.255f,
                cacheKey = c2Photo?.toString() ?: "stc2:$c2",
            )
        } else {
            val c0 = covers.firstOrNull()
            AlbumArt(
                uri = leadPhoto ?: c0?.let(android.net.Uri::parse),
                contentDescription = item.title,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(w * 0.72f),
                targetSizeDp = targetSizeDp * 0.72f,
                cacheKey = leadPhoto?.toString() ?: "stc0:${c0 ?: item.key}",
            )
        }
    }
}

@Composable
private fun StationWaveIcon(color: Color, size: Dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = w * 0.085f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawCircle(color = color, radius = w * 0.095f, center = androidx.compose.ui.geometry.Offset(cx, cy))
        val r1 = w * 0.25f
        drawArc(
            color = color, startAngle = 140f, sweepAngle = 80f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - r1, cy - r1),
            size = androidx.compose.ui.geometry.Size(r1 * 2f, r1 * 2f), style = stroke,
        )
        drawArc(
            color = color, startAngle = -40f, sweepAngle = 80f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - r1, cy - r1),
            size = androidx.compose.ui.geometry.Size(r1 * 2f, r1 * 2f), style = stroke,
        )
        val r2 = w * 0.42f
        drawArc(
            color = color, startAngle = 136f, sweepAngle = 88f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - r2, cy - r2),
            size = androidx.compose.ui.geometry.Size(r2 * 2f, r2 * 2f), style = stroke,
        )
        drawArc(
            color = color, startAngle = -44f, sweepAngle = 88f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - r2, cy - r2),
            size = androidx.compose.ui.geometry.Size(r2 * 2f, r2 * 2f), style = stroke,
        )
    }
}
