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
import com.ikko.aura.data.model.Track
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.streamedAlbumRoute
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.listTopBlur
import com.ikko.aura.ui.components.rememberPlayerAccent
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
    onNavigate: () -> Unit,
    modifier: Modifier = Modifier,
    /** Whether the search is on its way out: the board's close is not the open played backwards. */
    closing: Boolean = false,
    /** How far the field has travelled, 0..1 (440 ms out, 380 back, on the board's curve). */
    progressProvider: () -> Float = { 1f },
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
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(SearchScope.ALL) }
    // The results are no longer filtered by kind (they file themselves under it): a filter left from before is let go.
    LaunchedEffect(Unit) { searchViewModel.setFilter(SearchFilter.ALL) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(closing) {
        if (closing) focusManager.clearFocus() else focusRequester.requestFocus()
    }
    val u = designUnit()
    val accent = com.ikko.aura.ui.components.rememberPlayerAccentState()

    val clock = remember { Animatable(0f) }
    LaunchedEffect(closing) {
        clock.snapTo(0f)
        clock.animateTo(900f, tween(900, easing = LinearEasing))
    }
    val timeline = remember(closing) { SearchTimeline(clock, closing) }

    val showLocal = scope != SearchScope.ONLINE
    val showOnline = scope != SearchScope.LOCAL

    // A search the listener acted on is one worth coming back to: remembered on leaving a result.
    val leave: () -> Unit = {
        searchViewModel.rememberQuery(query)
        onNavigate()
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
                modifier = Modifier.fillMaxWidth().padding(bottom = u * 24f).settle(timeline, 0),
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
                    .padding(start = u * 40f, end = u * 40f),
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
                            // Scrolls: with the keyboard up there is room for a line or two only.
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = listTop)) {
                                scopeSwitch()
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = u * 8f, bottom = u * 12f).settle(timeline, 2),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "Recherches récentes", color = Color(0xFF7F7F89), fontFamily = AuraFontFamily,
                                        fontWeight = FontWeight.Bold, fontSize = designSp(32f), lineHeight = designSp(40f),
                                    )
                                    ClearRecentsText { searchViewModel.clearRecents() }
                                }
                                recents.forEachIndexed { idx, recent ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(u * 114f)
                                            .settle(timeline, 3 + idx)
                                            .clickable { query = recent; searchViewModel.setQuery(recent) },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(u * 28f),
                                    ) {
                                        Icon(CupertinoIcons.ClockFilled, null, tint = Color(0xFF7F7F89), modifier = Modifier.size(u * 44f))
                                        Text(
                                            recent, color = Color.White, fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
                                            fontSize = designSp(38f), lineHeight = designSp(46f), maxLines = 1,
                                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                        )
                                        Icon(CupertinoIcons.ChevronRight, null, tint = Color(0xFF7F7F89), modifier = Modifier.size(u * 40f))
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
                                        SearchRow(
                                            modifier = Modifier.animateItem().rise(n),
                                            title = artist.name, subtitle = "Dans ta bibliothèque", query = query, accent = accent,
                                            cover = { InitialCover(artist.name) },
                                            onClick = {
                                                leave()
                                                navController.navigate(AuraDestination.ArtistPattern.route(artist.id.toString()))
                                            },
                                        )
                                    }
                                    itemsIndexed(onlineArtists, key = { _, n -> "rs_artist_${online.sourceId}_$n" }, contentType = { _, _ -> "remote_artist" }) { n, name ->
                                        SearchRow(
                                            modifier = Modifier.rise(localArtists.size + n),
                                            title = name, subtitle = "En ligne", query = query, accent = accent,
                                            cover = { InitialCover(name) },
                                            onClick = {
                                                leave()
                                                navController.navigate(AuraDestination.RemoteArtistPattern.route(online.sourceId, name))
                                            },
                                        )
                                    }
                                }
                                if (localAlbums.isNotEmpty() || onlineAlbums.isNotEmpty()) {
                                    item(key = "section_albums", contentType = "group_label") { GroupLabel("Albums", Modifier.rise(0)) }
                                    itemsIndexed(localAlbums, key = { _, a -> "album_${a.id}" }, contentType = { _, _ -> "album" }) { n, album ->
                                        SearchRow(
                                            modifier = Modifier.animateItem().rise(n),
                                            title = album.title, subtitle = album.artist, query = query, accent = accent,
                                            cover = { RowCover(album.artworkUri, album.id.toString(), 30f) },
                                            onClick = {
                                                leave()
                                                navController.navigate(AuraDestination.AlbumPattern.route(album.id.toString()))
                                            },
                                            onLongClick = { menu.show(LibraryContextTarget.AlbumTarget(album, tracksOf(album.id))) },
                                        )
                                    }
                                    itemsIndexed(onlineAlbums, key = { _, a -> "rs_album_${a.id}" }, contentType = { _, _ -> "remote_album" }) { n, album: YtmAlbumRef ->
                                        SearchRow(
                                            modifier = Modifier.rise(localAlbums.size + n),
                                            title = album.title, subtitle = "${album.artist} · En ligne", query = query, accent = accent,
                                            cover = { RowCover(album.thumbnailUrl?.let(android.net.Uri::parse), "ytmalbum:${album.id}", 30f) },
                                            onClick = {
                                                leave()
                                                navController.navigate(streamedAlbumRoute(album.id, online = true))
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
                                        SearchRow(
                                            modifier = Modifier.animateItem().rise(index),
                                            title = track.title, subtitle = track.artist, query = query, accent = accent,
                                            cover = { RowCover(track.artworkUri, track.albumId.toString(), 22f) },
                                            onClick = {
                                                leave()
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
                                        SearchRow(
                                            modifier = Modifier.animateItem().rise(localTracks.size + index),
                                            title = track.title,
                                            subtitle = "${track.artist} · ${sourceLabelOf(track, sources)}",
                                            query = query, accent = accent,
                                            cover = { RowCover(track.artworkUri, track.albumId.toString(), 22f) },
                                            onClick = {
                                                leave()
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
                    onClose = onNavigate,
                    progressProvider = progressProvider,
                    timeline = timeline,
                    placeholder = placeholder,
                    focusRequester = focusRequester,
                    accent = accent,
                    backdrop = ground,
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
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val u = designUnit()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(u * 124f)
            .then(
                if (onLongClick == null) Modifier.clickable(onClick = onClick)
                else Modifier.combinedClickableCompat(onClick, onLongClick),
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 26f),
    ) {
        Box(Modifier.size(u * 108f)) { cover() }
        Column(Modifier.weight(1f)) {
            SearchRowTitle(title = title, query = query, accent = accent)
            Text(
                text = subtitle, color = Color(0xFF8B8B95), fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold,
                fontSize = designSp(32f), lineHeight = designSp(40f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun SearchRowTitle(title: String, query: String, accent: androidx.compose.runtime.State<Color>) {
    val q = query.trim()
    val hasMatch = q.isNotEmpty() && title.contains(q, ignoreCase = true)
    val matchColor = if (hasMatch) accent.value else Color.Unspecified
    val highlighted = remember(title, q, matchColor) { highlight(title, q, matchColor) }
    Text(
        text = highlighted, color = Color.White, fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold,
        fontSize = designSp(40f), lineHeight = designSp(48f), maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: () -> Unit): Modifier =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)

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

@Composable
private fun RowCover(uri: android.net.Uri?, cacheKey: String, radiusDesignPx: Float) {
    val u = designUnit()
    AlbumArt(
        uri = uri,
        contentDescription = null,
        shape = RoundedCornerShape(u * radiusDesignPx),
        modifier = Modifier.fillMaxSize(),
        targetSizeDp = u * 108f,
        cacheKey = cacheKey,
    )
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
) {
    val u = designUnit()
    val closing = timeline.closing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(u * com.ikko.aura.ui.components.PageHeader.BAR_HEIGHT)
            .wispGlass(RoundedCornerShape(16.dp), backdrop = backdrop)
            .padding(start = u * com.ikko.aura.ui.components.PageHeader.BAR_CONTENT_START, end = u * 8f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Where Home's mascot is, the same size.
        Box(Modifier.size(u * 60f), contentAlignment = Alignment.Center) {
            Icon(CupertinoIcons.Search, null, tint = Color.White, modifier = Modifier.size(u * 48f))
        }
        Spacer(Modifier.width(u * 22f))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            // Home's phrase: its face, its size.
            val style = TextStyle(
                fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold,
                fontSize = designSp(40f), lineHeight = designSp(48f), letterSpacing = designSp(40f * -0.02f), color = Color.White,
            )
            val hint = style.copy(color = Color.White.copy(alpha = 0.5f))
            if (query.isEmpty()) {
                Text(
                    "Rechercher", style = hint, maxLines = 1,
                    modifier = Modifier.graphicsLayer {
                        alpha = if (closing) timeline.t(140f, 240f) else 1f - timeline.t(0f, 160f)
                    },
                )
                AnimatedContent(
                    targetState = placeholder,
                    transitionSpec = { fadeIn(tween(180, delayMillis = 100)) togetherWith fadeOut(tween(90)) },
                    label = "search-placeholder",
                    modifier = Modifier.graphicsLayer {
                        alpha = if (closing) 1f - timeline.t(0f, 120f) else timeline.t(200f, 240f)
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
                .graphicsLayer { alpha = clearAlpha.value }
                .clip(CircleShape)
                .clickable(enabled = query.isNotEmpty()) { onQuery("") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(CupertinoIcons.Close, "Effacer", tint = Color.White, modifier = Modifier.size(u * 46f))
        }
    }
}

/**
 * Local / En ligne / Tout, as iOS 26's segmented control, measured frame by frame on a 60 fps recording of one:
 *
 *  - the touch swells the whole capsule by about 6 % in 3 to 4 frames, and lights it; let go, it springs back with a bounce;
 *  - at once the pill lifts into a lens of clear glass, 0.44 of its height taller (it hangs past the capsule above and below), over-
 *    shooting a little as it rises; it heads for the touched side, stretched along its way by its speed;
 *  - let go, it travels on (some 320 ms for the whole way), and drops as it arrives: it shrinks into the pill, a little past it and
 *    back, and the pill's colour comes back under it;
 *  - held, it stays up and follows the finger; let go, it lands on the side nearest to it.
 */
@Composable
private fun ScopeSwitch(
    scope: SearchScope,
    onScope: (SearchScope) -> Unit,
    /** What its glass reads: the app's ground under the search, recorded on its own. */
    backdrop: com.ikko.aura.ui.components.backdrop.Backdrop,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val colors = com.ikko.aura.ui.screens.album.rememberAlbumButtonColors()
    val options = SCOPE_OPTIONS
    val selected = options.indexOfFirst { it.first == scope }.coerceAtLeast(0)
    val coroutines = androidx.compose.runtime.rememberCoroutineScope()
    // Where the pill is, in sides (0 to 2); how lifted it is (0 the pill, 1 the lens; under 0 as it lands, the pill bulging); how swollen
    // the capsule is under the finger.
    val x = remember { Animatable(selected.toFloat()) }
    val lift = remember { Animatable(0f) }
    val swell = remember { Animatable(0f) }
    var holding by remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(selected) { if (!holding) x.animateTo(selected.toFloat(), SEGMENT_TRAVEL) }
    // What the capsule draws, recorded while the lens is up so that it can bend it; with the ground under it, for where it hangs past the capsule.
    val capsule = com.ikko.aura.ui.components.backdrop.backdrops.rememberLayerBackdrop()
    val underLens = com.ikko.aura.ui.components.backdrop.backdrops.rememberCombinedBackdrop(backdrop, capsule)
    val lensUp = { lift.value > 0.001f }
    val lifted by remember { androidx.compose.runtime.derivedStateOf(lensUp) }
    val insetPx = with(density) { (u * 7f).toPx() }
    val unselected = com.ikko.aura.ui.theme.vibrantSubtitle(Color.White.copy(alpha = 0.78f))
    val ink = colors.primaryInk
    // The pill fades as the lens lifts, gone half way up: the lens stands in its place. The lens shows from the first of its rise.
    val pillAlpha = { (1f - lift.value / 0.5f).coerceIn(0f, 1f) }
    val lensAlpha = { (lift.value / 0.3f).coerceIn(0f, 1f) }
    // Stretched by its speed along its way (sides a second), a little thinner for it.
    val stretch = { (kotlin.math.abs(x.velocity) * 0.07f).coerceAtMost(0.45f) * lift.value.coerceIn(0f, 1f) }

    /** Lets the lens down once it has nearly arrived (a tap: it travels lifted), with the bounce of its landing. */
    fun land(to: Int) {
        coroutines.launch {
            val started = System.currentTimeMillis()
            while (kotlin.math.abs(x.value - to) > 0.18f && System.currentTimeMillis() - started < 260L) {
                androidx.compose.runtime.withFrameNanos { }
            }
            if (!holding) lift.animateTo(0f, SEGMENT_LAND)
        }
    }

    Box(
        modifier
            .height(u * com.ikko.aura.ui.components.PageHeader.BAR_HEIGHT)
            .pointerInput(options.size) {
                val count = options.size
                val slop = viewConfiguration.touchSlop
                val dragStart = 6.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val side = (size.width - 2 * insetPx) / count
                    val pressed = ((down.position.x - insetPx) / side).toInt().coerceIn(0, count - 1)
                    holding = true
                    coroutines.launch { swell.animateTo(1f, SEGMENT_SWELL) }
                    coroutines.launch { lift.animateTo(1f, SEGMENT_LIFT) }
                    coroutines.launch { x.animateTo(pressed.toFloat(), SEGMENT_TRAVEL) }
                    var dragging = false
                    var chosen: Int? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUpIgnoreConsumed()) {
                            chosen = if (dragging) kotlin.math.round(x.targetValue).toInt().coerceIn(0, count - 1) else pressed
                            break
                        }
                        if (change.isConsumed) break
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        if (!dragging) {
                            if (kotlin.math.abs(dx) > dragStart && kotlin.math.abs(dx) > kotlin.math.abs(dy)) dragging = true
                            // Up or down first: the list scrolls, and the pill goes back.
                            else if (kotlin.math.abs(dy) > slop) break
                        }
                        if (dragging) {
                            change.consume()
                            val to = (pressed + dx / side).coerceIn(0f, (count - 1).toFloat())
                            coroutines.launch { x.animateTo(to, SEGMENT_DRAG) }
                        }
                    }
                    holding = false
                    val to = chosen ?: selected
                    coroutines.launch { swell.animateTo(0f, SEGMENT_UNSWELL) }
                    coroutines.launch { x.animateTo(to.toFloat(), SEGMENT_TRAVEL) }
                    land(to)
                    if (chosen != null && chosen != selected) onScope(options[chosen].first)
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                // Recorded as drawn, swollen: what the lens reads lies where it shows.
                .layerBackdrop(capsule, enabledProvider = lensUp)
                .graphicsLayer {
                    val s = 1f + 0.06f * swell.value
                    scaleX = s
                    scaleY = s
                }
                // The bar's glass, read from the ground alone (it scrolls inside what the bar reads, and cannot read that itself).
                .wispGlass(CircleShape, backdrop = backdrop)
                .clip(CircleShape),
        ) {
            // The capsule lights up under the finger.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.10f * swell.value.coerceIn(0f, 1.2f) }.background(Color.White))
            // The pill: a side of the inside, 7 px in from the rim (as the album's); landing, it bulges a little past its size and back.
            Box(
                Modifier
                    .segmentPlace(
                        insetPx, options.size, x,
                        scaleX = { 1f - 0.3f * lift.value.coerceAtMost(0f) },
                        scaleY = { 1f - 0.3f * lift.value.coerceAtMost(0f) },
                        alpha = pillAlpha,
                    )
                    .clip(CircleShape)
                    .background(colors.primaryFill),
            )
            Row(Modifier.fillMaxSize().padding(u * 7f)) {
                val style = androidx.compose.material3.LocalTextStyle.current.merge(
                    TextStyle(fontSize = designSp(34f), fontWeight = FontWeight.SemiBold),
                )
                options.forEachIndexed { index, (_, label) ->
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        // Dark where the pill covers it, as much as it covers it; bright white under the lens.
                        androidx.compose.foundation.text.BasicText(
                            label,
                            style = style,
                            maxLines = 1,
                            color = {
                                val over = (1f - kotlin.math.abs(x.value - index)).coerceIn(0f, 1f)
                                lerp(lerp(unselected, Color.White, over * lensAlpha()), ink, over * pillAlpha())
                            },
                        )
                    }
                }
            }
        }
        if (lifted) {
            // The lens: clear glass over the capsule, a little lit, bending its labels at its rim. It grows by what iOS's grows by for its
            // height (0.44 of it taller, and a third of the pill wider: the iOS pill is half as long), stretched by its speed.
            Box(
                Modifier
                    .fillMaxSize()
                    .segmentPlace(
                        insetPx, options.size, x,
                        scaleX = { 1f + 0.3f * lift.value + stretch() },
                        scaleY = { 1f + 0.44f * lift.value - 0.3f * stretch() },
                        alpha = lensAlpha,
                    )
                    .wispGlass(CircleShape, backdrop = underLens, clear = true, tint = Color.White, tintAlpha = 0.10f),
            )
        }
    }
}

/**
 * Places a side-wide piece (the pill, the lens) at [x] sides along the capsule, [inset] in from its rim, sized [scaleX] and [scaleY] times
 * a side about its centre and drawn at [alpha]. Sized by its measure, not by a scale: a scaled layer would enlarge what a lens reads
 * behind it along with it. Moved as a layer: a frame of the slide measures nothing.
 */
private fun Modifier.segmentPlace(
    inset: Float,
    count: Int,
    x: Animatable<Float, *>,
    scaleX: () -> Float,
    scaleY: () -> Float,
    alpha: () -> Float,
): Modifier = this.layout { measurable, constraints ->
    val side = (constraints.maxWidth - 2 * inset) / count
    val height = (constraints.maxHeight - 2 * inset).coerceAtLeast(0f)
    val w = side * scaleX().coerceAtLeast(0f)
    val h = height * scaleY().coerceAtLeast(0f)
    val placeable = measurable.measure(
        androidx.compose.ui.unit.Constraints.fixed(w.toInt().coerceAtLeast(0), h.toInt().coerceAtLeast(0)),
    )
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.placeWithLayer(0, 0) {
            translationX = inset + side * x.value - (w - side) / 2f
            translationY = inset - (h - height) / 2f
            this.alpha = alpha().coerceIn(0f, 1f)
        }
    }
}

// The springs, from the recording: the capsule's swell (full in 3 to 4 frames) and its bouncy return; the lens's rise, overshooting a
// little; its travel (some 320 ms over the whole way, a touch of bounce); under the finger, a quick follow; and its landing, which bulges
// the pill past its size and back.
private val SEGMENT_SWELL = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.9f, stiffness = 2500f)
private val SEGMENT_UNSWELL = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.4f, stiffness = 350f)
private val SEGMENT_LIFT = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.55f, stiffness = 600f)
private val SEGMENT_TRAVEL = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.72f, stiffness = 300f)
private val SEGMENT_DRAG = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.8f, stiffness = 1500f)
private val SEGMENT_LAND = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.45f, stiffness = 260f)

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
        modifier = modifier.padding(vertical = 8.dp).padding(top = 8.dp),
    )
}

@Composable
private fun YtmNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = AuraColors.TextSecondary,
        modifier = Modifier.padding(vertical = 10.dp),
    )
}

/** The three scopes of the selector, made once rather than on every recomposition of it. */
private val SCOPE_OPTIONS = listOf(SearchScope.LOCAL to "Local", SearchScope.ONLINE to "En ligne", SearchScope.ALL to "Tout")
