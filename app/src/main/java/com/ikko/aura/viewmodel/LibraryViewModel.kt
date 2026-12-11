package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.TrackLayoutMode
import com.ikko.aura.data.ArtistLayoutMode
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.player.smart.AnalysisReader
import com.ikko.aura.player.smart.SmartShuffle
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The four lists of the library, and the two pages of its menu that are not lists of the library's own: [RECENT] (the albums added last) and [GENRES]. */
enum class LibraryFilter { PLAYLISTS, ALBUMS, ARTISTS, TRACKS, RECENT, GENRES }

/** One genre of the files' tags, and the songs of the library that carry it. */
@Immutable
data class GenreEntry(val name: String, val tracks: List<Track>)
enum class LibrarySort { NAME, DATE_ADDED, ARTIST }
enum class LibraryOriginFilter { ALL, ON_DEVICE, ONLINE }

/**
 * `List<T>` fields make the Compose compiler infer a class as unstable by default — the
 * interface's own mutability isn't guaranteed, even when `T` is stable — which would otherwise
 * force every screen reading this state to recompose on *any* update rather than skip when
 * unchanged. This is always rebuilt via `.copy()`/fresh lists (never mutated in place), so
 * asserting immutability here is correct.
 */
@Immutable
data class LibraryUiState(
    val filter: LibraryFilter = LibraryFilter.TRACKS,
    val sort: LibrarySort = LibrarySort.NAME,
    val originFilter: LibraryOriginFilter = LibraryOriginFilter.ALL,
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    /** The albums whose newest song arrived last, newest first (the library menu's "Ajoutés récemment"). */
    val recentlyAdded: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val isScanning: Boolean = true,
    val albumLayoutMode: AlbumLayoutMode = AlbumLayoutMode.GRID_3,
    val trackLayoutMode: TrackLayoutMode = TrackLayoutMode.GRID_2,
    val artistLayoutMode: ArtistLayoutMode = ArtistLayoutMode.GRID_2,
    val playlistLayoutMode: AlbumLayoutMode = AlbumLayoutMode.GRID_3,
)

private data class LibraryLayoutModes(
    val album: AlbumLayoutMode,
    val track: TrackLayoutMode,
    val artist: ArtistLayoutMode,
    val playlist: AlbumLayoutMode,
)

