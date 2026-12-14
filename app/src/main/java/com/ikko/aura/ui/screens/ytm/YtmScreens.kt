package com.ikko.aura.ui.screens.ytm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Track
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.AuraButton
import com.ikko.aura.ui.components.ButtonTone
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.TrackListItem
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.ui.screens.album.AlbumPageContent
import com.ikko.aura.ui.screens.album.StreamedAlbumControls
import com.ikko.aura.ui.screens.artist.ArtistPageContent
import com.ikko.aura.viewmodel.RemoteAlbumViewModel
import com.ikko.aura.viewmodel.RemoteArtistViewModel
import com.ikko.aura.viewmodel.YtmAlbumViewModel
import com.ikko.aura.viewmodel.YtmArtistViewModel

/** An album of YouTube Music, drawn by the very page a local album uses. */
@Composable
fun YtmAlbumScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    isTransitioning: Boolean = false,
    viewModel: YtmAlbumViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectDeferredWhileSheetMoving()
    val uiState by viewModel.uiState.collectDeferredWhileSheetMoving()
    val page by viewModel.page.collectDeferredWhileSheetMoving()
    val online by viewModel.onlineFlow.collectAsStateWithLifecycle()
    val hasLocal by viewModel.hasLocal.collectAsStateWithLifecycle()
    val complete by viewModel.complete.collectAsStateWithLifecycle()
    val decided by viewModel.decided.collectDeferredWhileSheetMoving()
    // The last downloaded song going (the download removed from the check's menu) leaves nothing on the device to list: the page
    // goes to the whole album, where the plus is to download it again.
    val hadLocal = androidx.compose.runtime.remember { booleanArrayOf(hasLocal) }
    androidx.compose.runtime.LaunchedEffect(hasLocal) {
        if (hadLocal[0] && !hasLocal && !online) viewModel.setOnline(true)
        hadLocal[0] = hasLocal
    }
    val kept by playerViewModel.keptStreamedIds.collectAsStateWithLifecycle()
    val downloadsState = playerViewModel.downloadStates.collectAsStateWithLifecycle()
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val context = androidx.compose.ui.platform.LocalContext.current
    // The cover the trip carried: kept for the life of the page, so when the source's own picture arrives it does not replace
    // the one on show (that swap was a blink of the cover as the page opened).
    val tripCover = remember { if (hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening) hero.uri else null }

    when {
        state.failed -> GradientScreenScaffold { Failed(onRetry = viewModel::load) }
        else -> {
            val effectiveUiState = if (state.loading && uiState.title.isBlank()) {
                com.ikko.aura.viewmodel.AlbumUiState(
                    title = hero.pageTitle ?: hero.srcTitle?.text.orEmpty(),
                    artist = hero.srcSub?.text.orEmpty(),
                    coverUri = hero.uri,
                    loading = true,
                )
            } else {
                uiState.copy(loading = state.loading, coverUri = tripCover ?: uiState.coverUri)
            }
            val heroCover = hero.uri
            val heroCoverKey = hero.cacheKey ?: heroCover?.toString()
            val fallbackTheme by androidx.compose.runtime.produceState<com.ikko.aura.ui.components.AlbumTheme?>(
                when {
                    page != null -> page!!.theme
                    heroCover == null -> com.ikko.aura.ui.components.AlbumTheme.Neutral
                    else -> com.ikko.aura.ui.components.ArtistThemes.peek(heroCover)
                },
                heroCover,
                page != null,
            ) {
                if (page != null || heroCover == null || value != null) return@produceState
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.ikko.aura.ui.components.AlbumArtCache.load(context, heroCover, 192, heroCoverKey)
                        ?.let { com.ikko.aura.ui.components.PictureThemes.of(it, heroCover.toString().hashCode()) }
                        ?: com.ikko.aura.ui.components.AlbumTheme.Neutral
                }
            }
            // Not before the page's read of what is on the device is in (a few frames, inside the trip): it opens on the right buttons, the
            // check or the switch, and does not turn one into the other as it opens.
            val effectivePage = if (!decided) null else page ?: fallbackTheme?.let { com.ikko.aura.viewmodel.AlbumPage(it, com.ikko.aura.viewmodel.FileTags()) }

            val tracks = effectiveUiState.tracks
            AlbumPageContent(
                uiState = effectiveUiState,
                page = effectivePage,
                navController = navController,
                playerViewModel = playerViewModel,
                isTransitioning = isTransitioning,
                onFavorite = viewModel::toggleFavorite,
                streamed = StreamedAlbumControls(
                    kept = tracks.isNotEmpty() && tracks.all { it.id in kept },
                    onToggleKeep = {
                        if (tracks.all { it.id in kept }) playerViewModel.unkeepStreamed(tracks) else playerViewModel.keepStreamed(tracks)
                    },
                    downloadsState = downloadsState,
                    onDownloadAlbum = { playerViewModel.downloadStreamed(tracks) },
                    onRemoveAlbumDownloads = { playerViewModel.removeDownloads(tracks) },
                    onRemoveDownloadFiles = { playerViewModel.removeDownloadFiles(tracks) },
                    onDownloadTrack = { playerViewModel.downloadStreamed(listOf(it)) },
                    prepare = { playerViewModel.rememberForUse(tracks) },
                    // Opened from the library, the page lists what is on the device: the whole album is one step away.
                    // The source switch changes the songs of this page, in place: it is the same page, with the same header.
                    onShowFullAlbum = if (online) null else { { viewModel.setOnline(true) } },
                    onShowLocal = if (online) { { viewModel.setOnline(false) } } else null,
                    localAvailable = hasLocal,
                    completeOnDevice = complete,
                    decided = decided,
                ),
            )
        }
    }
}

