package com.ikko.aura.reco

import com.ikko.aura.data.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

/**
 * Keeps [TrackStatsEntity] and [ArtistMetaEntity] up to date from what the listener does, and feeds the session's memory. Every
 * write is off the main thread and one at a time, and a failed write is dropped: the player never waits on it.
 */
@Singleton
class SmartTracker @Inject constructor(
    private val dao: SmartDao,
    private val enricher: dagger.Lazy<LastFmEnricher>,
    private val acoustics: AcousticBridge,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    val session = SessionContext()
    private var lastHeardTrackId: String? = null
    private var lastHeardEndedAtMs: Long = 0L

    private fun fresh(track: Track, now: Long) = TrackStatsEntity(
        trackId = track.id,
        addedTimestamp = if (track.addedAtSec > 0) track.addedAtSec * 1000 else now,
        artistKey = ArtistNames.primaryKey(track.artist),
        albumKey = track.albumId.toString(),
        canonicalKey = TrackIdentity.canonicalKey(track.artist, track.title),
    )

    private suspend fun statsOf(track: Track, now: Long) =
        (dao.stats(track.id) ?: fresh(track, now)).let { if (it.canonicalKey.isEmpty()) it.copy(canonicalKey = TrackIdentity.canonicalKey(track.artist, track.title)) else it }

    private suspend fun genresOf(artistKey: String): Set<String> =
        dao.artist(artistKey)?.genresJson?.let { runCatching { JSONArray(it) }.getOrNull() }
            ?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()

    /** An artist's score moves with its songs', by [RecommendationConfig.ARTIST_ECHO]. */
    private suspend fun echo(track: Track, artistKey: String, delta: Double, blocked: Boolean? = null) {
        if (artistKey.isEmpty()) return
        val now = System.currentTimeMillis()
        dao.updateArtist(artistKey, ArtistNames.primary(track.artist)) { meta ->
            val kept = AffinityDecay.of(meta.affinityScore, meta.affinityUpdatedAt, now)
            meta.copy(affinityScore = kept + delta * RecommendationConfig.ARTIST_ECHO, affinityUpdatedAt = now, isBlocked = blocked ?: meta.isBlocked)
        }
    }

    /**
     * [track] was left: how much of it was heard, how it was left, whether the listener had started it and whether the queue only
     * reached it by itself ([autoplay]: the automix, a radio).
     */
    fun listenEnded(track: Track, playedMs: Long, durationMs: Long, transition: Transition, manualStart: Boolean, autoplay: Boolean = false) {
        val now = System.currentTimeMillis()
        val event = ListenEvent(playedMs, if (durationMs > 0) durationMs else track.durationMs, transition, manualStart, now, autoplay)
        if (AffinityScorer.isGlance(event)) return
        scope.launch {
            runCatching {
                mutex.withLock {
                    var delta = 0.0
                    val updated = dao.updateStats(fresh(track, now)) { before ->
                        val canonical = if (before.canonicalKey.isEmpty()) before.copy(canonicalKey = TrackIdentity.canonicalKey(track.artist, track.title)) else before
                        val r = AffinityScorer.apply(canonical, event)
                        delta = r.delta
                        r.stats
                    }
                    echo(track, updated.artistKey, delta)
                    session.recordPlay(track.id, updated.artistKey)
                    val verdict = ListenRules.verdict(event.playedMs, event.durationMs, event.transition)
                    val heard = verdict == ListenRules.Verdict.COMPLETED || verdict == ListenRules.Verdict.REPLAY || verdict == ListenRules.Verdict.PARTIAL
                    if (heard) {
                        val prev = lastHeardTrackId
                        val startedAtMs = now - playedMs.coerceAtLeast(0L)
                        if (prev != null && prev != track.id && startedAtMs - lastHeardEndedAtMs < CHAIN_WINDOW_MS) {
                            dao.bumpTransition(prev, track.id, now)
                        }
                        lastHeardTrackId = track.id
                        lastHeardEndedAtMs = now
                    } else {
                        lastHeardTrackId = null
                        lastHeardEndedAtMs = 0L
                    }
                    // What Last.fm says of this artist is fetched in the background, when it is old.
                    enricher.get().listened(track.artist)
                    if (delta <= RecommendationConfig.QUICK_SKIP) {
                        session.recordQuickSkip(genresOf(updated.artistKey))
                        // Left within seconds: this song and, a little, its artist rest for a while.
                        session.recordFastSkip(track.id, updated.artistKey, now)
                    }
                    // A song heard enough to say what the session sounds like.
                    if (playedMs >= RecommendationConfig.QUICK_SKIP_MS) acoustics.of(track.id)?.let { session.recordAcoustics(it.bpm, it.energy) }
                }
            }
        }
    }

    fun liked(track: Track) = write(track) { s, now -> AffinityScorer.liked(s, now) }
    fun unliked(track: Track) = write(track) { s, now -> AffinityScorer.unliked(s, now) }
    fun disliked(track: Track) = write(track) { s, now -> AffinityScorer.disliked(s, now) }

    private fun write(track: Track, change: (TrackStatsEntity, Long) -> AffinityScorer.Result) {
        val now = System.currentTimeMillis()
        scope.launch {
            runCatching {
                mutex.withLock {
                    var delta = 0.0
                    val updated = dao.updateStats(fresh(track, now)) { before ->
                        val canonical = if (before.canonicalKey.isEmpty()) before.copy(canonicalKey = TrackIdentity.canonicalKey(track.artist, track.title)) else before
                        val r = change(canonical, now)
                        delta = r.delta
                        r.stats
                    }
                    echo(track, updated.artistKey, delta)
                }
            }
        }
    }

    /** An artist chosen in the taste picker: a strong start for its affinity, on top of what was learned. */
    fun artistPicked(name: String) {
        scope.launch {
            runCatching {
                mutex.withLock {
                    val key = ArtistNames.key(name)
                    dao.updateArtist(key, name) { meta ->
                        meta.copy(affinityScore = maxOf(meta.affinityScore, PICKED_AFFINITY), affinityUpdatedAt = System.currentTimeMillis(), isBlocked = false)
                    }
                }
                enricher.get().listened(name)
            }
        }
    }

    /** An artist whose album the listener liked, with no song of it known: the artist weighs more for it. */
    fun artistLiked(name: String) {
        scope.launch {
            runCatching {
                mutex.withLock {
                    val key = ArtistNames.key(name)
                    val now = System.currentTimeMillis()
                    dao.updateArtist(key, name) { meta ->
                        meta.copy(affinityScore = maxOf(AffinityDecay.of(meta.affinityScore, meta.affinityUpdatedAt, now), 0.0) + RecommendationConfig.LIKE, affinityUpdatedAt = now, isBlocked = false)
                    }
                }
                enricher.get().listened(name)
            }
        }
    }

    /** An artist blocked (or let back) by the listener. */
    fun artistBlocked(name: String, blocked: Boolean) {
        scope.launch {
            runCatching {
                mutex.withLock {
                    val key = ArtistNames.key(name)
                    dao.updateArtist(key, name) { meta -> meta.copy(isBlocked = blocked) }
                }
                // What Last.fm lists as close to a blocked artist is learned now: it weighs against those artists too.
                if (blocked) enricher.get().listened(name)
            }
        }
    }

    private companion object {
        const val PICKED_AFFINITY = 30.0
        const val CHAIN_WINDOW_MS = 30L * 60_000L
    }
}
