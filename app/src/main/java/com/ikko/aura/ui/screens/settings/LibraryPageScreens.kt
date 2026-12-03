package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.data.model.Album
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.settingsTripKey
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.screens.library.AlbumGridCell
import com.ikko.aura.ui.screens.library.LibraryListRow
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.GenreEntry
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.SettingsViewModel
import com.ikko.aura.viewmodel.rememberAlbumTracks
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * What the library's menu hands to the pages it opens that are screens of their own: the albums added last, and the genres with their songs. Held in
 * memory for the page that follows, as the artist's page does for the page of all its releases; a page reached without it (the app was restarted on
 * it) closes.
 */
object LibraryPageData {
    @Volatile var recent: List<Album> = emptyList()
    @Volatile var genres: List<GenreEntry> = emptyList()
}

/**
 * The pages of the library's menu that are not its four lists: "Ajoutés récemment" (the albums that arrived last), "Genres" (the genres of the
 * files' tags) and one genre (its songs, to listen to as a list: nothing is saved, no playlist is made of them).
 */
@Composable
fun LibraryPageScreen(navController: NavHostController, playerViewModel: PlayerViewModel) {
    val entry = LocalLifecycleOwner.current as? NavBackStackEntry
    val page = remember(entry) { entry?.arguments?.getString("page").orEmpty() }
    when {
        page == "recent" -> RecentPage(navController, playerViewModel)
        page == "stats" || page == "favorites" -> StatsPage(navController, playerViewModel)
        page == "favorite_albums" -> FavoriteAlbumsPage(navController, playerViewModel)
        page == "genres" -> GenresPage(navController, playerViewModel)
        page.startsWith("genre:") -> GenrePage(page.removePrefix("genre:"), navController, playerViewModel)
        else -> LaunchedEffect(Unit) { navController.popBackStack() }
    }
}

