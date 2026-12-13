package com.ikko.aura.viewmodel

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.FavoritesStore
import com.ikko.aura.data.model.Album
import com.ikko.aura.source.jiosaavn.JioSaavnClient
import com.ikko.aura.source.jiosaavn.JioSaavnTracks
import com.ikko.aura.source.remote.RemoteAlbumPage
import com.ikko.aura.source.remote.RemoteSources
import com.ikko.aura.source.remote.RemoteTracks
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.components.buildAlbumTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val JIOSAAVN = "jiosaavn"

/** An album of an added source, as the shared album page is drawn from it. */
@HiltViewModel
class RemoteAlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sources: RemoteSources,
    private val library: com.ikko.aura.source.ytm.YtmLibrary,
    private val favoritesStore: FavoritesStore,
    private val jioSaavn: JioSaavnClient,
    private val deezer: com.ikko.aura.data.deezer.DeezerClient,
    private val musicBrainz: com.ikko.aura.data.musicbrainz.MusicBrainzClient,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val sourceId: String = savedStateHandle.get<String>("source").orEmpty()
    private val albumId: String = savedStateHandle.get<String>("albumId").orEmpty()
    private val _online = MutableStateFlow(savedStateHandle.get<Boolean>("online") ?: false)
    /** Which side of the source switch is on: the whole album on the source (true), or what is on the device. The page stays; its songs change. */
    val onlineFlow: StateFlow<Boolean> = _online.asStateFlow()
    val online: Boolean get() = _online.value
    private val _hasLocal = MutableStateFlow(false)
    /** Whether any of the album is on the device: what the "Local" side of the switch has to show. */
    val hasLocal: StateFlow<Boolean> = _hasLocal.asStateFlow()
    private val _complete = MutableStateFlow(false)
    /** Whether every song of the album the app knows is downloaded: the page then shows the check in place of the source switch. */
    val complete: StateFlow<Boolean> = _complete.asStateFlow()
    private val _decided = MutableStateFlow(false)
    /** Whether the page's first read of what the device has of the album is done: the page is not drawn before (see [YtmAlbumViewModel.decided]). */
    val decided: StateFlow<Boolean> = _decided.asStateFlow()

    /** One read of what the device has of the album, published at once (see [YtmAlbumViewModel]): the whole catalogue is no longer rebuilt for each question. */
    private suspend fun refreshLocal(): com.ikko.aura.source.ytm.AlbumOnDevice {
        val view = library.albumOnDevice("$sourceId:$albumId")
        _hasLocal.value = view.hasLocal
        _complete.value = view.complete
        _decided.value = true
        return view
    }
    /** The album's reference on its source, for the page that lists all of it. */
    val ref: String get() = "$sourceId:$albumId"

    fun setOnline(on: Boolean) {
        if (on == _online.value) return
        _online.value = on
        load(keepPage = true)
    }
    private val _state = MutableStateFlow(YtmAlbumState())
    val state: StateFlow<YtmAlbumState> = _state.asStateFlow()

    val uiState: StateFlow<AlbumUiState> = combine(_state, favoritesStore.favoriteAlbumIds) { album, favorites ->
        AlbumUiState(
            title = album.title,
            artist = album.artist,
            tracks = album.tracks,
            isFavorite = album.tracks.firstOrNull()?.albumId?.let { it in favorites } == true,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AlbumUiState())

    private val _tags = MutableStateFlow(FileTags())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val themeFlow: StateFlow<com.ikko.aura.ui.components.AlbumTheme?> = _state
        .map { it.tracks.firstOrNull() }
        .distinctUntilChangedBy { it?.albumId to it?.artworkUri }
        .mapLatest { track -> track?.let { buildAlbumTheme(context, it) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val page: StateFlow<AlbumPage?> = combine(themeFlow, _tags) { theme, tags ->
        theme?.let { AlbumPage(it, tags) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var metaFetchedKey: String? = null

    private fun enrichMetadata(title: String, artist: String, tracks: List<Track>) {
        if (title.isBlank()) return
        val primaryArtist = com.ikko.aura.reco.ArtistNames.primary(artist).ifBlank { artist }
        val key = "$primaryArtist|$title"
        if (metaFetchedKey == key) return
        metaFetchedKey = key
        viewModelScope.launch(Dispatchers.IO) {
            val storedGenre = library.storedGenreOfAlbum(ref)
                ?.takeUnless { com.ikko.aura.data.deezer.DeezerClient.isUmbrellaGenre(it) }
            val trackYear = tracks.maxOfOrNull { it.year } ?: 0
            if (storedGenre != null || trackYear > 0) {
                _tags.value = FileTags(genre = storedGenre, year = trackYear)
            }
            if (storedGenre == null || trackYear == 0 || sourceId == JIOSAAVN) {
                val meta = deezer.albumMeta(primaryArtist, title)
                val mbGenre = if (storedGenre == null) musicBrainz.topSubGenre(primaryArtist) else null
                val resolvedYear = meta?.year?.takeIf { it > 0 } ?: trackYear
                val resolvedGenre = mbGenre ?: meta?.genre ?: storedGenre
                if (resolvedYear > 0 || resolvedGenre != null) {
                    _tags.value = FileTags(genre = resolvedGenre, year = resolvedYear)
                    library.saveAlbumMeta(ref, resolvedYear, resolvedGenre)
                }
            }
        }
    }

    init {
        load()
        // Enrich external album metadata (genre + original release year) as soon as title/tracks arrive.
        viewModelScope.launch {
            _state.collect { s ->
                if (!s.loading && s.title.isNotBlank() && s.tracks.isNotEmpty()) {
                    enrichMetadata(s.title, s.artist, s.tracks)
                }
            }
        }
        // Downloads finishing or going change what is on the device and whether it is all there, while the page is open.
        // Drop the initial emission since load() already calls refreshLocal().
        viewModelScope.launch { library.observeDoneKeys().drop(1).collect { refreshLocal() } }
    }

    fun toggleFavorite() {
        _state.value.tracks.firstOrNull()?.let { favoritesStore.toggle(it.albumId) }
    }

    /** Asks JioSaavn for the album's order, keeps it, and puts the device's page in it if that page is still the one shown. */
    private fun learnOrder() {
        viewModelScope.launch {
            val ref = "$sourceId:$albumId"
            val raw = runCatching { jioSaavn.albumDetails(albumId) }.getOrNull() ?: return@launch
            library.saveTrackNumbers(ref, raw.songs.map { "jiosaavn:${it.id}" })
            if (_online.value) return@launch
            val view = library.albumOnDevice(ref)
            val shown = _state.value.tracks
            if (view.downloaded.isNotEmpty() && view.downloaded.map { it.id } != shown.map { it.id } &&
                view.downloaded.mapTo(HashSet()) { it.id } == shown.mapTo(HashSet()) { it.id }
            ) {
                _state.value = _state.value.copy(tracks = view.downloaded)
            }
        }
    }

    /** [keepPage]: the source switch changes the songs of the page that is there, it does not empty it first. */
    fun load(keepPage: Boolean = false) {
        if (!keepPage) _state.value = YtmAlbumState()
        viewModelScope.launch {
            val onDevice = refreshLocal().downloaded
            if (!_online.value) {
                if (onDevice.isNotEmpty()) {
                    _state.value = YtmAlbumState(
                        loading = false,
                        title = onDevice.first().album,
                        artist = onDevice.first().artist,
                        coverUrl = onDevice.first().artworkUri?.toString(),
                        tracks = onDevice,
                    )
                    // Songs saved before the app kept their place on the album: the order is asked of JioSaavn once, kept, and the page
                    // put in it.
                    if (sourceId == JIOSAAVN && onDevice.any { it.trackNumber <= 0 }) learnOrder()
                    return@launch
                } else {
                    // Nothing downloaded on device: switch cleanly to En ligne so the switch matches what is shown.
                    _online.value = true
                }
            }
            if (sourceId == JIOSAAVN) {
                val ref = "$sourceId:$albumId"
                val raw = runCatching { jioSaavn.albumDetails(albumId) }.getOrNull()
                _state.value = if (raw == null) {
                    // No answer: what the app knows of the album (downloaded or kept) is the page.
                    val saved = library.downloadedOfAlbum(ref).ifEmpty { library.knownOfAlbum(ref) }
                    if (saved.isEmpty()) YtmAlbumState(loading = false, failed = true)
                    else YtmAlbumState(
                        loading = false,
                        title = saved.first().album,
                        artist = saved.first().artist,
                        coverUrl = saved.first().artworkUri?.toString(),
                        tracks = saved,
                    )
                } else {
                    library.saveTrackNumbers(ref, raw.songs.map { "jiosaavn:${it.id}" })
                    val title = JioSaavnTracks.unescape(raw.title)
                    val cleanArtist = com.ikko.aura.reco.ArtistNames.primary(raw.artist).ifBlank { raw.artist }
                    YtmAlbumState(
                        loading = false,
                        title = title,
                        artist = cleanArtist,
                        coverUrl = raw.image.replace(Regex("150x150|50x50"), "500x500").replace(Regex("^http://"), "https://").ifEmpty { null },
                        tracks = raw.songs.mapIndexed { index, song ->
                            // Every song carries its album, whatever the listing said.
                            JioSaavnTracks.trackOf(song).copy(
                                album = title,
                                remoteAlbumId = ref,
                                albumId = com.ikko.aura.source.jiosaavn.jioSaavnAlbumId(albumId, song.id),
                                trackNumber = index + 1,
                            )
                        },
                    )
                }
                return@launch
            }
            val client = sources.client(sourceId)
            val page: RemoteAlbumPage? = client?.let { runCatching { withContext(Dispatchers.IO) { it.album(albumId) } }.getOrNull() }
            _state.value = if (client == null || page == null || page.songs.isEmpty()) {
                // No answer: the downloaded songs of this album are files, and the page can be drawn from them.
                val saved = library.downloadedOfAlbum("$sourceId:$albumId")
                if (saved.isEmpty()) YtmAlbumState(loading = false, failed = true)
                else YtmAlbumState(
                    loading = false,
                    title = saved.first().album,
                    artist = saved.first().artist,
                    coverUrl = saved.first().artworkUri?.toString(),
                    tracks = saved,
                )
            } else {
                val tracks = page.songs.map { song ->
                    // Every song carries its album, whatever the listing said.
                    RemoteTracks.trackOf(sourceId, song.copy(albumId = albumId, album = page.album.title.ifEmpty { song.album }), client)
                }
                YtmAlbumState(
                    loading = false,
                    title = page.album.title,
                    artist = page.album.artist.ifEmpty { tracks.firstOrNull()?.artist.orEmpty() },
                    coverUrl = client.coverUrl(page.album.coverId, RemoteTracks.COVER_PX),
                    tracks = tracks,
                )
            }
        }
    }
}

/** An artist of an added source, or across all active online sources (`unified`), by name. */
@HiltViewModel
class RemoteArtistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sources: RemoteSources,
    private val ytm: YtmClient,
    private val jioSaavn: JioSaavnClient,
    private val discographies: com.ikko.aura.reco.authority.ArtistDiscographies,
) : ViewModel() {
    private val sourceId: String = savedStateHandle.get<String>("source").orEmpty()
    private val name: String = savedStateHandle.get<String>("name").orEmpty()
    private val _state = MutableStateFlow(YtmArtistState(name = name))
    val state: StateFlow<YtmArtistState> = _state.asStateFlow()

    val uiState: StateFlow<ArtistUiState> = _state.map { s -> artistUiStateOf(s) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ArtistUiState(name = name))

    init { load() }

    /** The albums the page lacked of the artist's real discography, found afterwards: the page is there at once, they join it as they come. */
    private fun completeLater(shown: List<YtmAlbumRef>) {
        viewModelScope.launch(Dispatchers.IO) {
            val more = runCatching { discographies.completion(name, shown) }.getOrNull() ?: return@launch
            if (more.albums.isEmpty()) return@launch
            _state.value = _state.value.let { s ->
                s.copy(albums = (s.albums + more.albums).distinctBy { it.id }, types = s.types + more.types, years = s.years + more.years)
            }
        }
    }

    /**
     * The page, at once, with what the name alone allows; then checked against the artist's real discography, which takes its time:
     * what is not theirs goes, and the type and the year of each release come in.
     */
    private fun present(tracks: List<Track>, albums: List<YtmAlbumRef>) {
        val (mine, theirAlbums) = discographies.byName(name, tracks, albums)
        _state.value = YtmArtistState(
            loading = false,
            name = name,
            coverUrl = mine.firstOrNull { it.artworkUri != null }?.artworkUri?.toString() ?: theirAlbums.firstOrNull { it.thumbnailUrl != null }?.thumbnailUrl,
            tracks = mine,
            albums = theirAlbums,
        )
        viewModelScope.launch(Dispatchers.IO) {
            val page = runCatching { discographies.verify(name, mine, theirAlbums) }.getOrNull() ?: return@launch
            _state.value = _state.value.copy(tracks = page.tracks, albums = page.albums, types = page.types, years = page.years)
            completeLater(page.albums)
        }
    }

    fun load() {
        _state.value = YtmArtistState(name = name)
        // Looked up while the sources answer, not after them.
        discographies.prefetch(viewModelScope, name)
        viewModelScope.launch {
            if (sources.isRemoteId(sourceId)) {
                val client = sources.client(sourceId)
                val result = client?.let {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            val key = name.lowercase()
                            val songs = it.search(name).songs.filter { s ->
                                val a = s.artist.lowercase()
                                a.contains(key) || key.contains(a)
                            }
                            songs to it.artistAlbums(name)
                        }
                    }.getOrNull()
                }
                _state.value = if (client == null || result == null || (result.first.isEmpty() && result.second.isEmpty())) {
                    YtmArtistState(loading = false, failed = client == null || result == null, name = name)
                } else {
                    present(
                        result.first.map { RemoteTracks.trackOf(sourceId, it, client) },
                        result.second.map { a -> YtmAlbumRef("$sourceId:${a.id}", a.title, a.artist, client.coverUrl(a.coverId, RemoteTracks.COVER_PX)) },
                    )
                    _state.value
                }
            } else {
                val key = name.lowercase()
                val (answered, attempted) = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val activeRemotes = sources.active()
                        val remoteJobs = activeRemotes.map { handle ->
                            async {
                                runCatching {
                                    val songs = handle.client.search(name).songs
                                        .filter { s ->
                                            val a = s.artist.lowercase()
                                            a.contains(key) || key.contains(a)
                                        }
                                        .map { RemoteTracks.trackOf(handle.config.id, it, handle.client) }
                                    val albums = handle.client.artistAlbums(name).map { a ->
                                        YtmAlbumRef(
                                            "${handle.config.id}:${a.id}",
                                            a.title,
                                            a.artist,
                                            handle.client.coverUrl(a.coverId, RemoteTracks.COVER_PX),
                                        )
                                    }
                                    songs to albums
                                }.getOrNull()
                            }
                        }
                        val ytmJob = if (ytm.isEnabled()) {
                            async {
                                runCatching {
                                    val songs = async { ytm.artistSongs(name).map(YtmLibrary::trackOf) }
                                    val albums = async { runCatching { ytm.artistAlbums(name) }.getOrDefault(emptyList()) }
                                    songs.await() to albums.await()
                                }.getOrNull()
                            }
                        } else null
                        val saavnJob = async {
                            runCatching {
                                val songs = jioSaavn.searchSongsOrThrow(name)
                                    .map(JioSaavnTracks::trackOf)
                                    .filter { s ->
                                        val a = s.artist.lowercase()
                                        a.contains(key) || key.contains(a)
                                    }
                                songs to emptyList<YtmAlbumRef>()
                            }.getOrNull()
                        }
                        val totalAttempted = remoteJobs.size + (if (ytmJob != null) 1 else 0) + 1
                        val results = buildList {
                            remoteJobs.forEach { it.await()?.let(::add) }
                            ytmJob?.await()?.let(::add)
                            saavnJob.await()?.let(::add)
                        }
                        results to totalAttempted
                    }
                }
                if (answered.isEmpty()) {
                    _state.value = YtmArtistState(loading = false, failed = attempted > 0, name = name)
                } else {
                    val tracks = answered
                        .flatMap { it.first }
                        .groupBy { it.title.lowercase().trim() }
                        .values
                        .map { group ->
                            group.firstOrNull { !it.id.startsWith("ytm:") && !it.id.startsWith("jiosaavn:") }
                                ?: group.maxByOrNull { it.bitrateKbps }!!
                        }
                    val albums = answered
                        .flatMap { it.second }
                        .distinctBy { it.title.lowercase().trim() }
                    present(tracks, albums)
                }
            }
        }
    }
}
