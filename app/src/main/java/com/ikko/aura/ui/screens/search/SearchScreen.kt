package com.ikko.aura.ui.screens.search

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.components.backdrop.backdrops.layerBackdrop
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import com.ikko.aura.ui.components.pressScale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.RecentSearchItem
import com.ikko.aura.data.model.Track
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.streamedAlbumRoute
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroText
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.PlayingCoverVeil
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.listTopBlur
import com.ikko.aura.ui.components.rememberPlayerAccent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.RemoteSection
import com.ikko.aura.viewmodel.SearchFilter
import com.ikko.aura.viewmodel.SearchScope
import com.ikko.aura.viewmodel.SearchSource
import com.ikko.aura.viewmodel.SearchViewModel
import kotlin.math.roundToInt

private val Morph = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)
private val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val EaseIn = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * The one clock of the search's own movement, in milliseconds since it opened (or since it started to close): every
 * element reads its place on it, with the delay and duration the board gives it, so that nothing is tuned by eye.
 */
private class SearchTimeline(private val clock: Animatable<Float, *>, val closing: Boolean) {
    /** 0..1 over [dur] ms from [delay] ms, eased by [ease]. */
    fun t(delay: Float, dur: Float, ease: androidx.compose.animation.core.Easing = LinearEasing): Float =
        ease.transform(((clock.value - delay) / dur).coerceIn(0f, 1f))
}

