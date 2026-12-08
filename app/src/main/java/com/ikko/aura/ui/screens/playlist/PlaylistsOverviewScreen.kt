package com.ikko.aura.ui.screens.playlist

import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.CreatePlaylistDialog
import com.ikko.aura.ui.components.DesignMenu
import com.ikko.aura.ui.components.DesignMenuDivider
import com.ikko.aura.ui.components.DesignMenuRow
import com.ikko.aura.ui.components.DesignMenuTiles
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.rememberGlassMenuState
import com.ikko.aura.ui.screens.library.LibraryPageHeader
import com.ikko.aura.ui.screens.library.LocalLibraryPageKey
import com.ikko.aura.ui.screens.library.PlaylistsList
import com.ikko.aura.ui.screens.settings.rememberSettingsPageKey
import com.ikko.aura.ui.screens.settings.settingsPageBody
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord
import com.ikko.aura.viewmodel.LibraryFilter
import com.ikko.aura.viewmodel.LibrarySort
import com.ikko.aura.viewmodel.LibraryViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.PlaylistsViewModel
import kotlinx.coroutines.launch

@Composable
fun PlaylistsOverviewScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    playlistsViewModel: PlaylistsViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
) {
    val u = designUnit()
    val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val playlists by playlistsViewModel.playlists.collectAsStateWithLifecycle()
    val isLoaded by playlistsViewModel.isLoaded.collectAsStateWithLifecycle()
    val customArtworks by playlistsViewModel.customArtworks.collectAsStateWithLifecycle()
    val tracksById by playlistsViewModel.tracksById.collectAsStateWithLifecycle()
    val listState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var creatingPlaylist by remember { mutableStateOf(false) }
    var pageQuery by remember { mutableStateOf("") }
    val sortMenu = rememberGlassMenuState()
    val deckReady by playlistsViewModel.wispDeckReady.collectAsStateWithLifecycle()
    val openDeck = com.ikko.aura.ui.theme.LocalWispDeckOpener.current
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

    val q = pageQuery.trim()
    val shownPlaylists = remember(playlists, q) {
        if (q.isEmpty()) playlists else playlists.filter { it.name.contains(q, ignoreCase = true) }
    }
    val pageKey = rememberSettingsPageKey()

    GradientScreenScaffold(applyStatusBarInset = false) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalLibraryPageKey provides pageKey) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .settingsPageBody()
                        .nestedScroll(scrollConnection),
                ) {
                    PlaylistsList(
                        playlists = shownPlaylists,
                        sort = uiState.sort,
                        layoutMode = uiState.playlistLayoutMode,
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
                    if (q.isNotBlank() && shownPlaylists.isEmpty()) {
                        Text(
                            "Aucun résultat",
                            color = com.ikko.aura.ui.theme.rememberListInk().title.copy(alpha = 0.6f),
                            style = TextStyle(
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = designSp(40f),
                            ),
                            modifier = Modifier.padding(start = u * 40f, top = u * 260f),
                        )
                    }
                }

                LibraryPageHeader(
                    filter = LibraryFilter.PLAYLISTS,
                    count = shownPlaylists.size,
                    sort = uiState.sort,
                    sortMenu = sortMenu,
                    onBack = { navController.popBackStack() },
                    query = pageQuery,
                    onQueryChange = { pageQuery = it },
                    onShuffle = {},
                    onCreate = { creatingPlaylist = true },
                    onAi = if (deckReady) openDeck else null,
                    visibleProgress = { headerVisible.value },
                    listScrolled = { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 },
                    onScrollToTop = {
                        scope.launch {
                            listState.animateScrollToItem(0)
                            headerVisible.snapTo(1f)
                        }
                    },
                )
            }
        }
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

    var menuSubPage by remember { mutableStateOf(0) }
    LaunchedEffect(sortMenu.isOpen) { if (!sortMenu.isOpen) menuSubPage = 0 }
    val currentSort = uiState.sort
    val sortLabel = if (currentSort == LibrarySort.DATE_ADDED) "Ajoutés récemment" else "Nom"

    DesignMenu(
        state = sortMenu,
        width = 286.dp,
        shade = 0.16f,
        closeIcon = CupertinoIcons.Check,
    ) {
        if (menuSubPage == 1) {
            DesignMenuRow(
                label = "Trier par",
                iconName = "chevron_left",
                keepOpen = true,
                onClick = { menuSubPage = 0 },
            )
            DesignMenuDivider()
            DesignMenuRow(
                label = "Nom",
                onClick = { libraryViewModel.setSort(LibrarySort.NAME); sortMenu.close() },
                selected = currentSort != LibrarySort.DATE_ADDED,
            )
            DesignMenuRow(
                label = "Ajoutés récemment",
                onClick = { libraryViewModel.setSort(LibrarySort.DATE_ADDED); sortMenu.close() },
                selected = currentSort == LibrarySort.DATE_ADDED,
            )
        } else {
            val mode = uiState.playlistLayoutMode
            DesignMenuTiles(
                listOf(
                    GlassMenuTileRecord(
                        id = "playlist_list",
                        label = "Liste",
                        icon = "list",
                        selected = mode == AlbumLayoutMode.LIST,
                        keepOpen = true,
                        onSelect = { libraryViewModel.setPlaylistLayoutMode(AlbumLayoutMode.LIST) },
                    ),
                    GlassMenuTileRecord(
                        id = "playlist_grid2",
                        label = "Grille 2×2",
                        icon = "grid",
                        selected = mode == AlbumLayoutMode.GRID_2,
                        keepOpen = true,
                        onSelect = { libraryViewModel.setPlaylistLayoutMode(AlbumLayoutMode.GRID_2) },
                    ),
                    GlassMenuTileRecord(
                        id = "playlist_grid3",
                        label = "Grille 3×3",
                        icon = "grid3",
                        selected = mode == AlbumLayoutMode.GRID_3,
                        keepOpen = true,
                        onSelect = { libraryViewModel.setPlaylistLayoutMode(AlbumLayoutMode.GRID_3) },
                    ),
                ),
            )
            DesignMenuDivider()
            DesignMenuRow(
                label = "Trier par",
                subtitle = sortLabel,
                iconName = "chevron_right",
                keepOpen = true,
                onClick = { menuSubPage = 1 },
            )
        }
    }
}
