package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.catalog.SearchTaste
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.util.runCatchingCancellable
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmArtistRef
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.source.ytm.YtmSong
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import org.schabi.newpipe.extractor.Page
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn

enum class SearchFilter { ALL, TRACKS, ALBUMS, ARTISTS }

/** Where the search looks: the library, the sources, or both. */
enum class SearchScope { LOCAL, ONLINE, ALL }

/** One online source the search can use, and whether it is on. */
@Immutable
data class SearchSource(val id: String, val name: String, val enabled: Boolean)

@Immutable
data class SearchUiState(
    val query: String = "",
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val singles: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val filter: SearchFilter = SearchFilter.ALL,
) {
    val isEmpty: Boolean get() = query.isBlank()
    val hasResults: Boolean get() = tracks.isNotEmpty() || albums.isNotEmpty() || singles.isNotEmpty() || artists.isNotEmpty()
}

/** What the YouTube Music section of the search shows. Nothing at all unless the source is on. */
@Immutable
data class YtmSearchState(
    val enabled: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: Boolean = false,
    /** Searched, and nothing came back. */
    val empty: Boolean = false,
    val hasMore: Boolean = false,
    val results: List<Track> = emptyList(),
    val albums: List<YtmAlbumRef> = emptyList(),
    val artists: List<YtmArtistRef> = emptyList(),
    /** Ids of results already kept in the library. */
    val saved: Set<String> = emptySet(),
) {
    /** Whether the section has anything to say: a search in flight, results, a failure, or an honest "nothing". */
    val active: Boolean get() = enabled && (loading || error || empty || results.isNotEmpty() || albums.isNotEmpty() || artists.isNotEmpty())
}

