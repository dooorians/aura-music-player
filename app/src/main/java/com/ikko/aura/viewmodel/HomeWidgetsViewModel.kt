package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.AlbumPlayEntity
import com.ikko.aura.data.FavoritesStore
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.RecentlyPlayedTracker
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.home.CardAmbience
import com.ikko.aura.data.home.HomeSourceData
import com.ikko.aura.data.home.HomeWidget
import com.ikko.aura.data.home.HomeWidgetResolver
import com.ikko.aura.data.home.HomeWidgetRules
import com.ikko.aura.data.home.WidgetContent
import com.ikko.aura.data.home.WidgetKind
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistRepository
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.source.ytm.YtmLibrary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import com.ikko.aura.util.coalesced
import com.ikko.aura.util.runCatchingCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay

/** One "Pour toi" card: what it says, the mood it is dressed in, and what it plays or opens. */
@Immutable
data class ForYouCard(
    val id: String,
    val ambience: CardAmbience,
    val heading: String,
    val kicker: String,
    val artists: String,
    val content: WidgetContent,
)

@Immutable
data class UserPlaylistCard(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val artworkUris: List<android.net.Uri> = emptyList(),
)

@Immutable
data class ForYouUiState(
    /** False until the library has been read: nothing is drawn before that, rather than an empty Home. */
    val loaded: Boolean = false,
    val cards: List<ForYouCard> = emptyList(),
    /** The albums played lately, most recent first. */
    val recent: List<Album> = emptyList(),
    /** What the rows were drawn from: asked again for what takes the place of a refused album when a row's reserve has run out. */
    val rotation: com.ikko.aura.data.home.RotationContext? = null,
    /** Onglet "Reprendre": derniers albums/titres écoutés. */
    val resumeAlbums: List<Album> = emptyList(),
    /** When each album was last played (epoch ms), for the "Il y a 2 h" line of the recents. */
    val lastPlayedAt: Map<Long, Long> = emptyMap(),
    /** Onglet "Favoris": albums favoris + albums des titres favoris + albums les plus écoutés. */
    val favoriteAlbums: List<Album> = emptyList(),
    /** Onglet "Nouveautés": albums les plus récents. */
    val newAlbums: List<Album> = emptyList(),
    /** Onglet "Découvertes": albums à redécouvrir. */
    val discoveryAlbums: List<Album> = emptyList(),
    /** Titres "En boucle" (derniers titres écoutés / favoris / plus écoutés). */
    val quickTracks: List<Track> = emptyList(),
    /** Playlists créées par l'utilisateur. */
    val userPlaylists: List<UserPlaylistCard> = emptyList(),
    /** Every card there is, in the listener's order, hidden ones included: what the organiser shows. */
    val layout: List<CardSlot> = emptyList(),
    /** The rows under the mixes: what is played again and what the external sources offer for it (see [HomeSections]). */
    val sections: List<com.ikko.aura.data.home.HomeSection> = emptyList(),
    /** The draw [sections] were made with: they are kept still once seen, and made again only when this changes. */
    val sectionsSeed: Long = 0L,
)

@Immutable
data class CardSlot(val id: String, val heading: String, val hidden: Boolean)

/**
 * The state of the Home: the "Pour toi" cards, each one a selection of the library the resolver already knows how to
 * make (favourites, what has not been played lately, the most played, the day's mix, albums by the artists you play most),
 * and the albums played lately.
 */
