package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.screens.artist.ArtistAlbumCard
import com.ikko.aura.ui.screens.library.LibraryListRow
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.FavoritesViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.favoritesQueue
import com.ikko.aura.viewmodel.rememberAlbumTracks

/**
 * The Favoris page, opened by the library's Favoris folder: Lecture and Aléatoire play every favourite (the favourite albums' songs,
 * then the favourite songs, each once), the favourite albums in a row (their title opens them all), and the line that opens the
 * Favoris playlist. A section with nothing in it is not shown.
 */
@Composable
internal fun FavoritesPage(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    favoritesViewModel: FavoritesViewModel = hiltViewModel(),
) {
    val ui by favoritesViewModel.uiState.collectAsStateWithLifecycle()
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val tracksOf = rememberAlbumTracks()
    val ink = rememberListInk()
    val accent = rememberPlayerAccent()
    val albums = ui.albums
    val songs = ui.favoriteTracks
    val playlistId = ui.favoritesPlaylistId
    val empty = ui.loaded && albums.isEmpty() && songs.isEmpty()
    // Worked out at the touch, so an album whose songs arrived since is in it.
    val everything = { favoritesQueue(albums, tracksOf, songs) }
    GradientScreenScaffold(applyStatusBarInset = false) {
        MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().settingsPageBody(),
                    contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + u * 60f),
                ) {
                    item(key = "favorites_header", contentType = "header") {
                        SettingsHeader("Favoris") {}
                        val count = remember(albums.size, songs.size) { favoritesCount(albums.size, songs.size) }
                        if (count != null || empty) {
                            Text(
                                text = if (empty) "Aucun favori pour l'instant" else count!!,
                                color = ink.secondary, fontFamily = AuraFontFamily, fontWeight = FontWeight.Medium, fontSize = designSp(36f),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = u * 40f).padding(bottom = u * 24f).heroRise(0, rows = true),
                            )
                        }
                    }
                    if (albums.isNotEmpty() || songs.isNotEmpty()) item(key = "favorites_actions", contentType = "actions") {
                        Box(Modifier.padding(horizontal = u * 40f).heroRise(1, rows = true)) {
                            com.ikko.aura.ui.components.ActionBar(
                                online = false, onSource = {}, source = false,
                                onShuffle = { everything().takeIf { it.isNotEmpty() }?.let { playerViewModel.playShuffled(it) } },
                                onPlay = { everything().takeIf { it.isNotEmpty() }?.let { playerViewModel.playQueue(it, 0) } },
                            )
                        }
                        Spacer(Modifier.height(u * 8f))
                    }
                    if (albums.isNotEmpty()) {
                        item(key = "favorites_albums_title", contentType = "section_title") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heroRipple(pageKey = pageKey)
                                    .heroRise(2, rows = true)
                                    .clickable { navController.navigate(AuraDestination.AlbumListPattern.route("favorites")) { launchSingleTop = true } }
                                    .padding(start = u * 40f, end = u * 40f, top = 12.dp, bottom = 12.dp),
                            ) {
                                Text(
                                    text = "Albums",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary),
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(CupertinoIcons.ChevronRight, contentDescription = null, tint = AuraColors.TextSecondary, modifier = Modifier.size(22.dp))
                            }
                        }
                        item(key = "favorites_albums_row", contentType = "album_row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = u * 40f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                itemsIndexed(albums, key = { _, it -> it.id }, contentType = { _, _ -> "album_card" }) { index, album ->
                                    ArtistAlbumCard(
                                        album = album,
                                        index = index + 2,
                                        artistHeroKey = pageKey,
                                        navController = navController,
                                        subtitle = album.artist,
                                        onLongClick = {
                                            val ref = album.remoteId
                                            menu.show(
                                                if (ref != null) LibraryContextTarget.RemoteAlbumTarget(ref, album.title, album.artist, album.artworkUri?.toString())
                                                else LibraryContextTarget.AlbumTarget(album, tracksOf(album.id)),
                                            )
                                        },
                                    )
                                }
                            }
                            Spacer(Modifier.height(u * 32f))
                        }
                    }
                    if (playlistId != null && songs.isNotEmpty()) item(key = "favorites_songs", contentType = "songs_row") {
                        val first = songs.first()
                        Box(Modifier.heroRipple(pageKey = pageKey).heroRise(4, rows = true).padding(horizontal = u * 40f)) {
                            LibraryListRow(
                                coverUri = first.artworkUri, coverKey = first.albumId.toString(), coverDescription = null,
                                title = "Morceaux favoris", subtitle = if (songs.size > 1) "${songs.size} titres" else "1 titre", trailingText = null,
                                playing = false, isPlayingAudio = false, accent = accent, compact = false,
                                onClick = { navController.navigate(AuraDestination.PlaylistPattern.route(playlistId.toString())) { launchSingleTop = true } },
                                onLongClick = {},
                                chevron = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** « 3 albums · 12 titres », the part with nothing left out; null when there is no favourite at all. */
internal fun favoritesCount(albums: Int, songs: Int): String? {
    val parts = buildList {
        if (albums > 0) add(if (albums > 1) "$albums albums" else "1 album")
        if (songs > 0) add(if (songs > 1) "$songs titres" else "1 titre")
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}
