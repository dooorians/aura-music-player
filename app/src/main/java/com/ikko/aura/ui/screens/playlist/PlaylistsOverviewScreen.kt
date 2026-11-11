package com.ikko.aura.ui.screens.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.spring
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.route
import com.ikko.aura.ui.components.CreatePlaylistDialog
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.glassSurface
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.screens.settings.rememberSettingsPageKey
import com.ikko.aura.ui.screens.settings.settingsPageBody
import com.ikko.aura.ui.screens.settings.settingsPageTitle
import com.ikko.aura.ui.screens.home.underHeaderBlur
import com.ikko.aura.ui.screens.library.LocalLibraryPageKey
import com.ikko.aura.ui.screens.library.PlaylistsList
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalSearchOpener
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.PlaylistsViewModel

@Composable
fun PlaylistsOverviewScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    playlistsViewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val u = designUnit()
    val playlists by playlistsViewModel.playlists.collectAsStateWithLifecycle()
    val isLoaded by playlistsViewModel.isLoaded.collectAsStateWithLifecycle()
    val customArtworks by playlistsViewModel.customArtworks.collectAsStateWithLifecycle()
    val tracksById by playlistsViewModel.tracksById.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var creatingPlaylist by remember { mutableStateOf(false) }
    var composingWithAi by remember { mutableStateOf(false) }
    val searchOpener = LocalSearchOpener.current
    val scope = rememberCoroutineScope()
    val headerVisible = remember { androidx.compose.animation.core.Animatable(1f) }
    var scrollAccumulator by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current.density
    val scrollConnection = remember(density) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy < -4f) {
                    if (scrollAccumulator > 0f) scrollAccumulator = 0f
                    scrollAccumulator += dy
                    if (scrollAccumulator < -10f * density && headerVisible.targetValue > 0f) {
                        scope.launch {
                            headerVisible.animateTo(
                                0f,
                                spring(dampingRatio = 0.85f, stiffness = 400f),
                            )
                        }
                    }
                } else if (dy > 2f) {
                    if (scrollAccumulator < 0f) scrollAccumulator = 0f
                    scrollAccumulator += dy
                    if (scrollAccumulator > 4f * density && headerVisible.targetValue < 1f) {
                        scope.launch {
                            headerVisible.animateTo(
                                1f,
                                spring(dampingRatio = 0.85f, stiffness = 400f),
                            )
                        }
                    }
                }
                return Offset.Zero
            }
        }
    }

    val fontSize = designSp(84f)
    val lineHeight = designSp(96f)
    val letterSpacing = designSp(84f * -0.03f)
    val titleStyle = remember(fontSize, lineHeight, letterSpacing) {
        TextStyle(
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = fontSize,
            lineHeight = lineHeight,
            letterSpacing = letterSpacing,
        )
    }
    val pageKey = rememberSettingsPageKey()

    GradientScreenScaffold(applyStatusBarInset = false) {
        Box(Modifier.fillMaxSize()) {
            // Scrollable list under header with progressive blur
            Box(
                Modifier
                    .fillMaxSize()
                    .settingsPageBody()
                    .nestedScroll(scrollConnection),
            ) {
                CompositionLocalProvider(LocalLibraryPageKey provides pageKey) {
                    PlaylistsList(
                        playlists = playlists,
                        customArtworks = customArtworks,
                        tracksById = tracksById,
                        listState = listState,
                        creating = false,
                        onCreate = { name ->
                            playlistsViewModel.createPlaylist(name)
                            creatingPlaylist = false
                        },
                        onCancelCreate = { creatingPlaylist = false },
                        onOpen = { id -> navController.navigate(AuraDestination.PlaylistPattern.route(id.toString())) },
                        pageKey = pageKey,
                        isLoaded = isLoaded,
                    )
                }
            }

            // Header above the list, with progressive blur staying permanently underneath
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(u * 236f)
                    .graphicsLayer {
                        val clamped = headerVisible.value.coerceIn(0f, 1f)
                        alpha = clamped
                        translationY = -u.toPx() * 50f * (1f - clamped)
                    }
                    .padding(top = u * 112f, start = u * 40f, end = u * 40f, bottom = u * 24f),
            ) {
                // Title at exactly 40, 112 with 84sp ExtraBold, translucent at 42%
                Text(
                    text = "Playlists",
                    color = Color.White,
                    style = titleStyle,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .heroRipple(pageKey = pageKey, blend = androidx.compose.ui.graphics.BlendMode.Plus, baseAlpha = { 0.42f })
                        .settingsPageTitle("Playlists", titleStyle),
                )

                // Actions: Search and Add buttons
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd).heroRise(5),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(u * 16f),
                ) {
                    // The playlist assistant: a playlist composed from a sentence, on the device.
                    Box(
                        Modifier
                            .size(u * 96f)
                            .glassSurface(CircleShape)
                            .clip(CircleShape)
                            .clickable { composingWithAi = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            CupertinoIcons.AutoAwesome,
                            contentDescription = "Composer une playlist avec l'IA",
                            tint = Color.White,
                            modifier = Modifier.size(u * 44f),
                        )
                    }

                    Box(
                        Modifier
                            .size(u * 96f)
                            .glassSurface(CircleShape)
                            .clip(CircleShape)
                            .clickable(onClick = searchOpener),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            CupertinoIcons.Search,
                            contentDescription = "Rechercher",
                            tint = Color.White,
                            modifier = Modifier.size(u * 44f),
                        )
                    }

                    Box(
                        Modifier
                            .size(u * 96f)
                            .glassSurface(CircleShape)
                            .clip(CircleShape)
                            .clickable { creatingPlaylist = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            CupertinoIcons.Add,
                            contentDescription = "Nouvelle playlist",
                            tint = Color.White,
                            modifier = Modifier.size(u * 46f),
                        )
                    }
                }
            }
        }

        if (composingWithAi) {
            com.ikko.aura.ui.playlist.ai.AiPlaylistSheet(
                playerViewModel = playerViewModel,
                onDismiss = { composingWithAi = false },
                onOpenPlaylist = { id -> navController.navigate(AuraDestination.PlaylistPattern.route(id.toString())) },
            )
        }

        if (creatingPlaylist) {
            CreatePlaylistDialog(
                onDismiss = { creatingPlaylist = false },
                onCreate = { name, artworkUri ->
                    playlistsViewModel.createPlaylist(name, artworkUri)
                    creatingPlaylist = false
                },
            )
        }
    }
}
