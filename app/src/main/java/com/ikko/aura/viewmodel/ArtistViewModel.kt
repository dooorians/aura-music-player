package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** See [LibraryUiState]'s doc comment — same `List<T>` stability-inference issue applies here. */
@Immutable
data class ArtistUiState(
    val name: String = "",
    val albums: List<Album> = emptyList(),
    /** The artist's singles and EPs, apart from their albums. */
    val singles: List<Album> = emptyList(),
    val tracks: List<Track> = emptyList(),
    /** The artist's songs in the order the listener played them most (the most played first); empty when the page has no such order. */
    val ranked: List<Track> = emptyList(),
    /** The album of each streamed song (by its id), found on the source: a streamed song comes without one. */
    val albumOf: Map<String, String> = emptyMap(),
    /** The whole line under a streamed song, when the catalogue gave it. */
    val subtitleOf: Map<String, String> = emptyMap(),
    /** The artists close to this one (an artist of a source only): their names and pictures. */
    val similar: List<SimilarArtist> = emptyList(),
    /** « Apparaît sur »: other artists' albums the artist is credited on, and soundtracks, the most recent first. */
    val appearsOn: List<Album> = emptyList(),
)

/** An artist close to the one a page is about: [pictureUrl] is theirs, when the catalogue has one. */
@Immutable
data class SimilarArtist(val name: String, val pictureUrl: String?)

@HiltViewModel
class ArtistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    repository: MusicRepository,
    private val discographies: com.ikko.aura.reco.authority.ArtistDiscographies,
    private val smartDao: com.ikko.aura.reco.SmartDao,
) : ViewModel() {

    /** How many times each song was played (a file and its stream counted together), once the stats are read. */
    private val plays = MutableStateFlow<Map<String, Int>>(emptyMap())

    private val artistId: Long = savedStateHandle.get<String>("artistId")?.toLongOrNull() ?: -1L

    /** The artist's real discography, once the catalogues have answered: what tells a single or an EP from an album. */
    private val discography = MutableStateFlow<com.ikko.aura.reco.authority.Discography?>(null)

    // The library's side of the page holds the library: the albums it lacks are on the other side of the switch (En ligne), not here.
    /** What MusicBrainz lists of the artist's appearances, once it has answered: sorts « Apparaît sur ». */
    private val appearances = MutableStateFlow<com.ikko.aura.reco.authority.AppearanceList?>(null)

    private fun stateFor(
        tracks: List<Track>, albums: List<Album>, d: com.ikko.aura.reco.authority.Discography?, extra: List<Album>,
        mb: com.ikko.aura.reco.authority.AppearanceList? = null, withAppearances: Boolean = true,
    ): ArtistUiState = localArtistUiState(artistId, tracks, albums, d, extra, mb, withAppearances)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val name = repository.tracks.value.firstOrNull { it.artistId == artistId }?.artist
                ?: repository.albums.value.firstOrNull { it.artistId == artistId }?.artist
            // Run plays and discography in parallel so local artist opening emits once instead of 3 staggered full-library scans.
            coroutineScope {
                val playsJob = async {
                    val index = com.ikko.aura.reco.StatsIndex(runCatching { smartDao.allStats() }.getOrDefault(emptyList()))
                    repository.tracks.value.filter { it.artistId == artistId }
                        .associate { it.id to (index.of(it.id)?.playCount ?: 0) }
                }
                val discoJob = async {
                    if (name.isNullOrBlank()) null else runCatching { discographies.of(name) }.getOrNull()
                }
                val appJob = async {
                    if (name.isNullOrBlank()) null else runCatching { discographies.appearances(name) }.getOrNull()
                }
                plays.value = playsJob.await()
                val d = discoJob.await()
                val app = appJob.await()
                if (d != null) discography.value = d
                if (app != null) appearances.value = app
            }
        }
    }

    // Seeded from what the repository already holds, so the page's first frame has its content
    // instead of filling in a beat later.
    val uiState: StateFlow<ArtistUiState> = combine(repository.tracks, repository.albums, discography, plays, appearances) { t, a, d, p, mb ->
        val state = stateFor(t, a, d, emptyList(), mb)
        // Only the songs that were played at all are ranked; the page's order stands where nothing was.
        val ranked = state.tracks.filter { (p[it.id] ?: 0) > 0 }.sortedByDescending { p[it.id] ?: 0 }
        state.copy(ranked = ranked)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), stateFor(repository.tracks.value, repository.albums.value, null, emptyList(), withAppearances = false))
}

/** "… - Single", "(EP)": a title that says what it is. */
private val SMALL_TITLE = Regex("(?i)[\\s(\\[-]\\s*(single|ep)\\s*[)\\]]?$")

private fun isSmall(a: Album, d: com.ikko.aura.reco.authority.Discography?): Boolean = when (d?.typeOf(a.title)) {
    com.ikko.aura.reco.authority.ReleaseType.SINGLE, com.ikko.aura.reco.authority.ReleaseType.EP -> true
    com.ikko.aura.reco.authority.ReleaseType.ALBUM -> false
    // Not in the catalogues (or no catalogue): what the files say.
    null -> SMALL_TITLE.containsMatchIn(a.title) || a.trackCount in 1..3
}

/** The page of an artist of the library, with their albums apart from their singles and EPs, the most recent first. */
internal fun localArtistUiState(
    artistId: Long,
    tracks: List<Track>,
    albums: List<Album>,
    d: com.ikko.aura.reco.authority.Discography?,
    extra: List<Album>,
    /** What MusicBrainz lists of the artist's appearances (null: not known yet, or not known to it): sorts « Apparaît sur ». */
    appearances: com.ikko.aura.reco.authority.AppearanceList? = null,
    /** False for a first frame worked out at once, on the main thread: « Apparaît sur » reads every song of the library. */
    withAppearances: Boolean = true,
): ArtistUiState {
    val artistTracks = tracks.filter { it.artistId == artistId }
    // A year the files do not give is the discography's.
    val own = albums.filter { it.artistId == artistId }.map { a -> if (a.year > 0 || d == null) a else a.copy(year = d.yearOf(a.title)) }
    val artistAlbums = (own + extra).sortedByDescending { it.year }
    val (small, full) = artistAlbums.partition { isSmall(it, d) }
    val name = artistTracks.firstOrNull()?.artist ?: artistAlbums.firstOrNull()?.artist ?: ""
    return ArtistUiState(
        name = name,
        albums = full,
        singles = small,
        tracks = artistTracks,
        appearsOn = if (withAppearances) localAppearances(name, artistId, tracks, albums, appearances?.kept, appearances?.rejected.orEmpty()) else emptyList(),
    )
}
