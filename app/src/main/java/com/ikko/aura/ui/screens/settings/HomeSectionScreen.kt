package com.ikko.aura.ui.screens.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.data.home.HomeSection
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.screens.home.SectionTile
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.HomeWidgetsViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.SettingsViewModel
import com.ikko.aura.viewmodel.rememberAlbumTracks

/** What a row of Home hands to the page of everything it holds, the one that follows (the row's own, and what was left out of it). */
object HomeSectionAll {
    @Volatile var section: HomeSection? = null
}

/**
 * "Plus de …", "Pop", "Nouveautés": every album a row of Home holds (and the ones it left out for lack of room), as tiles in the
 * layout of the album grid of the settings, each one doing what it does on Home.
 */
@Composable
fun HomeSectionScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    homeViewModel: HomeWidgetsViewModel = hiltViewModel(),
) {
    val initialSection = remember { HomeSectionAll.section }
    if (initialSection == null) {
        LaunchedEffect(Unit) { navController.popBackStack() }
        return
    }

    val refused by homeViewModel.refusedAlbumKeys.collectAsStateWithLifecycle(emptySet())
    val blockedList by homeViewModel.blockedArtists.collectAsStateWithLifecycle(emptyList())
    val blocked = remember(blockedList) { blockedList.mapTo(HashSet()) { it.key } }

    val homeState by homeViewModel.homeState.collectAsStateWithLifecycle()
    val liveSection = remember(homeState.sections, initialSection.id) {
        homeState.sections.firstOrNull { it.id == initialSection.id }
    }

    var currentItems by remember(initialSection) {
        mutableStateOf((initialSection.albums + initialSection.spare).distinctBy { it.key })
    }
    val targetCount = remember(initialSection) { currentItems.size }

    // If the entire section is about an artist that gets blocked, leave the page gracefully
    LaunchedEffect(blocked) {
        if (com.ikko.aura.data.home.SectionHold.aboutBlockedArtist(initialSection, blocked)) {
            navController.popBackStack()
        }
    }

    // Reconcile items whenever dislikes, blocked artists, or live pools change
    LaunchedEffect(refused, blocked, liveSection, homeState.rotation) {
        val kept = currentItems.filterNot { com.ikko.aura.data.home.SectionHold.gone(it, blocked, refused) }
        val needed = (targetCount - kept.size).coerceAtLeast(0)
        if (needed > 0) {
            val pool = homeViewModel.poolFor(initialSection.id)
            val candidateSource = (liveSection?.let { it.albums + it.spare }.orEmpty() + initialSection.spare + pool)
                .distinctBy { it.key }
            val takenKeys = kept.mapTo(HashSet()) { it.key }
            val sameArtistAllowed = initialSection.id.startsWith("artist:")
            val seenArtists = if (sameArtistAllowed) mutableSetOf() else kept.flatMapTo(HashSet()) { com.ikko.aura.data.home.HomeRotation.rowArtists(it) }
            val replacements = ArrayList<com.ikko.aura.data.home.SectionAlbum>(needed)
            for (candidate in candidateSource) {
                if (replacements.size >= needed) break
                if (candidate.key in takenKeys || com.ikko.aura.data.home.SectionHold.gone(candidate, blocked, refused)) continue
                val art = if (sameArtistAllowed) emptySet() else com.ikko.aura.data.home.HomeRotation.rowArtists(candidate)
                if (!sameArtistAllowed && art.any { it in seenArtists }) continue
                replacements += candidate
                seenArtists += art
            }
            val updated = kept + replacements
            if (updated != currentItems) {
                currentItems = updated
            }
        } else if (kept.size != currentItems.size) {
            currentItems = kept
        }
    }

    // Keep the in-memory section snapshot in sync for back-navigation
    LaunchedEffect(currentItems) {
        val baseAlbums = initialSection.albums.size
        HomeSectionAll.section = initialSection.copy(
            albums = currentItems.take(baseAlbums),
            spare = currentItems.drop(baseAlbums),
        )
    }

    val ui by settingsViewModel.uiState.collectAsStateWithLifecycle()
    // The album grid's layouts; the list has no tile of its own here, it takes two columns.
    val columns = if (ui.albumLayoutMode == AlbumLayoutMode.GRID_3) 3 else 2
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val tracksOf = rememberAlbumTracks()
    val resolveRef: suspend (com.ikko.aura.data.home.SectionAlbum) -> String? = remember(homeViewModel) {
        { item -> kotlinx.coroutines.withTimeoutOrNull(8_000L) { homeViewModel.albumRefOf(item) } }
    }
    val resolveSong: suspend (com.ikko.aura.data.home.SectionAlbum) -> com.ikko.aura.data.model.Track? = remember(homeViewModel) {
        { item -> kotlinx.coroutines.withTimeoutOrNull(8_000L) { homeViewModel.songFor(item.title, item.artist) } }
    }
    val title = initialSection.title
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
                    item(key = "home_section_header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                        Box(Modifier.takeBackPadding(u * 40f)) { SettingsHeader(title) {} }
                    }
                    itemsIndexed(currentItems, key = { _, it -> it.key }, contentType = { _, _ -> "tile" }) { index, item ->
                        SectionTile(
                            item = item, section = initialSection,
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = tween(320, easing = FastOutSlowInEasing),
                                    placementSpec = tween(380, easing = FastOutSlowInEasing),
                                    fadeOutSpec = tween(160),
                                )
                                .heroRise(index, rows = true),
                            navController = navController, playerViewModel = playerViewModel,
                            resolveRef = resolveRef, onLongPress = { menu.show(it) }, tracksOf = tracksOf,
                            onBlockArtist = homeViewModel::blockArtist,
                            prepareRef = { ref -> homeViewModel.prepareAlbum(ref) },
                            resolveSong = resolveSong,
                            pageKey = pageKey,
                            onUnopenable = homeViewModel::markUnopenable,
                        )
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