@HiltViewModel
class HomeWidgetsViewModel @Inject constructor(
    @param:dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val repository: MusicRepository,
    recentlyPlayedTracker: RecentlyPlayedTracker,
    favoritesStore: FavoritesStore,
    private val ytmLibrary: YtmLibrary,
    private val playlistRepository: PlaylistRepository,
    private val settingsStore: SettingsStore,
    private val recommendations: com.ikko.aura.reco.RecommendationEngine,
    private val ytmClient: com.ikko.aura.source.ytm.YtmClient,
    private val artistAuthority: com.ikko.aura.reco.authority.ArtistAuthority,
    private val albumRefs: com.ikko.aura.source.ytm.AlbumRefResolver,
    private val albumResolver: com.ikko.aura.source.StreamedAlbumResolver,
    private val smartDao: com.ikko.aura.reco.SmartDao,
    private val enricher: com.ikko.aura.reco.LastFmEnricher,
    private val deezer: com.ikko.aura.data.deezer.DeezerClient,
    private val acoustics: com.ikko.aura.reco.AcousticBridge,
    private val poolsCache: com.ikko.aura.data.home.HomePoolsCache,
) : ViewModel() {

    /**
     * What draws the rows between the fixed ones (see [com.ikko.aura.data.home.HomeRotation]): chosen once for the session, so Home
     * does not rearrange itself on a recomposition or a trip to another page; [reshuffleSections] draws another set.
     */
    private val rotationSeed = MutableStateFlow(kotlin.random.Random.nextLong())

    /** "Ne plus recommander": the artist is blocked (everywhere, with those that sound like them), and the renewal makes up for it. */
    fun blockArtist(name: String) {
        viewModelScope.launch {
            runCatching { recommendations.blockArtist(name) }
            recommendations.refreshInBackground()
        }
    }

    val refusedAlbumKeys: kotlinx.coroutines.flow.Flow<Set<String>> get() = recommendations.refusedAlbumKeys
    val blockedArtists: kotlinx.coroutines.flow.Flow<List<com.ikko.aura.reco.BlockedArtist>> get() = recommendations.blockedArtists

    fun poolFor(sectionId: String): List<com.ikko.aura.data.home.SectionAlbum> {
        val ctx = uiState.value.rotation ?: return emptyList()
        return com.ikko.aura.data.home.HomeRotation.pool(sectionId, ctx).filter(::mayShow)
    }

    /** The albums most listened to in each genre of the catalogue, from Deezer's charts, fetched once and in the background. */
    private val chartAlbums = MutableStateFlow<Map<Int, List<com.ikko.aura.data.deezer.DeezerChartAlbum>>>(emptyMap())
    /** The albums of the artists the listener chose, from their discographies: what the rows of Home are made from beside what the engine found. */
    private val chosenAlbums = MutableStateFlow<List<com.ikko.aura.data.deezer.DeezerChartAlbum>>(emptyList())
    /** Set once every chart has been asked for (found or not), and once the styles of the first artists have been looked up. */
    private val chartsDone = MutableStateFlow(false)
    private val tagsDone = MutableStateFlow(false)
    private val chosenDone = MutableStateFlow(false)

    /** Artist key → the tags Last.fm gives it, for the artists the sources offer: the rows of themes are drawn from them. */
    private val externalTags = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    /** Pre-loaded database state so [uiState]'s combine never blocks on synchronous Room or DataStore reads. */
    private data class AuxHomeData(
        val knownStreams: Map<String, Track> = emptyMap(),
        val listenRows: List<com.ikko.aura.data.home.ListenRow> = emptyList(),
        val tasteTags: Map<String, Double> = emptyMap(),
        val autoPlaylistIds: Map<String, Long> = emptyMap(),
        val slowBpms: Map<String, Double> = emptyMap(),
        val relatedArtistKeys: Set<String> = emptySet(),
    )

    private val auxData = MutableStateFlow(AuxHomeData())
    private val startupReady = MutableStateFlow(false)

    /** Loaded asynchronously on [Dispatchers.IO] in [init] so frame 0/1 never blocks Main thread on disk/JSON I/O. */
    private val snapshotUiState = MutableStateFlow<ForYouUiState?>(null)

    private fun buildSnapshotUiState(snap: com.ikko.aura.data.home.HomePoolsCache.UiSnapshot): ForYouUiState? =
        if (snap.resumeAlbums.isEmpty() || snap.cards.isEmpty() || snap.sections.isEmpty()) null
        else ForYouUiState(
            loaded = true,
            resumeAlbums = snap.resumeAlbums,
            cards = snap.cards.map { c ->
                val amb = runCatching { CardAmbience.valueOf(c.ambience) }.getOrDefault(CardAmbience.entries.first())
                ForYouCard(
                    id = c.id,
                    ambience = amb,
                    heading = c.heading,
                    kicker = c.kicker,
                    artists = c.artists,
                    content = WidgetContent(
                        title = c.heading,
                        subtitle = null,
                        artwork = c.artworkUris.mapNotNull { u ->
                            u.takeIf(String::isNotBlank)?.let { com.ikko.aura.data.home.WidgetArt(android.net.Uri.parse(it), it) }
                        },
                        tracks = emptyList(),
                        openRoute = c.openRoute,
                        hue = 0f,
                    ),
                )
            },
            sections = snap.sections,
        )

    /** Cache for [com.ikko.aura.data.home.HomeRotation.arrange] so playback-volatile updates never recompute settled sections. */
    private val rotationCache = com.ikko.aura.data.home.HomeRotationCache()

    private class LibraryIndex(
        val tracks: List<Track>,
        val albums: List<Album>,
        val ytmDownloads: List<String>,
        val kept: List<Track>,
        val allTracks: List<Track>,
        val allAlbums: List<Album>,
        val byId: Map<String, Track>,
        val keptById: Map<String, Track>,
        val tracksByAlbum: Map<Long, List<Track>>,
        val albumsById: Map<Long, Album>,
        val allTracksAndKeptById: Map<String, Track>,
    )

    /** The rows of Home once they have settled for this session; starts null so startup arranges fresh rows with [rotationSeed]. */
    private val sectionsHeld = MutableStateFlow<List<com.ikko.aura.data.home.HomeSection>?>(null)
    private val sectionsSettled = MutableStateFlow(false)
    private var freezeJob: kotlinx.coroutines.Job? = null

    /** The carousels as the listener first saw them: what is played meanwhile does not move them (see [refreshCarousels]). */
    private val frozenCarousels = MutableStateFlow<ForYouUiState?>(null)

    /** Albums of the sources that were found to open (a page that loads, songs that play): the only ones that may be offered or take a place. */
    private val opened: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Albums of the sources that were tapped and had no page, no song to play: not offered again until the next arrangement of Home. */
    /** Card id -> the day its playlist was last looked at: [keepAutoPlaylist] asks the repository once a day, not at every emission. */
    private val autoPlaylistAsked = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Keeps the playlist of a card the library fills (not the recommendations): made if it is missing, filled again from [tracks] when
     * [periodMs] has passed since its last fill ([PlaylistRepository.autoPlaylist] decides), and its id given to the state.
     */
    private fun keepAutoPlaylist(key: String, name: String, tracks: List<Track>, periodMs: Long, day: Long) {
        if (tracks.isEmpty() || autoPlaylistAsked.put(key, day) == day) return
        viewModelScope.launch(Dispatchers.IO) {
            val id = runCatching {
                playlistRepository.autoPlaylist(key, name, System.currentTimeMillis(), periodMs) { tracks }
            }.getOrNull()
            if (id == null) {
                autoPlaylistAsked.remove(key)
            } else {
                auxData.update { cur ->
                    if (cur.autoPlaylistIds[key] == id) cur
                    else cur.copy(autoPlaylistIds = cur.autoPlaylistIds + (key to id))
                }
            }
        }
    }

    private val unopenable: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>())

    private val preparing = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Boolean>>()
    private val spacesRegex = Regex("\\s+")
    private val NON_WORD_RE = Regex("[^\\p{L}\\p{N}]+")

    /** Whether a renewal is running, and a manual renewal of everything. */
    val recoRefreshing: StateFlow<Boolean> = recommendations.refreshing

    val profileImageUri: StateFlow<String?> = settingsStore.profileImageUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun startBackgroundLoad(hasSnapshot: Boolean) {
        // Hydrate cached pools, library, playlists, and Room tables on low-priority efficiency-core threads.
        // When a UI snapshot is already showing on frame 1, yield the first 1.2s completely to UI/RenderThread
        // so cold launch stays at 90 fps with zero Room/JSON/GC contention.
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            if (hasSnapshot) {
                com.ikko.aura.startup.FirstFrame.await()
                // Le répit laissé à la première image affichée : inutile tant que l'écran de lancement la cache (voir StartupGate).
                if (!com.ikko.aura.startup.StartupGate.holding) delay(1_400L)
                while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 700L) {
                    delay(200L)
                }
            }
            val snap = poolsCache.read()
            albumRefs.seed(snap.albumRefs)
            opened.addAll(snap.openedKeys)
            if (snap.chartAlbums.isNotEmpty()) chartAlbums.value = snap.chartAlbums
            if (snap.chosenAlbums.isNotEmpty()) chosenAlbums.value = snap.chosenAlbums
            if (snap.externalTags.isNotEmpty()) externalTags.value = snap.externalTags

            kotlinx.coroutines.withTimeoutOrNull(if (hasSnapshot) 4_000L else 1_200L) {
                kotlinx.coroutines.coroutineScope {
                    launch { repository.refresh() }
                    val scanJob = async {
                        runCatching { repository.awaitScannedTracks() }.getOrDefault(emptyList())
                    }
                    val keptJob = async { runCatching { ytmLibrary.observeKept().first() }.getOrDefault(emptyList()) }
                    val doneJob = async { runCatching { ytmLibrary.observeDoneKeys().first() }.getOrDefault(emptyList()) }
                    val playlistsJob = async { runCatching { playlistRepository.isLoaded.first { it } } }
                    val recoJob = async { runCatching { recommendations.items.first() }.getOrDefault(emptyMap()) }
                    val tagsJob = async {
                        if (snap.externalTags.isNotEmpty()) emptyMap()
                        else runCatching { enricher.cachedTagsSnapshot() }.getOrDefault(emptyMap())
                    }
                    val chartsJob = async {
                        if (snap.chartAlbums.size >= CHART_GENRES.size) snap.chartAlbums
                        else CHART_GENRES.mapNotNull { id ->
                            val list = snap.chartAlbums[id]?.takeIf { it.isNotEmpty() } ?: deezer.cachedChartAlbums(id)
                            if (list.isNotEmpty()) id to list else null
                        }.toMap()
                    }
                    val artistsMetaJob = async {
                        if (snap.tasteTags.isNotEmpty() && snap.chosenAlbums.isNotEmpty()) emptyList()
                        else runCatching { smartDao.allArtists() }.getOrDefault(emptyList())
                    }
                    val knownStreamsJob = async { runCatching { ytmLibrary.known() }.getOrDefault(emptyList()).associateBy { it.id } }
                    val listensJob = async {
                        runCatching { recommendations.listensSince(System.currentTimeMillis() - 365L * MILLIS_PER_DAY) }
                            .getOrDefault(emptyList())
                            .map { com.ikko.aura.data.home.ListenRow(it.trackId, it.title, it.artist, it.album, it.year, it.outcome, it.endedAtMs) }
                    }
                    val autoIdsJob = async {
                        CARDS.mapNotNull { spec ->
                            runCatching { playlistRepository.autoPlaylistId(spec.id) }.getOrNull()?.let { spec.id to it }
                        }.toMap()
                    }
                    val chosenPoolJob = async {
                        if (snap.chosenAlbums.isNotEmpty()) snap.chosenAlbums
                        else {
                            val picked = runCatching { recommendations.pickedArtists.first() + recommendations.seedArtists.first() }.getOrDefault(emptyList())
                            val meta = artistsMetaJob.await()
                            val topPlayed = meta.filter { !it.isBlocked && it.affinityScore > 0.0 }
                                .sortedByDescending { it.affinityScore }.take(PLAYED_ARTISTS_ASKED).map { it.name }
                            val names = (picked + topPlayed).filter { it.isNotBlank() }
                                .distinctBy { com.ikko.aura.reco.ArtistNames.primaryKey(it) }.take(CHOSEN_ARTISTS_ASKED)
                            names.flatMap { name ->
                                val profile = runCatching { artistAuthority.cachedDeezerArtist(com.ikko.aura.reco.ArtistNames.askName(name)) }.getOrNull()
                                profile?.let { deezer.cachedArtistAlbumsWithCovers(it.id, it.name) }.orEmpty()
                            }.distinctBy { "${it.id}:${it.title}:${it.artist}" }
                        }
                    }

                    scanJob.await()
                    keptJob.await()
                    doneJob.await()
                    playlistsJob.await()
                    recoJob.await()

                    val extraTags = tagsJob.await()
                    if (extraTags.isNotEmpty()) {
                        val mergedTags = HashMap(snap.externalTags)
                        for ((k, v) in extraTags) {
                            if (v.isNotEmpty()) mergedTags[k] = (mergedTags[k].orEmpty() + v)
                        }
                        externalTags.value = mergedTags
                    }

                    val mergedCharts = chartsJob.await()
                    if (mergedCharts.isNotEmpty()) chartAlbums.update { it + mergedCharts }

                    val mergedChosen = chosenPoolJob.await()
                    if (mergedChosen.isNotEmpty()) chosenAlbums.value = mergedChosen

                    val tasteTags = if (snap.tasteTags.isNotEmpty()) {
                        snap.tasteTags
                    } else {
                        val map = HashMap<String, Double>()
                        for (meta in artistsMetaJob.await()) {
                            if (meta.affinityScore <= 0.0 || meta.isBlocked) continue
                            val arr = runCatching { org.json.JSONArray(meta.genresJson) }.getOrNull() ?: continue
                            for (i in 0 until arr.length()) map.merge(arr.getString(i).lowercase(), meta.affinityScore, Double::plus)
                        }
                        map
                    }

                    val knownStreams = knownStreamsJob.await()
                    val listenRows = listensJob.await()
                    val autoIds = autoIdsJob.await()
                    auxData.update { cur ->
                        cur.copy(
                            knownStreams = knownStreams,
                            listenRows = listenRows,
                            tasteTags = tasteTags,
                            autoPlaylistIds = cur.autoPlaylistIds + autoIds,
                            slowBpms = snap.slowBpms,
                            relatedArtistKeys = cur.relatedArtistKeys + snap.relatedArtistKeys,
                        )
                    }
                }
            }
            sectionsSettled.value = true
            startupReady.value = true
            // L'Accueil chargé : un des deux signaux qui lèvent l'écran de lancement (voir StartupGate).
            launch {
                uiState.first { it.loaded }
                com.ikko.aura.startup.StartupGate.homeLoaded = true
            }

            // Keep knownStreams live in the background as new streamed songs are played.
            launch {
                ytmLibrary.observeKnown().collect { list ->
                    val map = list.associateBy { it.id }
                    auxData.update { it.copy(knownStreams = map) }
                }
            }
            // Refresh tasteTags and slowBpms in the background after initial startup settles (Phase 2).
            launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
                com.ikko.aura.startup.FirstFrame.await()
                kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS)
                val tasteTags = HashMap<String, Double>()
                for (meta in runCatching { smartDao.allArtists() }.getOrDefault(emptyList())) {
                    if (meta.affinityScore <= 0.0 || meta.isBlocked) continue
                    val arr = runCatching { org.json.JSONArray(meta.genresJson) }.getOrNull() ?: continue
                    for (i in 0 until arr.length()) tasteTags.merge(arr.getString(i).lowercase(), meta.affinityScore, Double::plus)
                }
                val localTrackIds = repository.tracks.value.filter { !YtmLibrary.isStreamed(it) }.map { it.id }
                val sound = runCatching { acoustics.of(localTrackIds) }.getOrDefault(emptyMap())
                    .mapNotNull { (k, v) -> v.bpm.takeIf { it > 0.0 }?.let { k to it } }.toMap()
                auxData.update { it.copy(tasteTags = tasteTags, slowBpms = sound) }
                persistPools()
            }
        }

        // Background network enrichment: staggered onto low-priority background threads (Phase 3)
        // so Deezer charts + 180 artist fetches never saturate CPU/GC during the first seconds after launch.
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            startupReady.first { it }
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.NETWORK_POOLS_DELAY_MS)
            val gate = kotlinx.coroutines.sync.Semaphore(2)
            val fetched = kotlinx.coroutines.coroutineScope {
                CHART_GENRES.map { id ->
                    async {
                        gate.withPermit {
                            id to runCatchingCancellable { deezer.chartAlbums(id) }.getOrDefault(emptyList())
                        }
                    }
                }.awaitAll()
            }.filter { it.second.isNotEmpty() }.toMap()
            if (fetched.isNotEmpty()) {
                chartAlbums.update { it + fetched }
            }
            chartsDone.value = true
            persistPools()
        }
        recommendations.pinChosenArtists()
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            startupReady.first { it }
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.NETWORK_POOLS_DELAY_MS + 1_500L)
            val names = (recommendations.pickedArtists.first() + recommendations.seedArtists.first())
                .filter { it.isNotBlank() }.distinctBy { com.ikko.aura.reco.ArtistNames.primaryKey(it) }.take(CHOSEN_ARTISTS_ASKED)
            val gate = kotlinx.coroutines.sync.Semaphore(2)
            val found = java.util.Collections.synchronizedList(ArrayList<com.ikko.aura.data.deezer.DeezerArtistProfile>())
            val batchAlbums = kotlinx.coroutines.coroutineScope {
                names.map { name ->
                    async {
                        gate.withPermit {
                            val profile = runCatching { artistAuthority.deezerArtist(com.ikko.aura.reco.ArtistNames.askName(name)) }.getOrNull()
                            profile?.let { found += it }
                            profile?.let { runCatching { deezer.artistAlbumsWithCovers(it.id, it.name) }.getOrDefault(emptyList()) }.orEmpty()
                        }
                    }
                }.awaitAll().flatten()
            }
            if (batchAlbums.isNotEmpty()) {
                chosenAlbums.update { cur -> (cur + batchAlbums).distinctBy { "${it.id}:${it.title}:${it.artist}" } }
            }
            chosenDone.value = true
            persistPools()
            runCatching { growStock(names, found.toList(), gate) }
            persistPools()
        }
    }

    private fun persistPools() {
        poolsCache.write(
            chartAlbums = chartAlbums.value,
            chosenAlbums = chosenAlbums.value,
            externalTags = externalTags.value,
            resolverRefs = albumRefs.snapshot(),
            tasteTags = auxData.value.tasteTags,
            slowBpms = auxData.value.slowBpms,
            relatedArtistKeys = auxData.value.relatedArtistKeys,
        )
    }

    /**
     * More albums for Home, once the first have come in: the artists the listener really plays (the engine's affinity, beyond the ones they
     * chose), then the artists Deezer lists as close to the ones they like most, with their albums. A few artists at a time and published by
     * batch, so Home is not drawn again for every one of them. Nothing here is blocked, refused or owned: that is set aside where the albums are used.
     */
    private suspend fun growStock(
        asked: List<String>,
        chosen: List<com.ikko.aura.data.deezer.DeezerArtistProfile>,
        gate: kotlinx.coroutines.sync.Semaphore,
    ) {
        val seed = rotationSeed.value
        val blocked = recommendations.blockedArtists.first().mapTo(HashSet()) { it.key }
        val done = asked.mapTo(HashSet()) { com.ikko.aura.reco.ArtistNames.primaryKey(it) }
        val allMeta = runCatching { smartDao.allArtists() }.getOrDefault(emptyList())
            .filter { !it.isBlocked && it.affinityScore > 0.0 && it.artistKey !in blocked }
            .sortedByDescending { it.affinityScore }
        val primaryTagOf = HashMap<String, String>()
        val tagSetOf = HashMap<String, Set<String>>()
        for (m in allMeta) {
            val arr = runCatching { org.json.JSONArray(m.genresJson) }.getOrNull() ?: continue
            val tags = LinkedHashSet<String>()
            for (i in 0 until arr.length()) arr.optString(i).trim().lowercase().takeIf { it.isNotEmpty() }?.let { tags += it }
            if (tags.isNotEmpty()) {
                tagSetOf[m.artistKey] = tags
                primaryTagOf[m.artistKey] = tags.first()
            }
        }
        val allPlayed = allMeta.filter { it.artistKey !in done }
        // Guarantee at least one played artist per distinct tag/scene before rotating the rest of the played pool.
        val tagDiverse = ArrayList<com.ikko.aura.reco.ArtistMetaEntity>()
        val seenPrimaryTags = HashSet<String>()
        for (m in allPlayed) {
            val tag = primaryTagOf[m.artistKey] ?: continue
            if (seenPrimaryTags.add(tag)) tagDiverse += m
            if (tagDiverse.size >= PLAYED_DIVERSE_CAP) break
        }
        val diverseKeys = tagDiverse.mapTo(HashSet()) { it.artistKey }
        val played = (
            allPlayed.take(PLAYED_ANCHORS) +
                tagDiverse +
                allPlayed.drop(PLAYED_ANCHORS).filter { it.artistKey !in diverseKeys }
                    .sortedBy { ((it.artistKey.hashCode().toLong() * 2_654_435_761L) xor seed).hashCode() }
            ).distinctBy { it.artistKey }.take(PLAYED_ARTISTS_ASKED)
        val playedProfiles = java.util.Collections.synchronizedList(ArrayList<com.ikko.aura.data.deezer.DeezerArtistProfile>())
        played.chunked(STOCK_BATCH).forEach { batch ->
            val albums = kotlinx.coroutines.coroutineScope {
                batch.map { meta ->
                    async {
                        gate.withPermit {
                            val profile = runCatching { artistAuthority.deezerArtist(com.ikko.aura.reco.ArtistNames.askName(meta.name)) }.getOrNull()
                            profile?.let { playedProfiles += it }
                            profile?.let { runCatching { deezer.artistAlbumsWithCovers(it.id, it.name) }.getOrDefault(emptyList()) }.orEmpty()
                        }
                    }
                }.awaitAll().flatten()
            }
            if (albums.isNotEmpty()) chosenAlbums.update { cur -> (albums + cur).distinctBy { "${it.id}:${it.title}:${it.artist}" }.take(MAX_CHOSEN_ALBUMS) }
            fetchTags(batch.map { it.name })
        }
        // Ensure related-artist expansion covers every distinct scene/style the listener likes, plus rotated seeds.
        val allProfiles = (chosen + playedProfiles).distinctBy { it.id }
        val sceneCoveredSeeds = ArrayList<com.ikko.aura.data.deezer.DeezerArtistProfile>()
        val coveredTags = HashSet<String>()
        for (p in allProfiles.sortedBy { ((it.id * 2_654_435_761L) xor seed).hashCode() }) {
            val pKey = com.ikko.aura.reco.ArtistNames.primaryKey(p.name)
            val tags = externalTags.value[pKey].orEmpty() + tagSetOf[pKey].orEmpty()
            val primary = tags.firstOrNull { !com.ikko.aura.reco.GenreNormalizer.isGeneric(it) } ?: continue
            if (coveredTags.add(primary)) sceneCoveredSeeds += p
            if (sceneCoveredSeeds.size >= RELATED_DIVERSE_CAP) break
        }
        val seeds = (
            allProfiles.take(RELATED_ANCHORS) +
                sceneCoveredSeeds +
                allProfiles.drop(RELATED_ANCHORS).sortedBy { ((it.id * 2_654_435_761L) xor seed).hashCode() }
            ).distinctBy { it.id }.take(RELATED_FROM)
        val known = (done + allPlayed.map { it.artistKey } + blocked).toHashSet()
        val related = kotlinx.coroutines.coroutineScope {
            seeds.map { s ->
                async {
                    gate.withPermit {
                        runCatchingCancellable { deezer.getRelatedArtists(s.id, RELATED_PER_ARTIST) }.getOrDefault(emptyList())
                    }
                }
            }.awaitAll().flatten()
        }
            .distinctBy { it.id }
            .filter {
                it.nbFan >= MIN_RELATED_FANS &&
                    !com.ikko.aura.reco.Eligibility.isJunkArtist(it.name) &&
                    com.ikko.aura.reco.ArtistNames.primaryKey(it.name).let { k -> k.isNotEmpty() && k !in known }
            }
            .sortedBy { ((it.id * 2_654_435_761L) xor seed).hashCode() }
            .take(RELATED_ARTISTS_ASKED)
        if (related.isNotEmpty()) {
            val relKeys = related.mapTo(HashSet()) { com.ikko.aura.reco.ArtistNames.primaryKey(it.name) }
            auxData.update { it.copy(relatedArtistKeys = it.relatedArtistKeys + relKeys) }
        }
        related.chunked(STOCK_BATCH).forEach { batch ->
            val albums = kotlinx.coroutines.coroutineScope {
                batch.map { p -> async { gate.withPermit { runCatching { deezer.artistAlbumsWithCovers(p.id, p.name, limit = RELATED_ALBUMS) }.getOrDefault(emptyList()) } } }.awaitAll().flatten()
            }
            if (albums.isNotEmpty()) chosenAlbums.update { cur -> (albums + cur).distinctBy { "${it.id}:${it.title}:${it.artist}" }.take(MAX_CHOSEN_ALBUMS) }
            fetchTags(batch.map { it.name })
        }
        // The artists of the genres' charts: they fill a row of a style, so each is placed by its own tags first.
        fetchTags(chartAlbums.value.values.flatten().map { it.artist })
    }

    /** An explicit refresh: another set of rows. */
    fun reshuffleSections() {
        rotationCache.clear()
        sectionsHeld.value = null
        rotationSeed.value = kotlin.random.Random.nextLong()
        refreshCarousels()
        freezeSectionsWhenReady()
    }

    /**
     * Fetches, a few at a time, the tags of artists whose albums Home may offer and whose tags are not known yet: without them an album cannot be
     * placed in a row of a style (and is left out of it, rather than put where it does not belong).
     */
    private suspend fun fetchTags(names: Collection<String>) {
        val missing = names.filter { it.isNotBlank() }.distinctBy { com.ikko.aura.reco.ArtistNames.key(it) }
            .filter { externalTags.value[com.ikko.aura.reco.ArtistNames.key(it)].isNullOrEmpty() }
            .take(TAGS_PER_ROUND)
        if (missing.isEmpty()) return
        val gate = kotlinx.coroutines.sync.Semaphore(8)
        kotlinx.coroutines.coroutineScope {
            missing.chunked(20).forEach { batch ->
                val found = batch.map { n -> async { gate.withPermit { com.ikko.aura.reco.ArtistNames.key(n) to runCatching { enricher.tagsOf(n) }.getOrDefault(emptySet()) } } }
                    .awaitAll().filter { it.second.isNotEmpty() }
                if (found.isNotEmpty()) externalTags.update { it + found }
            }
        }
    }

    private fun startTagEnrichment() {
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            startupReady.first { it }
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.BACKLOG_DELAY_MS)
            // What Last.fm says of the library's artists is fetched in the background after startup settles.
            enricher.enrichLibrary()
            recommendations.items.collect { items ->
                val gate = kotlinx.coroutines.sync.Semaphore(3)
                val chosenNames = (recommendations.pickedArtists.first() + recommendations.seedArtists.first()).map { com.ikko.aura.reco.ArtistNames.askName(it) }
                val missing = (chosenNames + items.values.flatten().map { com.ikko.aura.reco.ArtistNames.primary(it.artist) })
                    .filter { it.isNotBlank() }.distinctBy { com.ikko.aura.reco.ArtistNames.key(it) }
                    .filter { com.ikko.aura.reco.ArtistNames.key(it) !in externalTags.value || externalTags.value[com.ikko.aura.reco.ArtistNames.key(it)].isNullOrEmpty() }
                    .take(220)
                kotlinx.coroutines.coroutineScope {
                    missing.chunked(20).forEach { batch ->
                        val found = batch.map { n -> async { gate.withPermit { com.ikko.aura.reco.ArtistNames.key(n) to runCatching { enricher.tagsOf(n) }.getOrDefault(emptySet()) } } }
                            .awaitAll().filter { it.second.isNotEmpty() }
                        if (found.isNotEmpty()) externalTags.update { it + found }
                    }
                }
                tagsDone.value = true
                persistPools()
            }
        }
    }

    /**
     * The page reference of a Home album: the one the source gave, else the album found by its name (exact then loose edition),
     * else from the artist's discography on YTM, else the album its first song (or matched song) is on.
     */
    suspend fun albumRefOf(item: com.ikko.aura.data.home.SectionAlbum): String? {
        item.ref?.let { return it }
        // Single find(..., loose = true) checks exact match first and reuses its per-query cache for the loose edition pass.
        albumRefs.find(item.title, item.artist, loose = true)?.let { return it }
        // Fallback 1: check the artist's own discography on YTM (finds albums buried or omitted by searchAlbums).
        if (item.artist.isNotBlank()) {
            val primaryArtist = com.ikko.aura.reco.ArtistNames.primary(item.artist, beforeAmpersand = true)
            val fromArtist = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching {
                    ytmClient.artistAlbums(primaryArtist)
                        .mapNotNull { a -> com.ikko.aura.reco.AlbumIdentity.fit(item.title, a.title)?.let { fit -> a to fit } }
                        .maxByOrNull { it.second }?.first?.id
                }.getOrNull()
            }
            if (!fromArtist.isNullOrBlank()) return fromArtist
        }
        // Fallback 2: resolve via the tile's first bundled track, or via the matched YTM song's album metadata.
        val track = item.items.firstOrNull()?.let { with(com.ikko.aura.reco.RecoItemTracks) { it.toTrack() } }
            ?: songFor(item.title, item.artist)
            ?: return null
        track.remoteAlbumId?.takeIf { it.isNotBlank() }?.let { return it }
        val route = albumResolver.routeOf(track) ?: return null
        val path = route.substringBefore('?').split('/')
        return when (path.firstOrNull()) {
            "ytm_album" -> path.getOrNull(1)?.let(android.net.Uri::decode)
            "remote_album" -> if (path.size >= 3) android.net.Uri.decode(path[1]) + ":" + android.net.Uri.decode(path[2]) else null
            else -> null
        }
    }

    suspend fun prepareAlbum(ref: String): Boolean {
        if (ref.contains(':')) return true
        // One read at a time for a page, whoever asks (the finger going down on it, then the tap): the second asks wait for the first.
        val job = preparing.getOrPut(ref) {
            viewModelScope.async(Dispatchers.IO) {
                runCatching { ytmClient.album(ref).songs.isNotEmpty() }.getOrDefault(false) ||
                    runCatching { ytmLibrary.downloadedOfAlbum(ref).isNotEmpty() }.getOrDefault(false)
            }.also { d -> d.invokeOnCompletion { preparing.remove(ref) } }
        }
        return job.await()
    }

    suspend fun albumRefFor(title: String, artist: String): String? = albumRefs.find(title, artist)

    fun markUnopenable(item: com.ikko.aura.data.home.SectionAlbum) { unopenable += item.sameAs }

    /**
     * The song of a Home tile that has no album page on the source (a single, a remix): found by its title and artist, the same
     * record only. What the tile plays when there is nothing to open.
     */
    suspend fun songFor(title: String, artist: String): com.ikko.aura.data.model.Track? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        runCatching {
            fun norm(s: String) = s.lowercase().replace(NON_WORD_RE, " ").trim()
            val want = norm(title)
            val credits = com.ikko.aura.reco.ArtistNames.split(artist)
            ytmClient.search("$title $artist").songs
                .firstOrNull { s -> norm(s.title) == want && com.ikko.aura.reco.ArtistNames.anyCompatible(credits, com.ikko.aura.reco.ArtistNames.split(s.artist)) }
                ?.let(com.ikko.aura.source.ytm.YtmLibrary::trackOf)
        }.getOrNull()
    }

    fun refreshRecommendations() { reshuffleSections(); viewModelScope.launch { recommendations.refreshNow() } }

    /** Crée une nouvelle playlist utilisateur et renvoie son identifiant. */
    fun createUserPlaylist(name: String, onCreated: (Long) -> Unit = {}) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(trimmed)
            onCreated(id)
        }
    }

    /** Moves a card one place up (-1) or down (+1) in the organiser. */
    fun moveCard(id: String, delta: Int) {
        val ids = uiState.value.layout.map { it.id }.toMutableList()
        val from = ids.indexOf(id)
        val to = (from + delta).coerceIn(0, ids.lastIndex)
        if (from < 0 || from == to) return
        ids.add(to, ids.removeAt(from))
        viewModelScope.launch { settingsStore.setHomeCardOrder(ids) }
    }

    fun setCardHidden(id: String, hidden: Boolean) {
        val now = uiState.value.layout.filter { it.hidden }.map { it.id }.toMutableSet()
        if (hidden) now += id else now -= id
        viewModelScope.launch { settingsStore.setHomeCardHidden(now) }
    }

    /** Saves the order the listener dropped the cards in. */
    fun setCardOrder(ids: List<String>) {
        viewModelScope.launch { settingsStore.setHomeCardOrder(ids) }
    }

    /**
     * "Nouvelles sorties", the favourites': the albums, EPs and singles the artists of the favourite albums put out in the last months, the
     * newest first (one per artist before a second of any), found at Deezer. Null while there are none. Home shows it last.
     */
    private val favoriteArtistNames: kotlinx.coroutines.flow.Flow<List<String>> = combine(
        repository.albums, favoritesStore.favoriteAlbumIds, recommendations.blockedArtists,
    ) { albums, favorites, blocked ->
        val blockedKeys = blocked.mapTo(HashSet()) { it.key }
        albums.filter { it.id in favorites && it.artist.isNotBlank() }
            .map { it.artist }
            .filter { name -> com.ikko.aura.reco.ArtistNames.split(name).none { it in blockedKeys } }
            .distinctBy { com.ikko.aura.reco.ArtistNames.primaryKey(it) }
            .take(FAVORITE_RELEASE_ARTISTS)
    }.distinctUntilChanged()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val favoriteReleases: StateFlow<com.ikko.aura.data.home.HomeSection?> = favoriteArtistNames
        .mapLatest { names ->
            if (names.isEmpty()) return@mapLatest null
            com.ikko.aura.startup.FirstFrame.await()
            startupReady.first { it }
            val cutoff = java.time.LocalDate.now().minusDays(FAVORITE_RELEASE_DAYS).toString()
            val gate = kotlinx.coroutines.sync.Semaphore(3)
            val perArtist = kotlinx.coroutines.coroutineScope {
                names.map { name ->
                    async {
                        gate.withPermit {
                            val profile = runCatching { artistAuthority.deezerArtist(com.ikko.aura.reco.ArtistNames.askName(name)) }.getOrNull()
                                ?: return@withPermit emptyList()
                            runCatching { deezer.artistReleases(profile.id, limit = 25) }.getOrDefault(emptyList())
                                .filter { it.releaseDate >= cutoff && it.cover.isNotBlank() && !com.ikko.aura.data.home.HomeSections.isExcludedAlbum(it.title) }
                                .map { r -> r.releaseDate to com.ikko.aura.data.home.SectionAlbum(r.title, profile.name, artworkUrl = r.cover) }
                        }
                    }
                }.awaitAll()
            }
            val unique = perArtist.map { list -> list.distinctBy { it.second.sameAs } }
            // One release per artist first (their newest), then the rest, the whole in order of date.
            val firsts = unique.mapNotNull { it.maxByOrNull { r -> r.first } }
            val firstSet = firsts.toSet()
            val rest = unique.flatten().filter { it !in firstSet }
            val ordered = (firsts.sortedByDescending { it.first } + rest.sortedByDescending { it.first })
                .map { it.second }.distinctBy { it.sameAs }.filter { it.sameAs !in unopenable }
            if (ordered.isEmpty()) null
            else com.ikko.aura.data.home.HomeSection(
                id = "favnew", kicker = "Nouvelles sorties", title = "Favoris",
                albums = ordered.take(com.ikko.aura.data.home.HomeSections.MAX_ALBUMS),
                spare = ordered.drop(com.ikko.aura.data.home.HomeSections.MAX_ALBUMS).take(FAVORITE_RELEASE_SPARE),
            )
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ForYouUiState> = run {
        var cachedLibraryIndex: LibraryIndex? = null
        startupReady.flatMapLatest { ready ->
            if (!ready) return@flatMapLatest flowOf(ForYouUiState(loaded = false))
            combine(
                repository.tracks,
                repository.albums,
                // At most once a second while the songs change (a few a second when skipping): the whole Home is arranged anew at each of these, and that
                // took a third of the processor, on the very threads the screen needs.
                recentlyPlayedTracker.recentAlbumIds.coalesced(RECENTS_GAP_MS),
                favoritesStore.favoriteAlbumIds,
                recentlyPlayedTracker.playCounts.coalesced(RECENTS_GAP_MS),
                recentlyPlayedTracker.recentTrackIds.coalesced(RECENTS_GAP_MS),
                ytmLibrary.observeDoneKeys(),
                ytmLibrary.observeKept(),
                playlistRepository.playlists,
                settingsStore.homeCardOrder,
                settingsStore.homeCardHidden,
                recommendations.items,
                recommendations.consent,
                recommendations.status,
                rotationSeed,
                externalTags,
                chartAlbums,
                recommendations.blockedArtists,
                recommendations.refusedAlbumKeys,
                recommendations.pickedArtists,
                recommendations.seedArtists,
                chosenAlbums,
                startupReady,
                auxData,
            ) { values ->
                val isReady = values[22] as Boolean
                if (!isReady) return@combine ForYouUiState(loaded = false)

            @Suppress("UNCHECKED_CAST") val tracks = values[0] as List<Track>
            @Suppress("UNCHECKED_CAST") val albums = values[1] as List<Album>
            @Suppress("UNCHECKED_CAST") val recentAlbumIds = values[2] as List<Long>
            @Suppress("UNCHECKED_CAST") val favoriteIds = values[3] as Set<Long>
            @Suppress("UNCHECKED_CAST") val plays = values[4] as List<AlbumPlayEntity>
            @Suppress("UNCHECKED_CAST") val recentTrackIds = values[5] as List<String>
            @Suppress("UNCHECKED_CAST") val ytmDownloads = values[6] as List<String>
            @Suppress("UNCHECKED_CAST") val kept = values[7] as List<Track>
            @Suppress("UNCHECKED_CAST") val playlists = values[8] as List<PlaylistSummary>
            @Suppress("UNCHECKED_CAST") val order = values[9] as List<String>
            @Suppress("UNCHECKED_CAST") val hidden = values[10] as Set<String>
            @Suppress("UNCHECKED_CAST") val recoItems = values[11] as Map<String, List<com.ikko.aura.reco.RecoItem>>
            val recoConsent = values[12] as Boolean
            @Suppress("UNCHECKED_CAST") val recoStatus = values[13] as Map<String, com.ikko.aura.reco.RecoStatus>
            val seed = values[14] as Long
            @Suppress("UNCHECKED_CAST") val sourceTags = values[15] as Map<String, Set<String>>
            @Suppress("UNCHECKED_CAST") val charts = values[16] as Map<Int, List<com.ikko.aura.data.deezer.DeezerChartAlbum>>
            @Suppress("UNCHECKED_CAST") val blockedNow = values[17] as List<com.ikko.aura.reco.BlockedArtist>
            @Suppress("UNCHECKED_CAST") val refusedAlbums = values[18] as Set<String>
            @Suppress("UNCHECKED_CAST") val pickedArtists = values[19] as List<String>
            @Suppress("UNCHECKED_CAST") val seedArtists = values[20] as List<String>
            val chosenArtists = if (seedArtists.isEmpty()) pickedArtists else if (pickedArtists.isEmpty()) seedArtists else pickedArtists + seedArtists
            @Suppress("UNCHECKED_CAST") val chosenPool = values[21] as List<com.ikko.aura.data.deezer.DeezerChartAlbum>
            val aux = values[23] as AuxHomeData

            // Streamed songs count only as kept ones (not everything ever played from a source), and only the downloaded among
            // them: one whose download was deleted is not a file any more, and its album used to linger in the recents.
            val prevIndex = cachedLibraryIndex
            val index = if (
                prevIndex != null &&
                prevIndex.tracks === tracks &&
                prevIndex.albums === albums &&
                prevIndex.ytmDownloads === ytmDownloads &&
                prevIndex.kept === kept
            ) {
                prevIndex
            } else {
                val downloadedKeys = ytmDownloads.toHashSet()
                val keptDownloaded = kept.filter { it.id in downloadedKeys }
                val builtAllTracks = (tracks + keptDownloaded).distinctBy { it.id }
                val builtAllAlbums = (albums + YtmLibrary.albumsOf(keptDownloaded)).distinctBy { it.id }
                val builtById = builtAllTracks.associateBy { it.id }
                val builtKeptById = kept.associateBy { it.id }
                val builtAllAndKeptById = HashMap<String, Track>(builtById.size + builtKeptById.size).apply {
                    putAll(builtById)
                    putAll(builtKeptById)
                }
                LibraryIndex(
                    tracks = tracks,
                    albums = albums,
                    ytmDownloads = ytmDownloads,
                    kept = kept,
                    allTracks = builtAllTracks,
                    allAlbums = builtAllAlbums,
                    byId = builtById,
                    keptById = builtKeptById,
                    tracksByAlbum = builtAllTracks.groupBy { it.albumId },
                    albumsById = builtAllAlbums.associateBy { it.id },
                    allTracksAndKeptById = builtAllAndKeptById,
                ).also { cachedLibraryIndex = it }
            }
            val allTracks = index.allTracks
            val allAlbums = index.allAlbums
            val byId = index.byId
            val keptById = index.keptById
            val albumsById = index.albumsById
            val data = HomeSourceData(
                allTracks = allTracks,
                tracksByAlbum = index.tracksByAlbum,
                albums = allAlbums,
                favoriteAlbums = allAlbums.filter { it.id in favoriteIds },
                recentTracks = recentTrackIds.mapNotNull { byId[it] },
                recentAlbumIds = recentAlbumIds.toSet(),
                albumPlays = plays.associate { it.albumId to it.playCount },
                playlists = playlists,
                day = System.currentTimeMillis() / MILLIS_PER_DAY,
                bpm = aux.slowBpms,
            )
        val ranked = CARDS.sortedBy { spec -> order.indexOf(spec.id).let { if (it < 0) Int.MAX_VALUE else it } }
        val built = ranked.mapNotNull { spec ->
                // "Tes préférés": the songs the listener hearted, in the playlist they live in (which the card opens).
                if (spec.id == "fav") {
                    val liked = playlists.firstOrNull { it.isFavorites }?.trackIds.orEmpty()
                        .mapNotNull { byId[it] ?: keptById[it] ?: aux.knownStreams[it] }
                    if (liked.isEmpty()) return@mapNotNull null
                    return@mapNotNull ForYouCard(
                        spec.id, spec.ambience, spec.heading, spec.kicker, artistsOf(liked),
                        WidgetContent(
                            title = spec.heading, subtitle = null, artwork = emptyList(), tracks = liked.take(MIX_SIZE), hue = 0f,
                            openRoute = AuraDestination.PlaylistPattern.route(com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID.toString()),
                        ),
                    )
                }
                // The seven recommended playlists: what the engine made from external sources, when the listener agreed
                // to it and there is something; the selection from the library (below) otherwise.
                val generated = if (recoConsent && com.ikko.aura.reco.RecoKind.ofKey(spec.id) != null) recoItems[spec.id].orEmpty() else emptyList()
                if (generated.isNotEmpty()) {
                    val tracks = generated.map { with(com.ikko.aura.reco.RecoItemTracks) { it.toTrack() } }.take(MIX_SIZE)
                    val playlistId = aux.autoPlaylistIds[spec.id]
                    val existingCount = playlistId?.let { id -> playlists.firstOrNull { it.id == id }?.trackCount } ?: 0
                    if (playlistId == null || existingCount == 0) {
                        viewModelScope.launch(Dispatchers.IO) {
                            val id = runCatching {
                                playlistRepository.replaceAutoPlaylist(spec.id, spec.heading, tracks, System.currentTimeMillis())
                            }.getOrNull()
                            if (id != null) {
                                auxData.update { cur ->
                                    if (cur.autoPlaylistIds[spec.id] == id) cur
                                    else cur.copy(autoPlaylistIds = cur.autoPlaylistIds + (spec.id to id))
                                }
                            }
                        }
                    }
                    val updatedAt = recoStatus[spec.id]?.generatedAtMs ?: 0L
                    val kicker = if (updatedAt > 0) "Mis à jour le " + java.time.Instant.ofEpochMilli(updatedAt)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.FRENCH))
                    else spec.kicker
                    return@mapNotNull ForYouCard(
                        spec.id, spec.ambience, spec.heading, kicker, artistsOf(tracks),
                        WidgetContent(
                            title = spec.heading, subtitle = null, artwork = emptyList(), tracks = tracks.take(MIX_SIZE), hue = 0f,
                            openRoute = playlistId?.let { AuraDestination.PlaylistPattern.route(it.toString()) },
                        ),
                    )
                }
                // What the card says it is, and nothing else: a short list is left short rather than filled with songs drawn at random,
                // which made "Nuit" or "Les plus écoutés" anything at all.
                var content = if (spec.pick != null) {
                    val picked = spec.pick.invoke(data).take(MIX_SIZE)
                    WidgetContent(title = spec.heading, subtitle = null, artwork = emptyList(), tracks = picked, hue = 0f)
                } else {
                    val resolved = HomeWidgetResolver.resolve(HomeWidget(spec.id, spec.kind!!), data)
                    resolved.copy(tracks = resolved.tracks.take(MIX_SIZE))
                }
                if ((spec.weekly || spec.id == "daily") && !content.isEmpty) {
                    val existingId = aux.autoPlaylistIds[spec.id]
                    val existing = existingId?.let { id -> playlists.firstOrNull { it.id == id } }
                    // The card shows the playlist it opens: the songs of the day's pick were shown, and a playlist written once, weeks
                    // before, was opened. The playlist is filled again from the pick when its period is over (a day for the daily mix, a
                    // week for the others), and the card follows it.
                    val fresh = content.tracks
                    if (existing != null && existing.trackCount > 0) {
                        val saved = existing.trackIds.mapNotNull { byId[it] ?: keptById[it] ?: aux.knownStreams[it] }
                        content = content.copy(
                            tracks = saved.ifEmpty { fresh }.take(MIX_SIZE),
                            openRoute = AuraDestination.PlaylistPattern.route(existing.id.toString()),
                        )
                    } else if (existingId != null) {
                        content = content.copy(openRoute = AuraDestination.PlaylistPattern.route(existingId.toString()))
                    }
                    // A playlist the recommendations make is theirs: the library's pick never writes over it, even while it is empty.
                    val recoOwned = recoConsent && com.ikko.aura.reco.RecoKind.ofKey(spec.id) != null
                    if (!recoOwned || existing == null) {
                        keepAutoPlaylist(spec.id, spec.heading, fresh, if (spec.id == "daily") MILLIS_PER_DAY else 7L * MILLIS_PER_DAY, data.day)
                    }
                }
                if (content.isEmpty) null else ForYouCard(spec.id, spec.ambience, spec.heading, spec.kicker, artistsOf(content.tracks), content)
        }
        val recentAlbums = recentAlbumIds.mapNotNull { albumsById[it] }.oneOfEach().take(MAX_RECENT)
        val resumeAlbums = (recentAlbums + recentTrackIds.mapNotNull { byId[it]?.albumId?.let(albumsById::get) })
            .oneOfEach()
            .ifEmpty { allAlbums }
            .take(MAX_RECENT)

        val favTrackAlbumIds = playlists.firstOrNull { it.isFavorites }?.trackIds.orEmpty().mapNotNull { byId[it]?.albumId }
        val topPlayedAlbumIds = plays.sortedByDescending { it.playCount }.map { it.albumId }
        val favoriteAlbums = (
            allAlbums.filter { it.id in favoriteIds } +
                favTrackAlbumIds.mapNotNull { albumsById[it] } +
                topPlayedAlbumIds.mapNotNull { albumsById[it] }
            )
            .distinctBy { it.id }
            .ifEmpty { allAlbums }
            .take(MAX_RECENT)

        val newAlbums = com.ikko.aura.data.home.HomeSelectionHelpers.selectNewAlbums(
            allTracks = allTracks,
            albumsById = albumsById,
            allAlbums = allAlbums,
            day = data.day,
            limit = MAX_RECENT,
        )

        val discoveryAlbums = (
            HomeWidgetResolver.resolve(HomeWidget("disc", WidgetKind.REDISCOVER), data).tracks
                .mapNotNull { albumsById[it.albumId] } +
                allAlbums.filter { it.id !in data.recentAlbumIds }
                    .sortedBy { HomeWidgetRules.dailyRank(it.id.toString(), data.day) }
            )
            .distinctBy { it.id }
            .ifEmpty { allAlbums }
            .take(MAX_RECENT)

        val autoIds = aux.autoPlaylistIds.values.toSet()
        val autoHeadings = CARDS.map { it.heading }.toSet() + setOf("Découverte", "Favoris")
        val allTracksAndKeptById = index.allTracksAndKeptById
        val userPlaylists = playlists
            .filter { !it.isFavorites && it.id !in autoIds && it.name !in autoHeadings }
            .map { p ->
                UserPlaylistCard(
                    id = p.id,
                    name = p.name,
                    trackCount = p.trackCount,
                    artworkUris = p.trackIds.mapNotNull { (allTracksAndKeptById[it] ?: aux.knownStreams[it])?.artworkUri }.distinct().take(4),
                )
            }

        val favTracks = playlists.firstOrNull { it.isFavorites }?.trackIds.orEmpty().mapNotNull { byId[it] ?: keptById[it] ?: aux.knownStreams[it] }
        val topTracks = HomeWidgetResolver.resolve(HomeWidget("top", WidgetKind.TOP_PLAYED), data).tracks
        val quickTracks = com.ikko.aura.data.home.HomeSelectionHelpers.selectQuickTracks(
            recentTracks = data.recentTracks,
            favTracks = favTracks,
            topTracks = topTracks,
            allTracks = allTracks,
            limit = MAX_RECENT,
        )

        val rotationKey = com.ikko.aura.data.home.RotationInputsKey(
            seed = seed,
            recoConsent = recoConsent,
            recoItems = recoItems,
            externalTags = sourceTags,
            chartAlbums = charts,
            blockedArtists = blockedNow,
            refusedAlbums = refusedAlbums,
            chosenArtists = chosenArtists,
            chosenPool = chosenPool,
            allAlbums = allAlbums,
            kept = kept,
            aux = aux,
            unopenableCount = unopenable.size,
        )
        val rotationResult = rotationCache.getOrCompute(
            sectionsSettled = sectionsHeld.value != null,
            key = rotationKey,
        ) {
            val knownStreams = aux.knownStreams
            val listenRows = aux.listenRows
            fun unwanted(artist: String) = com.ikko.aura.data.home.HomeRotation.isUnwantedStyle(sourceTags[com.ikko.aura.reco.ArtistNames.primaryKey(artist)].orEmpty())
            fun ofCloseArtist(artist: String) = !unwanted(artist)
            val discographyOf: Map<String, Set<String>> = chosenPool
                .groupBy { com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }
                .mapValues { (_, albums) -> albums.mapTo(HashSet()) { com.ikko.aura.reco.TrackIdentity.baseKey(it.title) } }
            fun ofTheirDiscography(artist: String, album: String, title: String): Boolean {
                val titles = discographyOf[com.ikko.aura.reco.ArtistNames.primaryKey(artist)] ?: return true
                return com.ikko.aura.reco.TrackIdentity.baseKey(album) in titles || com.ikko.aura.reco.TrackIdentity.baseKey(title) in titles
            }
            val offered = if (recoConsent) {
                recoItems.mapValues { (_, list) ->
                    list.filter {
                        !com.ikko.aura.data.home.HomeSections.isExcludedAlbum(it.title) &&
                            !com.ikko.aura.data.home.HomeSections.isExcludedAlbum(it.album) &&
                            ofCloseArtist(it.artist) &&
                            (it.verified || it.reason?.code == com.ikko.aura.reco.ReasonCode.NEW_FROM_ARTIST || it.reason?.code == com.ikko.aura.reco.ReasonCode.NEW_RELEASE || ofTheirDiscography(it.artist, it.album, it.title))
                    }
                }
            } else emptyMap()
            val base = com.ikko.aura.data.home.HomeSections.build(
                items = offered, library = allAlbums, recentAlbumIds = recentAlbumIds, topPlayedAlbumIds = topPlayedAlbumIds,
                maxSections = 40,
            )
            fun place(r: com.ikko.aura.data.home.ListenRow): com.ikko.aura.data.home.SectionAlbum? {
                val track = byId[r.trackId]
                if (track != null) return albumsById[track.albumId]?.let { com.ikko.aura.data.home.SectionAlbum(it.title, it.artist, album = it) }
                val stream = knownStreams[r.trackId] ?: return null
                val ref = stream.remoteAlbumId
                fun cleanAlbum(s: String) = if (s.equals("YouTube Music", ignoreCase = true) || s.equals("JioSaavn", ignoreCase = true)) "" else s.trim()
                val realAlbumName = cleanAlbum(stream.album).ifBlank { cleanAlbum(r.album) }
                val displayAlbum = realAlbumName.ifBlank { stream.title.ifBlank { r.title } }.ifBlank { return null }
                val item = com.ikko.aura.reco.RecoItem(
                    trackId = stream.id,
                    title = stream.title,
                    artist = stream.artist,
                    album = realAlbumName,
                    durationMs = stream.durationMs,
                    artworkUrl = stream.artworkUri?.toString().orEmpty(),
                    albumRef = ref.orEmpty(),
                    sourceId = stream.id.substringBefore(':'),
                    sourceName = stream.id.substringBefore(':'),
                    reason = null,
                    verified = true,
                )
                return com.ikko.aura.data.home.SectionAlbum(
                    title = displayAlbum, artist = stream.artist, ref = ref,
                    artworkUrl = stream.artworkUri?.toString().orEmpty(),
                    items = listOf(item),
                )
            }
            val now = System.currentTimeMillis()
            val zone = java.time.ZoneId.systemDefault()
            val slowAlbums = slowAlbumsFromMap(allTracks, albumsById, aux.slowBpms)
            val loop = com.ikko.aura.data.home.ListeningAlbums.looped(listenRows, now, zone, ::place).map { it.album }
            val everything = com.ikko.aura.data.home.ListeningAlbums.group(listenRows, zone, ::place)
            val owned = HashSet<String>().apply {
                allAlbums.forEach { add(com.ikko.aura.data.home.recordKeyOf(it.title, it.artist)) }
                listenRows.forEach { r ->
                    if (r.album.isNotBlank()) add(com.ikko.aura.data.home.recordKeyOf(r.album, r.artist))
                    if (r.title.isNotBlank()) add(com.ikko.aura.data.home.recordKeyOf(r.title, r.artist))
                }
                kept.forEach { t ->
                    if (t.album.isNotBlank()) add(com.ikko.aura.data.home.recordKeyOf(t.album, t.artist))
                }
                knownStreams.values.forEach { t ->
                    if (t.album.isNotBlank()) add(com.ikko.aura.data.home.recordKeyOf(t.album, t.artist))
                }
            }
            val blockedKeys = blockedNow.mapTo(HashSet()) { it.key }
            val rotation = com.ikko.aura.data.home.RotationContext(
                base = base, loop = loop, listens = everything,
                external = (
                    com.ikko.aura.data.home.HomeSections.externalAlbums(offered) +
                        chosenPool.filter { a ->
                            !unwanted(a.artist) && !com.ikko.aura.data.home.HomeSections.isExcludedAlbum(a.title) &&
                                com.ikko.aura.reco.ArtistNames.split(a.artist).none { it in blockedKeys } &&
                                com.ikko.aura.reco.AlbumKeys.ofName(a.title, a.artist) !in refusedAlbums
                        }.map { a -> com.ikko.aura.data.home.SectionAlbum(a.title, a.artist, artworkUrl = a.coverXl) }
                    ).distinctBy { it.sameAs }.filter { it.sameAs !in owned && it.sameAs !in unopenable },
                artistTags = sourceTags, recoItems = offered, nowMs = now, seed = seed, zone = zone,
                slowAlbums = slowAlbums,
                tasteTags = aux.tasteTags,
                chartAlbums = charts.mapValues { (_, list) ->
                    list.filter { a ->
                        !com.ikko.aura.data.home.HomeSections.isExcludedAlbum(a.title) &&
                            ofCloseArtist(a.artist) &&
                            com.ikko.aura.reco.ArtistNames.split(a.artist).none { it in blockedKeys } &&
                            com.ikko.aura.reco.AlbumKeys.ofName(a.title, a.artist) !in refusedAlbums &&
                            com.ikko.aura.data.home.recordKeyOf(a.title, a.artist) !in owned
                    }.map { a -> com.ikko.aura.data.home.SectionAlbum(a.title, a.artist, artworkUrl = a.coverXl) }
                },
                knownArtists = (
                    allAlbums.map { it.artist } +
                        chosenArtists +
                        listenRows.map { it.artist } +
                        kept.map { it.artist } +
                        knownStreams.values.map { it.artist }
                    ).flatMap { name -> com.ikko.aura.reco.ArtistNames.split(name) + com.ikko.aura.reco.ArtistNames.primaryKey(name) }.filter { it.isNotEmpty() }.toSet(),
                relatedArtists = (
                    aux.relatedArtistKeys +
                        offered.values.flatten()
                            .filter { it.reason?.code == com.ikko.aura.reco.ReasonCode.RELATED_TO }
                            .flatMap { com.ikko.aura.reco.ArtistNames.split(it.artist) + com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }
                    ).filter { it.isNotEmpty() }.toSet(),
            )
            val arranged = applyCachedCovers(com.ikko.aura.data.home.HomeRotation.arrange(rotation))
            com.ikko.aura.data.home.CachedRotationResult(arranged, rotation)
        }
        val arrangedSections = rotationResult.sections
        val rotationOut = rotationResult.context
        if (arrangedSections.isNotEmpty()) {
            sectionsHeld.update { it ?: arrangedSections }
        }
        ForYouUiState(
            loaded = true,
            cards = built.filter { it.id !in hidden },
            recent = recentAlbums,
            resumeAlbums = resumeAlbums,
            lastPlayedAt = plays.associate { it.albumId to it.lastPlayedAtMs },
            favoriteAlbums = favoriteAlbums,
            newAlbums = newAlbums,
            discoveryAlbums = discoveryAlbums,
            quickTracks = quickTracks,
            userPlaylists = userPlaylists,
            layout = built.map { CardSlot(it.id, it.heading, it.id in hidden) },
            sectionsSeed = seed,
            sections = arrangedSections,
            rotation = rotationOut,
        )
        }
    }.flowOn(com.ikko.aura.startup.StartupBackground.dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ForYouUiState())
    }

    /** Applies any YouTube Music album cover URLs already cached on disk so tiles wear their album cover on the first frame. */
    private fun applyCachedCovers(sections: List<com.ikko.aura.data.home.HomeSection>): List<com.ikko.aura.data.home.HomeSection> {
        val covers = poolsCache.albumCovers
        if (covers.isEmpty()) return sections
        return sections.map { s ->
            s.copy(albums = s.albums.map { a ->
                val ref = a.ref
                val cachedCover = if (!ref.isNullOrBlank()) covers[ref] else null
                if (cachedCover != null && a.albumCoverUrl == null) a.copy(albumCoverUrl = cachedCover) else a
            })
        }
    }

    private fun persistUiSnapshot(
        resumeAlbums: List<Album>,
        cards: List<ForYouCard>,
        sections: List<com.ikko.aura.data.home.HomeSection>,
    ) {
        if (resumeAlbums.isEmpty() || cards.isEmpty() || sections.isEmpty()) return
        poolsCache.writeUiSnapshot(
            resumeAlbums = resumeAlbums,
            cards = cards.map { c ->
                val coverUris = c.content.tracks
                    .filter { it.artworkUri != null }
                    .distinctBy { it.albumId }
                    .take(3)
                    .mapNotNull { it.artworkUri?.toString() }
                    .ifEmpty { c.content.artwork.mapNotNull { it.uri?.toString() }.take(3) }
                com.ikko.aura.data.home.HomePoolsCache.CachedCard(
                    id = c.id,
                    ambience = c.ambience.name,
                    heading = c.heading,
                    kicker = c.kicker,
                    artists = c.artists,
                    openRoute = c.content.openRoute,
                    artworkUris = coverUris,
                )
            },
            sections = sections,
        )
    }

    /** Takes the arrangement of Home as it is once settled, and holds it; cover enrichment and spare validation run behind it. */
    private fun freezeSectionsWhenReady() {
        freezeJob?.cancel()
        freezeJob = viewModelScope.launch {
            val seed = rotationSeed.value
            sectionsSettled.first { it }
            val live = uiState.first { it.loaded && it.sectionsSeed == seed }
            val initial = applyCachedCovers(live.sections)
            sectionsHeld.update { it ?: initial }
            if (initial.isNotEmpty()) {
                launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
                    com.ikko.aura.startup.FirstFrame.await()
                    kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
                    persistUiSnapshot(live.resumeAlbums, live.cards, initial)
                    kotlinx.coroutines.delay(
                        (com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS - com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
                            .coerceAtLeast(1_500L),
                    )
                    val currentHeld = sectionsHeld.value ?: initial
                    val enrichedHeld = enrichSectionCovers(currentHeld)
                    val coverBySameAs = HashMap<String, String>()
                    for (s in enrichedHeld) {
                        for (a in s.albums) {
                            val cov = a.albumCoverUrl
                            if (!cov.isNullOrBlank()) coverBySameAs[a.sameAs] = cov
                        }
                    }
                    if (coverBySameAs.isNotEmpty()) {
                        sectionsHeld.update { current ->
                            current?.map { s ->
                                var changed = false
                                val updatedAlbums = s.albums.map { a ->
                                    val cov = coverBySameAs[a.sameAs]
                                    if (cov != null && a.albumCoverUrl == null) {
                                        changed = true
                                        a.copy(albumCoverUrl = cov)
                                    } else a
                                }
                                if (changed) s.copy(albums = updatedAlbums) else s
                            }
                        }
                    }
                    val enrichedNext = if (currentHeld === initial) enrichedHeld else enrichSectionCovers(initial)
                    val latestLive = uiState.value.takeIf { it.loaded } ?: live
                    persistUiSnapshot(latestLive.resumeAlbums, latestLive.cards, enrichedNext)
                    persistPools()
                }
                launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
                    fillSpares(sectionsHeld.value ?: initial, live.sections)
                }
            }
        }
    }

    /** Whether an album may be shown: any tile not found to be unopenable. */
    private fun mayShow(a: com.ikko.aura.data.home.SectionAlbum): Boolean =
        a.sameAs !in unopenable

    /**
     * The album as it will open, or null when it will not: an album of the source is only offered when its page has been found and read (or
     * its songs are there to play, or its song is on the source).
     */
    private suspend fun opens(item: com.ikko.aura.data.home.SectionAlbum): com.ikko.aura.data.home.SectionAlbum? {
        if (item.album != null || item.isArtist || item.playsItems) return item
        if (item.sameAs in unopenable) return null
        val checked = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
            val ref = runCatching { albumRefOf(item) }.getOrNull()
            when {
                ref != null && runCatching { prepareAlbum(ref) }.getOrDefault(false) -> if (item.ref == null) item.copy(ref = ref) else item
                item.items.isNotEmpty() -> item
                songFor(item.title, item.artist) != null -> item
                else -> null
            }
        }
        if (checked != null) {
            opened += checked.sameAs
            poolsCache.openedKeys += checked.sameAs
        } else if (com.ikko.aura.net.NetGuard.isOnline()) {
            unopenable += item.sameAs
        }
        return checked
    }

    /**
     * What was shown on trust is read behind the rows after the first frame: the page is fetched, as a tap would. An album whose
     * page does not load goes at once (when the network is online and answering), and the next album of the row's reserve takes its place.
     */
    private suspend fun fillSpares(held: List<com.ikko.aura.data.home.HomeSection>, original: List<com.ikko.aura.data.home.HomeSection>) {
        com.ikko.aura.startup.FirstFrame.await()
        kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.NETWORK_POOLS_DELAY_MS + 3_000L)
        if (!com.ikko.aura.net.NetGuard.isOnline()) return
        val gate = kotlinx.coroutines.sync.Semaphore(2)
        val toCheck = held.flatMap { it.albums }.filter { it.sameAs !in opened && it.album == null && !it.isArtist && !it.playsItems }
        val results = kotlinx.coroutines.coroutineScope {
            toCheck.map { a ->
                async { a to gate.withPermit { opens(a) } }
            }.awaitAll()
        }
        val anyAnswered = results.any { it.second != null }
        if (anyAnswered) {
            val badKeys = results.mapNotNull { (a, ok) -> if (ok == null) a.sameAs else null }.toHashSet()
            if (badKeys.isNotEmpty()) dropShownBatch(badKeys)
        }
        val additionsBySection = kotlinx.coroutines.coroutineScope {
            held.map { section ->
                async {
                    val currentSection = sectionsHeld.value?.firstOrNull { it.id == section.id } ?: return@async null
                    val existingSpare = currentSection.spare
                    val needed = 12 - existingSpare.size
                    if (needed <= 0) return@async null
                    val source = original.firstOrNull { it.id == section.id } ?: return@async null
                    val skipKeys = currentSection.albums.mapTo(HashSet()) { it.sameAs }.apply {
                        existingSpare.forEach { add(it.sameAs) }
                    }
                    val candidates = source.spare.filter { it.sameAs !in skipKeys && it.sameAs !in unopenable }
                    if (candidates.isEmpty()) return@async null
                    val collected = ArrayList<com.ikko.aura.data.home.SectionAlbum>(needed)
                    var offset = 0
                    while (collected.size < needed && offset < candidates.size) {
                        val stillNeeded = needed - collected.size
                        val windowSize = (stillNeeded + 2).coerceAtMost(candidates.size - offset)
                        val batch = candidates.subList(offset, offset + windowSize)
                        offset += windowSize
                        val batchOk = batch.map { candidate ->
                            async { gate.withPermit { opens(candidate) } }
                        }.awaitAll().filterNotNull()
                        for (ok in batchOk) {
                            if (collected.size >= needed) break
                            if (collected.none { it.sameAs == ok.sameAs }) collected += ok
                        }
                    }
                    if (collected.isEmpty()) null else section.id to collected
                }
            }.awaitAll().filterNotNull().toMap()
        }
        if (additionsBySection.isNotEmpty()) {
            sectionsHeld.update { current ->
                current?.map { s ->
                    val extra = additionsBySection[s.id] ?: return@map s
                    if (s.spare.size >= 12) return@map s
                    val seen = s.spare.mapTo(HashSet()) { it.sameAs }
                    val toAdd = ArrayList<com.ikko.aura.data.home.SectionAlbum>()
                    for (ok in extra) {
                        if (s.spare.size + toAdd.size >= 12) break
                        if (seen.add(ok.sameAs)) toAdd += ok
                    }
                    if (toAdd.isEmpty()) s else s.copy(spare = s.spare + toAdd)
                }
            }
        }
        persistPools()
    }

    /** Shown albums that do not open go in one batch: the first eligible albums from each row's reserve take their place, or the row goes when none remain. */
    private fun dropShownBatch(badKeys: Set<String>) {
        if (badKeys.isEmpty()) return
        sectionsHeld.update { current ->
            current?.mapNotNull { s ->
                if (s.albums.none { it.sameAs in badKeys }) return@mapNotNull s
                var kept = s.albums.filter { it.sameAs !in badKeys }
                var spare = s.spare
                val sameArtistAllowed = s.id.startsWith("artist:")
                val keptArtists = if (sameArtistAllowed) HashSet() else kept.flatMapTo(HashSet()) { com.ikko.aura.data.home.HomeRotation.rowArtists(it) }
                val missing = s.albums.size - kept.size
                for (i in 0 until missing) {
                    val next = spare.firstOrNull { cand ->
                        mayShow(cand) && kept.none { k -> k.sameAs == cand.sameAs } &&
                            (sameArtistAllowed || com.ikko.aura.data.home.HomeRotation.rowArtists(cand).none { it in keptArtists })
                    } ?: return@mapNotNull null
                    kept = kept + next
                    if (!sameArtistAllowed) keptArtists += com.ikko.aura.data.home.HomeRotation.rowArtists(next)
                    spare = spare.filter { it.sameAs != next.sameAs }
                }
                s.copy(albums = kept, spare = spare)
            }
        }
    }

    /**
     * External tiles show the album's own cover once it is known, not the thumbnail of the song they were made from
     * (a video frame, a single's art): what the tile promises is the album, so it wears the album's cover. Resolved in
     * the background, a few at a time, and tolerant of failure — without it the tile keeps the song's artwork.
     */
    private suspend fun enrichSectionCovers(sections: List<com.ikko.aura.data.home.HomeSection>): List<com.ikko.aura.data.home.HomeSection> =
        withContext(com.ikko.aura.startup.StartupBackground.dispatcher) {
            val gate = kotlinx.coroutines.sync.Semaphore(2)
            kotlinx.coroutines.coroutineScope {
                sections.map { section ->
                    async {
                        val enrichedAlbums = section.albums.map { item ->
                            async {
                                val ref = item.ref
                                if (item.album != null || item.isArtist || item.playsItems || ref.isNullOrBlank() || ref.contains(':') || item.albumCoverUrl != null) {
                                    item
                                } else {
                                    val cached = poolsCache.albumCovers[ref]
                                    val cover = cached ?: gate.withPermit { runCatchingCancellable { ytmClient.album(ref).ref.thumbnailUrl }.getOrNull() }
                                        ?.also { if (it.isNotBlank()) poolsCache.albumCovers[ref] = it }
                                    if (cover.isNullOrBlank()) item else item.copy(albumCoverUrl = cover)
                                }
                            }
                        }.awaitAll()
                        section.copy(albums = enrichedAlbums)
                    }
                }.awaitAll()
            }
        }

    /**
     * [uiState] with the Home carousels (the four tabs and their "il y a 2 h") held as they were when last
     * [refreshCarousels]'d: a song played while Home is on screen, or an album opened and left, does not reorder them
     * under the finger or under a returning transition.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val homeState: StateFlow<ForYouUiState> = combine(
        uiState,
        frozenCarousels,
        sectionsHeld,
        snapshotUiState,
        startupReady.flatMapLatest { ready ->
            if (!ready) flowOf(emptyList())
            else recommendations.blockedArtists.let { f -> kotlinx.coroutines.flow.flow<List<com.ikko.aura.reco.BlockedArtist>> { emit(emptyList()); f.collect { emit(it) } } }
        },
        startupReady.flatMapLatest { ready ->
            if (!ready) flowOf(emptySet())
            else recommendations.refusedAlbumKeys.let { f -> kotlinx.coroutines.flow.flow<Set<String>> { emit(emptySet()); f.collect { emit(it) } } }
        },
    ) { values ->
        val live = values[0] as ForYouUiState
        val held = values[1] as ForYouUiState?
        @Suppress("UNCHECKED_CAST") val rows = values[2] as List<com.ikko.aura.data.home.HomeSection>?
        val snap = values[3] as ForYouUiState?
        @Suppress("UNCHECKED_CAST") val blocked = values[4] as List<com.ikko.aura.reco.BlockedArtist>
        @Suppress("UNCHECKED_CAST") val refused = values[5] as Set<String>
        if (!live.loaded) {
            val fallback = held?.takeIf { it.loaded } ?: snap
            return@combine if (fallback != null && fallback.loaded) {
                fallback.copy(sections = rows ?: fallback.sections)
            } else {
                ForYouUiState(loaded = false)
            }
        }
        val effectiveRows = rows ?: live.sections
        val sections = com.ikko.aura.data.home.SectionHold.reconcile(
            effectiveRows,
            live.sections.map { s -> s.copy(albums = s.albums.filter(::mayShow), spare = s.spare.filter(::mayShow)) },
            blocked.mapTo(HashSet()) { b -> b.key }, refused,
            poolOf = { id -> live.rotation?.let { ctx -> com.ikko.aura.data.home.HomeRotation.pool(id, ctx) }.orEmpty().filter(::mayShow) },
        )
        // Nothing held until there is something to hold: a library still being read must not freeze empty carousels.
        if (held == null || (held.resumeAlbums.isEmpty() && held.favoriteAlbums.isEmpty() && held.newAlbums.isEmpty() && held.discoveryAlbums.isEmpty())) {
            live.copy(loaded = true, sections = sections)
        } else {
            live.copy(
                loaded = true,
                resumeAlbums = held.resumeAlbums,
                lastPlayedAt = held.lastPlayedAt,
                favoriteAlbums = held.favoriteAlbums,
                newAlbums = held.newAlbums,
                discoveryAlbums = held.discoveryAlbums,
                sections = sections,
            )
        }
    }.flowOn(com.ikko.aura.startup.StartupBackground.dispatcher).stateIn(viewModelScope, SharingStarted.Eagerly, ForYouUiState())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val snapState = poolsCache.readUiSnapshot()?.let(::buildSnapshotUiState)
            if (snapState != null) {
                snapshotUiState.value = snapState
                frozenCarousels.update { current -> current ?: snapState }
            }
            startBackgroundLoad(hasSnapshot = snapState != null)
        }
        startTagEnrichment()
        freezeSectionsWhenReady()
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS)
            recommendations.consent.collect { on -> if (on) recommendations.launchRefreshIfDue() }
        }
        viewModelScope.launch {
            uiState.collect { live ->
                if (!live.loaded) return@collect
                frozenCarousels.update { current ->
                    if (current == null || (!current.cards.any { it.content.tracks.isNotEmpty() } && live.cards.isNotEmpty())) {
                        if (current != null && current.resumeAlbums.isNotEmpty()) {
                            live.copy(resumeAlbums = current.resumeAlbums, sections = sectionsHeld.value ?: current.sections)
                        } else {
                            live
                        }
                    } else if (live.sections.size > current.sections.size && sectionsHeld.value == null) {
                        live
                    } else {
                        current
                    }
                }
            }
        }
    }

    /**
     * Takes the carousels up to date: called when Home is out of sight (another page, the app in the background). "En boucle" is brought up to date
     * with them: it says what is looped now, which a row held for the whole session cannot.
     */
    fun refreshCarousels() {
        val live = uiState.value
        if (live.loaded) frozenCarousels.value = live
        val loop = live.sections.lastOrNull { it.id == "loop" }
        sectionsHeld.update { current -> current?.let { com.ikko.aura.data.home.SectionHold.withLoop(it, loop) } }
        if (live.loaded) {
            val rows = sectionsHeld.value ?: live.sections
            viewModelScope.launch(Dispatchers.IO) {
                persistUiSnapshot(live.resumeAlbums, live.cards, rows)
            }
        }
    }

    /** The albums of the library whose songs, as far as Automix has measured them, are slow: a median under [com.ikko.aura.data.home.HomeRotation.SLOW_BPM] BPM over at least three songs. */
    private fun slowAlbumsFromMap(tracks: List<Track>, albumsById: Map<Long, Album>, sound: Map<String, Double>): List<com.ikko.aura.data.home.SectionAlbum> {
        if (sound.isEmpty()) return emptyList()
        return tracks.filter { (sound[it.id] ?: 0.0) > 0.0 }.groupBy { it.albumId }.mapNotNull { (albumId, list) ->
            val bpms = list.mapNotNull { sound[it.id] }.sorted()
            val median = bpms[bpms.size / 2]
            val album = albumsById[albumId]
            if (album != null && bpms.size >= SLOW_MIN_SONGS && median < com.ikko.aura.data.home.HomeRotation.SLOW_BPM) {
                com.ikko.aura.data.home.SectionAlbum(album.title, album.artist, album = album)
            } else null
        }
    }


    /** One card. [kind] is a selection the resolver knows; [pick] a selection made here, from the library's songs. */
    private class Spec(
        val id: String,
        val kind: WidgetKind?,
        val ambience: CardAmbience,
        val heading: String,
        val kicker: String,
        val weekly: Boolean = false,
        val pick: ((HomeSourceData) -> List<Track>)? = null,
    )

    /**
     * One entry per album: a streamed album that was then downloaded is on the device as well, as the file's own album, and
     * both turn up in what was played - the stream's under its own id, the file's under the media store's. They are the same
     * record (the same title by the same artist): the first place either holds is kept, as the downloaded one when there is
     * one (it plays without a network and opens the album as the library has it).
     */
    private fun List<Album>.oneOfEach(): List<Album> {
        fun key(a: Album) = a.title.trim().lowercase() + "\u0000" + a.artist.trim().lowercase()
        val bestOf = groupBy(::key).mapValues { (_, same) -> same.firstOrNull { it.remoteId == null } ?: same.first() }
        return distinctBy(::key).map { bestOf.getValue(key(it)) }
    }

    private fun artistsOf(tracks: List<Track>): String {
        val names = tracks.map { it.artist.replace(spacesRegex, " ").trim() }.filter { it.isNotBlank() }.distinct()
        if (names.isEmpty()) return ""
        return names.take(3).joinToString(", ") + if (names.size > 3) " et plus" else ""
    }

    private companion object {
        const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
        const val MAX_RECENT = 12
        /** The favourites' new releases: how many artists are asked, how far back a release is "new", and how many more than a line are kept for the row's page. */
        const val FAVORITE_RELEASE_ARTISTS = 12
        const val FAVORITE_RELEASE_DAYS = 120L
        const val FAVORITE_RELEASE_SPARE = 9
        const val MIX_SIZE = 30
        // The six moods of the design, in its order, then the three the app already had.
        val CARDS = listOf(
            Spec("fav", WidgetKind.FAVORITE_ALBUMS, CardAmbience.FAVORIS, "Tes préférés", "Ce que tu aimes"),
            // What the listener has never played: albums with no play at all, in a new order each day.
            Spec("disc", null, CardAmbience.DECOUVERTE, "Découvertes", "Une sélection pour toi", weekly = true) { d ->
                d.allTracks.filter { (d.albumPlays[it.albumId] ?: 0) == 0 && it.albumId !in d.recentAlbumIds }
                    .sortedBy { HomeWidgetRules.dailyRank(it.id, d.day) }
            },
            // Without the recommendations: what came out this year or the last, then what was added to the library last. Not the songs
            // with the highest year, which could be ten years old.
            Spec("new", null, CardAmbience.NOUVEAUTES, "Nouveautés", "Fait pour toi", weekly = true) { d -> HomeWidgetRules.newOfLibrary(d, java.time.LocalDate.now().year) },
            // Chosen on the tempo Automix measured (or the tags state), never on the length: a four-minute song is not a night song. A song
            // not measured yet is in none of them, and too few measured leave the card out rather than fill it at random.
            Spec("energy", null, CardAmbience.ENERGIE, "Ça bouge !", "Ambiance du moment", weekly = true) { d -> HomeWidgetRules.byTempo(d, HomeWidgetRules.Tempo.ENERGY) },
            Spec("chill", null, CardAmbience.CHILL, "Chill", "Ambiance du moment", weekly = true) { d -> HomeWidgetRules.byTempo(d, HomeWidgetRules.Tempo.CHILL) },
            Spec("night", null, CardAmbience.NUIT, "Nuit", "Ambiance du moment", weekly = true) { d -> HomeWidgetRules.byTempo(d, HomeWidgetRules.Tempo.NIGHT) },
            Spec("top", WidgetKind.TOP_PLAYED, CardAmbience.ENERGIE, "Les plus écoutés", "Ce que tu écoutes le plus", weekly = true),
            Spec("daily", WidgetKind.DAILY_MIX, CardAmbience.NUIT, "Mix du jour", "Ambiance du moment"),
            Spec("style", WidgetKind.FOR_YOU, CardAmbience.FAVORIS, "Dans ton style", "D'après tes écoutes", weekly = true),
        )
    }
}

