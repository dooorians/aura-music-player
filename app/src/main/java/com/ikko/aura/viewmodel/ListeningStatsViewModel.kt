package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistIdentityEntity
import com.ikko.aura.reco.ListenEntity
import com.ikko.aura.reco.RecoDao
import com.ikko.aura.reco.SmartDao
import com.ikko.aura.reco.SongFeaturesEntity
import com.ikko.aura.reco.TrackMetaDao
import com.ikko.aura.reco.TrackStatsEntity
import com.ikko.aura.reco.TrackTagsEntity
import com.ikko.aura.source.ytm.YtmLibrary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.emitAll

/**
 * Feeds the Statistiques screen and Library's Statistiques folder reactively from on-device
 * listening history (`reco_listens`), track stats, tags, MusicBrainz artist origins, and audio features.
 */
@HiltViewModel
class ListeningStatsViewModel @Inject constructor(
    recoDao: RecoDao,
    smartDao: SmartDao,
    trackMetaDao: TrackMetaDao,
    repository: MusicRepository,
    ytmLibrary: YtmLibrary,
) : ViewModel() {

    private val inputs = combine<Any?, Array<Any?>>(
        recoDao.observeRecentListens(6_000),
        smartDao.observeAllStats(),
        repository.tracks,
        ytmLibrary.observeKnown(),
        repository.albums,
        repository.artists,
        trackMetaDao.observeAllTags(),
        trackMetaDao.observeAllIdentities(),
        trackMetaDao.observeAllSongFeatures(),
    ) { values -> values }

    // Chaque morceau joué ou passé change l'historique : recalculer tout (6 000 écoutes, toute la bibliothèque) à chaque fois prenait
    // les cœurs de l'interface pendant un enchaînement de « suivant » et l'ouverture du lecteur qui le suit. Voir settledLatest.
    val uiState: StateFlow<ListeningStatsUiState> = inputs
        .settledLatest(STATS_QUIET_MS, compute = ::computeFrom)
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ListeningStatsUiState(),
        )
}

/** Le silence de l'historique attendu avant de recalculer les statistiques : bien après un enchaînement de « suivant ». */
internal const val STATS_QUIET_MS = 2_000L

/** Et l'écran laissé tranquille depuis au moins ce temps : un calcul ne tombe pas sous le doigt. */
internal const val STATS_UNTOUCHED_MS = 1_000L

/** Tant qu'on touche l'écran, à quel rythme on regarde s'il a été lâché. */
internal const val STATS_TOUCH_POLL_MS = 200L

/**
 * [compute] de la dernière valeur : la première tout de suite (l'écran s'ouvre), les suivantes une fois que rien n'est venu pendant [quietMs]
 * (une rafale de changements ne coûte qu'un calcul, à sa fin), et que l'écran n'a pas été touché depuis [STATS_UNTOUCHED_MS].
 * [sinceTouchMs] : depuis combien de temps l'écran n'a pas été touché ; l'horloge du téléphone dans l'appli, la leur dans les tests.
 */
internal fun <T, R> kotlinx.coroutines.flow.Flow<T>.settledLatest(
    quietMs: Long,
    sinceTouchMs: () -> Long = { android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt },
    compute: (T) -> R,
): kotlinx.coroutines.flow.Flow<R> =
    kotlinx.coroutines.flow.flow {
        var computed = false
        emitAll(
            this@settledLatest.transformLatest { value ->
                if (computed) {
                    kotlinx.coroutines.delay(quietMs)
                    while (sinceTouchMs() < STATS_UNTOUCHED_MS) {
                        kotlinx.coroutines.delay(STATS_TOUCH_POLL_MS)
                    }
                }
                emit(compute(value))
                // Seulement une fois donnée : une première valeur remplacée pendant son calcul n'a rien montré, la suivante est encore immédiate.
                computed = true
            },
        )
    }

private fun computeFrom(values: Array<Any?>): ListeningStatsUiState {
        @Suppress("UNCHECKED_CAST") val listens = values[0] as List<ListenEntity>
        @Suppress("UNCHECKED_CAST") val stats = values[1] as List<TrackStatsEntity>
        @Suppress("UNCHECKED_CAST") val localTracks = values[2] as List<Track>
        @Suppress("UNCHECKED_CAST") val knownStreamed = values[3] as List<Track>
        @Suppress("UNCHECKED_CAST") val albums = values[4] as List<Album>
        @Suppress("UNCHECKED_CAST") val artists = values[5] as List<Artist>
        @Suppress("UNCHECKED_CAST") val tags = values[6] as List<TrackTagsEntity>
        @Suppress("UNCHECKED_CAST") val identities = values[7] as List<ArtistIdentityEntity>
        @Suppress("UNCHECKED_CAST") val features = values[8] as List<SongFeaturesEntity>
    return ListeningStatsCalculator.compute(
            listens = listens,
            trackStats = stats,
            localTracks = localTracks,
            knownStreamedTracks = knownStreamed,
            localAlbums = albums,
            localArtists = artists,
            trackTags = tags,
            artistIdentities = identities,
            songFeatures = features,
        )
}
