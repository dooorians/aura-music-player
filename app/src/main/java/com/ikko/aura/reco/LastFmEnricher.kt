package com.ikko.aura.reco

import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

/** The pure part of the first fill from Last.fm: which of the library's songs the account's scrobbles name, and with what score. */
object ScrobbleMatcher {
    class Seed(val trackId: String, val affinity: Double, val liked: Boolean)

    /** A song played [plays] times starts with log-scaled affinity (1 play ≈ 1, 100 plays ≈ 14), capped, and a loved one starts liked. */
    fun trackAffinity(plays: Int): Double = min(20.0, 3.0 * ln(1.0 + plays.coerceAtLeast(0)) + 1.0)

    fun artistAffinity(plays: Int): Double = min(40.0, 4.0 * ln(1.0 + plays.coerceAtLeast(0) / 5.0))

    fun match(library: List<Track>, topTracks: List<Triple<String, String, Int>>, loved: List<Pair<String, String>>): List<Seed> {
        val byKey = HashMap<String, MutableList<Track>>()
        for (t in library) byKey.getOrPut(TrackIdentity.key(t.title, t.artist)) { ArrayList() } += t
        val out = HashMap<String, Seed>()
        for ((title, artist, plays) in topTracks) {
            byKey[TrackIdentity.key(title, artist)]?.forEach { t -> out[t.id] = Seed(t.id, trackAffinity(plays), false) }
        }
        for ((title, artist) in loved) {
            byKey[TrackIdentity.key(title, artist)]?.forEach { t ->
                val before = out[t.id]
                out[t.id] = Seed(t.id, before?.affinity ?: trackAffinity(1), true)
            }
        }
        return out.values.toList()
    }
}

/**
 * What ListenBrainz and MusicBrainz know of the library's artists, kept on the device: the tags that say what an artist sounds like, the graph of
 * which artists of the library are close to which, and a first fill of the listener's scores from their scrobbles. All lazy and in
 * the background; nothing here is on the playing path.
 */
