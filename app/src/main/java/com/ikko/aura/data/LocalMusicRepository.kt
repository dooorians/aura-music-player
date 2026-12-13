package com.ikko.aura.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.ikko.aura.catalog.Availability
import com.ikko.aura.catalog.CatalogDao
import com.ikko.aura.catalog.CatalogTrackEntity
import com.ikko.aura.catalog.LocalBinding
import com.ikko.aura.catalog.LocalCatalogSync
import com.ikko.aura.catalog.LocalReconciler
import com.ikko.aura.catalog.ScannedFile
import com.ikko.aura.catalog.TrackBindingEntity
import com.ikko.aura.source.SourceId
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.AudioFormat
import com.ikko.aura.data.model.Track
import com.ikko.aura.util.mapBounded
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

@Singleton
class LocalMusicRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val catalog: CatalogDao,
    private val ytmLibrary: com.ikko.aura.source.ytm.YtmLibrary,
    private val tagScanner: com.ikko.aura.reco.TrackTagScanner,
    private val jioSaavnAlbums: com.ikko.aura.source.jiosaavn.JioSaavnAlbumLinker,
    private val ytmClient: dagger.Lazy<com.ikko.aura.source.ytm.YtmClient>,
    private val jioSaavn: dagger.Lazy<com.ikko.aura.source.jiosaavn.JioSaavnClient>,
) : MusicRepository {

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    /** Songs saved from streaming sources: in the library like any other title, but not part of any album or artist. */
    private val _saved = MutableStateFlow<List<Track>>(emptyList())
    private val _savedLoaded = MutableStateFlow(false)

    /** Held back until the first scan has landed, so that "the library has loaded" still means the device's files. */
    private val _scanned = MutableStateFlow(false)

    override val tracks: StateFlow<List<Track>> = combine(_tracks, _saved, _scanned, _savedLoaded) { local, saved, scanned, savedLoaded ->
        if (scanned && savedLoaded) local + saved else emptyList()
    }.stateIn(repositoryScope, SharingStarted.Eagerly, emptyList())

    init {
        repositoryScope.launch {
            ytmLibrary.observeKept().collect {
                _saved.value = it
                _savedLoaded.value = true
            }
        }
        repositoryScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            delay(com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS)
            runCatching { ytmLibrary.prune() }
            // Once: the links made before the album matching was made strict.
            runCatching {
                val done = context.getSharedPreferences("aura_maintenance", Context.MODE_PRIVATE)
                if (!done.getBoolean("stale_links_purged_v1", false)) {
                    ytmLibrary.purgeStaleLinks()
                    done.edit().putBoolean("stale_links_purged_v1", true).apply()
                }
            }
        }
        // The JioSaavn songs kept with no album get theirs, off the main path: the library lists them under it from then on.
        repositoryScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            delay(com.ikko.aura.startup.StartupBackground.NETWORK_POOLS_DELAY_MS)
            runCatching { jioSaavnAlbums.linkMissing() }
            runCatching { learnAlbumOrders() }
        }
    }

    /**
     * The kept albums saved before the app kept each song's place on its album: their order is asked of their source once, one album after
     * the other, so each opens in its order the first time, with no network and nothing moving. A YouTube Music album taken down is looked
     * for by its name, and its songs placed by their titles. An album asked once is not asked again; with no network the rest waits for
     * the next launch.
     */
    private suspend fun learnAlbumOrders() {
        val prefs = context.getSharedPreferences("aura_maintenance", Context.MODE_PRIVATE)
        val asked = prefs.getStringSet(ALBUM_ORDER_ASKED, emptySet()).orEmpty().toMutableSet()
        val missing = ytmLibrary.albumsWithoutOrder().filter { it !in asked }
        if (missing.isEmpty()) return
        try {
            for (ref in missing) {
                val learned = runCatching { learnAlbumOrder(ref) }
                if (learned.exceptionOrNull()?.let(::isNetworkFailure) == true) break
                asked += ref
                delay(ALBUM_ORDER_PAUSE_MS)
            }
        } finally {
            prefs.edit().putStringSet(ALBUM_ORDER_ASKED, HashSet(asked)).apply()
        }
    }

    private suspend fun learnAlbumOrder(ref: String) = withContext(Dispatchers.IO) {
        if (ref.startsWith("jiosaavn:")) {
            val album = jioSaavn.get().albumDetails(ref.removePrefix("jiosaavn:")) ?: throw java.io.IOException("no answer")
            ytmLibrary.saveTrackNumbers(ref, album.songs.map { "jiosaavn:${it.id}" })
            return@withContext
        }
        val client = ytmClient.get()
        val album = runCatching { client.album(ref) }
        album.getOrNull()?.let { found ->
            ytmLibrary.saveTrackNumbers(ref, found.songs.map { com.ikko.aura.source.ytm.YtmLibrary.trackOf(it).id })
            return@withContext
        }
        val error = album.exceptionOrNull()!!
        if (isNetworkFailure(error)) throw error
        // Taken down: the same album under its new reference, found by its name and artist, gives the order by its songs' titles.
        val (name, artist) = ytmLibrary.albumNameOf(ref) ?: return@withContext
        val titles = com.ikko.aura.source.ytm.AlbumTitles
        val found = client.searchAlbums("$name $artist").filter { it.id != ref }
        // The same name first; else the same name before its subtitle ("Victorious 2.0: More Music From…" for "Victorious 2.0 (More Music…)").
        val again = found.firstOrNull { titles.key(it.title) == titles.key(name) }
            ?: found.firstOrNull { titles.head(it.title) == titles.head(name) }
            ?: return@withContext
        ytmLibrary.saveTrackNumbersByTitle(ref, client.album(again.id).songs.map { it.title })
    }

    override val albums: StateFlow<List<Album>> = combine(_tracks, _scanned) { local, scanned ->
        if (scanned) groupAlbums(local) else emptyList()
    }.conflate().distinctUntilChanged().stateIn(repositoryScope, SharingStarted.Eagerly, emptyList())

    override val artists: StateFlow<List<Artist>> = combine(_tracks, _scanned) { local, scanned ->
        if (scanned) groupArtists(local) else emptyList()
    }.conflate().distinctUntilChanged().stateIn(repositoryScope, SharingStarted.Eagerly, emptyList())

    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var hasScanned = false

    /**
     * Tracks deleted on purpose in this session. A scan or the enrichment that was already running holds a list from
     * before the deletion and publishes it whole: without this, a deleted track came back in the library.
     */
    private val forgotten: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    override fun forget(trackIds: Set<String>) {
        if (trackIds.isEmpty()) return
        forgotten += trackIds
        _tracks.value = _tracks.value.filterNot { it.id in trackIds }
        // Deleted on purpose, so not "unavailable": nothing is left to list or re-link.
        repositoryScope.launch { catalog.forgetKeys(trackIds) }
    }

    override suspend fun awaitScannedTracks(): List<Track> =
        awaitLibrary(_scanned) { _tracks.value + _saved.value }

    override suspend fun refresh(forceRescan: Boolean) {
        if (_isScanning.value || (hasScanned && !forceRescan)) return
        _isScanning.value = true
        try {
            val (scan, cached) = withContext(Dispatchers.IO) {
                coroutineScope {
                    val scanDeferred = async { keyed(queryMediaStore()) }
                    val cacheDeferred = async { propertiesCache.read() }
                    scanDeferred.await() to cacheDeferred.await()
                }
            }
            // Everything already measured goes in straight away, so the library is complete from its
            // first emission and only new or changed files are left for the extractor.
            // Off the main thread: refresh() is launched from a ViewModel, and grouping, folding every album and artist name
            // and ordering every album's files landed in the frames right after start-up.
            val initial = withContext(com.ikko.aura.startup.StartupBackground.dispatcher) {
                LibraryNormalizer.canonicalise(scan.tracks, scan.extras).filterNot { it.id in forgotten }.map { track ->
                    cached[track.id]?.takeIf { it.stamp == scan.stamps[track.id] }
                        ?.let { track.withProperties(it.properties) }
                        ?: track
                }.also { initial ->
                    // Which file's picture is each device album's cover: chosen here, once, for everything that draws it.
                    com.ikko.aura.util.AlbumCovers.publish(
                        initial.map {
                            com.ikko.aura.util.AlbumCovers.Entry(
                                albumId = it.albumId,
                                trackNumber = it.trackNumber,
                                mediaId = it.contentUri.lastPathSegment?.toLongOrNull() ?: Long.MAX_VALUE,
                                uri = it.contentUri.toString(),
                            )
                        },
                    )
                    _tracks.value = initial
                    _scanned.value = true
                }
            }
            // Only now: a scan that failed (no permission yet, a provider error) leaves the library to be tried again.
            hasScanned = true
            // The covers found missing are looked for again: a file may have been given one since.
            com.ikko.aura.util.AbsentCovers.clear()
            // The files' own tags (identifiers, ReplayGain, every genre, tempo), read once in the background, and again
            // for a file whose modification date or size moved since the last scan (its tags may have been edited).
            repositoryScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
                com.ikko.aura.startup.FirstFrame.await()
                delay(com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS + 1_000L)
                tagScanner.scan(initial, changedSinceLastScan(cached.mapValues { it.value.stamp }, scan.stamps))
            }
            repositoryScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
                com.ikko.aura.startup.FirstFrame.await()
                delay(com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS)
                enrichAudioProperties(initial, scan.stamps, cached)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Callers launch this in a viewModelScope: letting it out takes the app down. The library stays as it was.
            android.util.Log.w("LocalMusicRepository", "Scan failed", e)
        } finally {
            _isScanning.value = false
        }
    }

    private val propertiesCache by lazy { AudioPropertiesCache(java.io.File(context.filesDir, "audio_properties.tsv")) }

    /** What MediaStore listed, and each file's modification stamp for [AudioPropertiesCache]. */
    private class Scan(
        val tracks: List<Track>,
        val stamps: Map<String, String>,
        val files: List<ScannedFile> = emptyList(),
        val extras: Map<String, FileExtras> = emptyMap(),
    )

    /**
     * Gives every scanned file the key the catalogue knows it by, and records the scan. A file MediaStore has
     * re-indexed under a new id comes back under its old key, so what is keyed on that key follows it. A failure
     * of the catalogue must not cost the library: the scan then goes through under its MediaStore ids, as before.
     */
    private suspend fun keyed(scan: Scan): Scan = try {
        val previousRows = catalog.bindingsOf(SOURCE)
        val previous = previousRows.map {
            LocalBinding(it.itemId, it.trackKey, it.fingerprint, Availability.valueOf(it.availability), it.lastSeenAt)
        }
        val now = System.currentTimeMillis()
        val result = LocalReconciler.reconcile(previous, scan.files, now)
        if (scan.files.isNotEmpty()) {
            // Only what changed since the last scan is written; an unchanged library costs two reads and no write.
            val plan = LocalCatalogSync.plan(
                previousBindings = previousRows,
                nextBindings = result.bindings.map {
                    TrackBindingEntity(SOURCE, it.itemId, it.trackKey, it.fingerprint, it.availability.name, it.lastSeenAt)
                },
                previousTracks = catalog.localTracks(),
                nextTracks = result.tracks.map { CatalogTrackEntity(it.key, it.title, it.artist, it.album, it.durationMs) },
                now = now,
            )
            if (!plan.isEmpty) catalog.applySync(SOURCE, plan)
        }
        val key = result.keyByItem
        Scan(
            tracks = scan.tracks.map { t -> key[t.id]?.takeIf { it != t.id }?.let { t.copy(id = it) } ?: t },
            stamps = scan.stamps.mapKeys { (id, _) -> key[id] ?: id },
            files = scan.files,
            extras = scan.extras.mapKeys { (id, _) -> key[id] ?: id },
        )
    } catch (e: Exception) {
        scan
    }

    private suspend fun queryMediaStore(): Scan = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ARTIST_ID,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.RELATIVE_PATH,
        )
        // Not only what the scanner flagged as music: a file it left unflagged (a mix, a set, a flac
        // with no tags) is still audio, and those flags are NULL rather than 0 when unknown. Ringtones, notifications and
        // alarms stay out.
        val selection = "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%') AND " +
            "COALESCE(${MediaStore.Audio.Media.IS_RINGTONE}, 0) = 0 AND " +
            "COALESCE(${MediaStore.Audio.Media.IS_NOTIFICATION}, 0) = 0 AND " +
            "COALESCE(${MediaStore.Audio.Media.IS_ALARM}, 0) = 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        val results = mutableListOf<Track>()
        val stamps = HashMap<String, String>()
        val files = ArrayList<ScannedFile>()
        val extras = HashMap<String, FileExtras>()
        // A null cursor is the provider failing to answer (media process restarting, storage not mounted yet), not
        // an empty device: read as empty, it would have every local track of a restored queue taken for deleted.
        // Thrown, the scan counts as failed and the library is tried again.
        val cursor = context.contentResolver.query(collection, projection, selection, null, sortOrder)
            ?: throw java.io.IOException("MediaStore did not answer")
        cursor.use {
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val artistIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST_ID)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val trackNumberCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val albumArtistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ARTIST)
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                stamps[id.toString()] = "${cursor.getLong(modifiedCol)}:${cursor.getLong(sizeCol)}"
                val contentUri = ContentUris.withAppendedId(collection, id)
                val rawTrackNumber = cursor.getInt(trackNumberCol)

                val track = Track(
                    id = id.toString(),
                    // Every tag goes through TagText: a corrupted or wrongly-encoded ID3 frame (NULs, control
                    // characters, lone surrogates) must not reach the library, its sorting or the JSON on disk.
                    title = TagText.clean(cursor.getString(titleCol))
                        ?: TagText.clean(cursor.getString(nameCol)?.substringBeforeLast('.'))
                        ?: "Titre inconnu",
                    // MediaStore does not return null for a missing tag: it returns the literal "<unknown>".
                    artist = cursor.getString(artistCol).knownOr("Artiste inconnu"),
                    album = cursor.getString(albumCol).knownOr("Album inconnu"),
                    artistId = cursor.getLong(artistIdCol),
                    albumId = cursor.getLong(albumIdCol),
                    artworkUri = contentUri,
                    contentUri = contentUri,
                    durationMs = cursor.getLong(durationCol),
                    trackNumber = if (rawTrackNumber >= 1000) rawTrackNumber % 1000 else rawTrackNumber,
                    discNumber = if (rawTrackNumber >= 1000) rawTrackNumber / 1000 else 0,
                    year = cursor.getInt(yearCol),
                    format = mimeToFormat(cursor.getString(mimeCol)),
                    addedAtSec = cursor.getLong(addedCol),
                )
                results += track
                extras[track.id] = FileExtras(
                    albumArtist = TagText.clean(cursor.getString(albumArtistCol))?.takeIf { it != MediaStore.UNKNOWN_STRING },
                    dir = cursor.getString(pathCol),
                )
                // What survives a re-index that gives the file a new id: its name, size and length.
                val fingerprint = "${cursor.getString(nameCol)}|${cursor.getLong(sizeCol)}|${track.durationMs / 1000}"
                files += ScannedFile(track.id, fingerprint, track.title, track.artist, track.album, track.durationMs)
            }
        }
        Scan(results, stamps, files, extras)
    }

    /**
     * Opens only the files [AudioPropertiesCache] has no current measurement for, then writes the
     * cache back if anything changed (a new or modified file, or one that has gone).
     *
     * Opening every file on every launch cost ~41% of a core for ~18 s after each cold start (437
     * files, measured on the device), re-emitting the whole library twice a second while it went.
     * The answer is the same as long as the file is, so it is kept, stamped with the file's
     * modification date and size.
     */
    private suspend fun enrichAudioProperties(
        initial: List<Track>,
        stamps: Map<String, String>,
        cached: Map<String, AudioPropertiesCache.Entry>,
    ) = withContext(Dispatchers.IO) {
        val fresh = HashMap<String, AudioPropertiesCache.Entry>(initial.size)
        val toMeasure = ArrayList<Int>()
        initial.forEachIndexed { index, track ->
            val stamp = stamps[track.id] ?: return@forEachIndexed
            val known = cached[track.id]?.takeIf { it.stamp == stamp }
            if (known != null) fresh[track.id] = known else toMeasure += index
        }
        if (toMeasure.isNotEmpty()) {
            val enriched = initial.toMutableList()
            var lastEmitAt = System.currentTimeMillis()
            // A few files are opened at once: each open waits on the disk and the media provider far more than it
            // uses the CPU, so a small window overlaps that waiting without crowding the screen's own reads.
            for (window in toMeasure.chunked(ENRICHMENT_WINDOW)) {
                val measured = window.mapBounded(ENRICHMENT_PARALLELISM) { index ->
                    index to MetadataExtractor.extract(context, initial[index].contentUri, null)
                }
                for ((index, properties) in measured) {
                    val track = initial[index]
                    enriched[index] = track.withProperties(properties)
                    stamps[track.id]?.let { fresh[track.id] = AudioPropertiesCache.Entry(it, properties) }
                }
                val now = System.currentTimeMillis()
                if (now - lastEmitAt >= ENRICHMENT_EMIT_INTERVAL_MS) {
                    _tracks.value = enriched.filterNot { it.id in forgotten }
                    lastEmitAt = now
                }
                // Yield between windows so thumbnail decoding for on-screen items isn't
                // starved of IO/binder time by this background scan on low-end SoCs.
                delay(ENRICHMENT_STEP_DELAY_MS * window.size)
            }
            _tracks.value = enriched.filterNot { it.id in forgotten }
        }
        if (toMeasure.isNotEmpty() || fresh.size != cached.size) propertiesCache.write(fresh)
    }

    /** Exactly what a fresh measurement puts on the track, whether it was just made or read back. */
    private fun Track.withProperties(properties: TrackAudioProperties) = copy(
        // The probe cannot name some codecs (MP3, WAV, Vorbis, WMA, AIFF come back UNKNOWN): the format MediaStore
        // gave the file is kept then, instead of replacing it with "unknown" — and caching that.
        format = preferKnownFormat(properties.format, format),
        sampleRateHz = properties.sampleRateHz,
        bitDepth = properties.bitDepth,
        bitrateKbps = properties.bitrateKbps,
    )

    private fun groupAlbums(tracks: List<Track>): List<Album> = tracks
        .groupBy { it.albumId }
        .map { (albumId, groupTracks) ->
            // The opening track's artwork, not whichever file happened to come first out of the
            // cursor: a compilation where one track carries a different cover would otherwise
            // give the album a sleeve none of the others have.
            val cover = groupTracks.minByOrNull { it.trackNumber.takeIf { n -> n > 0 } ?: Int.MAX_VALUE }
                ?: groupTracks.first()
            // The most common spelling wins the label, since the group exists precisely because
            // the files disagree about it.
            val title = groupTracks.groupingBy { LibraryNormalizer.displayTitle(it.album) }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
            val artist = LibraryNormalizer.albumArtistOf(groupTracks.map { it.artist })
            Album(
                id = albumId,
                title = title,
                artist = artist,
                artistId = cover.artistId,
                artworkUri = cover.artworkUri,
                trackCount = groupTracks.size,
                year = groupTracks.maxOf { it.year },
            )
        }
        .sortedBy { it.title.lowercase() }

    private fun groupArtists(tracks: List<Track>): List<Artist> {
        val standalone = LibraryNormalizer.standaloneArtists(tracks.map { it.artist })
        return groupArtistsBy(tracks, standalone)
    }

    private fun groupArtistsBy(tracks: List<Track>, standalone: Set<String>): List<Artist> = tracks
        .groupBy { it.artistId }
        .map { (artistId, groupTracks) ->
            Artist(
                id = artistId,
                // The main artist, as most often written: "A feat. B" is a song of A's, not an artist of its own.
                name = groupTracks.groupingBy { LibraryNormalizer.primaryOf(it.artist, standalone) }.eachCount().maxByOrNull { it.value }?.key.orEmpty(),
                trackCount = groupTracks.size,
                albumCount = groupTracks.map { it.albumId }.distinct().size,
            )
        }
        .sortedBy { it.name.lowercase() }

    private fun mimeToFormat(mimeType: String?): AudioFormat = when (mimeType) {
        "audio/mpeg" -> AudioFormat.MP3
        "audio/mp4", "audio/m4a", "audio/mp4a-latm" -> AudioFormat.AAC
        "audio/ogg" -> AudioFormat.OGG
        "audio/opus" -> AudioFormat.OPUS
        "audio/x-ms-wma" -> AudioFormat.WMA
        "audio/flac", "audio/x-flac" -> AudioFormat.FLAC
        "audio/x-wav", "audio/wav", "audio/vnd.wave" -> AudioFormat.WAV
        "audio/x-aiff", "audio/aiff" -> AudioFormat.AIFF
        else -> AudioFormat.UNKNOWN
    }

    companion object {
        private val DIACRITICS = Regex("\\p{Mn}+")
        private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")

        private val SOURCE = SourceId.LOCAL.value
        private const val ENRICHMENT_EMIT_INTERVAL_MS = 500L
        private const val ENRICHMENT_STEP_DELAY_MS = 4L
        private const val ENRICHMENT_PARALLELISM = 3
        private const val ENRICHMENT_WINDOW = 12
    }
}

private fun String?.knownOr(fallback: String): String =
    TagText.clean(this)?.takeIf { it != MediaStore.UNKNOWN_STRING } ?: fallback

/** What the probe made of a file, unless it could not name the codec: then what MediaStore said it was. */
internal fun preferKnownFormat(probed: AudioFormat, fromMediaStore: AudioFormat): AudioFormat =
    probed.takeIf { it != AudioFormat.UNKNOWN } ?: fromMediaStore

/** Whether [error] comes from the network (anywhere in its causes), not from the source's answer. */
private fun isNetworkFailure(error: Throwable): Boolean =
    generateSequence(error) { it.cause }.take(8).any { it is java.io.IOException }

private const val ALBUM_ORDER_ASKED = "album_order_asked_v3"

/** Between two albums asked of YouTube Music: the asking stays in the background, never a burst. */
private const val ALBUM_ORDER_PAUSE_MS = 400L
