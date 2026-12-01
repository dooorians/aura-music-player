package com.ikko.aura.ui.screens.album

import com.ikko.aura.ui.components.listTopBlur
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.route
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.SquircleCard
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.components.PageHeader
import com.ikko.aura.viewmodel.AlbumListViewModel

@Composable
fun AlbumListScreen(
    mode: String,
    navController: NavHostController,
    playerViewModel: com.ikko.aura.viewmodel.PlayerViewModel,
    albumListViewModel: AlbumListViewModel = hiltViewModel(),
) {
    val uiState by albumListViewModel.uiState.collectAsStateWithLifecycle()

    val tracksOf = com.ikko.aura.viewmodel.rememberAlbumTracks()
    com.ikko.aura.ui.components.MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
    GradientScreenScaffold {
        PageHeader(title = uiState.title)
        // The favourite albums play from here, all of them: each album's songs in their order, the albums in the page's.
        if (mode == "favorites" && uiState.albums.isNotEmpty()) {
            val everything = { com.ikko.aura.viewmodel.favoritesQueue(uiState.albums, tracksOf, emptyList()) }
            Box(Modifier.padding(horizontal = 12.dp)) {
                com.ikko.aura.ui.components.ActionBar(
                    online = false, onSource = {}, source = false,
                    onShuffle = { everything().takeIf { it.isNotEmpty() }?.let { playerViewModel.playShuffled(it) } },
                    onPlay = { everything().takeIf { it.isNotEmpty() }?.let { playerViewModel.playQueue(it, 0) } },
                )
            }
        }

        if (uiState.albums.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Rien à afficher ici pour l'instant",
                    style = MaterialTheme.typography.bodyLarge,
                    color = AuraColors.TextSecondary,
                )
            }
        } else {
            val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize().weight(1f).listTopBlur(gridState),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = LocalPlayerPillHeight.current + 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(uiState.albums, key = { it.id }, contentType = { "album" }) { album ->
                    val hero = com.ikko.aura.ui.components.LocalHero.current
                    val tripKey = "album:${album.id}"
                    val coverAnchor = androidx.compose.runtime.remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val titleAnchor = androidx.compose.runtime.remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val subAnchor = androidx.compose.runtime.remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val tripDensity = androidx.compose.ui.platform.LocalDensity.current
                    val titleStyle = MaterialTheme.typography.titleMedium
                    val subStyle = MaterialTheme.typography.bodyMedium
                    Column(Modifier.heroRipple(tripKey)) {
                        SquircleCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .heroAnchor(tripKey, coverAnchor),
                            onClick = {
                                if (hero.begin(
                                        key = tripKey, uri = album.artworkUri, cacheKey = album.id.toString(), cover = coverAnchor,
                                        radiusPx = with(tripDensity) { 8.dp.toPx() },
                                        title = titleAnchor to com.ikko.aura.ui.components.HeroText(album.title, androidx.compose.ui.geometry.Rect.Zero, titleStyle, androidx.compose.ui.graphics.Color.White),
                                        sub = subAnchor to com.ikko.aura.ui.components.HeroText(album.artist, androidx.compose.ui.geometry.Rect.Zero, subStyle, androidx.compose.ui.graphics.Color.White),
                                        sizeDp = 180.dp, anyOfKind = album.remoteId != null,
                                    )
                                ) navController.navigate(album.route())
                            },
                            onLongClick = { menu.show(com.ikko.aura.ui.components.LibraryContextTarget.AlbumTarget(album, tracksOf(album.id))) },
                        ) {
                            AlbumArt(
                                uri = album.artworkUri,
                                contentDescription = album.title,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = 180.dp,
                                cacheKey = album.id.toString(),
                            )
                        }
                        Text(
                            text = album.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = AuraColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp).heroAnchor(tripKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                        )
                        Text(
                            text = album.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AuraColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.heroAnchor(tripKey, subAnchor, com.ikko.aura.ui.components.HeroState.ROLE_SUB),
                        )
                    }
                }
            }
        }
    }
    }
}