/** Deezer's ids of the genres whose chart fills a row (see HomeRotation): pop, rock, rap, electro, dance, jazz, funk, metal, reggae, folk, classical, blues, African music. */
private val CHART_GENRES = listOf(132, 152, 116, 106, 113, 169, 464, 144, 466, 98, 153, 2)

/** How often the Home may be arranged anew for the songs the listener plays, in milliseconds. */
private const val RECENTS_GAP_MS = 1_000L

/** How many of the chosen artists have their albums looked up. */
private const val CHOSEN_ARTISTS_ASKED = 48

/** The artists the listener plays beyond the chosen ones, how many anchors and rotated neighbours are asked. */
private const val PLAYED_ANCHORS = 14
private const val PLAYED_DIVERSE_CAP = 14
private const val PLAYED_ARTISTS_ASKED = 44
private const val RELATED_ANCHORS = 5
private const val RELATED_DIVERSE_CAP = 10
private const val RELATED_FROM = 24
private const val RELATED_PER_ARTIST = 15
private const val MIN_RELATED_FANS = 500
private const val RELATED_ARTISTS_ASKED = 90
private const val RELATED_ALBUMS = 12
private const val MAX_CHOSEN_ALBUMS = 1_200

/** Artists whose albums are loaded together before Home is drawn again. */
private const val STOCK_BATCH = 8

/** The least number of measured songs for an album to count as slow. */
private const val SLOW_MIN_SONGS = 3

/** The artists whose tags are asked for in one go. */
private const val TAGS_PER_ROUND = 160


/** The most that Home waits for its rows to settle before showing them. */
private const val SETTLE_MS = 6_000L
