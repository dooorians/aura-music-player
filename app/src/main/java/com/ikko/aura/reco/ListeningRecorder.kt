package com.ikko.aura.reco

import android.net.Uri
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Track
import com.ikko.aura.player.ListenEnded
import com.ikko.aura.player.ListenSink
import com.ikko.aura.source.ytm.YtmLibrary
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Writes what was heard: one row per song left, with how much of it was played and how it was left. Kept on the
 * device; a failed write is dropped, never a reason for the player to stutter.
 */
@Singleton
class ListeningRecorder @Inject constructor(
    private val dao: RecoDao,
    private val lastFm: dagger.Lazy<com.ikko.aura.lastfm.LastFm>,
    private val listenBrainz: dagger.Lazy<com.ikko.aura.listenbrainz.ListenBrainz>,
    private val smart: SmartTracker,
    private val musicRepository: MusicRepository,
    private val ytmLibrary: YtmLibrary,
) : ListenSink {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val written = AtomicInteger()
    private var nowPlayingJob: Job? = null

    private suspend fun resolveTrack(mediaId: String, title: String, artist: String, album: String, durationMs: Long = 0L): Track {
        val local = musicRepository.tracks.value.firstOrNull { it.id == mediaId }
        if (local != null) return if (local.durationMs <= 0L && durationMs > 0L) local.copy(durationMs = durationMs) else local
        // Direct PK lookup (0.05 ms) instead of ytmLibrary.known() which loaded 1,500 rows + 5 Flows on every skip.
        val streamed = runCatching { ytmLibrary.findById(mediaId) }.getOrNull()
        if (streamed != null) return if (streamed.durationMs <= 0L && durationMs > 0L) streamed.copy(durationMs = durationMs) else streamed
        return Track(
            id = mediaId,
            title = title,
            artist = artist,
            album = album,
            albumId = 0L,
            artistId = 0L,
            durationMs = durationMs,
            contentUri = Uri.EMPTY,
            artworkUri = null,
        )
    }

    override fun started(mediaId: String, title: String, artist: String, album: String) {
        // Debounce now-playing scrobble notifications so rapid track skips don't flood HTTP/TLS sockets.
        nowPlayingJob?.cancel()
        nowPlayingJob = scope.launch {
            delay(NOW_PLAYING_DEBOUNCE_MS)
            runCatching { songStarted(resolveTrack(mediaId, title, artist, album)) }
        }
    }

    override fun ended(event: ListenEnded) {
        scope.launch {
            runCatching {
                val track = resolveTrack(event.mediaId, event.title, event.artist, event.album, event.durationMs)
                songLeft(
                    track = track,
                    playedMs = event.listenedMs,
                    durationMs = event.durationMs,
                    transition = event.transition,
                    context = event.context,
                    manualStart = event.origin == PlayOrigin.MANUAL,
                    autoplay = event.origin == PlayOrigin.AUTOPLAY,
                )
            }
        }
    }

    /** [context] is the [RecoKind.key] of the playlist the song was played from, if it was. */
    fun songLeft(track: Track, playedMs: Long, durationMs: Long, transition: Transition, context: String?, manualStart: Boolean = false, autoplay: Boolean = false) {
        smart.listenEnded(track, playedMs, durationMs, transition, manualStart, autoplay)
        // The same moment is a scrobble, when Last.fm is connected and the song was heard enough.
        val startedAtMs = System.currentTimeMillis() - playedMs
        lastFm.get().songLeft(track, playedMs, durationMs, startedAtMs)
        // And on ListenBrainz, when that is connected too.
        listenBrainz.get().songLeft(track, playedMs, durationMs, startedAtMs)
        val effectiveDuration = if (durationMs > 0) durationMs else track.durationMs
        val outcome = ListenRules.outcome(ListenRules.verdict(playedMs, effectiveDuration, transition)) ?: return
        scope.launch {
            runCatching {
                dao.insertListen(
                    ListenEntity(
                        trackId = track.id, title = track.title, artist = track.artist, album = track.album, year = track.year,
                        durationMs = effectiveDuration, playedMs = playedMs,
                        outcome = outcome.name, endedAtMs = System.currentTimeMillis(), context = context, extra = "",
                        origin = PlayOrigin.of(manualStart, autoplay).name,
                    ),
                )
                if (written.incrementAndGet() % PRUNE_EVERY == 0) dao.pruneListens(KEEP)
            }
        }
    }

    /** A song has begun: Last.fm and ListenBrainz show it as playing. */
    fun songStarted(track: Track) {
        lastFm.get().nowPlaying(track)
        listenBrainz.get().nowPlaying(track)
    }

    private companion object {
        const val PRUNE_EVERY = 200
        const val KEEP = 6_000
        const val NOW_PLAYING_DEBOUNCE_MS = 2_000L
    }
}