/** "Ajoutés récemment": the albums by the arrival of their newest song, as the album grid of the settings draws them. */
@Composable
private fun RecentPage(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val albums = remember { LibraryPageData.recent }
    if (albums.isEmpty()) {
        LaunchedEffect(Unit) { navController.popBackStack() }
        return
    }
    val ui by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val isList = ui.albumLayoutMode == AlbumLayoutMode.LIST
    val columns = when (ui.albumLayoutMode) {
        AlbumLayoutMode.GRID_2 -> 2
        AlbumLayoutMode.GRID_3 -> 3
        AlbumLayoutMode.LIST -> 1
    }
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val tracksOf = rememberAlbumTracks()
    GradientScreenScaffold(applyStatusBarInset = false) {
        MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize().settingsPageBody(),
                    contentPadding = PaddingValues(start = u * 40f, end = u * 40f, bottom = LocalPlayerPillHeight.current + u * 60f),
                    horizontalArrangement = Arrangement.spacedBy(u * 26f),
                    verticalArrangement = Arrangement.spacedBy(u * 32f),
                    flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                ) {
                    item(key = "recent_header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                        Box(Modifier.takeBackPadding(u * 40f)) { SettingsHeader("Ajoutés récemment") {} }
                    }
                    itemsIndexed(albums, key = { _, it -> it.id }, contentType = { _, _ -> if (isList) "album_row" else "album_cell" }) { index, album ->
                        Box(Modifier.heroRipple(pageKey = pageKey).heroRise(index, rows = true)) {
                            AlbumGridCell(
                                album = album, isList = isList, columns = columns, navController = navController, pageKey = pageKey,
                                onAlbumLongPress = {
                                    val ref = album.remoteId
                                    menu.show(
                                        if (ref != null) LibraryContextTarget.RemoteAlbumTarget(ref, album.title, album.artist, album.artworkUri?.toString())
                                        else LibraryContextTarget.AlbumTarget(album, tracksOf(album.id)),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "Genres": every genre the files carry, the most filled first, each with its number of songs. */
@Composable
private fun GenresPage(navController: NavHostController, playerViewModel: PlayerViewModel) {
    val genres = remember { LibraryPageData.genres }
    if (genres.isEmpty()) {
        LaunchedEffect(Unit) { navController.popBackStack() }
        return
    }
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val hero = LocalHero.current
    GradientScreenScaffold(applyStatusBarInset = false) {
        MediaContextHost(navController = navController, playerViewModel = playerViewModel) { _ ->
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().settingsPageBody(),
                    contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + u * 60f),
                    flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                ) {
                    item(key = "genres_header", contentType = "header") { SettingsHeader("Genres") {} }
                    itemsIndexed(genres, key = { _, it -> it.name }, contentType = { _, _ -> "genre" }) { index, genre ->
                        val tripKey = remember(genre.name) { settingsTripKey("librarypage/genre:${genre.name}") }
                        val anchor = remember(genre.name) { HeroAnchor() }
                        Box(
                            Modifier
                                .heroRipple(pageKey = pageKey)
                                .heroRise(index, rows = true)
                                .padding(horizontal = u * 40f)
                                .heroAnchor(tripKey, anchor),
                        ) {
                            GenreRow(genre.name, genre.tracks.size) {
                                if (hero.begin(
                                        key = tripKey, uri = null, cacheKey = null, cover = anchor, radiusPx = 0f,
                                        title = null, sub = null, drawCover = false,
                                    )
                                    // Not singleTop: the genre is the same route as this page, and would replace it instead of opening over it.
                                ) navController.navigate(AuraDestination.LibraryPagePattern.route("genre:${genre.name}"))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A genre of the list: its name, the number of its songs and a chevron, a hairline under it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GenreRow(name: String, count: Int, onClick: () -> Unit) {
    val u = designUnit()
    val ink = rememberListInk()
    Box(
        Modifier
            .fillMaxWidth()
            .height(u * 138f),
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
                .combinedClickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 28f),
        ) {
            Text(
                name, color = ink.title, fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
                fontSize = designSp(46f), lineHeight = designSp(54f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                count.toString(), color = ink.secondary, fontFamily = AuraFontFamily, fontWeight = FontWeight.Medium,
                fontSize = designSp(36f), maxLines = 1,
            )
            Icon(CupertinoIcons.ChevronRight, null, tint = ink.meta, modifier = Modifier.size(u * 40f))
        }
        Box(Modifier.align(Alignment.BottomEnd).fillMaxWidth().height(u * 1.5f).background(Color.White.copy(alpha = 0.16f)))
    }
}

/** One genre: its songs, to play from the first or shuffled, or from the one that is touched. A list to listen to, not a playlist: nothing is kept. */
@Composable
private fun GenrePage(name: String, navController: NavHostController, playerViewModel: PlayerViewModel) {
    val tracks = remember(name) { LibraryPageData.genres.firstOrNull { it.name == name }?.tracks.orEmpty() }
    if (tracks.isEmpty()) {
        LaunchedEffect(Unit) { navController.popBackStack() }
        return
    }
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val hero = LocalHero.current
    val accent = rememberPlayerAccent()
    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = playerViewModel.uiState.value.let { it.currentTrack?.id to it.isPlaying })
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }
    GradientScreenScaffold(applyStatusBarInset = false) {
        MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().settingsPageBody(),
                    contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + u * 60f),
                    flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                ) {
                    item(key = "genre_header", contentType = "header") { SettingsHeader(name) {} }
                    item(key = "genre_actions", contentType = "actions") {
                        Box(Modifier.padding(horizontal = u * 40f).heroRise(0, rows = true)) {
                            com.ikko.aura.ui.components.ActionBar(
                                online = false, onSource = {}, source = false,
                                onShuffle = { playerViewModel.playShuffled(tracks) },
                                onPlay = { playerViewModel.playQueue(tracks, 0) },
                            )
                        }
                        Spacer(Modifier.height(u * 8f))
                    }
                    itemsIndexed(tracks, key = { _, it -> it.id }, contentType = { _, _ -> "track" }) { index, track ->
                        Box(Modifier.heroRipple(pageKey = pageKey).heroRise(index + 1, rows = true).padding(horizontal = u * 40f)) {
                            val isPlayingTrack by remember(track.id) { androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == track.id } }
                            val isPlayingAudio by remember(track.id) {
                                androidx.compose.runtime.derivedStateOf {
                                    val np = nowPlayingProvider()
                                    np.first == track.id && np.second
                                }
                            }
                            LibraryListRow(
                                coverUri = track.artworkUri, coverKey = track.albumId.toString(), coverDescription = track.album,
                                title = track.title, subtitle = track.artist, trailingText = null,
                                playing = isPlayingTrack, isPlayingAudio = isPlayingAudio, accent = accent, compact = false,
                                onClick = {
                                    if (hero.phase != com.ikko.aura.ui.components.HeroPhase.Closing) {
                                        playerViewModel.playQueue(tracks, index)
                                    }
                                },
                                onLongClick = {
                                    if (hero.phase != com.ikko.aura.ui.components.HeroPhase.Closing) {
                                        menu.show(track)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Takes back [by] of the horizontal padding a parent gave: the header sits at the page's own margins, not inside the grid's. */
private fun Modifier.takeBackPadding(by: androidx.compose.ui.unit.Dp): Modifier = this.layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-by.roundToPx(), 0) }
}
