package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.ExperimentalCoroutinesApi
import dagger.hilt.android.qualifiers.ApplicationContext
import com.ikko.aura.ui.components.buildAlbumTheme
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.FavoritesStore
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.ytm.AlbumOnDevice
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmLibrary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class YtmAlbumState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val coverUrl: String? = null,
    val tracks: List<Track> = emptyList(),
)

@Immutable
data class YtmArtistState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val name: String = "",
    val coverUrl: String? = null,
    val tracks: List<Track> = emptyList(),
    val albums: List<YtmAlbumRef> = emptyList(),
    /** What each album of [albums] is, by its id, when the artist's discography says: an album, a single or an EP. */
    val types: Map<String, com.ikko.aura.reco.authority.ReleaseType> = emptyMap(),
    /** The year each album of [albums] came out, by its id, when the discography says. */
    val years: Map<String, Int> = emptyMap(),
    /** The album each song of [tracks] is on, by the song's id, as the page finds them on the source. */
    val albumOf: Map<String, String> = emptyMap(),
    /** The whole line under each of the first songs ("Album - Single · 2026"), by the song's id, when the catalogue gave it with the page. */
    val subtitleOf: Map<String, String> = emptyMap(),
    /** Artists close to this one, the closest first. */
    val similar: List<SimilarArtist> = emptyList(),
    /** « Apparaît sur »: other artists' albums the artist is credited on, and soundtracks (see [sortAppearances]). */
    val appearsOn: List<YtmAlbumRef> = emptyList(),
    /** The year each album of [appearsOn] came out, by its id, when MusicBrainz says. */
    val appearsYears: Map<String, Int> = emptyMap(),
    /** Whether « Apparaît sur » was looked for to the end: a page left before is looked for again when it is opened again. */
    val appearsDone: Boolean = false,
)

/** What an album's page opens on, decided from the one read of what the device has of the album. */
internal sealed interface AlbumOpening {
    /** The page is the album on the device, final: its downloaded songs, no network. */
    data class OnDevice(val tracks: List<Track>) : AlbumOpening

    /** What the app knows of the album, shown while the source answers. */
    data class Provisional(val tracks: List<Track>) : AlbumOpening

    /** Nothing to show yet: grey rows until the source answers (or the page that is there stays, when only the source switch was pressed). */
    data object Waiting : AlbumOpening

    companion object {
        fun of(view: AlbumOnDevice, online: Boolean, keepPage: Boolean): AlbumOpening = when {
            !online && view.downloaded.isNotEmpty() -> OnDevice(view.downloaded)
            !keepPage && view.known.isNotEmpty() -> Provisional(view.known)
            else -> Waiting
        }
    }
}

/** An album's page made of these songs: named by the first of them. */
private fun pageOf(tracks: List<Track>) = YtmAlbumState(
    loading = false,
    title = tracks.first().album,
    artist = tracks.first().artist,
    coverUrl = tracks.first().artworkUri?.toString(),
    tracks = tracks,
)

