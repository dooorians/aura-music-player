package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.FavoritesStore
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistRepository
import com.ikko.aura.data.playlist.PlaylistSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** What the Favoris page shows: the favourite albums, the favourite songs, and the playlist those songs live in (null before the first heart). */
@Immutable
data class FavoritesUiState(
    val albums: List<Album> = emptyList(),
    val favoriteTracks: List<Track> = emptyList(),
    val favoritesPlaylistId: Long? = null,
    /** The songs of each favourite album, streamed ones included, to play them all. */
    val albumSongs: Map<Long, List<Track>> = emptyMap(),
    val loaded: Boolean = false,
)

@HiltViewModel
class FavoritesViewModel @Inject constructor(
    repository: MusicRepository,
    favoritesStore: FavoritesStore,
    playlistRepository: PlaylistRepository,
    ytmLibrary: com.ikko.aura.source.ytm.YtmLibrary,
) : ViewModel() {

    val uiState: StateFlow<FavoritesUiState> = combine<Any?, FavoritesUiState>(
        repository.albums,
        repository.tracks,
        favoritesStore.favoriteAlbumIds,
        ytmLibrary.observeKnown(),
        ytmLibrary.observeKept(),
        playlistRepository.playlists,
    ) { values ->
        @Suppress("UNCHECKED_CAST") val albums = values[0] as List<Album>
        @Suppress("UNCHECKED_CAST") val tracks = values[1] as List<Track>
        @Suppress("UNCHECKED_CAST") val favoriteIds = values[2] as Set<Long>
        @Suppress("UNCHECKED_CAST") val known = values[3] as List<Track>
        @Suppress("UNCHECKED_CAST") val kept = values[4] as List<Track>
        @Suppress("UNCHECKED_CAST") val playlists = values[5] as List<PlaylistSummary>
        val favorites = playlists.firstOrNull { it.isFavorites }
        val favoriteAlbums = favoriteAlbumsOf(albums, known, kept, favoriteIds)
        FavoritesUiState(
            albums = favoriteAlbums,
            albumSongs = albumSongsOf(tracks, known, favoriteAlbums.mapTo(HashSet()) { it.id }),
            // As Home's "Tes préférés" resolves them: the device's songs, then the kept streams, then the streams Wisp knows.
            favoriteTracks = favorites?.trackIds.orEmpty().let { ids ->
                if (ids.isEmpty()) emptyList()
                else {
                    val byId = tracks.associateBy { it.id }
                    val keptById = kept.associateBy { it.id }
                    val knownById = known.associateBy { it.id }
                    ids.mapNotNull { byId[it] ?: keptById[it] ?: knownById[it] }
                }
            },
            favoritesPlaylistId = favorites?.id,
            loaded = true,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FavoritesUiState())
}