@Composable
fun SearchPanel(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    onDismiss: () -> Unit,
    onOpenPage: () -> Unit = onDismiss,
    modifier: Modifier = Modifier,
    /** Whether the search is on its way out: the board's close is not the open played backwards. */
    closing: Boolean = false,
    /** True while a page opened from Search (or the full-screen player) sits on top of Search. */
    covered: Boolean = false,
    /** How far the field has travelled, 0..1 (440 ms out, 380 back, on the board's curve). */
    progressProvider: () -> Float = { 1f },
    /** Shared jelly state from CommonHeader so the bar's elastic rebound continues unbroken into SearchField. */
    searchBarJelly: com.ikko.aura.ui.components.WispJelly? = null,
    searchViewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val ytm by searchViewModel.ytmState.collectAsStateWithLifecycle()
    val remote by searchViewModel.remoteState.collectAsStateWithLifecycle()
    val unifiedRemote by searchViewModel.unifiedRemoteState.collectAsStateWithLifecycle()
    val unifiedHasMore by searchViewModel.unifiedHasMore.collectAsStateWithLifecycle()
    val unifiedLoadingMore by searchViewModel.unifiedLoadingMore.collectAsStateWithLifecycle()
    val sources by searchViewModel.sources.collectAsStateWithLifecycle()
    val recents by searchViewModel.recents.collectAsStateWithLifecycle()
    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = playerViewModel.uiState.value.let { it.currentTrack?.id to it.isPlaying },
    )
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(SearchScope.ALL) }
    // The results are no longer filtered by kind (they file themselves under it): a filter left from before is let go.
    LaunchedEffect(Unit) { searchViewModel.setFilter(SearchFilter.ALL) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var autoFocused by remember { mutableStateOf(false) }
    LaunchedEffect(closing, covered) {
        if (closing || covered) {
            focusManager.clearFocus()
        } else if (!autoFocused) {
            autoFocused = true
            focusRequester.requestFocus()
        }
    }
    val u = designUnit()
    val density = LocalDensity.current
    val hero = LocalHero.current
    val accent = com.ikko.aura.ui.components.rememberPlayerAccentState()

    val clock = remember { Animatable(0f) }
    LaunchedEffect(closing) {
        clock.snapTo(0f)
        clock.animateTo(900f, tween(900, easing = LinearEasing))
    }
    val timeline = remember(closing) { SearchTimeline(clock, closing) }

    val showLocal = scope != SearchScope.ONLINE
    val showOnline = scope != SearchScope.LOCAL

    // Remembers the exact item the listener tapped (album, artist, track) and keeps Search parked
    // underneath the pushed page so pressing Back smoothly returns right to Search.
    val openItem: (RecentSearchItem) -> Unit = { item ->
        searchViewModel.rememberRecent(item)
        onOpenPage()
    }

    val titleHeroStyle = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = designSp(40f),
        lineHeight = designSp(48f),
    )
    val subHeroStyle = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = designSp(32f),
        lineHeight = designSp(40f),
    )
    val albumCornerPx = with(density) { (u * 24f).toPx() }
    val artistCornerPx = with(density) { (u * 54f).toPx() }

    fun openHeroDestination(
        item: RecentSearchItem,
        heroKey: String,
        coverUri: android.net.Uri?,
        cacheKey: String?,
        coverAnchor: HeroAnchor,
        radiusPx: Float,
        title: String,
        subtitle: String?,
        anyOfKind: Boolean,
        route: String,
    ) {
        if (!hero.begin(
                key = heroKey,
                uri = coverUri,
                cacheKey = cacheKey,
                cover = coverAnchor,
                radiusPx = radiusPx,
                title = coverAnchor to HeroText(title, androidx.compose.ui.geometry.Rect.Zero, titleHeroStyle, Color.White),
                sub = subtitle?.takeIf { it.isNotBlank() }?.let {
                    coverAnchor to HeroText(it, androidx.compose.ui.geometry.Rect.Zero, subHeroStyle, Color(0xFF8B8B95))
                },
                drawCover = false,
                anyOfKind = anyOfKind,
            )
        ) return
        openItem(item)
        navController.navigate(route)
    }

    // What the results do when they arrive: a new set (the first letters typed, a change of scope) comes in one item
    // after the other, 55 ms apart, after 180 ms (100 for a change of scope); a set that is scrolled is just there.
    var resultsEpoch by remember { mutableIntStateOf(0) }
    var resultsEpochAt by remember { mutableStateOf(0L) }
    var resultsBaseDelay by remember { mutableIntStateOf(180) }
    fun newResults(delay: Int) {
        resultsBaseDelay = delay
        resultsEpochAt = SystemClock.uptimeMillis()
        resultsEpoch++
    }
    val resultsOn = query.isNotBlank()
    LaunchedEffect(resultsOn) { if (resultsOn) newResults(180) }
    var lastScope by remember { mutableStateOf(scope) }
    LaunchedEffect(scope) {
        if (scope != lastScope) {
            lastScope = scope
            if (resultsOn) newResults(100)
        }
    }

    val tracksOf = com.ikko.aura.viewmodel.rememberAlbumTracks()
    MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
        // What the search draws (the app's ground and what scrolls on it) is recorded: the bar, fixed above it, reads it through its
        // glass as the results pass under it.
        val ground = com.ikko.aura.ui.components.backdrop.backdrops.rememberLayerBackdrop()
        // The app's ground alone, recorded apart: the switch, which scrolls inside the recording above, reads its glass from this one (what
        // is under it is only the ground: the results start below it).
        val meshGround = com.ikko.aura.ui.components.backdrop.backdrops.rememberLayerBackdrop()
        // Where what scrolls starts: under the bar, with the gap the bar keeps from what follows it.
        val listTop = u * (com.ikko.aura.ui.components.PageHeader.BAR_TOP + com.ikko.aura.ui.components.PageHeader.BAR_HEIGHT + 24f)
        // Where to look: the album page's switch, at the bar's height. It is the first thing of what scrolls, and goes up with it.
        val scopeSwitch: @Composable () -> Unit = {
            ScopeSwitch(
                scope = scope,
                onScope = { scope = it },
                backdrop = meshGround,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = u * 24f).settle(timeline, 0),
            )
        }
        Box(modifier = modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().layerBackdrop(ground)) {
            Box(Modifier.fillMaxSize().layerBackdrop(meshGround)) {
                com.ikko.aura.ui.components.EctoMesh(com.ikko.aura.ui.components.LocalEctoPalette.current, drifting = false)
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = u * 40f - 8.dp),
            ) {

                val localHas = showLocal && uiState.hasResults
                val onlineHas = showOnline && (ytm.active || remote.any { it.hasContent } || unifiedRemote.hasContent)
                val searchState = when {
                    query.isBlank() -> SearchContent.PROMPT
                    !localHas && !onlineHas -> SearchContent.NO_RESULTS
                    else -> SearchContent.RESULTS
                }

                // The recent searches leave in 140 ms (accelerating) at the first letter; what comes has its own entrance.
                AnimatedContent(
                    targetState = searchState,
                    transitionSpec = { fadeIn(tween(1)) togetherWith fadeOut(tween(140, easing = EaseIn)) },
                    label = "search-state",
                ) { state ->
                    when (state) {
                        SearchContent.PROMPT -> if (recents.isEmpty()) {
                            Column(Modifier.fillMaxSize().padding(top = listTop)) {
                            scopeSwitch()
                            Column(
                                modifier = Modifier.fillMaxSize().settle(timeline, 2),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    CupertinoIcons.Search, null,
                                    modifier = Modifier.size(u * 120f).padding(bottom = u * 32f),
                                    tint = AuraColors.TextSecondary,
                                )
                                Text(
                                    text = "Qu'est-ce qu'on écoute ?",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AuraColors.TextPrimary,
                                )
                                Text(
                                    text = "Recherche dans ta bibliothèque et en ligne",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AuraColors.TextSecondary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            }
                        } else {
                            // Scrolls: with the keyboard up there is room for a few entries; extra bottom padding clears the mini player.
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(top = listTop, bottom = LocalPlayerPillHeight.current + 16.dp),
                            ) {
                                scopeSwitch()
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = u * 8f, bottom = u * 12f).settle(timeline, 2),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "Recherches récentes", color = Color(0xFF7F7F89), fontFamily = AuraFontFamily,
                                        fontWeight = FontWeight.Bold, fontSize = designSp(32f), lineHeight = designSp(40f),
                                    )
                                    ClearRecentsText { searchViewModel.clearRecents() }
                                }
                                recents.forEachIndexed { idx, recent ->
                                    val settleMod = Modifier.settle(timeline, 3 + idx)
                                    val chevron: @Composable () -> Unit = {
                                        Icon(CupertinoIcons.ChevronRight, null, tint = Color(0xFF7F7F89), modifier = Modifier.size(u * 40f))
                                    }
                                    when (recent) {
                                        is RecentSearchItem.LocalArtist -> {
                                            val heroKey = "artist:${recent.artistId}"
                                            val anchor = remember(heroKey) { HeroAnchor() }
                                            SearchRow(
                                                modifier = settleMod.heroAnchor(heroKey, anchor),
                                                title = recent.name,
                                                subtitle = "Artiste · Dans ta bibliothèque",
                                                query = "",
                                                accent = accent,
                                                cover = { InitialCover(recent.name) },
                                                trailing = chevron,
                                                onClick = {
                                                    openHeroDestination(
                                                        item = recent,
                                                        heroKey = heroKey,
                                                        coverUri = null,
                                                        cacheKey = null,
                                                        coverAnchor = anchor,
                                                        radiusPx = artistCornerPx,
                                                        title = recent.name,
                                                        subtitle = null,
                                                        anyOfKind = false,
                                                        route = AuraDestination.ArtistPattern.route(recent.artistId.toString()),
                                                    )
                                                },
                                            )
                                        }
                                        is RecentSearchItem.RemoteArtist -> {
                                            val heroKey = "artist:${recent.name}"
                                            val anchor = remember(heroKey) { HeroAnchor() }
                                            SearchRow(
                                                modifier = settleMod.heroAnchor(heroKey, anchor),
                                                title = recent.name,
                                                subtitle = "Artiste · En ligne",
                                                query = "",
                                                accent = accent,
                                                cover = { InitialCover(recent.name) },
                                                trailing = chevron,
                                                onClick = {
                                                    openHeroDestination(
                                                        item = recent,
                                                        heroKey = heroKey,
                                                        coverUri = null,
                                                        cacheKey = null,
                                                        coverAnchor = anchor,
                                                        radiusPx = artistCornerPx,
                                                        title = recent.name,
                                                        subtitle = null,
                                                        anyOfKind = true,
                                                        route = AuraDestination.RemoteArtistPattern.route(recent.sourceId, recent.name),
                                                    )
                                                },
                                            )
                                        }
                                        is RecentSearchItem.LocalAlbum -> {
                                            val heroKey = "album:${recent.albumId}"
                                            val anchor = remember(heroKey) { HeroAnchor() }
                                            val coverUri = recent.artworkUri?.let(android.net.Uri::parse)
                                            SearchRow(
                                                modifier = settleMod.heroAnchor(heroKey, anchor),
                                                title = recent.title,
                                                subtitle = if (recent.artist.isNotBlank()) "Album · ${recent.artist}" else "Album",
                                                query = "",
                                                accent = accent,
                                                cover = { RowCover(coverUri, recent.albumId.toString()) },
                                                trailing = chevron,
                                                onClick = {
                                                    openHeroDestination(
                                                        item = recent,
                                                        heroKey = heroKey,
                                                        coverUri = coverUri,
                                                        cacheKey = recent.albumId.toString(),
                                                        coverAnchor = anchor,
                                                        radiusPx = albumCornerPx,
                                                        title = recent.title,
                                                        subtitle = recent.artist,
                                                        anyOfKind = false,
                                                        route = AuraDestination.AlbumPattern.route(recent.albumId.toString()),
                                                    )
                                                },
                                                onLongClick = {
                                                    searchViewModel.resolveLocalAlbum(recent.albumId)?.let { album ->
                                                        menu.show(LibraryContextTarget.AlbumTarget(album, tracksOf(album.id)))
                                                    }
                                                },
                                            )
                                        }
                                        is RecentSearchItem.RemoteAlbum -> {
                                            val heroKey = "album:${recent.remoteId}"
                                            val anchor = remember(heroKey) { HeroAnchor() }
                                            val coverUri = recent.thumbnailUrl?.let(android.net.Uri::parse)
                                            SearchRow(
                                                modifier = settleMod.heroAnchor(heroKey, anchor),
                                                title = recent.title,
                                                subtitle = if (recent.artist.isNotBlank()) "Album · ${recent.artist}" else "Album · En ligne",
                                                query = "",
                                                accent = accent,
                                                cover = { RowCover(coverUri, "ytmalbum:${recent.remoteId}") },
                                                trailing = chevron,
                                                onClick = {
                                                    openHeroDestination(
                                                        item = recent,
                                                        heroKey = heroKey,
                                                        coverUri = coverUri,
                                                        cacheKey = "ytmalbum:${recent.remoteId}",
                                                        coverAnchor = anchor,
                                                        radiusPx = albumCornerPx,
                                                        title = recent.title,
                                                        subtitle = recent.artist,
                                                        anyOfKind = true,
                                                        route = streamedAlbumRoute(recent.remoteId, online = true),
                                                    )
                                                },
                                                onLongClick = {
                                                    menu.show(LibraryContextTarget.RemoteAlbumTarget(recent.remoteId, recent.title, recent.artist, recent.thumbnailUrl))
                                                },
                                            )
                                        }
                                        is RecentSearchItem.TrackEntry -> {
                                            val isCurrent by remember(recent.id) {
                                                androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == recent.id }
                                            }
                                            val isPlaying by remember(recent.id) {
                                                androidx.compose.runtime.derivedStateOf {
                                                    val np = nowPlayingProvider()
                                                    np.first == recent.id && np.second
                                                }
                                            }
                                            val subtitle = buildString {
                                                append("Titre")
                                                if (recent.artist.isNotBlank()) append(" · ").append(recent.artist)
                                                if (recent.sourceLabel.isNotBlank() && recent.sourceLabel != "Bibliothèque") {
                                                    append(" · ").append(recent.sourceLabel)
                                                }
                                            }
                                            SearchRow(
                                                modifier = settleMod,
                                                title = recent.title,
                                                subtitle = subtitle,
                                                query = "",
                                                accent = accent,
                                                isCurrent = isCurrent,
                                                cover = {
                                                    RowCover(
                                                        uri = recent.artworkUri?.let(android.net.Uri::parse),
                                                        cacheKey = recent.albumId.toString(),
                                                        isCurrent = isCurrent,
                                                        isPlaying = isPlaying,
                                                        accent = accent.value,
                                                    )
                                                },
                                                trailing = chevron,
                                                onClick = {
                                                    val track = searchViewModel.resolveTrack(recent)
                                                    openItem(recent)
                                                    playerViewModel.playQueue(listOf(track), 0)
                                                    navController.navigate(AuraDestination.NowPlaying.route)
                                                },
                                                onLongClick = { menu.show(searchViewModel.resolveTrack(recent)) },
                                            )
                                        }
                                        is RecentSearchItem.Query -> Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(u * 114f)
                                                .then(settleMod)
                                                .pressScale(
                                                    pressedScale = 0.965f,
                                                    highlightAlpha = com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA,
                                                    highlightRadius = com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS,
                                                    highlightInsetY = 2.dp,
                                                )
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                ) { query = recent.query; searchViewModel.setQuery(recent.query) }
                                                .padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(u * 28f),
                                        ) {
                                            Icon(CupertinoIcons.ClockFilled, null, tint = Color(0xFF7F7F89), modifier = Modifier.size(u * 44f))
                                            Text(
                                                recent.query, color = Color.White, fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
                                                fontSize = designSp(38f), lineHeight = designSp(46f), maxLines = 1,
                                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                            )
                                            chevron()
                                        }
                                    }
                                }
                            }
                        }
                        SearchContent.NO_RESULTS -> Column(Modifier.fillMaxSize().padding(top = listTop)) {
                            scopeSwitch()
                            Column(
                            modifier = Modifier.fillMaxSize().resultRise(0, resultsEpoch, resultsEpochAt, resultsBaseDelay),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                CupertinoIcons.Search, null,
                                modifier = Modifier.size(u * 120f).padding(bottom = u * 32f),
                                tint = AuraColors.TextSecondary.copy(alpha = 0.5f),
                            )
                            Text(
                                text = "Aucun résultat",
                                style = MaterialTheme.typography.titleMedium,
                                color = AuraColors.TextPrimary,
                            )
                            Text(
                                text = "pour « $query »",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AuraColors.TextSecondary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        }
                        SearchContent.RESULTS -> {
                            @Composable fun Modifier.rise(n: Int) = resultRise(n, resultsEpoch, resultsEpochAt, resultsBaseDelay)
                            val keepIcon: @Composable (Track) -> (@Composable () -> Unit) = { track ->
                                {
                                    val kept = track.id in ytm.saved
                                    Box(
                                        Modifier
                                            .size(u * 76f)
                                            .clip(CircleShape)
                                            .background(Color.Transparent)
                                            .clickable { if (kept) searchViewModel.removeYtm(track) else searchViewModel.saveYtm(track) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        androidx.compose.animation.AnimatedContent(
                                            targetState = kept,
                                            transitionSpec = {
                                                (androidx.compose.animation.fadeIn(tween(180)) +
                                                    androidx.compose.animation.scaleIn(
                                                        androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 520f),
                                                        initialScale = 0.78f,
                                                    ))
                                                    .togetherWith(
                                                        androidx.compose.animation.fadeOut(tween(110)) +
                                                            androidx.compose.animation.scaleOut(tween(110), targetScale = 0.82f),
                                                    )
                                            },
                                            contentAlignment = Alignment.Center,
                                            label = "search-keep-state",
                                        ) { isKept ->
                                            Icon(
                                                if (isKept) CupertinoIcons.Check else CupertinoIcons.ArrowDownCircle,
                                                contentDescription = if (isKept) "Retirer de la bibliothèque" else "Ajouter à la bibliothèque",
                                                tint = if (isKept) accent.value else Color.White,
                                                modifier = Modifier.size(u * 44f),
                                            )
                                        }
                                    }
                                }
                            }
                            // The results file themselves under what they are: the artists, then the albums, then the songs, each under its title. In
                            // each, what is in the library first, then what was found online (the switch above says which of the two are searched).
                            val localArtists = if (showLocal) uiState.artists else emptyList()
                            val localAlbums = if (showLocal) uiState.albums else emptyList()
                            val localTracks = if (showLocal) uiState.tracks else emptyList()
                            val online = unifiedRemote
                            val onlineArtists = if (showOnline) online.artists.take(5) else emptyList()
                            val onlineAlbums = if (showOnline) online.albums else emptyList()
                            val onlineSongs = if (showOnline) online.songs else emptyList()
                            val onlineLoading = showOnline && online.loading
                            val onlineError = showOnline && online.error
                            val resultsState = rememberLazyListState()
                            LazyColumn(
                                state = resultsState,
                                modifier = Modifier.fillMaxWidth().listTopBlur(resultsState),
                                contentPadding = PaddingValues(top = listTop, bottom = LocalPlayerPillHeight.current + 12.dp),
                            ) {
                                item(key = "scope", contentType = "scope") { scopeSwitch() }
                                if (localArtists.isNotEmpty() || onlineArtists.isNotEmpty()) {
                                    item(key = "section_artists", contentType = "group_label") { GroupLabel("Artistes", Modifier.rise(0)) }
                                    itemsIndexed(localArtists, key = { _, a -> "artist_${a.id}" }, contentType = { _, _ -> "artist" }) { n, artist ->
                                        val heroKey = "artist:${artist.id}"
                                        val anchor = remember(heroKey) { HeroAnchor() }
                                        SearchRow(
                                            modifier = Modifier.animateItem().rise(n).heroAnchor(heroKey, anchor),
                                            title = artist.name, subtitle = "Dans ta bibliothèque", query = query, accent = accent,
                                            cover = { InitialCover(artist.name) },
                                            onClick = {
                                                openHeroDestination(
                                                    item = RecentSearchItem.fromLocalArtist(artist),
                                                    heroKey = heroKey,
                                                    coverUri = null,
                                                    cacheKey = null,
                                                    coverAnchor = anchor,
                                                    radiusPx = artistCornerPx,
                                                    title = artist.name,
                                                    subtitle = null,
                                                    anyOfKind = false,
                                                    route = AuraDestination.ArtistPattern.route(artist.id.toString()),
                                                )
                                            },
                                        )
                                    }
                                    itemsIndexed(onlineArtists, key = { _, n -> "rs_artist_${online.sourceId}_$n" }, contentType = { _, _ -> "remote_artist" }) { n, name ->
                                        val heroKey = "artist:$name"
                                        val anchor = remember(heroKey) { HeroAnchor() }
                                        SearchRow(
                                            modifier = Modifier.rise(localArtists.size + n).heroAnchor(heroKey, anchor),
                                            title = name, subtitle = "En ligne", query = query, accent = accent,
                                            cover = { InitialCover(name) },
                                            onClick = {
                                                openHeroDestination(
                                                    item = RecentSearchItem.fromRemoteArtist(online.sourceId, name),
                                                    heroKey = heroKey,
                                                    coverUri = null,
                                                    cacheKey = null,
                                                    coverAnchor = anchor,
                                                    radiusPx = artistCornerPx,
                                                    title = name,
                                                    subtitle = null,
                                                    anyOfKind = true,
                                                    route = AuraDestination.RemoteArtistPattern.route(online.sourceId, name),
                                                )
                                            },
                                        )
                                    }
                                }
                                if (localAlbums.isNotEmpty() || onlineAlbums.isNotEmpty()) {
                                    item(key = "section_albums", contentType = "group_label") { GroupLabel("Albums", Modifier.rise(0)) }
                                    itemsIndexed(localAlbums, key = { _, a -> "album_${a.id}" }, contentType = { _, _ -> "album" }) { n, album ->
                                        val heroKey = "album:${album.id}"
                                        val anchor = remember(heroKey) { HeroAnchor() }
                                        SearchRow(
                                            modifier = Modifier.animateItem().rise(n).heroAnchor(heroKey, anchor),
                                            title = album.title, subtitle = album.artist, query = query, accent = accent,
                                            cover = { RowCover(album.artworkUri, album.id.toString()) },
                                            onClick = {
                                                openHeroDestination(
                                                    item = RecentSearchItem.fromLocalAlbum(album),
                                                    heroKey = heroKey,
                                                    coverUri = album.artworkUri,
                                                    cacheKey = album.id.toString(),
                                                    coverAnchor = anchor,
                                                    radiusPx = albumCornerPx,
                                                    title = album.title,
                                                    subtitle = album.artist,
                                                    anyOfKind = false,
                                                    route = AuraDestination.AlbumPattern.route(album.id.toString()),
                                                )
                                            },
                                            onLongClick = { menu.show(LibraryContextTarget.AlbumTarget(album, tracksOf(album.id))) },
                                        )
                                    }
                                    itemsIndexed(onlineAlbums, key = { _, a -> "rs_album_${a.id}" }, contentType = { _, _ -> "remote_album" }) { n, album: YtmAlbumRef ->
                                        val heroKey = "album:${album.id}"
                                        val anchor = remember(heroKey) { HeroAnchor() }
                                        val coverUri = album.thumbnailUrl?.let(android.net.Uri::parse)
                                        SearchRow(
                                            modifier = Modifier.rise(localAlbums.size + n).heroAnchor(heroKey, anchor),
                                            title = album.title, subtitle = "${album.artist} · En ligne", query = query, accent = accent,
                                            cover = { RowCover(coverUri, "ytmalbum:${album.id}") },
                                            onClick = {
                                                openHeroDestination(
                                                    item = RecentSearchItem.fromRemoteAlbum(album),
                                                    heroKey = heroKey,
                                                    coverUri = coverUri,
                                                    cacheKey = "ytmalbum:${album.id}",
                                                    coverAnchor = anchor,
                                                    radiusPx = albumCornerPx,
                                                    title = album.title,
                                                    subtitle = album.artist,
                                                    anyOfKind = true,
                                                    route = streamedAlbumRoute(album.id, online = true),
                                                )
                                            },
                                            onLongClick = {
                                                menu.show(LibraryContextTarget.RemoteAlbumTarget(album.id, album.title, album.artist, album.thumbnailUrl))
                                            },
                                        )
                                    }
                                }
                                if (localTracks.isNotEmpty() || onlineSongs.isNotEmpty() || onlineLoading || onlineError) {
                                    item(key = "section_tracks", contentType = "group_label") { GroupLabel("Titres", Modifier.rise(0)) }
                                    itemsIndexed(localTracks, key = { _, t -> "track_${t.id}" }, contentType = { _, _ -> "track" }) { index, track ->
                                        val isCurrent by remember(track.id) {
                                            androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == track.id }
                                        }
                                        val isPlaying by remember(track.id) {
                                            androidx.compose.runtime.derivedStateOf {
                                                val np = nowPlayingProvider()
                                                np.first == track.id && np.second
                                            }
                                        }
                                        SearchRow(
                                            modifier = Modifier.animateItem().rise(index),
                                            title = track.title, subtitle = track.artist, query = query, accent = accent,
                                            isCurrent = isCurrent,
                                            cover = {
                                                RowCover(
                                                    uri = track.artworkUri,
                                                    cacheKey = track.albumId.toString(),
                                                    isCurrent = isCurrent,
                                                    isPlaying = isPlaying,
                                                    accent = accent.value,
                                                )
                                            },
                                            onClick = {
                                                openItem(RecentSearchItem.fromTrack(track, "Bibliothèque"))
                                                playerViewModel.playQueue(localTracks, index)
                                                navController.navigate(AuraDestination.NowPlaying.route)
                                            },
                                            onLongClick = { menu.show(track) },
                                        )
                                    }
                                    if (onlineLoading) item(key = "rs_loading_${online.sourceId}", contentType = "note") { YtmNote("Recherche en ligne…") }
                                    if (onlineError) item(key = "rs_error_${online.sourceId}", contentType = "note") {
                                        YtmNote(if (online.sourceId == "unified") "Aucune source ne répond. Es-tu hors ligne ?" else "${online.name} ne répond pas")
                                    }
                                    itemsIndexed(onlineSongs, key = { _, track -> "rs_song_${track.id}" }, contentType = { _, _ -> "remote_song" }) { index, track ->
                                        val sourceLabel = sourceLabelOf(track, sources)
                                        val isCurrent by remember(track.id) {
                                            androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == track.id }
                                        }
                                        val isPlaying by remember(track.id) {
                                            androidx.compose.runtime.derivedStateOf {
                                                val np = nowPlayingProvider()
                                                np.first == track.id && np.second
                                            }
                                        }
                                        SearchRow(
                                            modifier = Modifier.animateItem().rise(localTracks.size + index),
                                            title = track.title,
                                            subtitle = "${track.artist} · $sourceLabel",
                                            query = query, accent = accent,
                                            isCurrent = isCurrent,
                                            cover = {
                                                RowCover(
                                                    uri = track.artworkUri,
                                                    cacheKey = track.albumId.toString(),
                                                    isCurrent = isCurrent,
                                                    isPlaying = isPlaying,
                                                    accent = accent.value,
                                                )
                                            },
                                            onClick = {
                                                openItem(RecentSearchItem.fromTrack(track, sourceLabel))
                                                playerViewModel.playQueue(onlineSongs, index)
                                                navController.navigate(AuraDestination.NowPlaying.route)
                                            },
                                            onLongClick = { menu.show(track) },
                                            trailing = keepIcon(track),
                                        )
                                    }
                                }
                                if (showOnline && unifiedHasMore) {
                                    item(key = "more", contentType = "more") {
                                        Text(
                                            text = if (unifiedLoadingMore) "Chargement…" else "Afficher plus de résultats",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = AuraColors.TextPrimary,
                                            modifier = Modifier
                                                .padding(vertical = 10.dp)
                                                .clip(RoundedCornerShape(100))
                                                .background(AuraColors.TextPrimary.copy(alpha = 0.15f))
                                                .clickable(enabled = !unifiedLoadingMore, onClick = searchViewModel::loadMoreYtm)
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
            // What the bar says while empty depends on where it looks.
            val onlineNames = sources.filter { it.enabled }.joinToString(", ") { it.name }
            val placeholder = when (scope) {
                SearchScope.LOCAL -> "Dans ta bibliothèque"
                SearchScope.ONLINE -> if (onlineNames.isEmpty()) "Rechercher en ligne" else "Rechercher sur $onlineNames"
                SearchScope.ALL -> "Titres, albums, artistes"
            }
            Box(
                Modifier.padding(start = u * 40f, end = u * 40f, top = u * com.ikko.aura.ui.components.PageHeader.BAR_TOP),
            ) {
                SearchField(
                    query = query,
                    onQuery = { query = it; searchViewModel.setQuery(it) },
                    onClose = onDismiss,
                    progressProvider = progressProvider,
                    timeline = timeline,
                    placeholder = placeholder,
                    focusRequester = focusRequester,
                    accent = accent,
                    backdrop = ground,
                    jelly = searchBarJelly,
                )
            }
        }
    }
}

private enum class SearchContent { PROMPT, NO_RESULTS, RESULTS }

/** Which source a streamed result came from, read from the id (`jiosaavn:…`, `ytm:…`, an added source's own prefix). */
private fun sourceLabelOf(track: Track, sources: List<SearchSource>): String {
    val prefix = track.id.substringBefore(':', "")
    return when {
        prefix.isEmpty() -> "Bibliothèque"
        prefix == "jiosaavn" -> "JioSaavn"
        prefix == "ytm" -> "YouTube Music"
        else -> sources.firstOrNull { it.id == prefix }?.name ?: if (YtmLibrary.isStreamed(track)) "En ligne" else "Bibliothèque"
    }
}

@Composable
private fun ClearRecentsText(onClick: () -> Unit) {
    Text(
        "Effacer", color = rememberPlayerAccent(), fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
        fontSize = designSp(32f), lineHeight = designSp(40f),
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null,
            onClick = onClick,
        ),
    )
}