private data class RepositorySnapshot(
    val tracks: List<Track>,
    val albums: List<Album>,
    val artists: List<Artist>,
    val isScanning: Boolean,
    /** The downloaded albums' dates (seconds), by their id in the lists. */
    val downloadedDates: Map<Long, Long> = emptyMap(),
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: MusicRepository,
    private val analysisReader: AnalysisReader,
    private val selection: LibrarySelection,
    private val ytmLibrary: com.ikko.aura.source.ytm.YtmLibrary,
    private val settingsStore: SettingsStore,
    private val recentlyPlayed: com.ikko.aura.data.RecentlyPlayedTracker,
    private val localGenres: com.ikko.aura.reco.LocalGenres,
    private val smartDao: com.ikko.aura.reco.SmartDao,
    private val trackMetaDao: com.ikko.aura.reco.TrackMetaDao,
    private val playlistRepository: com.ikko.aura.data.playlist.PlaylistRepository,
    private val trackCredits: com.ikko.aura.data.credits.TrackCreditsStore,
    private val favoritesStore: com.ikko.aura.data.FavoritesStore,
) : ViewModel() {

    /** All library tracks keyed by id, computed off the main thread by [PlaylistRepository]. */
    val tracksById: StateFlow<Map<String, Track>> = playlistRepository.tracksById

    /** Starred albums (both on-device and streamed/YTM) for the Library "Favoris" section. */
    val favoriteAlbums: StateFlow<List<Album>> = combine(
        repository.albums,
        ytmLibrary.observeKnown(),
        ytmLibrary.observeKept(),
        favoritesStore.favoriteAlbumIds,
    ) { albums, known, kept, favoriteIds ->
        favoriteAlbumsOf(albums, known, kept, favoriteIds)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Builds a shuffled queue sequenced so consecutive tracks are ones Automix can mix — see
     * [SmartShuffle]. Suspending rather than a state field: it is a one-shot answer to a button
     * press, it reads the analysis files off the main thread, and the caller wants the queue in
     * hand to start playing it.
     */
    /** Re-reads MediaStore after a deletion the system has just confirmed. */
    fun rescan() {
        viewModelScope.launch { repository.refresh(forceRescan = true) }
    }

    /**
     * The tracks of the albums played most this month (30 days), the most played album first: what "Les plus écoutés"
     * plays. The app counts plays by album, so this is the albums' order, each in its own track order. Where nothing was
     * played this month, the most played ever.
     */
    suspend fun mostPlayedTracks(): List<Track> {
        val plays = recentlyPlayed.playCounts.first()
        val monthAgo = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val ranked = plays.filter { it.lastPlayedAtMs >= monthAgo }.ifEmpty { plays }.sortedByDescending { it.playCount }
        val byAlbum = ytmLibrary.withFiles(uiState.value.tracks).groupBy { it.albumId }
        return ranked.flatMap { byAlbum[it.albumId].orEmpty() }
    }

    suspend fun smartShuffle(): List<Track> {
        // Only what has a file: a song of another source whose download was deleted is not shuffled in.
        val tracks = ytmLibrary.withFiles(uiState.value.tracks)
        if (tracks.isEmpty()) return emptyList()
        val analyses = analysisReader.analysesFor(tracks.map { it.id })
        return withContext(Dispatchers.Default) {
            SmartShuffle.order(tracks, analysisOf = { analyses[it.id] })
        }
    }

    /** The songs that are files of the device (downloaded), and the albums that have a song that is not: what the lists mark as not downloaded. */
    val downloadedIds: StateFlow<Set<String>> = ytmLibrary.observeDoneKeys()
        .map { it.toHashSet<String>() as Set<String> }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val albumDeviceState: StateFlow<com.ikko.aura.source.ytm.YtmLibrary.AlbumDeviceState> = ytmLibrary.observeAlbumDeviceState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.ikko.aura.source.ytm.YtmLibrary.AlbumDeviceState(emptySet(), emptySet()))

    /**
     * The genres carried by the device's files (local MediaStore tracks + downloaded streamed tracks), sorted by
     * track count descending. Resolves MediaStore genres first, then scanned track tags, then artist metadata.
     */
    val genres: StateFlow<List<GenreEntry>> = combine(
        repository.tracks,
        ytmLibrary.observeKept(),
        ytmLibrary.observeDoneKeys(),
    ) { localTracks, kept, doneKeys ->
        val doneSet = doneKeys.toHashSet()
        val downloaded = kept.filter { it.id in doneSet }
        val allTracks = if (downloaded.isEmpty()) localTracks else {
            val seen = HashSet<String>(localTracks.size + downloaded.size)
            val merged = ArrayList<Track>(localTracks.size + downloaded.size)
            for (t in localTracks) if (seen.add(t.id)) merged.add(t)
            for (t in downloaded) if (seen.add(t.id)) merged.add(t)
            merged
        }
        val byTrack = localGenres.byTrackId()
        val tagGenresByTrack = runCatching { trackMetaDao.allTags() }.getOrDefault(emptyList()).associate { row ->
            val list = row.genres.split('\u0000').mapNotNull { com.ikko.aura.reco.GenreNormalizer.normalize(it) }
            row.trackId to (list.firstOrNull { !com.ikko.aura.reco.GenreNormalizer.isGeneric(it) } ?: list.firstOrNull())
        }
        val artistGenresByKey = runCatching { smartDao.allArtists() }.getOrDefault(emptyList()).associate { row ->
            val parsed = runCatching {
                val arr = org.json.JSONArray(row.genresJson)
                (0 until arr.length()).mapNotNull { i -> com.ikko.aura.reco.GenreNormalizer.normalize(arr.optString(i)) }
            }.getOrDefault(emptyList())
            row.artistKey to (parsed.firstOrNull { !com.ikko.aura.reco.GenreNormalizer.isGeneric(it) } ?: parsed.firstOrNull())
        }
        allTracks.mapNotNull { t ->
            val genre = byTrack[t.id]
                ?: tagGenresByTrack[t.id]
                ?: artistGenresByKey[com.ikko.aura.reco.ArtistNames.primaryKey(t.artist)]
            genre?.let { it to t }
        }
            .groupBy({ it.first }, { it.second })
            .map { (name, songs) ->
                GenreEntry(
                    name,
                    songs.sortedWith(
                        compareBy<Track>({ it.artist.lowercase() }, { it.album.lowercase() }, { it.discNumber }, { it.trackNumber }, { it.title.lowercase() }),
                    ),
                )
            }
            .sortedWith(compareByDescending<GenreEntry> { it.tracks.size }.thenBy { it.name.lowercase() })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val filter = selection.filter
    private val originFilter = kotlinx.coroutines.flow.MutableStateFlow(LibraryOriginFilter.ALL)
    // Kept in the settings, so the library opens sorted as it was left.
    private val sort = settingsStore.librarySortName.map { name ->
        name?.let { runCatching { LibrarySort.valueOf(it) }.getOrNull() } ?: LibrarySort.NAME
    }.distinctUntilChanged()

    private val repositorySnapshot = combine(
        repository.tracks,
        // The device's albums, then the ones kept or downloaded from the other sources (YouTube Music, JioSaavn, a Subsonic server…).
        combine(repository.albums, ytmLibrary.observeLibraryAlbums()) { local, downloaded ->
            if (downloaded.isEmpty()) {
                local
            } else {
                val localIds = local.mapTo(HashSet(local.size)) { it.id }
                local + downloaded.filter { d -> d.id !in localIds }
            }
        },
        // The device's artists, then those of the songs added from the other sources that the device has no artist for.
        combine(repository.artists, ytmLibrary.observeLibraryArtists()) { local, streamed ->
            if (streamed.isEmpty()) {
                local
            } else {
                val have = local.mapTo(HashSet(local.size)) { com.ikko.aura.reco.ArtistNames.primaryKey(it.name) }
                (local + streamed.filter { com.ikko.aura.reco.ArtistNames.primaryKey(it.name) !in have }).sortedBy { it.name.lowercase() }
            }
        },
        repository.isScanning,
        ytmLibrary.observeDownloadedAlbumDates(),
    ) { tracks, albums, artists, isScanning, downloadedDates ->
        RepositorySnapshot(tracks, albums, artists, isScanning, downloadedDates)
    }

    private val sortedSnapshot = combine(repositorySnapshot, sort) { snapshot, s ->
        val albumDates = albumDatesOf(snapshot.tracks, snapshot.downloadedDates)
        SortedSnapshot(
            s,
            sortTracks(snapshot.tracks, s),
            sortAlbums(snapshot.albums, s, albumDates),
            sortArtists(snapshot.artists, s, snapshot.tracks),
            snapshot,
        )
    }.flowOn(Dispatchers.Default)

    private val layoutModes = combine(
        settingsStore.albumLayoutMode,
        settingsStore.trackLayoutMode,
        settingsStore.artistLayoutMode,
        settingsStore.playlistLayoutMode,
    ) { a, t, ar, p -> LibraryLayoutModes(a, t, ar, p) }

    // The sort is the one the lists were sorted by, handed over with them: read apart, the new sort arrived a step before the lists in its
    // order, and the page took the sort's change for the lists' (see the library's sort menu).
    val uiState: StateFlow<LibraryUiState> = combine(
        filter,
        sortedSnapshot,
        originFilter,
        layoutModes,
    ) { f, sorted, origin, layouts ->
        val snapshot = sorted.snapshot
        val filteredTracks = when (origin) {
            LibraryOriginFilter.ALL -> sorted.tracks
            LibraryOriginFilter.ON_DEVICE -> ytmLibrary.withFiles(sorted.tracks)
            LibraryOriginFilter.ONLINE -> sorted.tracks.filter { com.ikko.aura.source.ytm.YtmLibrary.isStreamed(it) }
        }
        val filteredAlbums = when (origin) {
            LibraryOriginFilter.ALL -> sorted.albums
            LibraryOriginFilter.ON_DEVICE -> sorted.albums.filter { it.remoteId == null || it.id in snapshot.downloadedDates }
            LibraryOriginFilter.ONLINE -> sorted.albums.filter { it.remoteId != null }
        }
        val filteredArtists = when (origin) {
            LibraryOriginFilter.ALL -> sorted.artists
            LibraryOriginFilter.ON_DEVICE -> sorted.artists.filter { it.id > 0L }
            LibraryOriginFilter.ONLINE -> sorted.artists.filter { it.id < 0L }
        }
        LibraryUiState(
            filter = f,
            sort = sorted.sort,
            originFilter = origin,
            tracks = filteredTracks,
            albums = filteredAlbums,
            recentlyAdded = recentlyAddedOf(snapshot.tracks, snapshot.albums, snapshot.downloadedDates),
            artists = filteredArtists,
            isScanning = snapshot.isScanning,
            albumLayoutMode = layouts.album,
            trackLayoutMode = layouts.track,
            artistLayoutMode = layouts.artist,
            playlistLayoutMode = layouts.playlist,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    init {
        // Les analyses que le premier « Aléatoire » lira, lues d'avance une fois l'appli démarrée et calme (voir AnalysisReader.warm).
        viewModelScope.launch {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS + ANALYSES_WARM_AFTER_MS)
            val tracks = uiState.first { it.tracks.isNotEmpty() }.tracks
            analysisReader.warm(ytmLibrary.withFiles(tracks).map { it.id })
        }
        // Who is on each YouTube Music song of the library, deferred past initial startup on low-priority
        // efficiency-core threads so the backlog never competes with the first seconds of UI interaction.
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.BACKLOG_DELAY_MS)
            val tracks = repository.tracks.first { it.isNotEmpty() }
            trackCredits.backlog(tracks.asSequence().map { it.id }.filter { it.startsWith("ytm:") }.toList())
        }
        // The library's artists: two short names joined by "&" are a duet when both are known (see TrackCredits.names).
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            repository.artists.collect { list -> com.ikko.aura.reco.TrackCredits.libraryArtists = list.mapTo(HashSet()) { com.ikko.aura.reco.ArtistNames.key(it.name) } }
        }
        viewModelScope.launch { repository.refresh() }
    }

    /** A page asked for from elsewhere (Home's "Tout voir"), until the library has opened it. */
    val openRequest: StateFlow<LibraryFilter?> = selection.openRequest
    fun clearOpenRequest() = selection.requestOpen(null)

    fun setFilter(newFilter: LibraryFilter) {
        selection.select(newFilter)
    }

    fun setSort(newSort: LibrarySort) {
        viewModelScope.launch { settingsStore.setLibrarySortName(newSort.name) }
    }

    fun setOriginFilter(newOrigin: LibraryOriginFilter) {
        originFilter.value = newOrigin
    }

    fun setAlbumLayoutMode(mode: AlbumLayoutMode) {
        viewModelScope.launch { settingsStore.setAlbumLayoutMode(mode) }
    }

    fun setTrackLayoutMode(mode: TrackLayoutMode) {
        viewModelScope.launch { settingsStore.setTrackLayoutMode(mode) }
    }

    fun setArtistLayoutMode(mode: ArtistLayoutMode) {
        viewModelScope.launch { settingsStore.setArtistLayoutMode(mode) }
    }

    fun setPlaylistLayoutMode(mode: AlbumLayoutMode) {
        viewModelScope.launch { settingsStore.setPlaylistLayoutMode(mode) }
    }

    /**
     * The sort menu applied to albums too, not only to tracks.
     *
     * It used to leave them in the repository's own title order whatever was chosen, which made
     * the menu a no-op on the Albums tab — and, once the alphabet strip arrived, made it lie:
     * the strip indexed by artist under "Artiste" while the grid was still ordered by title, so
     * every letter jumped somewhere arbitrary.
     *
     * "Date d'ajout" keeps the title order: an album has no added-on date of its own, only its
     * tracks do, and inventing one out of the first track's would order the grid by something
     * the listener cannot see.
     */
    private fun sortAlbums(albums: List<Album>, sort: LibrarySort, albumDates: Map<Long, Long>): List<Album> = when (sort) {
        LibrarySort.NAME -> albums.sortedWith(
            compareBy<Album> { sortKey(it.title) }.thenBy { sortKey(it.artist) },
        )
        LibrarySort.ARTIST -> albums.sortedWith(
            compareBy<Album> { sortKey(it.artist) }.thenBy { sortKey(it.title) },
        )
        LibrarySort.DATE_ADDED -> albums.sortedWith(
            compareByDescending<Album> { albumDates[it.id] ?: 0L }.thenBy { sortKey(it.title) },
        )
    }

    private fun sortTracks(tracks: List<Track>, sort: LibrarySort): List<Track> = when (sort) {
        LibrarySort.NAME -> tracks.sortedWith(
            compareBy<Track> { sortKey(it.title) }.thenBy { sortKey(it.artist) },
        )
        LibrarySort.ARTIST -> tracks.sortedWith(
            compareBy<Track> { sortKey(it.artist) }.thenBy { sortKey(it.title) },
        )
        LibrarySort.DATE_ADDED -> tracks.sortedWith(
            compareByDescending<Track> { it.addedAtSec }.thenBy { sortKey(it.title) },
        )
    }

    private fun sortArtists(artists: List<Artist>, sort: LibrarySort, tracks: List<Track>): List<Artist> = when (sort) {
        LibrarySort.NAME, LibrarySort.ARTIST -> artists.sortedBy { sortKey(it.name) }
        LibrarySort.DATE_ADDED -> {
            val newestByArtist = HashMap<String, Long>()
            val newestById = HashMap<Long, Long>()
            for (t in tracks) {
                if (t.addedAtSec <= 0L) continue
                if (t.artistId != 0L) newestById.merge(t.artistId, t.addedAtSec, ::maxOf)
                val key = com.ikko.aura.reco.ArtistNames.primaryKey(t.artist)
                if (key.isNotEmpty()) newestByArtist.merge(key, t.addedAtSec, ::maxOf)
            }
            artists.sortedWith(
                compareByDescending<Artist> { a ->
                    maxOf(
                        newestById[a.id] ?: 0L,
                        newestByArtist[com.ikko.aura.reco.ArtistNames.primaryKey(a.name)] ?: 0L,
                    )
                }.thenBy { sortKey(it.name) },
            )
        }
    }

    private fun albumDatesOf(tracks: List<Track>, downloaded: Map<Long, Long>): Map<Long, Long> {
        val newest = HashMap<Long, Long>(downloaded)
        for (t in tracks) {
            if (t.addedAtSec <= 0L) continue
            newest.merge(t.albumId, t.addedAtSec, ::maxOf)
            t.remoteAlbumId?.let { ref ->
                newest.merge(com.ikko.aura.source.ytm.YtmLibrary.pseudoAlbumId(ref), t.addedAtSec, ::maxOf)
            }
        }
        return newest
    }

    /** The albums by the arrival of their newest song, the newest first; the ones with no known date are left out. */
    private fun recentlyAddedOf(tracks: List<Track>, albums: List<Album>, downloaded: Map<Long, Long>): List<Album> {
        val newest = albumDatesOf(tracks, downloaded)
        return albums.filter { (newest[it.id] ?: 0L) > 0L }.sortedByDescending { newest[it.id] }.take(RECENT_COUNT)
    }

    private companion object {
        /** What the page of the albums added last holds. */
        const val RECENT_COUNT = 60
        private val DIACRITICS = Regex("\\p{Mn}+")
    }
}

/** Accent-insensitive sort key aligned with [com.ikko.aura.ui.components.indexLetterOf] (`#` before `A`..`Z`). */
internal fun sortKey(raw: String): String {
    val trimmed = raw.trimStart()
    if (trimmed.isEmpty()) return "\u0000"
    val folded = java.text.Normalizer.normalize(trimmed, java.text.Normalizer.Form.NFD)
        .replace(DIACRITICS_REGEX, "")
        .lowercase()
    val first = folded.firstOrNull() ?: return "\u0000"
    return if (first in 'a'..'z') folded else "\u0000$folded"
}

private val DIACRITICS_REGEX = Regex("\\p{Mn}+")

private class SortedSnapshot(
    val sort: LibrarySort,
    val tracks: List<Track>,
    val albums: List<Album>,
    val artists: List<Artist>,
    val snapshot: RepositorySnapshot,
)

/** After the start-up's own background work (Home's covers, the snapshot): the analyses are read behind it. */
private const val ANALYSES_WARM_AFTER_MS = 5_000L