/** An artist of YouTube Music, drawn by the very page a local artist uses. */
@Composable
fun YtmArtistScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    preferLocal: Boolean = false,
    viewModel: YtmArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectDeferredWhileSheetMoving()
    val uiState by viewModel.uiState.collectDeferredWhileSheetMoving()
    // One call for the page while it loads and once it has loaded, so the page is the same one throughout: it is there at
    // once (its parts grey), and the cover has a place to land on without waiting for the source.
    when {
        state.failed -> GradientScreenScaffold { Failed(onRetry = viewModel::load) }
        !state.loading && state.tracks.isEmpty() && state.albums.isEmpty() -> GradientScreenScaffold { Centered("Rien trouvé pour ${state.name}") }
        else -> ArtistPageContent(uiState, navController, playerViewModel, loading = state.loading, online = true, preferLocal = preferLocal, heroKey = "artist:${uiState.name}")
    }
}

/** An album of an added source, drawn by the very page a local album uses. */
@Composable
fun RemoteAlbumScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    isTransitioning: Boolean = false,
    viewModel: RemoteAlbumViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectDeferredWhileSheetMoving()
    val uiState by viewModel.uiState.collectDeferredWhileSheetMoving()
    val page by viewModel.page.collectDeferredWhileSheetMoving()
    val online by viewModel.onlineFlow.collectAsStateWithLifecycle()
    val hasLocal by viewModel.hasLocal.collectAsStateWithLifecycle()
    val complete by viewModel.complete.collectAsStateWithLifecycle()
    val decided by viewModel.decided.collectDeferredWhileSheetMoving()
    // The last downloaded song going (the download removed from the check's menu) leaves nothing on the device to list: the page
    // goes to the whole album, where the plus is to download it again.
    val hadLocal = androidx.compose.runtime.remember { booleanArrayOf(hasLocal) }
    androidx.compose.runtime.LaunchedEffect(hasLocal) {
        if (hadLocal[0] && !hasLocal && !online) viewModel.setOnline(true)
        hadLocal[0] = hasLocal
    }
    val kept by playerViewModel.keptStreamedIds.collectAsStateWithLifecycle()
    val downloadsState = playerViewModel.downloadStates.collectAsStateWithLifecycle()
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val context = androidx.compose.ui.platform.LocalContext.current
    // The cover the trip carried: kept for the life of the page, so when the source's own picture arrives it does not replace
    // the one on show (that swap was a blink of the cover as the page opened).
    val tripCover = remember { if (hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening) hero.uri else null }

    when {
        state.failed -> GradientScreenScaffold { Failed(onRetry = viewModel::load) }
        else -> {
            val effectiveUiState = if (state.loading && uiState.title.isBlank()) {
                com.ikko.aura.viewmodel.AlbumUiState(
                    title = hero.pageTitle ?: hero.srcTitle?.text.orEmpty(),
                    artist = hero.srcSub?.text.orEmpty(),
                    coverUri = hero.uri,
                    loading = true,
                )
            } else {
                uiState.copy(loading = state.loading, coverUri = tripCover ?: uiState.coverUri)
            }
            val heroCover = hero.uri
            val heroCoverKey = hero.cacheKey ?: heroCover?.toString()
            val fallbackTheme by androidx.compose.runtime.produceState<com.ikko.aura.ui.components.AlbumTheme?>(
                when {
                    page != null -> page!!.theme
                    heroCover == null -> com.ikko.aura.ui.components.AlbumTheme.Neutral
                    else -> com.ikko.aura.ui.components.ArtistThemes.peek(heroCover)
                },
                heroCover,
                page != null,
            ) {
                if (page != null || heroCover == null || value != null) return@produceState
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.ikko.aura.ui.components.AlbumArtCache.load(context, heroCover, 192, heroCoverKey)
                        ?.let { com.ikko.aura.ui.components.PictureThemes.of(it, heroCover.toString().hashCode()) }
                        ?: com.ikko.aura.ui.components.AlbumTheme.Neutral
                }
            }
            // Not before the page's read of what is on the device is in (a few frames, inside the trip): it opens on the right buttons, the
            // check or the switch, and does not turn one into the other as it opens.
            val effectivePage = if (!decided) null else page ?: fallbackTheme?.let { com.ikko.aura.viewmodel.AlbumPage(it, com.ikko.aura.viewmodel.FileTags()) }

            val tracks = effectiveUiState.tracks
            AlbumPageContent(
                uiState = effectiveUiState,
                page = effectivePage,
                navController = navController,
                playerViewModel = playerViewModel,
                isTransitioning = isTransitioning,
                onFavorite = viewModel::toggleFavorite,
                streamed = StreamedAlbumControls(
                    kept = tracks.isNotEmpty() && tracks.all { it.id in kept },
                    onToggleKeep = {
                        if (tracks.all { it.id in kept }) playerViewModel.unkeepStreamed(tracks) else playerViewModel.keepStreamed(tracks)
                    },
                    downloadsState = downloadsState,
                    onDownloadAlbum = { playerViewModel.downloadStreamed(tracks) },
                    onRemoveAlbumDownloads = { playerViewModel.removeDownloads(tracks) },
                    onRemoveDownloadFiles = { playerViewModel.removeDownloadFiles(tracks) },
                    onDownloadTrack = { playerViewModel.downloadStreamed(listOf(it)) },
                    prepare = { playerViewModel.rememberForUse(tracks) },
                    // Opened from the library, the page lists what is on the device: the whole album is one step away.
                    // The source switch changes the songs of this page, in place: it is the same page, with the same header.
                    onShowFullAlbum = if (online) null else { { viewModel.setOnline(true) } },
                    onShowLocal = if (online) { { viewModel.setOnline(false) } } else null,
                    localAvailable = hasLocal,
                    completeOnDevice = complete,
                    decided = decided,
                ),
            )
        }
    }
}

