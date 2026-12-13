package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.playlist.PlaylistRepository
import com.ikko.aura.data.playlist.PlaylistSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val settingsStore: com.ikko.aura.data.SettingsStore,
    private val uriAccessGuard: com.ikko.aura.data.UriAccessGuard,
    private val wispDeck: com.ikko.aura.ai.deck.WispDeck,
    private val favoritesStore: com.ikko.aura.data.FavoritesStore,
) : ViewModel() {

    val favoritePlaylistIds: StateFlow<Set<Long>> = favoritesStore.favoritePlaylistIds

    val playlistLayoutMode: StateFlow<com.ikko.aura.data.AlbumLayoutMode> = settingsStore.currentPlaylistLayoutMode

    private fun parseSort(name: String?): LibrarySort =
        name?.let { runCatching { LibrarySort.valueOf(it) }.getOrNull() } ?: LibrarySort.NAME

    val sort: StateFlow<LibrarySort> = settingsStore.currentLibrarySortName
        .map(::parseSort)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), parseSort(settingsStore.currentLibrarySortName.value))

    fun setSort(newSort: LibrarySort) {
        viewModelScope.launch { settingsStore.setLibrarySortName(newSort.name) }
    }

    fun setPlaylistLayoutMode(mode: com.ikko.aura.data.AlbumLayoutMode) {
        viewModelScope.launch { settingsStore.setPlaylistLayoutMode(mode) }
    }

    fun toggleFavorite(playlistId: Long) {
        favoritesStore.togglePlaylist(playlistId)
    }

    val recentIds: StateFlow<List<Long>> = settingsStore.recentPlaylistIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val isLoaded: StateFlow<Boolean> = playlistRepository.isLoaded

    /** Whether Wisp Deck is on and its model is there: the assistant's button is shown only then. */
    val wispDeckReady: StateFlow<Boolean> = wispDeck.ready

    val playlists: StateFlow<List<PlaylistSummary>> = playlistRepository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playlistRepository.playlists.value)

    val customArtworks: StateFlow<Map<Long, String>> = playlistRepository.playlistCustomArtworks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playlistRepository.playlistCustomArtworks.value)

    val tracksById: StateFlow<Map<String, com.ikko.aura.data.model.Track>> = playlistRepository.tracksById

    fun createPlaylist(name: String, customArtworkUri: String? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(trimmed)
            if (customArtworkUri != null) {
                uriAccessGuard.keep(customArtworkUri)
                playlistRepository.setPlaylistCustomArtwork(id, customArtworkUri)
            }
        }
    }

    fun addTrack(playlistId: Long, trackId: String) {
        viewModelScope.launch { playlistRepository.addTrack(playlistId, trackId); settingsStore.markPlaylistUsed(playlistId) }
    }

    fun createPlaylistAndAddTracks(name: String, trackIds: List<String>, customArtworkUri: String? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(trimmed)
            if (customArtworkUri != null) {
                uriAccessGuard.keep(customArtworkUri)
                playlistRepository.setPlaylistCustomArtwork(id, customArtworkUri)
            }
            trackIds.forEach { playlistRepository.addTrack(id, it) }
            settingsStore.markPlaylistUsed(id)
        }
    }
}
