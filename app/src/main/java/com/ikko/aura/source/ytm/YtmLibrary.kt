package com.ikko.aura.source.ytm

import com.ikko.aura.catalog.Availability
import com.ikko.aura.catalog.CatalogDao
import com.ikko.aura.catalog.CatalogTrackEntity
import com.ikko.aura.catalog.TrackBindingEntity
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn

/**
 * The streamed songs the app knows. Two tiers, one table: the ones the user *kept* (in the library, listed under
 * Titres), and the ones merely *met* — played, queued, put in a playlist or given a heart without being kept — which
 * are remembered so that a playlist, Favoris or a queue restored after a kill can still show them. A song met and
 * never used again is dropped after a while ([prune]).
 *
 * Everything here reads as empty while the source is switched off: the songs are not gone, they are not offered.
 */
@Singleton
class YtmLibrary @Inject constructor(
    private val dao: CatalogDao,
    private val settings: SettingsStore,
    private val downloads: com.ikko.aura.catalog.DownloadDao,
    private val remote: com.ikko.aura.source.remote.RemoteSources,
    private val jioSaavnAlbums: com.ikko.aura.source.jiosaavn.JioSaavnAlbumLinker,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val keptShared: Flow<List<Track>> =
        combine(
            dao.observeSaved().distinctUntilChanged(),
            settings.ytmEnabled,
            downloads.observeDoneTimes().distinctUntilChanged(),
            dao.observeStreamedSeenTimes().distinctUntilChanged(),
            remote.enabledIds,
        ) { rows, on, doneTimes, seenTimes, others ->
            val doneMap = doneTimes.associate { it.key to it.updatedAt }
            val seenMap = seenTimes.associate { it.trackKey to it.seenAtMs }
            // Downloaded songs are files: they stay whatever the switch says.
            rows.filter { offered(it.key, on, others) || it.key in doneMap }.map { row ->
                val addedMs = maxOf(seenMap[row.key] ?: 0L, doneMap[row.key] ?: 0L)
                trackOf(row).let { if (addedMs > 0L) it.copy(addedAtSec = addedMs / 1000L) else it }
            }
        }
            .conflate()
            .distinctUntilChanged()
            .shareIn(scope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    private val knownShared: Flow<List<Track>> =
        combine(
            dao.observeStreamed().distinctUntilChanged(),
            settings.ytmEnabled,
            downloads.observeDoneTimes().distinctUntilChanged(),
            dao.observeStreamedSeenTimes().distinctUntilChanged(),
            remote.enabledIds,
        ) { rows, on, doneTimes, seenTimes, others ->
            val doneMap = doneTimes.associate { it.key to it.updatedAt }
            val seenMap = seenTimes.associate { it.trackKey to it.seenAtMs }
            rows.filter { offered(it.key, on, others) || it.key in doneMap }.map { row ->
                val addedMs = maxOf(seenMap[row.key] ?: 0L, doneMap[row.key] ?: 0L)
                trackOf(row).let { if (addedMs > 0L) it.copy(addedAtSec = addedMs / 1000L) else it }
            }
        }
            .conflate()
            .distinctUntilChanged()
            .shareIn(scope, SharingStarted.WhileSubscribed(5_000L), replay = 1)
    private fun entity(track: Track, inLibrary: Boolean) = CatalogTrackEntity(
        key = track.id,
        title = track.title,
        artist = track.artist,
        album = track.album.takeIf { track.remoteAlbumId != null }.orEmpty(),
        durationMs = track.durationMs,
        artworkUrl = track.artworkUri?.toString().orEmpty(),
        inLibrary = inLibrary,
        albumRef = track.remoteAlbumId.orEmpty(),
        year = track.year,
        trackNumber = track.trackNumber,
    )

    private fun binding(track: Track) = TrackBindingEntity(
        track.id.substringBefore(':'), track.id.substringAfter(':'), track.id, "", Availability.AVAILABLE.name, System.currentTimeMillis(),
    )

    /** Makes sure these streamed songs are known; already-kept ones stay kept. Anything that is not streamed is ignored. */
    suspend fun remember(tracks: List<Track>) {
        val streamed = tracks.filter(::isStreamed)
        if (streamed.isEmpty()) return
        dao.rememberItems(streamed.map { entity(it, inLibrary = false) }, streamed.map(::binding))
        // A song first met in a search and now played from its album learns which album it is on.
        // Toutes en une transaction (voir CatalogDao.attachAlbums) : les mêmes UPDATE, une seule ouverture et un seul réveil des observateurs.
        val attachments = streamed.filter { it.remoteAlbumId != null }
            .map { com.ikko.aura.catalog.AlbumAttachment(it.id, it.album, it.remoteAlbumId.orEmpty()) }
        if (attachments.isNotEmpty()) dao.attachAlbums(attachments)
    }

    /** Puts these songs in the library in a single batch transaction (no per-track Room observer storm). */
    suspend fun keep(tracks: List<Track>) {
        val streamed = tracks.filter(::isStreamed)
        if (streamed.isEmpty()) return
        dao.saveItems(streamed.map { entity(it, inLibrary = true) }, streamed.map(::binding))
        // A JioSaavn song comes from a search with no album: the catalogue gives it, and the song is then under its album in the library.
        if (streamed.any { it.id.startsWith("jiosaavn:") }) runCatching { jioSaavnAlbums.linkMissing() }
    }

    /** Takes a song out of the library. Still known, so a playlist that holds it keeps it. */
    suspend fun unkeep(keys: Collection<String>) {
        if (keys.isEmpty()) return
        dao.setInLibraryChunked(keys, false)
    }

    /** What the library lists: the kept songs, while the source is on. */
    fun observeKept(): Flow<List<Track>> = keptShared

    /** Every song the app knows, kept or not, while the source is on (and the downloaded ones always). */
    fun observeKnown(): Flow<List<Track>> = knownShared

    suspend fun known(): List<Track> = observeKnown().first()

    /** Direct primary-key lookup for a single streamed track without loading the full catalog. */
    suspend fun findById(id: String): Track? = dao.trackByKey(id)?.let(::trackOf)

    /** The keys of the songs that are files of the device (downloaded). */
    fun observeDoneKeys(): Flow<List<String>> = downloads.observeDoneKeys().distinctUntilChanged()

    /**
     * What can be played without a network, from these songs: the device's own files and the downloaded ones. A song of
     * another source that was kept but whose file is gone is a stream, and is left out.
     */
    suspend fun withFiles(tracks: List<Track>): List<Track> {
        if (tracks.none(::isStreamed)) return tracks
        val done = downloads.observeDoneKeys().first().toHashSet()
        return tracks.filter { !isStreamed(it) || it.id in done }
    }

    /**
     * The albums of the songs the user has in the library (kept, or downloaded), each with only those songs: what the library's Albums tab lists
     * beside the device's own. An album added with its plus is there as much as one downloaded: the search already lists its songs "in the
     * library", and the tab said otherwise.
     */
    fun observeLibraryAlbums(): Flow<List<com.ikko.aura.data.model.Album>> =
        combine(observeKnown(), observeKept(), downloads.observeDoneKeys().distinctUntilChanged()) { known, kept, done ->
            val mine = HashSet<String>(kept.size + done.size)
            kept.mapTo(mine) { it.id }
            mine.addAll(done)
            albumsOf(known.filter { it.id in mine })
        }.conflate().distinctUntilChanged().flowOn(Dispatchers.Default)

    /**
     * The artists of the songs added to the library from the other sources, as the library's Artists tab lists them beside the device's own: an
     * id of their own (negative, so it is never a device artist's), and a page that is the online one.
     */
    fun observeLibraryArtists(): Flow<List<com.ikko.aura.data.model.Artist>> = observeKept().map { kept ->
        kept.filter(::isStreamed)
            .groupBy { com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }
            .filterKeys { it.isNotEmpty() }
            .map { (key, songs) ->
                com.ikko.aura.data.model.Artist(
                    id = pseudoAlbumId("artist:$key"),
                    name = com.ikko.aura.reco.ArtistNames.primary(songs.first().artist),
                    trackCount = songs.size,
                    albumCount = songs.mapNotNull { it.remoteAlbumId }.distinct().size,
                )
            }
            .sortedBy { it.name.lowercase() }
    }.conflate().distinctUntilChanged().flowOn(Dispatchers.Default)

    /** What the library lists say of each streamed album (by the id they carry): [off] has a song that is not on the device, [whole] has all of its songs there. */
    data class AlbumDeviceState(val off: Set<Long>, val whole: Set<Long>)

    fun observeAlbumDeviceState(): Flow<AlbumDeviceState> = combine(observeKept(), downloads.observeDoneKeys().distinctUntilChanged()) { kept, done ->
        val onDevice = done.toHashSet()
        val off = HashSet<Long>()
        val seen = HashSet<Long>()
        for (t in kept) {
            val ref = t.remoteAlbumId ?: continue
            val id = pseudoAlbumId(ref)
            seen += id
            if (t.id !in onDevice) off += id
        }
        AlbumDeviceState(off, seen - off)
    }.conflate().distinctUntilChanged().flowOn(Dispatchers.Default)

    /**
     * When each downloaded album last gained a song, in seconds, by the id it has in the lists (see [albumsOf]): what the
     * library's "Ajoutés récemment" orders them by, beside the device's own files' dates.
     */
    fun observeDownloadedAlbumDates(): Flow<Map<Long, Long>> =
        combine(observeKnown(), downloads.observeDoneTimes().distinctUntilChanged()) { known, done ->
            val finished = done.associate { it.key to it.updatedAt }
            val newest = HashMap<Long, Long>()
            for (t in known) {
                val remote = t.remoteAlbumId ?: continue
                val at = finished[t.id] ?: continue
                newest.merge(pseudoAlbumId(remote), at / 1000L, ::maxOf)
            }
            newest
        }.conflate().distinctUntilChanged().flowOn(Dispatchers.Default)

    /**
     * What an album page can show without a network: the downloaded songs of the album [albumRef] (a playlist id, or
     * `<source>:<albumId>`), in album order. Files, so they are there whatever the source or the connection says.
     */
    suspend fun downloadedOfAlbum(albumRef: String): List<Track> = albumOnDevice(albumRef).downloaded

    /** The songs of the album [albumRef] the app already knows (downloaded or not), in the order it keeps them: what a page can open on before its source answers. */
    suspend fun knownOfAlbum(albumRef: String): List<Track> = albumOnDevice(albumRef).known

    /**
     * What the app has of the album [albumRef], read once: its known songs, the downloaded ones among them, and whether that is all of it.
     *
     * Only the album's own rows are read. This used to be [observeKnown] again for each question (the known songs, the downloaded ones, how
     * many there are), a cold flow that rebuilds the whole catalogue each time it is asked: an album's page asked six times in a row, while
     * the page was opening, and did not know whether to show the check or the source switch until the last answer came.
     */
    suspend fun albumOnDevice(albumRef: String): AlbumOnDevice {
        // A song met with no album has an empty reference; an empty reference is no album (the whole-catalogue read never matched it either).
        if (albumRef.isEmpty()) return AlbumOnDevice.None
        val rows = dao.streamedOfAlbum(albumRef)
        if (rows.isEmpty()) return AlbumOnDevice.None
        val keys = rows.map { it.key }
        val doneMap = downloads.doneTimesOf(keys).associate { it.key to it.updatedAt }
        val seenMap = dao.seenTimesOf(keys).associate { it.trackKey to it.seenAtMs }
        val ytmOn = settings.ytmEnabled.first()
        val others = remote.enabledIds.first()
        val offeredOrDownloaded = rows.filter { offered(it.key, ytmOn, others) || it.key in doneMap }.map { row ->
            val addedMs = maxOf(seenMap[row.key] ?: 0L, doneMap[row.key] ?: 0L)
            trackOf(row).let { if (addedMs > 0L) it.copy(addedAtSec = addedMs / 1000L) else it }
        }.let { list ->
            if (list.any { it.trackNumber > 0 }) {
                list.sortedWith(compareBy<Track>({ if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }, { it.title }))
            } else list
        }
        return AlbumOnDevice.of(offeredOrDownloaded, doneMap.keys)
    }

    /** Persists enriched original year and genre for an external album so offline/Local views show them immediately. */
    suspend fun saveAlbumMeta(albumRef: String, year: Int, genre: String?) {
        if (albumRef.isBlank() || (year <= 0 && genre.isNullOrBlank())) return
        dao.updateAlbumMeta(albumRef, year.coerceAtLeast(0), genre.orEmpty().trim())
    }

    /**
     * The album's order as its source lists it ([orderedKeys], first song first), kept on each of its songs the app has: an album opened
     * from the device (its downloaded songs, no network) is then in the album's order, not in the order its songs were saved.
     */
    suspend fun saveTrackNumbers(albumRef: String, orderedKeys: List<String>) {
        if (albumRef.isBlank()) return
        orderedKeys.forEachIndexed { index, key -> dao.setTrackNumber(key, albumRef, index + 1) }
    }

    /** The kept YouTube Music and JioSaavn albums whose order is not known yet. */
    suspend fun albumsWithoutOrder(): List<String> = dao.albumsWithoutOrder()

    /** The album's name and artist, as its kept songs carry them; null when the app keeps none of it. */
    suspend fun albumNameOf(albumRef: String): Pair<String, String>? =
        dao.streamedOfAlbum(albumRef).firstOrNull()?.let { it.album to it.artist }

    /**
     * The album's order given by its songs' titles ([orderedTitles], first song first), for an album whose songs the app kept are not the
     * very songs its source lists now (an album taken down and put up again): each kept song with no place yet takes its title's place.
     */
    suspend fun saveTrackNumbersByTitle(albumRef: String, orderedTitles: List<String>) {
        if (albumRef.isBlank()) return
        val places = HashMap<String, Int>()
        orderedTitles.forEachIndexed { index, title -> places.putIfAbsent(AlbumTitles.key(title), index + 1) }
        for (row in dao.streamedOfAlbum(albumRef)) {
            if (row.trackNumber > 0) continue
            places[AlbumTitles.key(row.title)]?.let { dao.setTrackNumber(row.key, albumRef, it) }
        }
    }

    suspend fun storedGenreOfAlbum(albumRef: String): String? =
        if (albumRef.isBlank()) null else dao.genreOfAlbum(albumRef)?.takeIf { it.isNotBlank() }

    fun observeKeptIds(): Flow<Set<String>> = observeKept()
        .map { list -> list.mapTo(HashSet()) { it.id } }
        .conflate()
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    suspend fun prune(now: Long = System.currentTimeMillis()) {
        dao.pruneStreamed(since = now - PRUNE_AFTER_MS)
        dao.pruneOrphanBindings()
    }

    /** Forgets the album pages and JioSaavn matches the looser rules of the past attached to songs nothing keeps; they are found again, strictly. */
    suspend fun purgeStaleLinks(): Int = dao.purgeStaleLinks()

    /** Whether a song's source is on: YouTube Music by its own switch, an added source by its own. */
    private fun offered(key: String, ytmOn: Boolean, others: Set<String>): Boolean =
        if (key.startsWith("${YTM.value}:")) ytmOn
        // JioSaavn has no switch of its own (it is always there): a recommended song kept by a playlist stays listed.
        else if (key.startsWith("jiosaavn:")) true
        else key.substringBefore(':') in others

    private fun trackOf(row: CatalogTrackEntity): Track =
        if (row.key.startsWith("jiosaavn:")) {
            val songId = row.key.substringAfter(':')
            Track(
                id = row.key, title = row.title, artist = row.artist, album = row.album, artistId = 0L,
                albumId = com.ikko.aura.source.jiosaavn.jioSaavnAlbumId(row.albumRef.substringAfter("jiosaavn:", ""), songId),
                remoteAlbumId = row.albumRef.ifEmpty { null },
                artworkUri = row.artworkUrl.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse),
                contentUri = android.net.Uri.Builder().scheme("jiosaavn").authority(songId).build(),
                durationMs = row.durationMs, trackNumber = row.trackNumber, year = row.year,
                bitrateKbps = 320, sampleRateHz = 44100, bitDepth = 16,
            )
        } else if (!row.key.startsWith("${YTM.value}:")) {
            com.ikko.aura.source.remote.RemoteTracks.trackOf(
                row.key, row.title, row.artist, row.durationMs, row.artworkUrl,
                row.albumRef.ifEmpty { null }, row.album.ifEmpty { null },
                year = row.year,
            ).let { if (row.trackNumber > 0) it.copy(trackNumber = row.trackNumber) else it }
        } else trackOf(row.key.substringAfter(':'), row.title, row.artist, row.durationMs, row.artworkUrl, row.albumRef.ifEmpty { null }, row.album.ifEmpty { null })
            .copy(year = row.year, trackNumber = row.trackNumber)

    companion object {
        private const val PRUNE_AFTER_MS = 30L * 24 * 60 * 60 * 1000

        /** The albums streamed songs belong to, as the lists draw them: one per album, from the songs known through it. */
        fun albumsOf(tracks: List<Track>): List<com.ikko.aura.data.model.Album> =
            tracks.filter { it.remoteAlbumId != null }
                .groupBy { it.remoteAlbumId }
                .map { (remote, songs) ->
                    val first = songs.first()
                    com.ikko.aura.data.model.Album(
                        id = pseudoAlbumId(remote.orEmpty()),
                        title = first.album,
                        artist = com.ikko.aura.reco.ArtistNames.primary(first.artist),
                        artistId = 0L,
                        artworkUri = first.artworkUri,
                        trackCount = songs.size,
                        year = songs.maxOf { it.year },
                        remoteId = remote,
                    )
                }

        fun isStreamed(track: Track) = isStreamedId(track.id)

        /** A song of any source but the device: its id names the source (`ytm:…`, `sub1a2b3c:…`); a local one is bare. */
        fun isStreamedId(id: String) = id.contains(':')

        /**
         * Negative, so it can never be a real MediaStore album id, and one per song, because the screens key a cover on
         * the album id and two songs must not share a picture.
         */
        fun pseudoAlbumId(videoId: String): Long = -(videoId.hashCode().toLong() and 0x7fffffffL) - 1

        fun keyOf(videoId: String) = "${YTM.value}:$videoId"

        /** A search result as the player and the lists see it. Not in the library until [keep]t. */
        fun trackOf(song: YtmSong) =
            trackOf(song.videoId, song.title, song.artist, song.durationMs, song.thumbnailUrl, song.albumId, song.albumTitle)

        fun trackOf(
            videoId: String,
            title: String,
            artist: String,
            durationMs: Long,
            thumbnailUrl: String?,
            albumId: String? = null,
            albumTitle: String? = null,
        ) = Track(
            id = keyOf(videoId),
            title = title,
            artist = artist,
            album = albumTitle ?: "YouTube Music",
            artistId = 0L,
            // One id for the whole album when the song is known through it, so its songs share a cover and a page.
            albumId = pseudoAlbumId(albumId ?: videoId),
            // Songs kept before covers were requested at full size are upgraded here, as they are read.
            artworkUri = YtmImages.sized(thumbnailUrl)?.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse),
            contentUri = android.net.Uri.parse("$YTM_SCHEME://$videoId"),
            durationMs = durationMs,
            remoteAlbumId = albumId,
        )
    }
}
