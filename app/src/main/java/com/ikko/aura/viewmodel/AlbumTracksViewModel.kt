package com.ikko.aura.viewmodel

import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The library's songs grouped by album: what an album's long-press menu needs to know about the album's songs. */
@HiltViewModel
class AlbumTracksViewModel @Inject constructor(
    repository: MusicRepository,
    private val favoritesStore: com.ikko.aura.data.FavoritesStore,
) : ViewModel() {
    val favoriteAlbumIds: StateFlow<Set<Long>> = favoritesStore.favoriteAlbumIds

    fun toggleFavorite(albumId: Long) = favoritesStore.toggle(albumId)

    val byAlbum: StateFlow<Map<Long, List<Track>>> = repository.tracks
        // In the album's own order (disc, then track), whatever the library is sorted by.
        .map { it.groupBy { track -> track.albumId }.mapValues { (_, songs) -> songs.sortedWith(compareBy({ s -> s.discNumber }, { s -> s.trackNumber })) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
}

/** The songs of an album, as the library knows them now. */
@Composable
fun rememberAlbumTracks(viewModel: AlbumTracksViewModel = hiltViewModel()): (Long) -> List<Track> {
    val map = viewModel.byAlbum.collectAsStateWithLifecycle().value
    return { id -> map[id].orEmpty() }
}