@HiltViewModel
class YtmAlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val client: YtmClient,
    private val library: YtmLibrary,
    private val favoritesStore: FavoritesStore,
    private val deezer: com.ikko.aura.data.deezer.DeezerClient,
    private val musicBrainz: com.ikko.aura.data.musicbrainz.MusicBrainzClient,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val albumId: String = savedStateHandle.get<String>("albumId").orEmpty()
    /** Opened from the search, which is explicitly online: the album as the source has it. Everywhere else, what is on the device wins. */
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
    /**
     * Whether the page's first read of what the device has of the album is done. Until it is, the page is not drawn: drawn before, it would
     * show the source switch and, as the read lands a few frames later, turn it into the check. Drawn after, it opens on the right buttons.
     */
    val decided: StateFlow<Boolean> = _decided.asStateFlow()

    /**
     * One read of what the device has of the album. What it says (whether any of it is there, whether all of it is) is published at once, before
     * any of the page's songs, so the page that gets its songs already knows whether it shows the check or the source switch: it does not show
     * one and then, a few frames later and in the middle of the page's arrival, change it for the other.
     */
    private suspend fun refreshLocal(): AlbumOnDevice {
        val view = library.albumOnDevice(albumId)
        _hasLocal.value = view.hasLocal
        _complete.value = view.complete
        _decided.value = true
        return view
    }

    fun setOnline(on: Boolean) {
        if (on == _online.value) return
        _online.value = on
        load(keepPage = true)
    }
    /** The album's reference on its source, for the page that lists all of it. */
    val ref: String get() = albumId
    private val _state = MutableStateFlow(YtmAlbumState())
    val state: StateFlow<YtmAlbumState> = _state.asStateFlow()

    /** The same state a local album page is drawn from, so the page can be the same. */
    val uiState: StateFlow<AlbumUiState> = combine(_state, favoritesStore.favoriteAlbumIds) { album, favorites ->
        AlbumUiState(
            title = album.title,
            artist = album.artist,
            tracks = album.tracks,
            isFavorite = album.tracks.firstOrNull()?.albumId?.let { it in favorites } == true,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AlbumUiState())

    private val _tags = MutableStateFlow(FileTags())

    /** Its colours, read off the cover as a local album's are; null until the album and its cover are in. */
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
            if (storedGenre == null || trackYear == 0) {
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
        // Enrich YTM album metadata (genre + original release year) via Deezer and persist for offline/Local view.
        viewModelScope.launch {
            _state.collect { s ->
                if (!s.loading && s.title.isNotBlank() && s.tracks.isNotEmpty()) {
                    enrichMetadata(s.title, s.artist, s.tracks)
                }
            }
        }
        // The "Local" side opens as soon as a song of this album is on the device (downloaded), and closes when the last one goes:
        // it is not worked out once, when the page opens. Drop the initial emission since load() already runs refreshLocal().
        viewModelScope.launch {
            library.observeDoneKeys().drop(1).collect { refreshLocal() }
        }
    }

    fun toggleFavorite() {
        _state.value.tracks.firstOrNull()?.let { favoritesStore.toggle(it.albumId) }
    }

    /** Asks the source for the album's order, keeps it, and puts the device's page in it if that page is still the one shown. */
    private fun learnOrder() {
        viewModelScope.launch {
            val album = runCatching { withContext(Dispatchers.IO) { client.album(albumId) } }.getOrNull() ?: return@launch
            if (album.songs.isEmpty()) return@launch
            library.saveTrackNumbers(albumId, album.songs.map { YtmLibrary.trackOf(it).id })
            if (_online.value) return@launch
            val view = library.albumOnDevice(albumId)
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
            val localView = refreshLocal()
            if (!_online.value && localView.downloaded.isEmpty()) {
                _online.value = true
            }
            val opening = AlbumOpening.of(localView, online = _online.value, keepPage = keepPage)
            // Once any of it is downloaded, the album is the one on the device: its downloaded songs, no network, from
            // wherever it is opened but the search. That is the page's final state: it does not first show the songs the app knows
            // (not the same list, nor in the same order) to replace them a moment later.
            if (opening is AlbumOpening.OnDevice) {
                _state.value = pageOf(opening.tracks)
                // Songs saved before the app kept their place on the album: the album's order is asked of the source once, kept, and the
                // page put in it. Once kept, the album opens in its order straight away, with no network.
                if (opening.tracks.any { it.trackNumber <= 0 }) learnOrder()
                return@launch
            }
            // What the app already knows of the album is on the page at once, while the source answers (a second or more for an album it
            // has not met): a page that opened on grey rows and then filled in all at once, as the trip ended, read as a stutter.
            val provisional = (opening as? AlbumOpening.Provisional)?.tracks
            if (provisional != null && _state.value.tracks.isEmpty()) {
                _state.value = pageOf(provisional)
            }
            val album = runCatching { withContext(Dispatchers.IO) { client.album(albumId) } }.getOrNull()
            _state.value = if (album == null || album.songs.isEmpty()) {
                // No answer (no network, the source off): the downloaded or known songs of this album are used so the page
                // can still be drawn from them.
                val saved = library.albumOnDevice(albumId).let { it.downloaded.ifEmpty { it.known } }
                if (saved.isEmpty()) YtmAlbumState(loading = false, failed = true)
                else pageOf(saved)
            } else {
                val answered = album.songs.map(YtmLibrary::trackOf).mapIndexed { index, track -> track.copy(trackNumber = index + 1) }
                library.saveTrackNumbers(albumId, answered.map { it.id })
                val shown = _state.value
                // The same songs, in the same order, as the page already shows: it stays as it is (nothing blinks).
                if (provisional != null && !shown.loading && shown.tracks.map { it.id } == answered.map { it.id }) shown
                else YtmAlbumState(
                    loading = false,
                    title = album.ref.title,
                    artist = album.ref.artist,
                    coverUrl = album.ref.thumbnailUrl,
                    tracks = answered,
                )
            }
        }
    }
}

@HiltViewModel
class YtmArtistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    client: YtmClient,
    discographies: com.ikko.aura.reco.authority.ArtistDiscographies,
    deezer: com.ikko.aura.data.deezer.DeezerClient,
    others: ArtistOtherSources,
) : ViewModel() {
    private val name: String = savedStateHandle.get<String>("name").orEmpty()
    private val page = OnlineArtistPage(name, client, discographies, viewModelScope, deezer, others)
    val state: StateFlow<YtmArtistState> = page.state

    /** The same state a local artist page is drawn from. */
    val uiState: StateFlow<ArtistUiState> = state.map { s -> artistUiStateOf(s) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, artistUiStateOf(page.state.value))

    init { page.start() }

    fun load() = page.load()
}

/** The artist page's state from what an online artist's page found: albums apart from singles and EPs, as the discography types them. */
internal fun artistUiStateOf(s: YtmArtistState): ArtistUiState {
    fun albumOf(ref: YtmAlbumRef) = Album(
        id = YtmLibrary.pseudoAlbumId(ref.id),
        title = ref.title,
        artist = ref.artist,
        artistId = 0L,
        artworkUri = ref.thumbnailUrl?.let(android.net.Uri::parse),
        trackCount = 0,
        year = s.years[ref.id] ?: 0,
        remoteId = ref.id,
    )
    val (small, full) = s.albums.partition { s.types[it.id].let { t -> t == com.ikko.aura.reco.authority.ReleaseType.SINGLE || t == com.ikko.aura.reco.authority.ReleaseType.EP } }
    // The most recent first; the ones with no year known after those that have one.
    fun newestFirst(list: List<YtmAlbumRef>) = list.map(::albumOf).sortedByDescending { it.year }
    val appears = s.appearsOn.map { ref -> albumOf(ref).copy(year = s.appearsYears[ref.id] ?: 0) }.sortedByDescending { it.year }
    return ArtistUiState(name = s.name, albums = newestFirst(full), singles = newestFirst(small), tracks = s.tracks, albumOf = s.albumOf, subtitleOf = s.subtitleOf, similar = s.similar, appearsOn = appears)
}