/** What one added source answered to the search. */
@Immutable
data class RemoteSection(
    val sourceId: String,
    val name: String,
    val loading: Boolean = true,
    val error: Boolean = false,
    val songs: List<Track> = emptyList(),
    val albums: List<YtmAlbumRef> = emptyList(),
    val singles: List<YtmAlbumRef> = emptyList(),
    val artists: List<String> = emptyList(),
    /** The artists close to the one searched, shown after [artists]. */
    val closeArtists: List<String> = emptyList(),
) {
    val hasContent: Boolean get() = loading || error || songs.isNotEmpty() || albums.isNotEmpty() || singles.isNotEmpty() || artists.isNotEmpty() || closeArtists.isNotEmpty()
}

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    savedStateHandle: androidx.lifecycle.SavedStateHandle,
    private val repository: MusicRepository,
    private val settings: SettingsStore,
    private val ytmClient: YtmClient,
    private val ytmLibrary: YtmLibrary,
    private val ytmDownloads: com.ikko.aura.source.ytm.YtmDownloads,
    private val remoteSources: com.ikko.aura.source.remote.RemoteSources,
    private val jioSaavnClient: com.ikko.aura.source.jiosaavn.JioSaavnClient,
    private val searchIndex: com.ikko.aura.catalog.TrackSearchIndex,
    order: com.ikko.aura.source.SourceOrder,
    private val engine: com.ikko.aura.reco.RecommendationEngine,
    private val deezer: com.ikko.aura.data.deezer.DeezerClient,
) : ViewModel() {

    /** Who the listener listens to. Read from what is on the device when a search begins, and again when that reading is old. */
    private val taste = MutableStateFlow(SearchTaste.None)
    private var tasteReadAtMs = 0L

    private suspend fun readTaste() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (tasteReadAtMs != 0L && now - tasteReadAtMs < TASTE_TTL_MS) return
        tasteReadAtMs = now
        runCatchingCancellable { withContext(Dispatchers.Default) { engine.searchTaste() } }
            .onSuccess { taste.value = it }
            .onFailure { tasteReadAtMs = 0L }
    }

    /** The sources in the priority the user gave them. */
    val sourceOrder: StateFlow<List<String>> = order.order
        .stateIn(viewModelScope, SharingStarted.Eagerly, listOf("local", "ytm"))

    private val remoteSearch = MutableStateFlow<List<RemoteSection>>(emptyList())
    private val jioSaavnSearch = MutableStateFlow<RemoteSection?>(null)

    /** The sources the user added, each with what it found: first on the page, as they are the ones chosen. */

    private var remoteJob: Job? = null
    private var jioSaavnJob: Job? = null

    /** Survives process death: see [SearchSavedState]. */
    private val saved = SearchSavedState(savedStateHandle)
    private val query = MutableStateFlow(saved.query)
    private val filter = MutableStateFlow(saved.filter)

    private val ytmSearch = MutableStateFlow(YtmSearchState())
    private var nextPage: Page? = null
    private var searchedQuery = ""
    private var ytmJob: Job? = null
    private val ytmSideJobs = mutableListOf<Job>()

    init {
        viewModelScope.launch {
            query.map { it.isNotBlank() }.distinctUntilChanged().collect { typing -> if (typing) readTaste() }
        }
        viewModelScope.launch {
            query.debounce { if (it.isBlank()) 0L else YTM_DEBOUNCE_MS }
                .distinctUntilChanged()
                .collect { rawQuery ->
                    jioSaavnJob?.cancel()
                    val q = rawQuery.trim()
                    if (q.length < 2) {
                        jioSaavnSearch.value = null
                        return@collect
                    }
                    jioSaavnSearch.value = RemoteSection("jiosaavn", "JioSaavn", loading = true)
                    jioSaavnJob = launch {
                        try {
                            val tracks = withContext(Dispatchers.IO) {
                                jioSaavnClient.searchSongsOrThrow(q).map(com.ikko.aura.source.jiosaavn.JioSaavnTracks::trackOf)
                            }
                            jioSaavnSearch.value = RemoteSection("jiosaavn", "JioSaavn", loading = false, songs = tracks)
                        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // A request that failed after this search was replaced throws its own error, not a
                            // cancellation: without this, the old query's error landed over the new query's songs.
                            ensureActive()
                            jioSaavnSearch.value = RemoteSection("jiosaavn", "JioSaavn", loading = false, error = true)
                        }
                    }
                }
        }

        viewModelScope.launch {
            combine(remoteSources.configs, query.debounce { if (it.isBlank()) 0L else YTM_DEBOUNCE_MS }) { configs, q -> configs.filter { it.enabled }.map { it.id } to q.trim() }
                .distinctUntilChanged()
                .collect { (ids, q) ->
                    remoteJob?.cancel()
                    if (q.length < 2 || ids.isEmpty()) {
                        remoteSearch.value = emptyList()
                        return@collect
                    }
                    remoteSearch.value = ids.map { RemoteSection(it, remoteSources.nameOf(it)) }
                    remoteJob = launch {
                        ids.forEach { id ->
                            launch {
                                val client = remoteSources.client(id)
                                val found = client?.let { runCatchingCancellable { withContext(Dispatchers.IO) { it.search(q) } } }
                                val section = if (client == null || found == null || found.isFailure) {
                                    RemoteSection(id, remoteSources.nameOf(id), loading = false, error = true)
                                } else {
                                    withContext(Dispatchers.Default) {
                                        val r = found.getOrThrow()
                                        RemoteSection(
                                            sourceId = id,
                                            name = remoteSources.nameOf(id),
                                            loading = false,
                                            songs = r.songs.map { com.ikko.aura.source.remote.RemoteTracks.trackOf(id, it, client) }.distinctBy { it.id },
                                            albums = r.albums.distinctBy { it.id }.map { a ->
                                                YtmAlbumRef("$id:${a.id}", a.title, a.artist, client.coverUrl(a.coverId, com.ikko.aura.source.remote.RemoteTracks.COVER_PX))
                                            },
                                            artists = r.artists.map { it.name }.distinct(),
                                        )
                                    }
                                }
                                remoteSearch.update { list -> list.map { if (it.sourceId == id) section else it } }
                            }
                        }
                    }
                }
        }
        viewModelScope.launch {
            combine(settings.ytmEnabled, query.debounce { if (it.isBlank()) 0L else YTM_DEBOUNCE_MS }) { on, q -> on to q.trim() }
                .distinctUntilChanged()
                .collect { (on, q) ->
                    ytmJob?.cancel()
                    ytmSideJobs.forEach { it.cancel() }
                    ytmSideJobs.clear()
                    nextPage = null
                    if (!on || q.length < 2) {
                        ytmSearch.value = YtmSearchState(enabled = on)
                        return@collect
                    }
                    searchedQuery = q
                    ytmSearch.value = YtmSearchState(enabled = true, loading = true)
                    // Albums and artists come on their own, so the songs are never held up by them.
                    ytmSideJobs += launch {
                        val albums = runCatchingCancellable { withContext(Dispatchers.IO) { ytmClient.searchAlbums(q).distinctBy { it.id } } }.getOrDefault(emptyList())
                        if (q == searchedQuery) ytmSearch.update { it.copy(albums = albums) }
                    }
                    ytmSideJobs += launch {
                        val artists = runCatchingCancellable { withContext(Dispatchers.IO) { ytmClient.searchArtists(q).distinctBy { it.name } } }.getOrDefault(emptyList())
                        if (q == searchedQuery) ytmSearch.update { it.copy(artists = artists) }
                    }
                    ytmJob = launch {
                        val page = runCatchingCancellable { withContext(Dispatchers.IO) { ytmClient.search(q) } }
                        if (q != searchedQuery) return@launch // The query moved on while this was on its way.
                        nextPage = page.getOrNull()?.next
                        val songs = page.getOrNull()?.songs.orEmpty()
                        val mappedResults = withContext(Dispatchers.Default) { songs.map(YtmLibrary::trackOf).distinctBy { it.id } }
                        ytmSearch.update {
                            it.copy(
                                loading = false,
                                error = page.isFailure,
                                empty = page.isSuccess && songs.isEmpty() && it.albums.isEmpty() && it.artists.isEmpty(),
                                hasMore = nextPage != null,
                                results = mappedResults,
                            )
                        }
                    }
                }
        }
    }

    val savedTrackIds: StateFlow<Set<String>> = ytmLibrary.observeKeptIds()
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** The next page of the same search, added under the results already there. */
    fun loadMoreYtm() {
        val page = nextPage ?: return
        if (ytmSearch.value.loadingMore || ytmSearch.value.loading) return
        val q = searchedQuery
        ytmSearch.update { it.copy(loadingMore = true, error = false) }
        ytmJob = viewModelScope.launch {
            val more = runCatchingCancellable { withContext(Dispatchers.IO) { ytmClient.searchMore(q, page) } }
            if (q != searchedQuery) return@launch // The query moved on while this was on its way.
            nextPage = more.getOrNull()?.next ?: if (more.isFailure) page else null
            val existingIds = ytmSearch.value.results.mapTo(HashSet()) { it.id }
            val added = withContext(Dispatchers.Default) {
                more.getOrNull()?.songs.orEmpty().map(YtmLibrary::trackOf).filter { it.id !in existingIds }
            }
            ytmSearch.update { state ->
                state.copy(
                    loadingMore = false,
                    error = more.isFailure,
                    hasMore = nextPage != null,
                    results = state.results + added,
                )
            }
        }
    }

    fun saveYtm(track: Track) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmLibrary.keep(listOf(track)) } }
    }

    fun removeYtm(track: Track) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmLibrary.unkeep(listOf(track.id)) } }
    }

    /** In-app downloaded tracks (JioSaavn / YTM / remote) presented seamlessly inside Local Search. */
    private val downloadedTracks: StateFlow<List<Track>> = combine(
        ytmLibrary.observeKept(),
        ytmDownloads.entries,
    ) { kept, entries ->
        kept.filter { entries[it.id]?.state == com.ikko.aura.source.ytm.DownloadState.DONE }
    }.distinctUntilChanged().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val localCatalog: StateFlow<Triple<List<Track>, List<Album>, List<Artist>>> = combine(
        repository.tracks,
        repository.albums,
        repository.artists,
        downloadedTracks,
    ) { mediaTracks, mediaAlbums, mediaArtists, dlTracks ->
        if (dlTracks.isEmpty()) {
            Triple(mediaTracks, mediaAlbums, mediaArtists)
        } else {
            val existingTrackIds = mediaTracks.mapTo(HashSet(mediaTracks.size)) { it.id }
            val extraTracks = dlTracks.filter { it.id !in existingTrackIds }
            val allTracks = mediaTracks + extraTracks

            val existingAlbumKeys = mediaAlbums.mapTo(HashSet(mediaAlbums.size)) {
                "${it.title.lowercase().trim()}|${it.artist.lowercase().trim()}"
            }
            val dlAlbums = YtmLibrary.albumsOf(dlTracks).filter {
                "${it.title.lowercase().trim()}|${it.artist.lowercase().trim()}" !in existingAlbumKeys
            }
            val allAlbums = mediaAlbums + dlAlbums

            val existingArtistKeys = mediaArtists.mapTo(HashSet(mediaArtists.size)) {
                com.ikko.aura.reco.ArtistNames.primaryKey(it.name)
            }
            val dlArtists = dlTracks
                .groupBy { com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }
                .filter { (key, _) -> key.isNotEmpty() && key !in existingArtistKeys }
                .map { (key, list) ->
                    val displayName = list.first().artist.substringBefore(',').substringBefore(" feat.").trim().ifEmpty { list.first().artist }
                    val albumCount = list.map { it.album.lowercase().trim() }.distinct().size
                    val syntheticId = -((key.hashCode().toLong() and 0x7FFFFFFFL).coerceAtLeast(1L))
                    Artist(
                        id = syntheticId,
                        name = displayName,
                        albumCount = albumCount,
                        trackCount = list.size,
                    )
                }
            val allArtists = mediaArtists + dlArtists
            Triple(allTracks, allAlbums, allArtists)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Triple(emptyList(), emptyList(), emptyList()))

    val uiState: StateFlow<SearchUiState> = combine(
        query.debounce { if (it.isBlank()) 0L else FILTER_DEBOUNCE_MS },
        filter,
        localCatalog,
        downloadedTracks,
    ) { q, f, (tracks, albums, artists), dlTracks ->
        if (q.isBlank()) {
            SearchUiState(query = q, filter = f)
        } else {
            val limits = com.ikko.aura.catalog.LocalSearch.Limits(
                tracks = if (f == SearchFilter.ALL || f == SearchFilter.TRACKS) 30 else 0,
                albums = if (f == SearchFilter.ALL || f == SearchFilter.ALBUMS) 20 else 0,
                artists = if (f == SearchFilter.ALL || f == SearchFilter.ARTISTS) 15 else 0,
            )
            // When in-app downloads exist (not in MediaStore FTS index), scan the unified local catalog directly
            // so downloaded tracks, albums, singles and artists are always found alongside device files.
            val indexed = if (dlTracks.isEmpty()) {
                searchIndex.hits(q)
                    ?.let { com.ikko.aura.catalog.LocalSearch.fromHits(q, it, tracks, albums, artists, limits) }
                    ?.takeUnless { it.isEmpty }
            } else {
                null
            }
            val found = indexed ?: com.ikko.aura.catalog.LocalSearch.scan(q, tracks, albums, artists, limits)

            val (localSingles, localFullAlbums) = found.albums.partition { isLocalSingleOrEp(it) }
            SearchUiState(
                query = q,
                tracks = found.tracks,
                albums = localFullAlbums,
                singles = localSingles,
                artists = found.artists,
                filter = f
            )
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    /** The results of every source put together, and the artist they are about; the artists close to that one are still to come. */
    private class Found(val query: String, val taste: SearchTaste, val intent: SearchTaste.Intent?, val section: RemoteSection)

    private val found: kotlinx.coroutines.flow.SharedFlow<Found> = combine(
        query.debounce { if (it.isBlank()) 0L else YTM_DEBOUNCE_MS },
        ytmSearch,
        jioSaavnSearch,
        remoteSearch,
        taste,
    ) { q, ytm, jiosaavn, remote, taste ->
        val bestArtists = com.ikko.aura.catalog.OnlineSearchRanker.filterArtists(
            query = q,
            ytmArtists = ytm.artists,
            otherArtists = (jiosaavn?.artists ?: emptyList()) + remote.flatMap { it.artists },
            taste = taste,
        )
        // Nothing is looked for online under two letters: no artist is meant either.
        val intent = if (q.trim().length < 2) null else taste.intentOf(q, bestArtists)
        val bestSongs = com.ikko.aura.catalog.OnlineSearchRanker.mergeSongs(
            query = q,
            ytmSongs = ytm.results,
            jioSaavnSongs = jiosaavn?.songs.orEmpty(),
            remoteSongs = remote.flatMap { it.songs },
            taste = taste,
            intent = intent,
        )

        val allAlbums = ytm.albums + (jiosaavn?.albums ?: emptyList()) + remote.flatMap { it.albums }
        val distinctAlbums = taste.arrangeAlbums(q, intent, allAlbums.distinctBy { it.title.lowercase().trim() + "|" + it.artist.lowercase().trim() })
        val (remoteSingles, remoteFullAlbums) = distinctAlbums.partition { isRemoteSingleOrEp(it) }

        Found(q, taste, intent, RemoteSection(
            sourceId = "unified",
            name = "Meilleurs Résultats",
            loading = ytm.loading || (jiosaavn?.loading == true) || remote.any { it.loading },
            // Offline, or every source refusing: said, instead of an empty list. A source that is off does not count.
            error = run {
                val states = buildList {
                    if (ytm.enabled) add(ytm.error)
                    jiosaavn?.let { add(it.error) }
                    remote.forEach { add(it.error) }
                }
                states.isNotEmpty() && states.all { it }
            },
            songs = bestSongs,
            albums = remoteFullAlbums,
            singles = remoteSingles,
            artists = bestArtists
        ))
    }.flowOn(Dispatchers.Default).shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val closeMemo = android.util.LruCache<String, List<String>>(64)

    /** The artists close to the one searched, with that one's key: null while they are looked for, empty when there are none. */
    private val closeArtists: kotlinx.coroutines.flow.Flow<Pair<String?, List<String>?>> = found
        .map { f -> f.intent?.let { it.key to it.name } }
        .distinctUntilChanged { a, b -> a?.first == b?.first }
        .flatMapLatest { intent ->
            if (intent == null) return@flatMapLatest flowOf<Pair<String?, List<String>?>>(null to null)
            val (key, name) = intent
            flow<Pair<String?, List<String>?>> {
                closeMemo.get(key)?.let { emit(key to it); return@flow }
                emit(key to null)
                val close = kotlinx.coroutines.withTimeoutOrNull(CLOSE_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) { similarArtistsOf(deezer, name).map { it.name } }
                }.orEmpty()
                if (close.isNotEmpty()) closeMemo.put(key, close)
                emit(key to close)
            }
        }

    val unifiedRemoteState: StateFlow<RemoteSection> = combine(found, closeArtists) { f, (key, close) ->
        val artists = f.taste.arrangeArtists(f.query, f.intent, f.section.artists, close.takeIf { key == f.intent?.key })
        f.section.copy(artists = artists.matching, closeArtists = artists.close)
    }.distinctUntilChanged().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RemoteSection("unified", "Meilleurs Résultats"))

    val unifiedHasMore = ytmSearch.map { it.hasMore }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val unifiedLoadingMore = ytmSearch.map { it.loadingMore }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setQuery(value: String) {
        query.value = value
        saved.query = value
    }

    /** The online sources, YouTube Music first, then the ones the user added. */
    val sources: StateFlow<List<SearchSource>> = combine(settings.ytmEnabled, remoteSources.configs) { ytmOn, configs ->
        listOf(SearchSource(YTM_SOURCE_ID, "YouTube Music", ytmOn)) +
            configs.sortedBy { it.createdAt }.map { SearchSource(it.id, it.name, it.enabled) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recents: StateFlow<List<com.ikko.aura.data.RecentSearchItem>> = settings.searchRecents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Remembers the exact item the listener tapped in search (album, artist, track) for 1-tap direct reopening. */
    fun rememberRecent(item: com.ikko.aura.data.RecentSearchItem) {
        viewModelScope.launch { settings.addSearchRecent(item) }
    }

    /** Resolves a recent track entry against the live local library (including in-app downloads) when available. */
    fun resolveTrack(entry: com.ikko.aura.data.RecentSearchItem.TrackEntry): Track =
        repository.tracks.value.firstOrNull { it.id == entry.id }
            ?: downloadedTracks.value.firstOrNull { it.id == entry.id }
            ?: entry.toTrack()

    fun resolveLocalAlbum(albumId: Long): Album? =
        repository.albums.value.firstOrNull { it.id == albumId }
            ?: localCatalog.value.second.firstOrNull { it.id == albumId }

    fun clearRecents() {
        viewModelScope.launch { settings.clearSearchRecents() }
    }
    
    fun setFilter(newFilter: SearchFilter) {
        filter.value = newFilter
        saved.filter = newFilter
    }
    

    private companion object {
        const val FILTER_DEBOUNCE_MS = 120L
        const val YTM_DEBOUNCE_MS = 300L
        const val YTM_SOURCE_ID = "ytm"
        const val TASTE_TTL_MS = 10 * 60_000L
        /** Past this the other results are shown in the place of the close artists. */
        const val CLOSE_TIMEOUT_MS = 5_000L
        val SMALL_RELEASE_TITLE = Regex("(?i)[\\s(\\[–—-]\\s*(single|ep)\\s*[)\\]]?$")

        fun isLocalSingleOrEp(album: Album): Boolean =
            SMALL_RELEASE_TITLE.containsMatchIn(album.title) || album.trackCount in 1..3

        fun isRemoteSingleOrEp(album: YtmAlbumRef): Boolean =
            album.isSingleOrEp || SMALL_RELEASE_TITLE.containsMatchIn(album.title)
    }
}