@Singleton
class LastFmEnricher @Inject constructor(
    @param:dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val dao: SmartDao,
    private val insight: com.ikko.aura.listenbrainz.ListenBrainzInsight,
    private val library: MusicRepository,
    private val streamed: com.ikko.aura.source.ytm.YtmLibrary,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val inFlight = HashSet<String>()
    @Volatile private var bootstrapped = false
    private companion object { const val LIBRARY_ARTISTS = 80 }

    private suspend fun allLibraryTracks(): List<Track> {
        val local = library.tracks.value
        val kept = runCatching { streamed.observeKept().first() }.getOrDefault(emptyList())
        return (local + kept).distinctBy { it.id }
    }

    /** The library's artists under the key everything else is written under (see [ArtistNames.primaryKey]), with a name to ask Last.fm about. */
    private suspend fun libraryArtistKeys(): Map<String, String> =
        allLibraryTracks().associate { ArtistNames.primaryKey(it.artist) to ArtistNames.primary(it.artist) }

    /** Asks Last.fm about an artist heard just now, when what is kept of it is older than 30 days. */
    fun listened(artistName: String) {
        val key = ArtistNames.primaryKey(artistName)
        if (key.isEmpty()) return
        scope.launch {
            runCatching {
                if (!synchronized(inFlight) { inFlight.add(key) }) return@launch
                try {
                    val meta = dao.artist(key)
                    if (meta != null && System.currentTimeMillis() - meta.lastFmFetchedTimestamp < RecommendationConfig.LASTFM_TTL_MS) return@launch
                    enrich(key, meta?.name ?: artistName)
                } finally { synchronized(inFlight) { inFlight.remove(key) } }
            }
        }
    }

    /** Tags cleaned of what says nothing ("seen live") and of what is no genre, then the graph restricted to the library. */
    private suspend fun enrich(key: String, name: String, cachedLocalKeys: Map<String, String>? = null) {
        // A credit line ("A & B") is asked about as written first, then by its first artist: Last.fm knows the one and not the other.
        val alt = ArtistNames.primary(name, beforeAmpersand = true).takeIf { it != name && it.isNotBlank() }
        val tags = insight.tags(name) ?: alt?.let { insight.tags(it) } ?: return
        val genres = tags.mapNotNull { GenreNormalizer.normalize(it) }.filterNot { it.lowercase() in TasteGate.NOISE }.distinct().take(8)
        val similar = insight.similarScored(name).orEmpty().ifEmpty { alt?.let { insight.similarScored(it) }.orEmpty() }
        val local = cachedLocalKeys ?: libraryArtistKeys()
        val rows = similar.mapNotNull { (n, score) ->
            val target = ArtistNames.key(n)
            if (target != key && target in local) ArtistSimilarityEntity(key, target, score.coerceIn(0.0, 1.0)) else null
        }
        mutex.withLock {
            dao.replaceArtistGraph(key, name, JSONArray(genres).toString(), System.currentTimeMillis(), rows)
        }
    }

    /** What Last.fm says of an artist's sound, as lowercase tags (kept on the device); empty when it does not know. */
    suspend fun tagsOf(name: String): Set<String> =
        insight.tags(name).orEmpty().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    /** Every artist's tags already kept on the device (in [SmartDao] or the insight cache), read at once without touching the network. */
    suspend fun cachedTagsSnapshot(): Map<String, Set<String>> {
        val out = HashMap<String, Set<String>>()
        for (meta in runCatching { dao.allArtists() }.getOrDefault(emptyList())) {
            val arr = runCatching { JSONArray(meta.genresJson) }.getOrNull() ?: continue
            val set = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val g = arr.optString(i).trim().lowercase()
                if (g.isNotEmpty()) set += g
            }
            if (set.isNotEmpty()) out[meta.artistKey] = set
        }
        for ((rawName, tags) in runCatching { insight.cachedTagsMap() }.getOrDefault(emptyMap())) {
            val key = ArtistNames.key(rawName)
            val set = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
            if (key.isNotEmpty() && set.isNotEmpty()) {
                val merged = LinkedHashSet<String>()
                merged.addAll(set)
                out[key]?.let { merged.addAll(it) }
                out[key] = merged
            }
        }
        return out
    }

    @Volatile private var libraryDone = false

    /**
     * Fetches, for the library's artists that have nothing kept yet (or nothing recent), what Last.fm says of their sound. The style
     * rows of Home are drawn from these tags.
     *
     * Up to 80 artists, several requests each: handed to [LibraryEnrichWorker], which the system runs once the device is on a
     * network the user does not pay by the byte and the battery is not low — not straight away on a phone in a pocket on 4G.
     * Asked once per launch; the worker itself does nothing for an artist whose answer is still fresh.
     */
    fun enrichLibrary() {
        if (libraryDone) return
        libraryDone = true
        LibraryEnrichWorker.schedule(context)
    }

    /** The work itself, run by [LibraryEnrichWorker]. Stops at once when the worker is cancelled (constraints lost). */
    suspend fun enrichLibraryNow() {
        val local = kotlinx.coroutines.withTimeoutOrNull(5_000L) { library.tracks.first { it.isNotEmpty() } } ?: library.tracks.value
        val kept = runCatching { streamed.observeKept().first() }.getOrDefault(emptyList())
        val tracks = (local + kept).distinctBy { it.id }
        val localArtistKeys = tracks.associate { ArtistNames.primaryKey(it.artist) to ArtistNames.primary(it.artist) }
        val names = tracks.groupingBy { ArtistNames.primary(it.artist) }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }.filter { !it.startsWith("Artiste inconnu") }.take(LIBRARY_ARTISTS)
        for (name in names) {
            val key = ArtistNames.primaryKey(name)
            val meta = dao.artist(key)
            val stale = meta == null || System.currentTimeMillis() - meta.lastFmFetchedTimestamp > RecommendationConfig.LASTFM_TTL_MS
            if (stale && synchronized(inFlight) { inFlight.add(key) }) {
                try { enrich(key, name, localArtistKeys) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { /* a missing answer is tried at the next run */ }
                finally { synchronized(inFlight) { inFlight.remove(key) } }
                kotlinx.coroutines.delay(300)
            }
        }
    }

    /**
     * The first fill, once the account is connected: the account's top artists and tracks set a starting score on what the library
     * has of them, and its loved songs start liked. Only ever raises a score (a second run changes nothing), and a song the listener
     * has since disliked stays disliked.
     */
    fun bootstrap() {
        if (bootstrapped) return
        scope.launch {
            runCatching {
                val profile = insight.scrobbleProfile() ?: return@launch
                bootstrapped = true
                val tracks = allLibraryTracks()
                if (tracks.isEmpty()) { bootstrapped = false; return@launch }
                val seeds = ScrobbleMatcher.match(tracks, profile.topTracks, profile.lovedTracks).associateBy { it.trackId }
                val byId = tracks.associateBy { it.id }
                val now = System.currentTimeMillis()
                mutex.withLock {
                    seeds.values.forEach { seed ->
                        val t = byId[seed.trackId] ?: return@forEach
                        val fresh = TrackStatsEntity(
                            trackId = t.id, addedTimestamp = if (t.addedAtSec > 0) t.addedAtSec * 1000 else now,
                            artistKey = ArtistNames.primaryKey(t.artist), albumKey = t.albumId.toString(),
                            canonicalKey = TrackIdentity.canonicalKey(t.artist, t.title),
                        )
                        dao.updateStats(fresh) { old ->
                            if (old.isDisliked) old
                            else old.copy(
                                affinityScore = maxOf(old.affinityScore, seed.affinity + if (seed.liked) RecommendationConfig.LIKE else 0.0),
                                isLiked = old.isLiked || seed.liked,
                            )
                        }
                    }
                    val local = tracks.associate { ArtistNames.primaryKey(it.artist) to ArtistNames.primary(it.artist) }
                    profile.topArtists.forEach { (n, plays) ->
                        val k = ArtistNames.key(n)
                        if (k in local) {
                            dao.updateArtist(k, local[k] ?: n) { old ->
                                old.copy(affinityScore = maxOf(old.affinityScore, ScrobbleMatcher.artistAffinity(plays)))
                            }
                        }
                    }
                }
                // The artists the account plays most get their tags and graph now, a few at a time.
                profile.topArtists.take(25).forEach { (n, _) -> listened(n) }
            }
        }
    }

    /** The genres Last.fm gives an artist, when the files' own tags are missing or too wide. */
    suspend fun genresOf(artistKey: String): List<String> =
        dao.artist(artistKey)?.genresJson?.let { runCatching { JSONArray(it) }.getOrNull() }
            ?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
}
