package com.ikko.aura.viewmodel

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.palette.graphics.Palette
import com.ikko.aura.ui.components.AlbumTheme
import com.ikko.aura.ui.components.albumThemeFromBitmap
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.RecentlyPlayedTracker
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.model.AudioOutputState
import com.ikko.aura.data.model.Track
import com.ikko.aura.player.AudioOutputMonitor
import com.ikko.aura.player.PlayerController
import com.ikko.aura.player.QueueSnapshotStore
import com.ikko.aura.ui.components.AlbumArtCache
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.source.ytm.YtmLibrary
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withPermit

enum class RepeatMode { OFF, ALL, ONE }

/**
 * See [LibraryUiState]'s doc comment — same `List<T>` stability-inference issue applies here.
 *
 * `positionMs` and `durationMs` are deliberately absent: they tick every 500 ms during playback,
 * and including them here would force every collector of [PlayerUiState] to recompose on every
 * tick even if it only cares about track metadata or queue state. They live in dedicated flows
 * ([positionMs] and [durationMs]) so only the composables that actually display the playback
 * position subscribe to them.
 */
@Immutable
data class PlayerUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    /** One stable key per entry of [queue], same order (see [QueueKeys]): the same song can be queued twice. */
    val queueKeys: List<Long> = emptyList(),
    /** The entries of [queue] (by their [queueKeys]) that the automatic playback of similar music added: the queue's list sets them apart as recommendations. */
    val autoplayKeys: Set<Long> = emptySet(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isFavorite: Boolean = false,
    val meshColors: List<Color> = AuraColors.DefaultMesh,
    /** The one colour the cover is "about", for the tint at the top of every screen. */
    val primaryColor: Color = AuraColors.DefaultPrimary,
    val audioOutput: AudioOutputState = AudioOutputState(),
    val automixEnabled: Boolean = false,
    /** The queue is topped up with similar music when few songs are left (the "Lecture automatique de musique similaire" switch). */
    val autoplaySimilar: Boolean = false,
    /** True while similar tracks are being fetched for Autoplay so the Queue UI can show inline loading feedback. */
    val autoplayLoading: Boolean = false,
    /** What the app's background is lit with: the playing cover's colours. */
    val albumTheme: AlbumTheme = AlbumTheme.Neutral,
)

/** What only changes when playback itself does: the transport's buttons read this and nothing else. */
@Immutable
data class PlaybackFlags(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isFavorite: Boolean = false,
    val automixEnabled: Boolean = false,
    val autoplaySimilar: Boolean = false,
)

/** The queue and where the player is in it. */
@Immutable
data class QueueState(val queue: List<Track> = emptyList(), val keys: List<Long> = emptyList(), val index: Int = -1)

