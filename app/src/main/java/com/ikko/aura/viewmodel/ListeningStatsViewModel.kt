package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ListenEntity
import com.ikko.aura.reco.RecoDao
import com.ikko.aura.reco.SmartDao
import com.ikko.aura.reco.TrackStatsEntity
import com.ikko.aura.source.ytm.YtmLibrary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/**
 * Feeds the Statistiques screen and Library's Statistiques folder reactively from on-device
 * `reco_listens` + `track_stats` joined with the device & streamed catalogues.
 */
@HiltViewModel
class ListeningStatsViewModel @Inject constructor(
    recoDao: RecoDao,
    smartDao: SmartDao,
    repository: MusicRepository,
    ytmLibrary: YtmLibrary,
) : ViewModel() {

    val uiState: StateFlow<ListeningStatsUiState> = combine<Any?, ListeningStatsUiState>(
        recoDao.observeRecentListens(6_000),
        smartDao.observeAllStats(),
        repository.tracks,
        ytmLibrary.observeKnown(),
        repository.albums,
        repository.artists,
    ) { values ->
        @Suppress("UNCHECKED_CAST") val listens = values[0] as List<ListenEntity>
        @Suppress("UNCHECKED_CAST") val stats = values[1] as List<TrackStatsEntity>
        @Suppress("UNCHECKED_CAST") val localTracks = values[2] as List<Track>
        @Suppress("UNCHECKED_CAST") val knownStreamed = values[3] as List<Track>
        @Suppress("UNCHECKED_CAST") val albums = values[4] as List<Album>
        @Suppress("UNCHECKED_CAST") val artists = values[5] as List<Artist>
        ListeningStatsCalculator.compute(
            listens = listens,
            trackStats = stats,
            localTracks = localTracks,
            knownStreamedTracks = knownStreamed,
            localAlbums = albums,
            localArtists = artists,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ListeningStatsUiState(),
        )
}
