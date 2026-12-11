package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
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
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.screens.artist.ArtistAlbumCard
import com.ikko.aura.ui.screens.library.AlbumGridCell
import com.ikko.aura.ui.screens.library.LibraryListRow
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.FavoritesViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.SettingsViewModel
import com.ikko.aura.viewmodel.favoritesQueue
import com.ikko.aura.viewmodel.rememberAlbumTracks
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Every favourite album, laid out as the settings say (two or three columns, or a list), its title with Aléatoire and Lecture
 * scrolling with it. Opened by the Favoris page's « Albums » and by Home's row of favourite albums.
 */
@Composable
internal fun FavoriteAlbumsPage(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    favoritesViewModel: FavoritesViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val ui by favoritesViewModel.uiState.collectAsStateWithLifecycle()
    val settings by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val isList = settings.albumLayoutMode == AlbumLayoutMode.LIST
    val columns = when (settings.albumLayoutMode) {
        AlbumLayoutMode.GRID_2 -> 2
        AlbumLayoutMode.GRID_3 -> 3
        AlbumLayoutMode.LIST -> 1
    }
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val tracksOf = rememberAlbumTracks()
    val ink = rememberListInk()
    val albums = ui.albums
    val albumSongs = ui.albumSongs
    val everything = { favoritesQueue(albums, { albumSongs[it].orEmpty() }, emptyList()) }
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
                    item(key = "favorite_albums_header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                        Box(Modifier.takeBackPadding(u * 40f)) {
                            // « 5 albums · 47 titres »: the songs Lecture plays. It gives the title its second line, and the buttons their height.
                            val count = remember(albums, albumSongs) {
                                favoritesCount(albums.size, albums.sumOf { albumSongs[it.id]?.size ?: 0 })
                            }
                            SettingsHeader(
                                "Albums favoris", subtitle = count, onBack = {},
                                trailing = if (albums.isNotEmpty()) {
                                    { height -> PlayButtons(everything, playerViewModel, height) }
                                } else null,
                            )
                        }
                    }
                    // Nothing is said before the albums are read: a page opened with albums used to say « nothing here » for a moment.
                    if (ui.loaded && albums.isEmpty()) {
                        item(key = "favorite_albums_empty", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                            Text(
                                "Aucun album favori pour l'instant",
                                color = ink.secondary, fontFamily = AuraFontFamily, fontWeight = FontWeight.Medium, fontSize = designSp(36f),
                                modifier = Modifier.heroRise(0, rows = true),
                            )
                        }
                    }
                    gridItemsIndexed(
                        albums, key = { _, it -> it.id }, contentType = { _, _ -> if (isList) "album_row" else "album_cell" },
                    ) { index, album ->
                        Box(Modifier.heroRipple(pageKey = pageKey).heroRise(index, rows = true)) {
                            AlbumGridCell(
                                album = album, isList = isList, columns = columns, navController = navController, pageKey = pageKey,
                                onAlbumLongPress = { menu.show(albumTarget(album, tracksOf)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Aléatoire and Lecture, at the right of a page's title and centred on it, [heightU] tall at most: [queue] is worked out at the touch. */
@Composable
private fun RowScope.PlayButtons(queue: () -> List<Track>, playerViewModel: PlayerViewModel, heightU: Float) {
    com.ikko.aura.ui.components.ActionBar(
        online = false, onSource = {}, source = false, divider = false,
        // Never taller than the title beside them: the play button, the tallest, takes its height at most.
        buttonScale = (heightU / com.ikko.aura.ui.components.ACTION_PLAY_U).coerceAtMost(1f),
        onShuffle = { queue().takeIf { it.isNotEmpty() }?.let { playerViewModel.playShuffled(it) } },
        onPlay = { queue().takeIf { it.isNotEmpty() }?.let { playerViewModel.playQueue(it, 0) } },
        modifier = Modifier.weight(1f).heroRise(0),
    )
}

/** A section's title, with its chevron when [onClick] opens the page of all it holds. */
@Composable
private fun SectionTitle(text: String, rise: Int, pageKey: String?, modifier: Modifier = Modifier, onClick: (() -> Unit)?) {
    val u = designUnit()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heroRipple(pageKey = pageKey)
            .heroRise(rise, rows = true)
            .then(modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = u * 40f, end = u * 40f, top = 12.dp, bottom = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.headlineMedium,
            color = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary),
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) Icon(CupertinoIcons.ChevronRight, contentDescription = null, tint = AuraColors.TextSecondary, modifier = Modifier.size(22.dp))
    }
}

private fun albumTarget(album: Album, tracksOf: (Long) -> List<Track>): LibraryContextTarget {
    val ref = album.remoteId
    return if (ref != null) LibraryContextTarget.RemoteAlbumTarget(ref, album.title, album.artist, album.artworkUri?.toString())
    else LibraryContextTarget.AlbumTarget(album, tracksOf(album.id))
}

/** Takes back [by] of the horizontal padding a parent gave: the header sits at the page's own margins, not inside the grid's. */
private fun Modifier.takeBackPadding(by: Dp): Modifier = this.layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-by.roundToPx(), 0) }
}

/** « 3 albums · 12 titres », the part with nothing left out; null when there is no favourite at all. */
internal fun favoritesCount(albums: Int, songs: Int): String? {
    val parts = buildList {
        if (albums > 0) add(if (albums > 1) "$albums albums" else "1 album")
        if (songs > 0) add(if (songs > 1) "$songs titres" else "1 titre")
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}
