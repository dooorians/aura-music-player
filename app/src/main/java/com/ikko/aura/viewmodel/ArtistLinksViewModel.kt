package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.authority.ArtistDiscographies
import com.ikko.aura.reco.authority.Discography
import com.ikko.aura.source.ytm.YtmClient
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The other side of an artist's page: the source switch (En ligne / Local) changes the songs and the albums of the page that is on screen,
 * in place. A page of the library gets its online side from here, a page of the sources gets its library side.
 */
@HiltViewModel
class ArtistLinksViewModel @Inject constructor(
    private val repository: MusicRepository,
    private val ytmLibrary: com.ikko.aura.source.ytm.YtmLibrary,
    private val client: YtmClient,
    private val discographies: ArtistDiscographies,
    private val engine: com.ikko.aura.reco.RecommendationEngine,
    private val deezer: com.ikko.aura.data.deezer.DeezerClient,
    private val musicBrainz: com.ikko.aura.data.musicbrainz.MusicBrainzClient,
    private val others: ArtistOtherSources,
) : ViewModel() {
    /** The keys of the artists the listener likes (the taste picker's choice, the ones typed in) and of the ones they blocked. */
    val likedKeys: StateFlow<Set<String>> = engine.seedArtists
        .map { names -> names.mapTo(HashSet()) { ArtistNames.primaryKey(it) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val blockedKeys: StateFlow<Set<String>> = engine.blockedArtists
        .map { list -> list.mapTo(HashSet()) { it.key } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Likes an artist (everything that follows weighs it like a deliberate choice), or takes the like back. A liked artist is let back if blocked. */
    fun toggleLike(name: String) {
        val key = ArtistNames.primaryKey(name)
        viewModelScope.launch {
            if (key in likedKeys.value) engine.setSeedArtists(engine.seedArtists.first().filterNot { ArtistNames.primaryKey(it) == key })
            else {
                if (key in blockedKeys.value) engine.unblockArtist(key)
                engine.artistsPicked(listOf(name))
            }
        }
    }

    /** Blocks an artist (no song, album or radio of theirs is proposed), or lets them back. Blocking takes the like back. */
    fun toggleBlock(name: String) {
        val key = ArtistNames.primaryKey(name)
        viewModelScope.launch {
            if (key in blockedKeys.value) engine.unblockArtist(key)
            else {
                if (key in likedKeys.value) engine.setSeedArtists(engine.seedArtists.first().filterNot { ArtistNames.primaryKey(it) == key })
                engine.blockArtist(name)
            }
        }
    }

    /**
     * The songs of the ranking that were shown on an artist's page (by their ids, in their order), by artist and side. Kept for as long as the
     * page is in the back stack: back from an album or a single, the ranking is put back as it was, not worked out again (placeholders, fade,
     * and an order that could change under the finger).
     */
    val rankingShown = HashMap<String, List<String>>()

    private val similarFlows = HashMap<String, MutableStateFlow<List<SimilarArtist>>>()
    private val genreFlows = HashMap<String, MutableStateFlow<String?>>()

    /** Primary specific sub-genre of [name] (MusicBrainz sub-genre first, Deezer non-umbrella fallback). */
    fun genre(name: String, sampleAlbumTitle: String? = null): StateFlow<String?> {
        val cleanName = ArtistNames.askName(name)
        val key = ArtistNames.primaryKey(cleanName)
        if (key.isEmpty()) return MutableStateFlow(null)
        genreFlows[key]?.let { existing ->
            if (existing.value != null) return existing
        }
        val flow = genreFlows.getOrPut(key) { MutableStateFlow(null) }
        val albumTitle = sampleAlbumTitle?.trim().orEmpty()
        if (flow.value == null) {
            viewModelScope.launch(Dispatchers.IO) {
                val mb = musicBrainz.topSubGenre(cleanName)
                val g = mb ?: if (albumTitle.isNotEmpty()) deezer.albumMeta(cleanName, albumTitle)?.genre else null
                if (!g.isNullOrBlank()) flow.value = g
            }
        }
        return flow
    }

    /**
     * The artists close to [name], found on their own: the page of an artist of the library (an artist whose albums are only on the device)
     * has no online page loaded, and showed nothing here although the artist is known by the catalogue. Asked once per artist.
     */
    fun similar(name: String): StateFlow<List<SimilarArtist>> {
        similarFlows[name]?.let { return it }
        val flow = MutableStateFlow<List<SimilarArtist>>(emptyList())
        similarFlows[name] = flow
        viewModelScope.launch(Dispatchers.IO) {
            val close = similarArtistsOf(deezer, name)
            if (close.isNotEmpty()) flow.value = close
        }
        return flow
    }

    private var onlinePage: OnlineArtistPage? = null
    private var onlineName: String? = null
    private var localIdArtistsRef: List<com.ikko.aura.data.model.Artist>? = null
    private val localIdCache = HashMap<String, Long?>()

    private val downloadedTracks: StateFlow<List<com.ikko.aura.data.model.Track>> =
        combine(ytmLibrary.observeKnown(), ytmLibrary.observeDoneKeys()) { known, done ->
            val doneSet = done.toHashSet()
            known.filter { it.id in doneSet }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun downloadedFor(name: String, downloaded: List<com.ikko.aura.data.model.Track>): List<com.ikko.aura.data.model.Track> {
        val key = ArtistNames.primaryKey(ArtistNames.askName(name))
        if (key.isEmpty()) return emptyList()
        return downloaded.filter { ArtistNames.primaryKey(it.artist) == key }
    }

    fun hasLocalNow(name: String): Boolean =
        localIdOf(name) != null || downloadedFor(name, downloadedTracks.value).isNotEmpty()

    fun hasLocal(name: String): kotlinx.coroutines.flow.Flow<Boolean> =
        combine(repository.artists, downloadedTracks) { _, downloaded ->
            localIdOf(name) != null || downloadedFor(name, downloaded).isNotEmpty()
        }

    fun localIdOf(name: String): Long? {
        val current = repository.artists.value
        if (current !== localIdArtistsRef) {
            localIdArtistsRef = current
            localIdCache.clear()
        }
        val key = ArtistNames.primaryKey(ArtistNames.askName(name))
        if (key.isEmpty()) return null
        if (localIdCache.containsKey(key)) return localIdCache[key]
        val id = current.firstOrNull { ArtistNames.primaryKey(it.name) == key }?.id
        localIdCache[key] = id
        return id
    }

    /** Tracks of one album, computed lazily on long-press without instantiating a full-library grouping ViewModel. */
    fun tracksOfAlbum(albumId: Long): List<com.ikko.aura.data.model.Track> =
        repository.tracks.value
            .filter { it.albumId == albumId }
            .sortedWith(compareBy<com.ikko.aura.data.model.Track>({ it.discNumber }, { it.trackNumber }))

    /** The artist's page on the sources, loaded once when first asked for. */
    fun online(name: String): StateFlow<YtmArtistState> {
        val page = onlinePage?.takeIf { onlineName == name } ?: OnlineArtistPage(name, client, discographies, viewModelScope, deezer, others).also {
            onlinePage = it
            onlineName = name
        }
        page.start()
        return page.state
    }

    private val discography = MutableStateFlow<Discography?>(null)
    /** What MusicBrainz lists of the artist's appearances, once it has answered: sorts « Apparaît sur ». */
    private val appearances = MutableStateFlow<com.ikko.aura.reco.authority.AppearanceList?>(null)
    private var localFlow: StateFlow<ArtistUiState?>? = null
    private var localName: String? = null

    private fun buildMergedLocalState(
        name: String,
        tracks: List<com.ikko.aura.data.model.Track>,
        albums: List<com.ikko.aura.data.model.Album>,
        downloaded: List<com.ikko.aura.data.model.Track>,
        d: Discography?,
        mb: com.ikko.aura.reco.authority.AppearanceList? = null,
        withAppearances: Boolean = true,
    ): ArtistUiState? {
        val localId = localIdOf(name)
        val dlTracks = downloadedFor(name, downloaded)
        if (localId == null && dlTracks.isEmpty()) return null
        val dlAlbums: List<com.ikko.aura.data.model.Album> = if (dlTracks.isNotEmpty()) {
            com.ikko.aura.source.ytm.YtmLibrary.albumsOf(dlTracks).map { a ->
                if (a.year > 0 || d == null) a else a.copy(year = d.yearOf(a.title))
            }
        } else emptyList()
        val base = localId?.let { id ->
            localArtistUiState(id, tracks, albums, d, dlAlbums, mb, withAppearances)
        }
        if (base != null) {
            if (dlTracks.isEmpty()) return base
            val mergedTracks = (base.tracks + dlTracks).distinctBy { it.id }
            return base.copy(tracks = mergedTracks)
        }
        val (small, full) = dlAlbums.sortedByDescending { it.year }.partition { a ->
            when (d?.typeOf(a.title)) {
                com.ikko.aura.reco.authority.ReleaseType.SINGLE,
                com.ikko.aura.reco.authority.ReleaseType.EP -> true
                com.ikko.aura.reco.authority.ReleaseType.ALBUM -> false
                null -> a.trackCount in 1..3
            }
        }
        return ArtistUiState(
            name = ArtistNames.primary(dlTracks.firstOrNull()?.artist ?: name),
            albums = full,
            singles = small,
            tracks = dlTracks,
        )
    }

    /** The artist's page in the library (MediaStore files + in-app downloads), null when nothing is on the device. */
    fun local(name: String): StateFlow<ArtistUiState?> {
        localFlow?.takeIf { localName == name }?.let { return it }
        localName = name
        viewModelScope.launch(Dispatchers.IO) {
            discography.value = runCatching { discographies.of(name) }.getOrNull()
            appearances.value = runCatching { discographies.appearances(name) }.getOrNull()
        }
        val first = buildMergedLocalState(
            name, repository.tracks.value, repository.albums.value, downloadedTracks.value, discography.value, withAppearances = false,
        )
        return combine(repository.tracks, repository.albums, repository.artists, downloadedTracks, discography, appearances) { values ->
            @Suppress("UNCHECKED_CAST")
            val tracks = values[0] as List<com.ikko.aura.data.model.Track>
            @Suppress("UNCHECKED_CAST")
            val albums = values[1] as List<com.ikko.aura.data.model.Album>
            @Suppress("UNCHECKED_CAST")
            val downloaded = values[3] as List<com.ikko.aura.data.model.Track>
            val d = values[4] as Discography?
            val mb = values[5] as com.ikko.aura.reco.authority.AppearanceList?
            buildMergedLocalState(name, tracks, albums, downloaded, d, mb)
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, first).also { localFlow = it }
    }
}