/** An artist of an added source, drawn by the very page a local artist uses. */
@Composable
fun RemoteArtistScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    viewModel: RemoteArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectDeferredWhileSheetMoving()
    val uiState by viewModel.uiState.collectDeferredWhileSheetMoving()
    // One call for the page while it loads and once it has loaded, so the page is the same one throughout: it is there at
    // once (its parts grey), and the cover has a place to land on without waiting for the source.
    when {
        state.failed -> GradientScreenScaffold { Failed(onRetry = viewModel::load) }
        !state.loading && state.tracks.isEmpty() && state.albums.isEmpty() -> GradientScreenScaffold { Centered("Rien trouvé pour ${state.name}") }
        else -> ArtistPageContent(uiState, navController, playerViewModel, loading = state.loading, online = true, heroKey = "artist:${uiState.name}")
    }
}

@Composable
private fun Centered(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = AuraColors.TextSecondary)
    }
}

@Composable
private fun Failed(onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("La source ne répond pas pour le moment", style = MaterialTheme.typography.bodyLarge, color = AuraColors.TextSecondary)
            Spacer(Modifier.height(12.dp))
            AuraButton(onClick = onRetry) { Text("Réessayer", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/**
 * Collects a streaming screen's [kotlinx.coroutines.flow.StateFlow] normally at rest, but holds
 * incoming network updates while the fullscreen player sheet is actively morphing open or closed
 * (`sheetCard.frozen == true`) so a network payload arriving mid-spring never triggers a full
 * underlying page recomposition on the Main thread.
 */
@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectDeferredWhileSheetMoving(): androidx.compose.runtime.State<T> {
    val sheetCard = com.ikko.aura.LocalSheetCard.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val state = remember(this) { androidx.compose.runtime.mutableStateOf(value) }
    androidx.compose.runtime.LaunchedEffect(this, lifecycle, sheetCard) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            collectLatest { incoming ->
                if (sheetCard.frozen) {
                    androidx.compose.runtime.snapshotFlow { !sheetCard.frozen }
                        .first { it }
                }
                state.value = incoming
            }
        }
    }
    return state
}