/** The colours the playing cover gives the player. */
@Immutable
data class PlayerLook(
    val meshColors: List<Color> = AuraColors.DefaultMesh,
    val primaryColor: Color = AuraColors.DefaultPrimary,
    val albumTheme: AlbumTheme = AlbumTheme.Neutral,
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val audioOutputMonitor: AudioOutputMonitor,
    private val recentlyPlayedTracker: RecentlyPlayedTracker,
    private val musicRepository: MusicRepository,
    private val queueSnapshotStore: QueueSnapshotStore,
    private val settingsStore: SettingsStore,
    private val playlistRepository: com.ikko.aura.data.playlist.PlaylistRepository,
    private val ytmLibrary: dagger.Lazy<com.ikko.aura.source.ytm.YtmLibrary>,
    private val ytmDownloads: dagger.Lazy<com.ikko.aura.source.ytm.YtmDownloads>,
    private val recommendations: dagger.Lazy<com.ikko.aura.reco.RecommendationEngine>,
    private val albumResolver: dagger.Lazy<com.ikko.aura.source.StreamedAlbumResolver>,
    private val smartEngine: dagger.Lazy<com.ikko.aura.reco.SmartRecommendationEngine>,
    private val ytmClient: dagger.Lazy<com.ikko.aura.source.ytm.YtmClient>,
    private val remoteSources: dagger.Lazy<com.ikko.aura.source.remote.RemoteSources>,
    private val jioSaavnClient: dagger.Lazy<com.ikko.aura.source.jiosaavn.JioSaavnClient>,
    private val enricher: dagger.Lazy<com.ikko.aura.reco.LastFmEnricher>,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    /**
     * The recommended playlist (its [com.ikko.aura.reco.RecoKind.key]) the queue was started from, if it was: a skip
     * made in "Nuit" is evidence about "Nuit", not about the listener's taste in general.
     */
    private var listeningContext: String? = null
    private var refilling = false
    private var refillJob: Job? = null
    private var pendingRefillAfterFlight = false
    private var queueEpoch = 0L

    /** When a search for songs to add found none (nothing online, or offline): short retry if queue is empty, else 60s. */
    private var refillFoundNothingAtMs = Long.MIN_VALUE

    private var lastAutoplayTrackId: String? = null

    /** Public trigger called when opening the Queue UI while Autoplay is ON so it never sits empty. */
    fun ensureAutoplayFilled() {
        val state = _uiState.value
        if (!state.autoplaySimilar || refilling) return
        val remaining = state.queue.size - state.queueIndex - 1
        val upcomingAutoplayCount = (state.queueIndex + 1 until state.queue.size).count {
            state.queueKeys.keyAt(it) in state.autoplayKeys
        }
        if (remaining == 0 || upcomingAutoplayCount < com.ikko.aura.reco.RecommendationConfig.REFILL_BELOW) {
            if (remaining == 0) refillFoundNothingAtMs = Long.MIN_VALUE
            refillIfNeeded()
        }
    }

    /**
     * Keeps the queue going infinitely with similar music (live YouTube Music Radio + local taste fallback):
     *  - Populates immediately when Autoplay is already ON (even at startup / on a fresh queue) if fewer than
     *    [RecommendationConfig.REFILL_BELOW] upcoming Autoplay tracks are present at the end of the queue.
     *  - Seeds from the tail of the queue so each batch of 5 chains smoothly into the next forever without stopping.
     */
    private fun refillIfNeeded(force: Boolean = false) {
        val state = _uiState.value
        val current = state.currentTrack ?: return
        if (!state.autoplaySimilar) return
        if (refilling) {
            pendingRefillAfterFlight = true
            return
        }
        if (lastAutoplayTrackId != current.id) {
            lastAutoplayTrackId = current.id
            refillFoundNothingAtMs = Long.MIN_VALUE
        }
        val remaining = state.queue.size - state.queueIndex - 1
        val upcomingAutoplayCount = (state.queueIndex + 1 until state.queue.size).count {
            state.queueKeys.keyAt(it) in state.autoplayKeys
        }
        val needsMore = remaining < com.ikko.aura.reco.RecommendationConfig.REFILL_BELOW ||
            upcomingAutoplayCount < com.ikko.aura.reco.RecommendationConfig.REFILL_BELOW
        if (!force && !needsMore) return
        val retryCooldownMs = if (remaining == 0) 5_000L else REFILL_RETRY_MS
        if (!force && nowMs() - refillFoundNothingAtMs < retryCooldownMs) return
        refilling = true
        pendingRefillAfterFlight = false
        val startedEpoch = queueEpoch
        _uiState.update { it.copy(autoplayLoading = true) }
        val seed = state.queue.lastOrNull() ?: current
        val excludeIds = state.queue.mapTo(HashSet(state.queue.size)) { it.id }
        val excludeCanon = state.queue.mapTo(HashSet(state.queue.size)) { com.ikko.aura.reco.TrackIdentity.key(it.title, it.artist) }
        refillJob = viewModelScope.launch {
            try {
                val next = withContext(Dispatchers.Default) {
                    val fromSeed = runCatching {
                        smartEngine.get().nextTracks(
                            current = seed,
                            count = com.ikko.aura.reco.RecommendationConfig.REFILL_COUNT,
                            allowStreaming = true,
                            streamedOnly = false,
                            excludeIds = excludeIds,
                            excludeCanonKeys = excludeCanon,
                        )
                    }.getOrDefault(emptyList())
                    if (fromSeed.isNotEmpty() || seed.id == current.id) {
                        fromSeed
                    } else {
                        runCatching {
                            smartEngine.get().nextTracks(
                                current = current,
                                count = com.ikko.aura.reco.RecommendationConfig.REFILL_COUNT,
                                allowStreaming = true,
                                streamedOnly = false,
                                excludeIds = excludeIds,
                                excludeCanonKeys = excludeCanon,
                            )
                        }.getOrDefault(emptyList())
                    }
                }
                if (next.isEmpty()) {
                    refillFoundNothingAtMs = nowMs()
                } else {
                    val latest = _uiState.value
                    if (queueEpoch == startedEpoch && latest.autoplaySimilar && latest.queue.isNotEmpty()) {
                        refillFoundNothingAtMs = Long.MIN_VALUE
                        val existingIds = latest.queue.mapTo(HashSet(latest.queue.size)) { it.id }
                        val existingCanon = latest.queue.mapTo(HashSet(latest.queue.size)) { com.ikko.aura.reco.TrackIdentity.key(it.title, it.artist) }
                        val fresh = next.filter { t ->
                            t.id !in existingIds && com.ikko.aura.reco.TrackIdentity.key(t.title, t.artist) !in existingCanon
                        }
                        if (fresh.isNotEmpty()) {
                            addToQueue(fresh, origin = com.ikko.aura.reco.PlayOrigin.AUTOPLAY)
                        }
                    }
                }
            } finally {
                if (queueEpoch == startedEpoch) {
                    refilling = false
                    _uiState.update { it.copy(autoplayLoading = false) }
                    if (pendingRefillAfterFlight && _uiState.value.autoplaySimilar) {
                        pendingRefillAfterFlight = false
                        refillIfNeeded()
                    }
                }
            }
        }
    }

    private var paletteJob: Job? = null
    private var palettePrefetchJob: Job? = null
    private var lastPaletteExtractMs: Long = 0L

    /**
     * The palettes of the covers seen or about to be (the neighbours of the track playing are made ahead): a track that changes has its colours
     * in the very frame it changes, with nothing to decode.
     */
    private val paletteCache = object : LinkedHashMap<String, CoverPalette>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CoverPalette>?) = size > PALETTE_CACHE_SIZE
    }

    private fun paletteKey(track: Track) = "${track.albumId}|${track.artworkUri}"

    private fun cachedPalette(track: Track): CoverPalette? = synchronized(paletteCache) { paletteCache[paletteKey(track)] }

    /**
     * Applies [track]'s cached palette atomically inside the same [_uiState] update that sets [currentTrack],
     * so full-screen and mini-player ink/colors switch on the exact same frame as the title and cover (0 ms gap).
     */
    private fun PlayerUiState.withTrackPalette(track: Track): PlayerUiState {
        if (track.artworkUri == null) {
            return copy(
                meshColors = AuraColors.DefaultMesh,
                primaryColor = AuraColors.DefaultPrimary,
                albumTheme = AlbumTheme.Neutral,
            )
        }
        val cached = cachedPalette(track) ?: return this
        return copy(
            meshColors = cached.mesh,
            primaryColor = cached.primary,
            albumTheme = cached.theme,
        )
    }

    /** Set once [PlayerController.awaitPlayer] resolves; every read below happens after that. */
    private var boundPlayer: Player? = null

    /**
     * Where playback is right now, read off the player itself rather than from the twice-a-second value the screens
     * observe. The lyrics ask it on every frame to choose the line and to sweep a word, so a line changes when it is
     * sung and not up to half a second after.
     */
    /** How long ago the last beat of the music being heard was; null until its tempo has been found. */
    fun sinceBeat(): Double? = com.ikko.aura.player.beat.BeatGrids.sinceBeat()

    fun livePositionMs(): Long = boundPlayer?.currentPosition?.coerceAtLeast(0L) ?: _positionMs.value

    private val entryKeys = QueueKeys()
    private var originalQueue: List<Track> = emptyList()
    private var originalQueueKeys: List<Long> = emptyList()
    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private fun <T> narrow(initial: T, pick: (PlayerUiState) -> T): StateFlow<T> =
        _uiState.map(pick).distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val currentTrack: StateFlow<Track?> = narrow(null) { it.currentTrack }

    val playback: StateFlow<PlaybackFlags> = narrow(PlaybackFlags()) {
        PlaybackFlags(it.isPlaying, it.isBuffering, it.shuffleEnabled, it.repeatMode, it.isFavorite, it.automixEnabled, it.autoplaySimilar)
    }

    val queueState: StateFlow<QueueState> = narrow(QueueState()) { QueueState(it.queue, it.queueKeys, it.queueIndex) }

    val look: StateFlow<PlayerLook> = narrow(PlayerLook()) { PlayerLook(it.meshColors, it.primaryColor, it.albumTheme) }

    /** The album page of a streamed song, looked up when the song does not carry its album (see [com.ikko.aura.source.StreamedAlbumResolver]). */
    suspend fun streamedAlbumRouteOf(track: Track): String? = albumResolver.get().routeOf(track)

    /** Resolves an artist name from the player's menu against the local library first (works offline). */
    fun localArtistIdByName(name: String): Long? {
        val target = com.ikko.aura.reco.ArtistNames.key(name)
        if (target.isEmpty()) return null
        return musicRepository.artists.value.firstOrNull { com.ikko.aura.reco.ArtistNames.key(it.name) == target }?.id
    }

    /** Whether YouTube Music is currently enabled for falling back to an online artist page. */
    fun isYtmEnabled(): Boolean = ytmClient.get().isEnabled()

    /** Whether the song playing is one the listener liked (the player's heart, which feeds the recommendations). */
    val isLiked: StateFlow<Boolean> = kotlinx.coroutines.flow.combine(
        _uiState.map { it.currentTrack?.id }.distinctUntilChanged(),
        flow { emitAll(recommendations.get().likedTrackIds) },
    ) { id, liked -> id != null && id in liked }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * The songs of an album of an external source, by its reference (a YouTube Music playlist id, or `<source>:<id>`): what the
     * menu of an album that is not in the library acts on. Empty when the source does not answer.
     */
    suspend fun streamedAlbumTracks(ref: String): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            if (ref.contains(':')) {
                val source = ref.substringBefore(':')
                val id = ref.substringAfter(':')
                if (source == "jiosaavn") {
                    val raw = jioSaavnClient.get().albumDetails(id) ?: return@runCatching emptyList<Track>()
                    val title = com.ikko.aura.source.jiosaavn.JioSaavnTracks.unescape(raw.title)
                    raw.songs.mapIndexed { index, song ->
                        com.ikko.aura.source.jiosaavn.JioSaavnTracks.trackOf(song).copy(
                            album = title,
                            remoteAlbumId = ref,
                            albumId = com.ikko.aura.source.jiosaavn.jioSaavnAlbumId(id, song.id),
                            trackNumber = index + 1,
                        )
                    }
                } else {
                    val client = remoteSources.get().client(source) ?: return@runCatching emptyList<Track>()
                    val page = client.album(id)
                    page.songs.map { song ->
                        com.ikko.aura.source.remote.RemoteTracks.trackOf(
                            source, song.copy(albumId = id, album = page.album.title.ifEmpty { song.album }), client,
                        )
                    }
                }
            } else {
                ytmClient.get().album(ref).songs.map(com.ikko.aura.source.ytm.YtmLibrary::trackOf)
            }
        }.getOrDefault(emptyList())
    }

    /**
     * "Lancer la radio": the song plays at once, and what resembles it is added behind it as soon as a source has said what:
     * what JioSaavn and YouTube Music list as close to it, else the artist's other songs of the library.
     */
    fun startRadio(track: Track) {
        // The song plays at once; the artist's own songs and close candidates are gathered off the main thread.
        playQueue(listOf(track), 0)
        viewModelScope.launch(Dispatchers.IO) {
            val key = com.ikko.aura.reco.ArtistNames.primaryKey(track.artist)
            val ownNow = musicRepository.tracks.value.filter { it.id != track.id && isOfArtist(it, key) }.shuffled().take(8)
            val shown = ownNow.mapTo(hashSetOf(track.id)) { it.id }
            val own = runCatching { artistOwnSongs(track.artist) }.getOrDefault(emptyList()).filter { it.id !in shown }.shuffled()
            val close = ofSeedStyle(
                track.artist,
                runCatching { radioCandidates(track) }.getOrDefault(emptyList()).filter { it.id !in shown && !isOfArtist(it, key) },
            )
            val more = (ownNow + com.ikko.aura.reco.RadioMix.mix(own, close)).distinctBy { it.id }.take(RADIO_SIZE)
            if (more.isEmpty()) return@launch
            withContext(Dispatchers.Main) {
                // Not if something else was started meanwhile.
                if (_uiState.value.currentTrack?.id == track.id) {
                    addToQueue(more, origin = com.ikko.aura.reco.PlayOrigin.AUTOPLAY)
                }
            }
        }
    }

    /**
     * What a station goes on with, reduced to what is of the seed's style (see [com.ikko.aura.reco.StationCoherence]): the tags of the
     * seed's artist and of each artist proposed, from Last.fm (kept on the device), a few at a time.
     */
    private suspend fun ofSeedStyle(seedArtist: String, songs: List<Track>): List<Track> {
        if (songs.isEmpty()) return songs
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        suspend fun tags(name: String): Set<String> = gate.withPermit {
            withTimeoutOrNull(6_000L) { runCatching { enricher.get().tagsOf(com.ikko.aura.reco.ArtistNames.askName(name)) }.getOrDefault(emptySet()) }.orEmpty()
        }
        val seedTags = tags(seedArtist)
        if (com.ikko.aura.reco.StyleFit.families(seedTags).isEmpty()) return songs
        val byKey = HashMap<String, Set<String>>()
        kotlinx.coroutines.coroutineScope {
            songs.distinctBy { com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }.take(STATION_ARTISTS_ASKED)
                .map { t -> async { com.ikko.aura.reco.ArtistNames.primaryKey(t.artist) to tags(t.artist) } }
                .awaitAll().forEach { (k, v) -> byKey[k] = v }
        }
        return com.ikko.aura.reco.StationCoherence.keep(seedTags, songs, { it.artist }, { byKey[it] })
    }

    /** Whether [t] is by the artist whose key is [key], as its first or second credit. */
    private fun isOfArtist(t: Track, key: String): Boolean =
        key.isNotEmpty() && key in com.ikko.aura.reco.ArtistNames.creditsOf(t.artist, t.title).take(2)

    /** The songs of [artist] the library and the sources have, so that their radio is theirs. */
    private suspend fun artistOwnSongs(artist: String): List<Track> {
        val key = com.ikko.aura.reco.ArtistNames.primaryKey(artist)
        val library = musicRepository.tracks.first().filter { isOfArtist(it, key) }
        val online = if (ytmClient.get().isEnabled()) {
            runCatching {
                ytmClient.get().artistSongs(com.ikko.aura.reco.ArtistNames.primary(artist, beforeAmpersand = true))
                    .map(com.ikko.aura.source.ytm.YtmLibrary::trackOf).filter { isOfArtist(it, key) }
            }.getOrDefault(emptyList())
        } else emptyList()
        return (library + online).distinctBy { com.ikko.aura.reco.TrackIdentity.key(it.title, it.artist) }
    }

    /**
     * The radio of one artist (a station of Home): their songs lead and play at once, with a little of what is close to them between
     * them. [found] is what the engine already found for it.
     */
    fun startArtistRadio(artist: String, found: List<Track>, context: String?) {
        val key = com.ikko.aura.reco.ArtistNames.primaryKey(artist)
        viewModelScope.launch(Dispatchers.IO) {
            val ownFound = found.filter { isOfArtist(it, key) }.distinctBy { it.id }
            // Their songs are looked for before the queue starts, when the engine found few: a queue started with what it had would be
            // other artists' after the first three, and the automix would fill it before the radio could add theirs.
            val extra = if (ownFound.size >= RADIO_OWN_ENOUGH) emptyList() else
                kotlinx.coroutines.withTimeoutOrNull(5_000L) { runCatching { artistOwnSongs(artist) }.getOrDefault(emptyList()) }.orEmpty()
            val own = (ownFound + extra).distinctBy { it.id }.shuffled()
            val others = ofSeedStyle(artist, found.filterNot { isOfArtist(it, key) }.distinctBy { it.id })
            val queue = com.ikko.aura.reco.RadioMix.mix(own, others).take(RADIO_SIZE)
            if (queue.isEmpty()) return@launch
            val shown = queue.mapTo(HashSet()) { it.id }
            withContext(Dispatchers.Main) { playQueue(queue, 0, context = context) }
            // A little of what is close to them, from the source, behind it.
            val close = ofSeedStyle(
                artist,
                runCatching { radioCandidates(queue.first()) }.getOrDefault(emptyList()).filter { it.id !in shown && !isOfArtist(it, key) }.distinctBy { it.id },
            ).take(RADIO_SIZE / 2)
            if (close.isEmpty()) return@launch
            withContext(Dispatchers.Main) {
                // Not if something else was started meanwhile.
                if (_uiState.value.currentTrack?.id in shown) addToQueue(close)
            }
        }
    }

    private suspend fun radioCandidates(t: Track): List<Track> {
        fun clean(list: List<Track>): List<Track> = list.filter { track ->
            !com.ikko.aura.reco.Eligibility.isJunkArtist(track.artist) &&
                !com.ikko.aura.reco.authority.CompilationTitles.matches(track.title)
        }
        if (t.id.startsWith("jiosaavn:")) {
            return clean(jioSaavnClient.get().recommendationsOrThrow(t.id.substringAfter(':')).map(com.ikko.aura.source.jiosaavn.JioSaavnTracks::trackOf))
        }
        if (ytmClient.get().isEnabled()) {
            val videoId = if (t.id.startsWith("ytm:")) t.id.substringAfter(':')
            else ytmClient.get().search("${t.title} ${t.artist}").songs.firstOrNull()?.videoId
            if (videoId != null) {
                val related = clean(ytmClient.get().related(videoId).map(com.ikko.aura.source.ytm.YtmLibrary::trackOf))
                if (related.isNotEmpty()) return related
            }
        }
        val library = musicRepository.tracks.first()
        return library.filter { it.artist == t.artist }.shuffled() + library.shuffled().take(RADIO_SIZE)
    }

    /** Every song the listener liked (the long-press menu's "J'aime"). */
    val likedTrackIds: StateFlow<Set<String>> = flow { emitAll(recommendations.get().likedTrackIds) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Likes any song, or takes its like back. */
    /** The albums liked as a whole, by every key each answers to (see [com.ikko.aura.reco.AlbumKeys]). */
    val likedAlbumKeys: StateFlow<Set<String>> = flow { emitAll(recommendations.get().likedAlbumKeys) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Likes an album as a whole, or takes the like back: it counts for the album even when none of its songs is known. */
    fun toggleLikeAlbum(ref: String?, title: String, artist: String, tracks: List<Track>) {
        viewModelScope.launch {
            if (com.ikko.aura.reco.AlbumKeys.of(ref, title, artist).any { it in likedAlbumKeys.value }) recommendations.get().unlikeAlbum(ref, title, artist, tracks)
            else recommendations.get().likeAlbum(ref, title, artist, tracks, listeningContext)
        }
    }

    fun toggleLikeOf(track: Track) {
        viewModelScope.launch {
            if (track.id in likedTrackIds.value) recommendations.get().unlike(track) else recommendations.get().like(track, listeningContext)
        }
    }

    /** "Je n'aime pas": the song is not proposed again. */
    fun dislike(track: Track) {
        viewModelScope.launch { recommendations.get().dislike(track, listeningContext) }
    }

    /** "Je n'aime pas" on an album of a source: all its songs, and the album itself, are not proposed again. */
    fun dislikeAlbum(ref: String?, title: String, artist: String, tracks: List<Track>) {
        viewModelScope.launch {
            recommendations.get().dislikeAlbum(ref, title, artist, tracks, listeningContext)
            // What the listener refused weighs in the profile now: the playlists are made again without it, with something
            // else of their taste in its place.
            runCatching { recommendations.get().refreshNow() }
        }
    }

    /** "Je n'aime pas" in the player: the song goes at once, is never proposed again, and counts against it in the profile. */
    fun dislikeCurrent() {
        val track = _uiState.value.currentTrack ?: return
        dislike(track)
        skipGuard.pressedNext(nowMs())
        playerController.skipNext()
    }

    /** Likes the song playing, or takes the like back. The playlist it was started from counts as its context. */
    fun toggleLike() {
        val track = _uiState.value.currentTrack ?: return
        viewModelScope.launch {
            if (isLiked.value) recommendations.get().unlike(track) else recommendations.get().like(track, listeningContext)
        }
    }

    /** Isolated from [uiState] so only the composables that display the seek bar and lyrics subscribe. */
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    /** Isolated for the same reason: only [WavyProgressBar] and the lyrics clock need it. */
    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    /** Wakes the position ticker below at once, rather than at the end of its paused sleep. */
    private val tickerWake = Channel<Unit>(Channel.CONFLATED)

    /** The song a queue just asked for, until the player names it: what it names before is the old song (see [PendingQueueGuard]). */
    private val queueGuard = PendingQueueGuard()
    private val skipGuard = SkipRegressionGuard()
    /** Short optimistic window after a user Play/Pause tap so the morph starts on frame 0 without bouncing on stale IPC. */
    private var optimisticPlayingUntilMs = 0L
    private var optimisticPlayingValue = false
    private fun nowMs() = android.os.SystemClock.elapsedRealtime()

    /** What the screens show of "playing": not interrupted by the moment the player loads the next song (see [shownAsPlaying]). */
    private fun syncShownPlaying(player: Player, isPlaying: Boolean) {
        val shown = shownAsPlaying(isPlaying, player.playWhenReady, player.playbackState) || queueGuard.isExpecting(nowMs())
        val now = nowMs()
        if (now < optimisticPlayingUntilMs) {
            if (shown == optimisticPlayingValue) {
                optimisticPlayingUntilMs = 0L
            } else {
                return
            }
        }
        _uiState.update { if (it.isPlaying == shown) it else it.copy(isPlaying = shown) }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            boundPlayer?.let { syncShownPlaying(it, isPlaying) } ?: _uiState.update { it.copy(isPlaying = isPlaying) }
            tickerWake.trySend(Unit)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _uiState.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
            // Leaving the loading of a song for the end or for nothing (an error): no "is playing" change follows, and the screens
            // that were kept on "playing" for the loading must now say it is not.
            boundPlayer?.let { syncShownPlaying(it, it.isPlaying) }
            tickerWake.trySend(Unit)
        }

        // Told just before the item changes: where the song being left actually stopped. With the ticker slowed down in
        // the background, this keeps what the listening history records of it exact.
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            val leaving = oldPosition.mediaItem?.mediaId ?: return
            if (leaving != newPosition.mediaItem?.mediaId && leaving == _uiState.value.currentTrack?.id) {
                _positionMs.value = oldPosition.positionMs.coerceAtLeast(0L)
            }
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            tickerWake.trySend(Unit)
            val player = boundPlayer ?: return
            val index = player.currentMediaItemIndex
            val mediaId = mediaItem?.mediaId ?: player.currentMediaItem?.mediaId
            if (queueGuard.isStale(mediaId, nowMs())) return
            if (skipGuard.isStale(index, _uiState.value.queueIndex, _uiState.value.queue.lastIndex, nowMs())) return
            val track = _uiState.value.queue.getOrNull(index)?.takeIf { mediaId == null || it.id == mediaId }
                ?: _uiState.value.queue.firstOrNull { it.id == mediaId }
            if (track == null || track.id == _uiState.value.currentTrack?.id) return
            _uiState.update {
                it.copy(
                    currentTrack = track,
                    queueIndex = index.coerceIn(0, (it.queue.size - 1).coerceAtLeast(0)),
                ).withTrackPalette(track)
            }
            refillIfNeeded()
            _positionMs.value = 0L
            _durationMs.value = player.duration.takeIf { it > 0L && it != androidx.media3.common.C.TIME_UNSET }
                ?: track.durationMs.coerceAtLeast(0L)
            extractPalette(track, recordPlayed = true)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            // Intentionally no-op: ExoPlayer's internal shuffle mode is kept disabled.
            // Queue-based shuffle state is managed directly via PlayerViewModel.
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _uiState.update { it.copy(repeatMode = repeatMode.toRepeatMode()) }
        }
    }

    init {
        // A download queue the process was killed in the middle of picks up again.
        // Not needed for the first screen: waits for cold-start UI to settle.
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            delay(com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
            runCatching { ytmDownloads.get().resume() }
        }
        viewModelScope.launch {
            // No connection after the retries (see PlayerController): nothing to observe, and not a crash.
            val player = try {
                playerController.awaitPlayer()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            boundPlayer = player
            // Listening and ticking start now. Rebuilding the queue may wait for the device's first scan (when it holds
            // local files), and the screens must not wait with it.
            player.addListener(playerListener)
            // A screen coming back into view wants the position now, not at the end of the background sleep.
            launch {
                _positionMs.subscriptionCount.collect { if (it > 0) tickerWake.trySend(Unit) }
            }
            launch {
                adoptExistingQueue(player)
                restoreSavedQueue(player)
            }
            // One continuous ticker for the ViewModel's lifetime rather than one restarted from
            // onIsPlayingChanged: isPlaying only flips on genuine play/pause, not on every track
            // change (seekToNextMediaItem keeps it true throughout), so an event-triggered ticker
            // only ever starts once per app session — any race that drops that single start (e.g.
            // a transient buffering blip right at the first play() call) leaves position frozen
            // for the rest of the session with no further event to recover it.
            //
            // Paused, or with no screen showing the position (app in the background), it does not wake twice a second: it
            // sleeps until the player says something changed, or a screen starts watching again. See [PositionTickPolicy].
            PositionTickPolicy.run(
                isPlaying = { player.isPlaying },
                watched = { _positionMs.subscriptionCount.value > 0 },
                wake = tickerWake,
            ) {
                val expectedId = _uiState.value.currentTrack?.id
                val playerMediaId = player.currentMediaItem?.mediaId
                if (expectedId == null || playerMediaId == expectedId) {
                    _positionMs.value = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration
                    if (dur > 0L && dur != androidx.media3.common.C.TIME_UNSET) {
                        _durationMs.value = dur
                    }
                }
                reconcileCurrentItem(player)
            }
        }
        viewModelScope.launch {
            settingsStore.automixEnabled.collect { enabled ->
                _uiState.update { it.copy(automixEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            var wasOn: Boolean? = null
            settingsStore.autoplaySimilarEnabled.collect { enabled ->
                _uiState.update { it.copy(autoplaySimilar = enabled) }
                // Turned on mid-queue: reset cooldown and immediately populate similar tracks if none are queued yet.
                if (enabled) {
                    refillFoundNothingAtMs = Long.MIN_VALUE
                    val cur = _uiState.value
                    val hasUpcomingAutoplay = (cur.queueIndex + 1 until cur.queue.size).any { cur.queueKeys.keyAt(it) in cur.autoplayKeys }
                    refillIfNeeded(force = !hasUpcomingAutoplay)
                }
                // Turned off: what it had added and has not played yet goes (the song playing goes on). Not at start-up, where the setting is only read.
                if (wasOn == true && !enabled) removeUpcomingRecommendations()
                wasOn = enabled
            }
        }
        viewModelScope.launch {
            settingsStore.shuffleEnabled.collect { enabled ->
                _uiState.update { it.copy(shuffleEnabled = enabled) }
            }
        }
        // The heart shows whether the track playing is in Favoris — for each track, and kept on disk. It used to be
        // a flag in memory only, the same for every track and gone when the app closed.
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                _uiState.map { it.currentTrack?.id }.distinctUntilChanged(),
                playlistRepository.favoriteTrackIds,
            ) { id, favorites -> id != null && id in favorites }
                .collect { favorite -> _uiState.update { it.copy(isFavorite = favorite) } }
        }
        viewModelScope.launch {
            audioOutputMonitor.state.collect { output ->
                _uiState.update { it.copy(audioOutput = output) }
            }
        }
    }

    private fun reconcileCurrentItem(player: Player) {
        val mediaId = player.currentMediaItem?.mediaId ?: return
        if (queueGuard.isStale(mediaId, nowMs())) return
        val index = player.currentMediaItemIndex
        val track = _uiState.value.queue.getOrNull(index)?.takeIf { it.id == mediaId } ?: return
        val state = _uiState.value
        if (skipGuard.isStale(index, state.queueIndex, state.queue.lastIndex, nowMs())) return
        if (track.id == state.currentTrack?.id && index == state.queueIndex) return
        _uiState.update {
            it.copy(
                currentTrack = track,
                queueIndex = index,
            ).withTrackPalette(track)
        }
        _positionMs.value = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration
        _durationMs.value = if (dur > 0L && dur != androidx.media3.common.C.TIME_UNSET) dur else track.durationMs.coerceAtLeast(0L)
        extractPalette(track, recordPlayed = true)
    }

    /**
     * Rebuilds this view model's picture of the queue from whatever the player is already doing.
     *
     * The service outlives the UI: close Aura while a track is playing and the foreground service
     * keeps going, but the activity — and this view model with it — is built again from nothing on
     * the way back. [queue] was in memory only, so it came back empty, [currentTrack] stayed null,
     * and the pill never appeared over music that was audibly still playing. Nothing short of
     * starting a new queue brought it back.
     *
     * The player's media items carry ids, not tracks, so they are resolved against the library.
     * That waits for the first scan to land — hence [MusicRepository.tracks]'s first non-empty
     * emission rather than a snapshot, which on a cold start is empty for a second or two.
     */
    private suspend fun adoptExistingQueue(player: Player) {
        if (player.mediaItemCount == 0) return
        val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        // Which of them the automatic playback added (the player's items carry it): kept, so the queue's list can set them apart.
        val addedByAutoplay = (0 until player.mediaItemCount).map {
            player.getMediaItemAt(it).mediaMetadata.extras?.getString(com.ikko.aura.player.ListenExtras.ORIGIN) == com.ikko.aura.reco.PlayOrigin.AUTOPLAY.name
        }
        val byId = resolveQueueEntries(
            ids = ids,
            idOf = Track::id,
            streamed = { ytmLibrary.get().known() },
            local = { musicRepository.awaitScannedTracks() },
        )
        // This view model's queue mirrors the player's position for position, so an item the library does not know
        // (a file deleted since the queue was written) is taken out of the player as well, not just left out here:
        // dropped on this side only, every index after it would point at the wrong track.
        ids.indices.reversed().filter { ids[it] !in byId }.forEach { player.removeMediaItem(it) }
        val queue = ids.mapNotNull { byId[it] }
        if (queue.isEmpty()) return
        val index = player.currentMediaItemIndex.coerceIn(0, queue.lastIndex)
        val keys = entryKeys.fresh(queue.size)
        originalQueue = queue
        originalQueueKeys = keys
        // The entries that stayed, in order, are the ones `queue` holds: their flags, the same way.
        val keptFlags = ids.indices.filter { ids[it] in byId }.map { addedByAutoplay[it] }
        val track = queue[index]
        _uiState.update {
            it.copy(
                queue = queue,
                queueKeys = keys,
                autoplayKeys = keys.filterIndexed { i, _ -> keptFlags.getOrNull(i) == true }.toSet(),
                queueIndex = index,
                currentTrack = track,
                isPlaying = player.isPlaying,
            ).withTrackPalette(track)
        }
        _positionMs.value = player.currentPosition.coerceAtLeast(0L)
        _durationMs.value = player.duration.coerceAtLeast(0L)
        queue[index].let(::extractPalette)
        refillIfNeeded()
    }

    /**
     * Brings back the queue that was playing when the process was killed — loaded and paused where it was left, as the
     * pill and the lock-screen notification show it — when the player has nothing of its own to adopt.
     *
     * Resolved against the library first, then handed to the player and kept here as the very same list: what the
     * library no longer has is left out of both, so the two stay in step. Waits for the first scan like
     * [adoptExistingQueue].
     */
    private suspend fun restoreSavedQueue(player: Player) {
        if (player.mediaItemCount > 0) return
        val saved = queueSnapshotStore.read() ?: return
        val byId = resolveQueueEntries(
            ids = saved.items.map { it.id },
            idOf = Track::id,
            streamed = { ytmLibrary.get().known() },
            local = { musicRepository.awaitScannedTracks() },
        )
        val snapshot = saved.surviving { it in byId } ?: return
        // Something may have started playing while the library was loading (a media button, say): that is the queue
        // then, and not this one — adopted here, since the first look found the player empty.
        if (player.mediaItemCount > 0) {
            adoptExistingQueue(player)
            return
        }
        val queue = snapshot.items.mapNotNull { byId[it.id] }
        if (queue.size != snapshot.items.size) return
        val track = queue[snapshot.index]
        val keys = entryKeys.fresh(queue.size)
        originalQueue = queue
        originalQueueKeys = keys
        _uiState.update {
            it.copy(
                queue = queue,
                queueKeys = keys,
                autoplayKeys = keys.filterIndexed { i, _ -> snapshot.items[i].autoplay }.toSet(),
                queueIndex = snapshot.index,
                currentTrack = track,
                isPlaying = false,
                shuffleEnabled = snapshot.shuffle,
                repeatMode = snapshot.repeat.toRepeatMode(),
            ).withTrackPalette(track)
        }
        _positionMs.value = snapshot.positionMs
        _durationMs.value = track.durationMs
        playerController.restoreQueue(queue, snapshot.index, snapshot.positionMs, snapshot.shuffle, snapshot.repeat, autoplay = { snapshot.items[it].autoplay })
        extractPalette(track)
        refillIfNeeded()
    }

    /** Streamed songs of a queue are remembered as they enter it, so a playlist, a heart or a restored queue can name them. */
    private fun rememberStreamed(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) {
            if (tracks.none(YtmLibrary::isStreamed)) return@launch
            runCatching { ytmLibrary.get().remember(tracks) }
        }
    }

    /** The streamed songs kept in the library. */
    val keptStreamedIds: StateFlow<Set<String>> = flow { emitAll(ytmLibrary.get().observeKeptIds()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Remembered first when a streamed song is about to be named by something else (the add-to-playlist dialog). */
    suspend fun rememberForUse(tracks: List<Track>) = withContext(Dispatchers.IO) { runCatching { ytmLibrary.get().remember(tracks) } }

    fun keepStreamed(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmLibrary.get().keep(tracks) } }
    }

    /** Taking a streamed song out of the library takes its downloaded file with it. */
    fun unkeepStreamed(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { ytmDownloads.get().remove(tracks.map { it.id }) }
            runCatching { ytmLibrary.get().unkeep(tracks.map { it.id }) }
        }
    }

    /** Every streamed song's download state, for the pages that show it. */
    val downloadStates: StateFlow<Map<String, com.ikko.aura.source.ytm.DownloadEntry>> =
        flow { emitAll(ytmDownloads.get().entries) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun downloadStreamed(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmDownloads.get().enqueue(tracks) } }
    }

    /**
     * Deleting a downloaded song deletes it: its file goes and so does its place in the library. A song that only
     * lost its file stayed in the titles (as a stream) while its album, which lists downloads, disappeared.
     */
    fun removeDownloads(tracks: List<Track>) = unkeepStreamed(tracks)

    /** Only the downloaded files go: the songs stay in the library, as streams, and can be downloaded again. */
    fun removeDownloadFiles(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmDownloads.get().remove(tracks.map { it.id }) } }
    }

    fun playQueue(
        tracks: List<Track>,
        startIndex: Int,
        shuffle: Boolean = false,
        context: String? = null,
        alreadyShuffled: Boolean = false,
    ) {
        if (tracks.isEmpty()) return
        skipGuard.pressedOther()
        listeningContext = context

        val safeStartIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val startTrack = tracks[safeStartIndex]
        queueGuard.expect(startTrack.id, nowMs())
        _positionMs.value = 0L
        _durationMs.value = startTrack.durationMs.coerceAtLeast(0L)

        // Fast path: tapping another track in the exact same queue (e.g. Morceaux) skips
        // reallocating 7,000+ entryKeys and scanning for streamed tracks on every spammed tap.
        if (!shuffle && !alreadyShuffled && !_uiState.value.shuffleEnabled &&
            originalQueue === tracks && _uiState.value.queue === tracks
        ) {
            _uiState.update {
                it.copy(
                    currentTrack = startTrack,
                    isPlaying = true,
                    queueIndex = safeStartIndex,
                ).withTrackPalette(startTrack)
            }
            extractPalette(startTrack, recordPlayed = true)
            if (playerController.hasQueueSize(tracks.size)) {
                playerController.seekToQueueIndex(safeStartIndex)
            } else {
                playerController.playQueue(tracks, safeStartIndex, context = context)
            }
            refillFoundNothingAtMs = Long.MIN_VALUE
            refillIfNeeded()
            return
        }

        rememberStreamed(tracks)
        queueEpoch++
        refillJob?.cancel()
        refillJob = null
        refilling = false
        pendingRefillAfterFlight = false
        refillFoundNothingAtMs = Long.MIN_VALUE
        originalQueue = tracks
        val keys = entryKeys.fresh(tracks.size)
        originalQueueKeys = keys

        if (shuffle) {
            val newQueue: List<Track>
            val newKeys: List<Long>
            val newIndex: Int
            if (alreadyShuffled) {
                newQueue = tracks
                newKeys = keys
                newIndex = safeStartIndex
            } else {
                val startKey = keys[safeStartIndex]
                val remainderIndices = tracks.indices.filter { it != safeStartIndex }.shuffled()
                newQueue = listOf(startTrack) + remainderIndices.map { tracks[it] }
                newKeys = listOf(startKey) + remainderIndices.map { keys[it] }
                newIndex = 0
            }
            _uiState.update {
                it.copy(
                    currentTrack = startTrack,
                    isPlaying = true,
                    queue = newQueue,
                    queueKeys = newKeys,
                    autoplayKeys = emptySet(),
                    autoplayLoading = false,
                    queueIndex = newIndex,
                    shuffleEnabled = true,
                ).withTrackPalette(startTrack)
            }
            extractPalette(startTrack, recordPlayed = true)
            viewModelScope.launch { settingsStore.setShuffleEnabled(true) }
            playerController.playQueue(newQueue, newIndex, context = context)
            refillIfNeeded()
        } else {
            _uiState.update {
                it.copy(
                    currentTrack = startTrack,
                    isPlaying = true,
                    queue = tracks,
                    queueKeys = keys,
                    autoplayKeys = emptySet(),
                    autoplayLoading = false,
                    queueIndex = safeStartIndex,
                    shuffleEnabled = false,
                ).withTrackPalette(startTrack)
            }
            extractPalette(startTrack, recordPlayed = true)
            viewModelScope.launch { settingsStore.setShuffleEnabled(false) }
            playerController.playQueue(tracks, safeStartIndex, context = context)
            refillIfNeeded()
        }
    }

    fun playShuffled(tracks: List<Track>, startIndex: Int? = null, context: String? = null) {
        if (tracks.isEmpty()) return
        val start = startIndex?.takeIf { it in tracks.indices } ?: tracks.indices.random()
        playQueue(tracks, start, shuffle = true, context = context)
    }

    private fun applyOptimisticTrackSwitch(targetIndex: Int): Track? {
        val state = _uiState.value
        val track = state.queue.getOrNull(targetIndex) ?: return null
        queueGuard.expect(track.id, nowMs())
        _uiState.update {
            it.copy(
                currentTrack = track,
                queueIndex = targetIndex.coerceIn(0, (it.queue.size - 1).coerceAtLeast(0)),
            ).withTrackPalette(track)
        }
        _positionMs.value = 0L
        _durationMs.value = track.durationMs.coerceAtLeast(0L)
        refillIfNeeded()
        extractPalette(track, recordPlayed = true)
        return track
    }

    fun togglePlayPause() {
        queueGuard.clear()
        val targetPlaying = !_uiState.value.isPlaying
        optimisticPlayingValue = targetPlaying
        optimisticPlayingUntilMs = nowMs() + 450L
        _uiState.update { it.copy(isPlaying = targetPlaying) }
        playerController.togglePlayPause()
    }
    fun skipNext() {
        val state = _uiState.value
        val nextIndex = when {
            state.queueIndex + 1 < state.queue.size -> state.queueIndex + 1
            state.repeatMode == RepeatMode.ALL && state.queue.isNotEmpty() -> 0
            else -> -1
        }
        skipGuard.pressedNext(nowMs())
        if (nextIndex >= 0 && applyOptimisticTrackSwitch(nextIndex) != null && playerController.hasQueueSize(state.queue.size)) {
            playerController.seekToQueueIndex(nextIndex)
        } else {
            playerController.skipNext()
        }
    }

    fun skipPrevious() {
        // A press that only starts the song again (past the first seconds) goes nowhere: nothing to guard.
        if (playerController.previousRestartsSong()) {
            skipGuard.pressedOther()
            _positionMs.value = 0L
            playerController.skipPrevious()
            return
        }
        val state = _uiState.value
        val prevIndex = when {
            state.queueIndex > 0 -> state.queueIndex - 1
            state.repeatMode == RepeatMode.ALL && state.queue.isNotEmpty() -> state.queue.lastIndex
            else -> -1
        }
        skipGuard.pressedPrevious(nowMs())
        if (prevIndex >= 0 && applyOptimisticTrackSwitch(prevIndex) != null && playerController.hasQueueSize(state.queue.size)) {
            playerController.seekToQueueIndex(prevIndex)
        } else {
            playerController.skipPrevious()
        }
    }
    fun seekTo(positionMs: Long) {
        // Against the player's own length for the track now loaded, not the one last copied into the UI state.
        val length = boundPlayer?.duration?.takeIf { it > 0L && it != androidx.media3.common.C.TIME_UNSET }
        val target = if (length != null) positionMs.coerceIn(0L, length - 1L) else positionMs.coerceAtLeast(0L)
        playerController.seekTo(target)
        _positionMs.value = target
        if (length != null) _durationMs.value = length
    }

    /**
     * Automix, from the player rather than only from Réglages. It changes how the *next* track
     * arrives, which is a decision you make while listening, not while configuring.
     */
    /** The queue goes on with similar music when few songs are left (the radio button of the queue), or stops where it ends. */
    fun toggleAutoplaySimilar() {
        viewModelScope.launch { settingsStore.setAutoplaySimilarEnabled(!_uiState.value.autoplaySimilar) }
    }

    fun toggleAutomix() {
        viewModelScope.launch { settingsStore.setAutomixEnabled(!_uiState.value.automixEnabled) }
    }

    fun toggleShuffle() {
        val state = _uiState.value
        val currentQueue = state.queue
        if (currentQueue.isEmpty()) return
        val currentIndex = state.queueIndex
        val upcomingStart = currentIndex + 1
        val willEnable = !state.shuffleEnabled

        if (willEnable) {
            if (originalQueue.isEmpty() || originalQueue.size != currentQueue.size) {
                originalQueue = currentQueue
                originalQueueKeys = state.queueKeys
            }
            if (upcomingStart < currentQueue.size) {
                val pastAndCurrent = currentQueue.take(upcomingStart)
                val pastAndCurrentKeys = state.queueKeys.take(upcomingStart)

                val upcoming = currentQueue.drop(upcomingStart)
                val upcomingKeys = state.queueKeys.drop(upcomingStart)
                val shuffledIndices = upcoming.indices.shuffled()

                val newUpcoming = shuffledIndices.map { upcoming[it] }
                val newUpcomingKeys = shuffledIndices.map { upcomingKeys[it] }

                val newQueue = pastAndCurrent + newUpcoming
                val newKeys = pastAndCurrentKeys + newUpcomingKeys

                _uiState.update {
                    it.copy(
                        queue = newQueue,
                        queueKeys = newKeys,
                        shuffleEnabled = true,
                    )
                }
                viewModelScope.launch { settingsStore.setShuffleEnabled(true) }
                playerController.replaceUpcoming(upcomingStart, newUpcoming)
            } else {
                _uiState.update { it.copy(shuffleEnabled = true) }
                viewModelScope.launch { settingsStore.setShuffleEnabled(true) }
            }
        } else {
            // Turning shuffle OFF: restore upcoming tracks to their original order
            if (upcomingStart < currentQueue.size && originalQueue.isNotEmpty()) {
                val pastAndCurrent = currentQueue.take(upcomingStart)
                val pastAndCurrentKeys = state.queueKeys.take(upcomingStart)

                val upcoming = currentQueue.drop(upcomingStart)
                val upcomingKeys = state.queueKeys.drop(upcomingStart)
                val origKeyOrder = originalQueueKeys.withIndex().associate { it.value to it.index }

                val restoredPairs = upcoming.zip(upcomingKeys).sortedBy { (_, key) ->
                    origKeyOrder[key] ?: Int.MAX_VALUE
                }

                val restoredUpcoming = restoredPairs.map { it.first }
                val newQueue = pastAndCurrent + restoredUpcoming
                val newKeys = pastAndCurrentKeys + restoredPairs.map { it.second }

                _uiState.update {
                    it.copy(
                        queue = newQueue,
                        queueKeys = newKeys,
                        shuffleEnabled = false,
                    )
                }
                viewModelScope.launch { settingsStore.setShuffleEnabled(false) }
                playerController.replaceUpcoming(upcomingStart, restoredUpcoming)
            } else {
                _uiState.update { it.copy(shuffleEnabled = false) }
                viewModelScope.launch { settingsStore.setShuffleEnabled(false) }
            }
        }
    }

    fun jumpToQueueIndex(index: Int) {
        skipGuard.pressedOther()
        if (index in _uiState.value.queue.indices) {
            applyOptimisticTrackSwitch(index)
        }
        playerController.seekToQueueIndex(index)
    }

    fun playNext(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        rememberStreamed(tracks)
        playerController.playNext(tracks, listeningContext)
        _uiState.update { state ->
            if (state.queue.isEmpty()) {
                val keys = entryKeys.fresh(tracks.size)
                originalQueue = tracks
                originalQueueKeys = keys
                state.copy(queue = tracks, queueKeys = keys, queueIndex = 0)
            } else {
                val at = (state.queueIndex + 1).coerceIn(0, state.queue.size)
                val newKeys = entryKeys.inserted(state.queueKeys, at, tracks.size)
                val newQueue = state.queue.toMutableList().apply { addAll(at, tracks) }
                if (originalQueue.isNotEmpty()) {
                    originalQueue = originalQueue.toMutableList().apply { addAll(at.coerceIn(0, size), tracks) }
                    originalQueueKeys = entryKeys.inserted(originalQueueKeys, at.coerceIn(0, originalQueueKeys.size), tracks.size)
                }
                state.copy(
                    queue = newQueue,
                    queueKeys = newKeys,
                )
            }
        }
    }

    fun addToQueue(tracks: List<Track>, origin: com.ikko.aura.reco.PlayOrigin = com.ikko.aura.reco.PlayOrigin.QUEUE) {
        if (tracks.isEmpty()) return
        rememberStreamed(tracks)
        playerController.addToQueue(tracks, origin, listeningContext)
        _uiState.update { state ->
            if (state.queue.isEmpty()) {
                val keys = entryKeys.fresh(tracks.size)
                originalQueue = tracks
                originalQueueKeys = keys
                state.copy(
                    queue = tracks, queueKeys = keys, queueIndex = 0,
                    autoplayKeys = if (origin == com.ikko.aura.reco.PlayOrigin.AUTOPLAY) keys.toSet() else emptySet(),
                )
            } else {
                val newKeys = entryKeys.appended(state.queueKeys, tracks.size)
                val newQueue = state.queue + tracks
                if (originalQueue.isNotEmpty()) {
                    originalQueue = originalQueue + tracks
                    originalQueueKeys = entryKeys.appended(originalQueueKeys, tracks.size)
                }
                state.copy(
                    queue = newQueue, queueKeys = newKeys,
                    autoplayKeys = if (origin == com.ikko.aura.reco.PlayOrigin.AUTOPLAY) state.autoplayKeys + newKeys.takeLast(tracks.size) else state.autoplayKeys,
                )
            }
        }
    }

    /**
     * Moves a queued track. The local list is reordered alongside the player's so the screen
     * that asked for the move does not wait a tick to show it, and [queueIndex] follows the
     * *playing* track rather than staying on a slot whose occupant has changed.
     */
    fun moveInQueue(from: Int, to: Int) {
        if (from == to) return
        playerController.moveInQueue(from, to)
        _uiState.update { state ->
            val queue = state.queue.toMutableList()
            if (from !in queue.indices) return@update state
            val target = to.coerceIn(0, queue.lastIndex)
            queue.add(target, queue.removeAt(from))
            val playing = when {
                state.queueIndex == from -> target
                from < state.queueIndex && target >= state.queueIndex -> state.queueIndex - 1
                from > state.queueIndex && target <= state.queueIndex -> state.queueIndex + 1
                else -> state.queueIndex
            }
            state.copy(queue = queue, queueKeys = entryKeys.moved(state.queueKeys, from, to), queueIndex = playing)
        }
    }

    /**
     * What to do once the system has confirmed a deletion: take the tracks out of the library and
     * out of the queue, then reconcile with MediaStore.
     *
     * Both halves matter. Left in the queue, a deleted file is a row that plays silence and a
     * track change that fails; left in the library, it is a row that does nothing when tapped.
     */
    fun onTracksDeleted(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val ids = tracks.mapTo(mutableSetOf()) { it.id }
        musicRepository.forget(ids)
        _uiState.value.queue
            .withIndex()
            .filter { it.value.id in ids }
            .sortedByDescending { it.index }
            .forEach { removeFromQueue(it.index) }
        viewModelScope.launch { musicRepository.refresh(forceRescan = true) }
    }

    /** Removes all upcoming tracks after the currently playing one while keeping playback history intact. */
    fun clearUpcoming() {
        val state = _uiState.value
        val cur = state.queueIndex
        if (cur < 0 || cur >= state.queue.lastIndex) return
        refillFoundNothingAtMs = Long.MIN_VALUE
        for (i in state.queue.lastIndex downTo cur + 1) {
            removeFromQueue(i, triggerRefill = false)
        }
        refillIfNeeded()
    }

    /** Removes all already-played tracks before the currently playing one while keeping upcoming tracks intact. */
    fun clearHistory() {
        val state = _uiState.value
        val cur = state.queueIndex
        if (cur <= 0) return
        for (i in cur - 1 downTo 0) {
            removeFromQueue(i, triggerRefill = false)
        }
    }

    /** Shuffles only the upcoming tracks after the currently playing song. */
    fun shuffleUpcoming() {
        val state = _uiState.value
        val cur = state.queueIndex
        val start = cur + 1
        if (cur < 0 || state.queue.size - start <= 1) return
        val upcomingPairs = (start until state.queue.size).map { state.queue[it] to state.queueKeys.keyAt(it) }.shuffled()
        val newUpcomingTracks = upcomingPairs.map { it.first }
        val newUpcomingKeys = upcomingPairs.map { it.second }
        playerController.replaceUpcoming(start, newUpcomingTracks)
        _uiState.update { s ->
            val keptTracks = s.queue.take(start)
            val keptKeys = s.queueKeys.take(start)
            s.copy(
                queue = keptTracks + newUpcomingTracks,
                queueKeys = keptKeys + newUpcomingKeys,
            )
        }
    }

    /** Removes duplicate tracks (same id or canonical title+artist) from the upcoming queue. */
    fun removeDuplicatesInUpcoming(): Int {
        val state = _uiState.value
        val cur = state.queueIndex
        if (cur < 0 || cur >= state.queue.lastIndex) return 0
        val seenIds = HashSet<String>()
        val seenCanon = HashSet<String>()
        state.queue.getOrNull(cur)?.let { c ->
            seenIds += c.id
            seenCanon += com.ikko.aura.reco.TrackIdentity.key(c.title, c.artist)
        }
        val toRemove = ArrayList<Int>()
        for (i in cur + 1 until state.queue.size) {
            val t = state.queue[i]
            val canon = com.ikko.aura.reco.TrackIdentity.key(t.title, t.artist)
            if (!seenIds.add(t.id) || !seenCanon.add(canon)) {
                toRemove += i
            }
        }
        for (i in toRemove.asReversed()) {
            removeFromQueue(i, triggerRefill = false)
        }
        if (toRemove.isNotEmpty()) refillIfNeeded()
        return toRemove.size
    }

    /** Replaces upcoming Autoplay recommendations with a fresh batch of similar tracks. */
    fun refreshAutoplaySimilar() {
        if (!_uiState.value.autoplaySimilar) return
        refillFoundNothingAtMs = Long.MIN_VALUE
        removeUpcomingRecommendations()
        refillIfNeeded(force = true)
    }

    /** Saves the current track and all upcoming tracks as a new user playlist. */
    fun saveQueueAsPlaylist(name: String, onSaved: (Long?) -> Unit = {}) {
        val state = _uiState.value
        val cur = state.queueIndex.coerceAtLeast(0)
        val tracks = if (cur in state.queue.indices) state.queue.subList(cur, state.queue.size).toList() else state.queue
        if (tracks.isEmpty()) {
            onSaved(null)
            return
        }
        viewModelScope.launch {
            val id = runCatching {
                val created = playlistRepository.createPlaylist(name.trim().ifBlank { "File d'attente" })
                tracks.forEach { playlistRepository.addTrack(created, it.id) }
                created
            }.getOrNull()
            onSaved(id)
        }
    }

    /**
     * The songs the automatic playback of similar music added and that have not played yet, out of the queue: the option is off, and they are not wanted.
     * From the last to the first, so that every index still holds when it is used.
     */
    private fun removeUpcomingRecommendations() {
        val state = _uiState.value
        (state.queueIndex + 1 until state.queue.size)
            .filter { state.queueKeys.keyAt(it) in state.autoplayKeys }
            .asReversed()
            .forEach { removeFromQueue(it, triggerRefill = false) }
    }

    fun removeFromQueue(index: Int, triggerRefill: Boolean = true) {
        skipGuard.pressedOther()
        playerController.removeFromQueue(index)
        _uiState.update { state ->
            val removedKey = state.queueKeys.getOrNull(index)
            if (removedKey != null && originalQueueKeys.isNotEmpty()) {
                val origIdx = originalQueueKeys.indexOf(removedKey)
                if (origIdx != -1) {
                    originalQueue = originalQueue.toMutableList().apply { removeAt(origIdx) }
                    originalQueueKeys = originalQueueKeys.toMutableList().apply { removeAt(origIdx) }
                }
            }
            val newQueue = state.queue.toMutableList().apply { if (index in indices) removeAt(index) }
            val newIndex = if (index < state.queueIndex) state.queueIndex - 1 else state.queueIndex
            val newAutoplay = if (removedKey != null) state.autoplayKeys - removedKey else state.autoplayKeys
            state.copy(
                queue = newQueue,
                queueKeys = entryKeys.removed(state.queueKeys, index),
                autoplayKeys = newAutoplay,
                queueIndex = newIndex,
            )
        }
        if (triggerRefill) {
            refillFoundNothingAtMs = Long.MIN_VALUE
            refillIfNeeded()
        }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        playerController.setRepeatMode(next.toPlayerRepeatMode())
    }

    /** Adds the track playing to Favoris, or takes it out. The heart answers at once; the playlist follows. */
    fun toggleFavorite() {
        val id = _uiState.value.currentTrack?.id ?: return
        _uiState.update { it.copy(isFavorite = !it.isFavorite) }
        viewModelScope.launch { playlistRepository.toggleFavorite(id) }
    }

    /** Routes playback to one of the outputs in [PlayerUiState.audioOutput], or back to the system's. */
    fun selectAudioOutput(deviceId: Int?) = audioOutputMonitor.select(deviceId)

    private fun extractPalette(track: Track, recordPlayed: Boolean = false) {
        val artworkUri = track.artworkUri ?: run {
            _uiState.update { it.copy(meshColors = AuraColors.DefaultMesh, albumTheme = AlbumTheme.Neutral) }
            if (recordPlayed) recentlyPlayedTracker.recordPlayed(track.albumForPlays(), track.id)
            return
        }
        // Cancels the previous one: swiping through the queue used to start a decode, a palette
        // pass and a JPEG encode for every track flicked past, all landing at once on the same
        // cores the UI and render threads need. The colours are now made at once (a track that changes has them in its own frame: from the
        // cache when the track was made ahead, else on the spot, off the main thread); what waits for the track to hold still is the rest,
        // the notification's cover, and the neighbours' palettes.
        paletteJob?.cancel()
        val ready = cachedPalette(track)
        val nowExtract = nowMs()
        val isSpamMiss = ready == null && (nowExtract - lastPaletteExtractMs) < 200L
        lastPaletteExtractMs = nowExtract
        paletteJob = viewModelScope.launch {
            var bitmap: Bitmap? = null
            if (ready == null) {
                // On rapid spam past the +12/-4 pre-cached window, wait 70ms before disk decode + Palette.generate()
                // so tracks flicked past in <70ms cancel cleanly without piling up background decodes/GC.
                // Single skips and all cached tracks still apply colors in 0ms.
                if (isSpamMiss) delay(70L)
                // Not yet in paletteCache: peek RAM cache first (0 ms) before disk/network load, then publish immediately.
                bitmap = AlbumArtCache.peek(track.albumId.toString(), PALETTE_SIZE_PX, derive = true)
                    ?: AlbumArtCache.load(
                        context = appContext,
                        uri = artworkUri,
                        targetSizePx = PALETTE_SIZE_PX,
                        cacheKey = track.albumId.toString(),
                    )
                val palette = bitmap?.let { readPalette(it, track.albumId.hashCode()) }?.also { made ->
                    synchronized(paletteCache) { paletteCache[paletteKey(track)] = made }
                }
                _uiState.update { state ->
                    if (state.currentTrack?.id != track.id) return@update state
                    state.copy(
                        meshColors = palette?.mesh ?: AuraColors.DefaultMesh,
                        primaryColor = palette?.primary ?: AuraColors.DefaultPrimary,
                        albumTheme = palette?.theme ?: AlbumTheme.Neutral,
                    )
                }
            }
            prefetchPalettes()
            // After the player's ground has finished changing: wait until the user has been idle for 2s
            // before recording plays (which triggers HomeWidgetsViewModel / HomeScreen recomposition)
            // and encoding the notification cover, so post-spam single skips never collide with them.
            delay(NOTIFICATION_COVER_DELAY_MS)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 2_000L) {
                delay(250)
            }
            if (recordPlayed) recentlyPlayedTracker.recordPlayed(track.albumForPlays(), track.id)
            // The notification's and lock screen's cover is not the palette's 192 px picture (which made it soft whatever the
            // source): it is read at its own size, and cut to a square — a video's 16:9 frame holds its art in the middle.
            val cover = AlbumArtCache.load(
                context = appContext,
                uri = artworkUri,
                targetSizePx = NOTIFICATION_COVER_PX,
                cacheKey = track.albumId.toString(),
                shrink = true,
                keep = false,
            ) ?: bitmap
            cover?.let {
                val squaredCover = withContext(Dispatchers.Default) { squared(it) }
                playerController.updateItemArtwork(track.id, squaredCover)
            }
            // While the song plays, its album page is found in the background: a tap on its title then opens at once.
            if (YtmLibrary.isStreamed(track) && track.remoteAlbumId == null) {
                delay(ALBUM_WARM_DELAY_MS)
                runCatching { albumResolver.get().warm(track) }
            }
        }
    }

    /**
     * Pre-computes palettes for surrounding tracks in the queue (5 ahead + 3 behind)
     * off the main thread once touch/animation settles so skips find cached palettes on frame 0
     * without triggering 70MB/s bitmap-decode GC storms mid-animation.
     */
    private fun prefetchPalettes() {
        // Cancel any stale prefetch still warming around an old queueIndex from before a spam burst
        // so the immediate neighbors (+1/-1..+12) of the *current* track are always pre-cached in RAM.
        palettePrefetchJob?.cancel()
        palettePrefetchJob = viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            delay(PALETTE_PREFETCH_DELAY_MS)
            val state = _uiState.value
            val startIdx = state.queueIndex
            val offsets = listOf(1, -1, 2, -2, 3, -3, 4, 5, 6, 7, 8, -4, 9, 10, 11, 12)
            val around = offsets.mapNotNull { state.queue.getOrNull(startIdx + it) }
            around.forEach { next ->
                // Never decode neighbor bitmaps while the user is actively tapping/swiping or animating.
                while (true) {
                    val touchAge = android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt
                    if (touchAge >= 600L) break
                    delay((600L - touchAge).coerceAtLeast(60L))
                }
                val uri = next.artworkUri ?: return@forEach
                if (cachedPalette(next) != null) return@forEach
                val bitmap = AlbumArtCache.peek(next.albumId.toString(), PALETTE_SIZE_PX, derive = true)
                    ?: AlbumArtCache.load(
                        context = appContext,
                        uri = uri,
                        targetSizePx = PALETTE_SIZE_PX,
                        cacheKey = next.albumId.toString(),
                    ) ?: return@forEach
                val made = readPalette(bitmap, next.albumId.hashCode())
                synchronized(paletteCache) { paletteCache[paletteKey(next)] = made }
                // If the user just skipped onto this track while we were warming it, publish immediately.
                if (_uiState.value.currentTrack?.id == next.id) {
                    _uiState.update { cur ->
                        if (cur.currentTrack?.id != next.id) cur
                        else cur.copy(
                            meshColors = made.mesh,
                            primaryColor = made.primary,
                            albumTheme = made.theme,
                        )
                    }
                }
                delay(40L)
            }
        }
    }

    /** [source] cut to the square at its centre (itself when it already is one). */
    private fun squared(source: Bitmap): Bitmap {
        if (source.width == source.height) return source
        val side = minOf(source.width, source.height)
        return runCatching {
            Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        }.getOrDefault(source)
    }

    private class CoverPalette(val mesh: List<Color>, val primary: Color, val theme: AlbumTheme)

    private suspend fun readPalette(bitmap: Bitmap, seed: Int): CoverPalette = withContext(Dispatchers.Default) {
        // A backdrop gradient needs a handful of dominant colours, not a full 16-swatch
        // analysis of every pixel; both knobs cut the pass to a fraction of its default cost.
        val palette = Palette.from(bitmap)
            .maximumColorCount(8)
            .resizeBitmapArea(96 * 96)
            .generate()
        val mesh = listOfNotNull(
            palette.vibrantSwatch?.rgb,
            palette.darkVibrantSwatch?.rgb,
            palette.mutedSwatch?.rgb,
            palette.darkMutedSwatch?.rgb ?: palette.dominantSwatch?.rgb,
        ).map { Color(it) }.ifEmpty { AuraColors.DefaultMesh }

        // Vibrant before dominant: the dominant swatch of a cover that is mostly white paper is
        // white, which says nothing about the record. The vibrant one is the colour someone would
        // name if you asked them what the sleeve looks like.
        val primary = (
            palette.vibrantSwatch
                ?: palette.darkVibrantSwatch
                ?: palette.mutedSwatch
                ?: palette.dominantSwatch
            )?.rgb?.let { Color(it) } ?: AuraColors.DefaultPrimary

        CoverPalette(mesh, primary, albumThemeFromBitmap(bitmap, seed))
    }

    override fun onCleared() {
        boundPlayer?.removeListener(playerListener)
        super.onCleared()
    }

    companion object {
        /**
         * The same size the backdrop loads at, deliberately — and therefore the same cache
         * entry. At 256 this decoded the identical cover a second time on every track change,
         * ~35ms of MediaProvider round trip traced per call, for numbers that are then computed
         * over a 96x96 resample anyway. The notification's own thumbnail is encoded from this
         * too, and does not need more.
         */
        private const val PALETTE_SIZE_PX = 192

        /** What the notification's cover is read at: crisp on lock screen while 4x faster to decode/JPEG-encode than 1024px. */
        private const val NOTIFICATION_COVER_PX = 512

        /**
         * After the player's ground has finished changing: its settle in a run of skips (140 ms), its dissolve (260 ms), and a
         * margin. The notification's cover — a 1024 px decode, a JPEG encode, the session's rebuild that follows — is made once
         * those frames are over, not on them.
         */
        private const val NOTIFICATION_COVER_DELAY_MS = 500L
        private const val PALETTE_PREFETCH_DELAY_MS = 450L
        private const val PALETTE_CACHE_SIZE = 128
        private const val REFILL_RETRY_MS = 60_000L
        private const val ALBUM_WARM_DELAY_MS = 1_500L
    }
}

private fun Int.toRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    else -> RepeatMode.OFF
}

private fun RepeatMode.toPlayerRepeatMode(): Int = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
}

/** The album a play counts for: a streamed song that is not known through an album has none. */
private fun Track.albumForPlays(): Long = if (YtmLibrary.isStreamed(this) && remoteAlbumId == null) 0L else albumId

private const val RADIO_SIZE = 40
/** How many of a station's artists have their style looked up (the rest are judged on what is known of them). */
private const val STATION_ARTISTS_ASKED = 60

/** With this many songs of the artist found, their radio does not wait to look for more. */
private const val RADIO_OWN_ENOUGH = 8