/** One result: a cover, the name with the letters typed in the accent, and what it is. */
@Composable
private fun SearchRow(
    title: String,
    subtitle: String,
    query: String,
    accent: androidx.compose.runtime.State<Color>,
    cover: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val u = designUnit()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(u * 124f)
            .pressScale(
                pressedScale = 0.965f,
                highlightAlpha = com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA,
                highlightRadius = com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS,
                highlightInsetY = 2.dp,
            )
            .then(
                if (onLongClick == null) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                else Modifier.combinedClickableCompat(interaction, onClick, onLongClick),
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 26f),
    ) {
        Box(Modifier.size(u * 108f)) { cover() }
        Column(Modifier.weight(1f)) {
            SearchRowTitle(title = title, query = query, accent = accent, isCurrent = isCurrent)
            Text(
                text = subtitle, color = Color(0xFF8B8B95), fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold,
                fontSize = designSp(32f), lineHeight = designSp(40f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun SearchRowTitle(
    title: String,
    query: String,
    accent: androidx.compose.runtime.State<Color>,
    isCurrent: Boolean = false,
) {
    val q = query.trim()
    val hasMatch = q.isNotEmpty() && title.contains(q, ignoreCase = true)
    val matchColor = if (hasMatch) accent.value else Color.Unspecified
    val highlighted = remember(title, q, matchColor) { highlight(title, q, matchColor) }
    Text(
        text = highlighted,
        color = if (isCurrent) lerp(accent.value, Color.White, 0.25f) else Color.White,
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = designSp(40f),
        lineHeight = designSp(48f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
): Modifier = this.combinedClickable(
    interactionSource = interactionSource,
    indication = null,
    onClick = onClick,
    onLongClick = onLongClick,
)

private fun highlight(text: String, query: String, accent: Color) = buildAnnotatedString {
    val q = query.trim()
    val i = if (q.isEmpty()) -1 else text.indexOf(q, ignoreCase = true)
    if (i < 0) {
        append(text)
    } else {
        append(text.substring(0, i))
        withStyle(SpanStyle(color = accent)) { append(text.substring(i, i + q.length)) }
        append(text.substring(i + q.length))
    }
}

/** A result's cover, in the shape of every cover of the app's lists (the library's rows): the same corners, albums and songs alike. */
@Composable
private fun RowCover(
    uri: android.net.Uri?,
    cacheKey: String,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    accent: Color = Color.White,
) {
    val u = designUnit()
    val shape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    Box(Modifier.fillMaxSize().clip(shape)) {
        AlbumArt(
            uri = uri,
            contentDescription = null,
            shape = shape,
            modifier = Modifier.fillMaxSize(),
            targetSizeDp = u * 108f,
            cacheKey = cacheKey,
        )
        if (isCurrent) {
            PlayingCoverVeil(
                color = accent,
                isPlaying = isPlaying,
                width = 24.dp,
                height = 19.dp,
                barWidth = 2.6.dp,
            )
        }
    }
}

@Composable
private fun InitialCover(name: String) {
    Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF1F1F27)), contentAlignment = Alignment.Center) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
            color = Color(0xFFC4C4CD), fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold,
            fontSize = designSp(44f),
        )
        com.ikko.aura.data.rememberArtistImage(name)?.let { photo ->
            com.ikko.aura.ui.components.AlbumArt(
                uri = photo, contentDescription = name, shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                modifier = Modifier.fillMaxSize(), targetSizeDp = 64.dp, cacheKey = photo.toString(),
            )
        }
    }
}




/**
 * The search field: Home's bar carried over, the same glass (the buttons' lens, rim and light), its 16 dp corners, its height and its
 * place. A magnifier where Home has the mascot; "Rechercher" gives way to what the bar says once open, and a cross empties it.
 */
@Composable
private fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    progressProvider: () -> Float,
    timeline: SearchTimeline,
    placeholder: String,
    focusRequester: FocusRequester,
    accent: androidx.compose.runtime.State<Color>,
    /** What the glass reads: the search's own ground and results, recorded under the bar. */
    backdrop: com.ikko.aura.ui.components.backdrop.Backdrop,
    /** Shared jelly state from CommonHeader so the tap rebound never snaps when SearchField takes over. */
    jelly: com.ikko.aura.ui.components.WispJelly? = null,
) {
    val u = designUnit()
    val closing = timeline.closing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(u * com.ikko.aura.ui.components.PageHeader.BAR_HEIGHT)
            .wispGlass(RoundedCornerShape(16.dp), jelly = jelly, backdrop = backdrop)
            .padding(start = u * com.ikko.aura.ui.components.PageHeader.BAR_CONTENT_START, end = u * 8f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Where Home's mascot is, the same size.
        Box(Modifier.size(u * 60f), contentAlignment = Alignment.Center) {
            Icon(CupertinoIcons.Search, null, tint = Color.White, modifier = Modifier.size(u * 48f))
        }
        Spacer(Modifier.width(u * 22f))
        Box(
            Modifier
                .weight(1f)
                .graphicsLayer {
                    // Fade all field text (placeholder or typed query) out completely before SearchOverlay turns translucent,
                    // so it never overlaps CommonHeader's phrase underneath during close.
                    alpha = if (closing) 1f - timeline.t(0f, 110f) else 1f
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Home's phrase: its face, its size.
            val style = TextStyle(
                fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold,
                fontSize = designSp(40f), lineHeight = designSp(48f), letterSpacing = designSp(40f * -0.02f), color = Color.White,
            )
            val hint = style.copy(color = Color.White.copy(alpha = 0.5f))
            if (query.isEmpty()) {
                AnimatedContent(
                    targetState = placeholder,
                    transitionSpec = { fadeIn(tween(180, delayMillis = 100)) togetherWith fadeOut(tween(90)) },
                    label = "search-placeholder",
                    modifier = Modifier.graphicsLayer {
                        // Enter only after SearchOverlay covers CommonHeader so the two texts never overlap on open either.
                        alpha = if (closing) 1f else timeline.t(110f, 180f)
                    },
                ) { text -> Text(text, style = hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            SearchCursorTextField(
                query = query,
                onQuery = onQuery,
                focusRequester = focusRequester,
                style = style,
                accent = accent,
            )
        }
        // The clear cross comes in 200 ms (after 60) with the first letter, where Home has the profile's orb.
        val clearAlpha = remember { Animatable(0f) }
        LaunchedEffect(query.isNotEmpty()) {
            if (query.isNotEmpty()) {
                delay(60)
                clearAlpha.animateTo(1f, tween(200))
            } else {
                clearAlpha.animateTo(0f, tween(120))
            }
        }
        Box(
            Modifier
                .size(u * 80f)
                .graphicsLayer { alpha = clearAlpha.value * (if (closing) 1f - timeline.t(0f, 110f) else 1f) }
                .clip(CircleShape)
                .clickable(enabled = query.isNotEmpty()) { onQuery("") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(CupertinoIcons.Close, "Effacer", tint = Color.White, modifier = Modifier.size(u * 46f))
        }
    }
}

/** Local / En ligne / Tout: the app's segmented switch (see [com.ikko.aura.ui.components.GlassSegmentedSwitch]), at the search bar's height. */
@Composable
private fun ScopeSwitch(
    scope: SearchScope,
    onScope: (SearchScope) -> Unit,
    /** What its glass reads: the app's ground under the search, recorded on its own. */
    backdrop: com.ikko.aura.ui.components.backdrop.Backdrop,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val options = SCOPE_OPTIONS
    com.ikko.aura.ui.components.GlassSegmentedSwitch(
        labels = remember(options) { options.map { it.second } },
        selected = options.indexOfFirst { it.first == scope }.coerceAtLeast(0),
        onSelect = { onScope(options[it].first) },
        height = u * com.ikko.aura.ui.components.PageHeader.BAR_HEIGHT,
        modifier = modifier,
        backdrop = backdrop,
    )
}

@Composable
private fun SearchCursorTextField(
    query: String,
    onQuery: (String) -> Unit,
    focusRequester: FocusRequester,
    style: TextStyle,
    accent: androidx.compose.runtime.State<Color>,
) {
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(accent.value),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    )
}


private fun androidx.compose.ui.graphics.GraphicsLayerScope.rise(
    t: (Float, Float, androidx.compose.animation.core.Easing) -> Float,
    index: Int,
    unitPx: Float,
) {
    val p = t(180f + index * 45f, 320f, EaseOut)
    alpha = p
    translationY = 16f * unitPx * (1f - p)
}


/**
 * An item that comes in once the search is open: it rises 20 px and appears in 360 ms (decelerating), [index] steps of
 * 40 ms after 160 ms; going out it leaves in 120 ms, 10 px down, all together.
 */
private fun Modifier.settle(timeline: SearchTimeline, index: Int): Modifier = this.graphicsLayer {
    val unit = density * 0.4f
    if (timeline.closing) {
        val t = timeline.t(0f, 120f, EaseIn)
        alpha = 1f - t
        translationY = 10f * unit * t
    } else {
        val t = timeline.t(160f + 40f * index, 360f, EaseOut)
        alpha = t
        translationY = 20f * unit * (1f - t)
    }
}

/** Search results appear immediately without artificial stagger delay. */
@Composable
private fun Modifier.resultRise(
    @Suppress("UNUSED_PARAMETER") index: Int,
    @Suppress("UNUSED_PARAMETER") epoch: Int,
    @Suppress("UNUSED_PARAMETER") epochAt: Long,
    @Suppress("UNUSED_PARAMETER") baseDelay: Int,
): Modifier = this

@Composable
private fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Color(0xFF7F7F89),
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = designSp(32f),
        lineHeight = designSp(40f),
        modifier = modifier.padding(horizontal = 8.dp, vertical = 8.dp).padding(top = 8.dp),
    )
}

@Composable
private fun YtmNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = AuraColors.TextSecondary,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
    )
}

/** The three scopes of the selector, made once rather than on every recomposition of it. */
private val SCOPE_OPTIONS = listOf(SearchScope.LOCAL to "Local", SearchScope.ONLINE to "En ligne", SearchScope.ALL to "Tout")
