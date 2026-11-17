package com.ikko.aura.player

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.ikko.aura.reco.PlayOrigin
import com.ikko.aura.reco.Transition

data class ListenEnded(
    val mediaId: String,
    val title: String,
    val artist: String,
    val album: String,
    val listenedMs: Long,
    val durationMs: Long,
    val transition: Transition,
    val origin: PlayOrigin,
    val context: String?,
)

interface ListenSink {
    fun started(mediaId: String, title: String, artist: String, album: String)
    fun ended(event: ListenEnded)
}

object ListenExtras {
    const val ORIGIN = "listen.origin"
    const val CONTEXT = "listen.context"
}

class ListeningSessionTracker(
    private val sink: ListenSink,
    private val elapsedMs: () -> Long = SystemClock::elapsedRealtime,
) : Player.Listener {

    private val clock = ListenClock()
    private var player: Player? = null
    private var trackedId: String? = null
    private var trackedTitle: String = ""
    private var trackedArtist: String = ""
    private var trackedAlbum: String = ""
    private var trackedDurationMs: Long = 0L
    private var trackedOrigin: PlayOrigin = PlayOrigin.QUEUE
    private var trackedContext: String? = null

    /** [handoff]: the crossfade moved the session to [next]; the song on the previous player ended on its own. */
    fun attach(next: Player, handoff: Boolean) {
        player?.removeListener(this)
        if (handoff) {
            closeCurrent(Transition.AUTO)
        }
        player = next
        next.addListener(this)
        val current = next.currentMediaItem
        if (current != null && current.mediaId != trackedId) {
            beginTracking(current, next)
        } else if (current != null && next.isPlaying) {
            clock.playing(elapsedMs())
        }
    }

    fun release() {
        player?.removeListener(this)
        closeCurrent(Transition.UNKNOWN)
        player = null
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (trackedId == null) {
            val p = player ?: return
            val current = p.currentMediaItem ?: return
            beginTracking(current, p)
            return
        }
        if (isPlaying) clock.playing(elapsedMs()) else clock.paused(elapsedMs())
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) {
            val dur = player?.duration ?: return
            if (dur > 0L && dur != C.TIME_UNSET) {
                trackedDurationMs = dur
            }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && mediaItem != null && mediaItem.mediaId == trackedId) {
            return
        }
        val transition = when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> Transition.AUTO
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> Transition.USER_SKIP
            Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> Transition.QUEUE_REPLACED
            Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> Transition.REPEAT
            else -> Transition.UNKNOWN
        }
        closeCurrent(transition)
        val p = player
        if (mediaItem != null && p != null) {
            beginTracking(mediaItem, p)
        }
    }

    private fun beginTracking(item: MediaItem, p: Player) {
        val id = item.mediaId.takeIf { it.isNotEmpty() } ?: return
        val meta = item.mediaMetadata
        val extras = meta.extras
        trackedId = id
        trackedTitle = meta.title?.toString().orEmpty()
        trackedArtist = meta.artist?.toString().orEmpty()
        trackedAlbum = meta.albumTitle?.toString().orEmpty()
        val dur = p.duration
        trackedDurationMs = if (dur > 0L && dur != C.TIME_UNSET) dur else 0L
        trackedOrigin = extras?.getString(ListenExtras.ORIGIN)?.let { name ->
            runCatching { PlayOrigin.valueOf(name) }.getOrNull()
        } ?: PlayOrigin.QUEUE
        trackedContext = extras?.getString(ListenExtras.CONTEXT)
        clock.reset()
        if (p.isPlaying) clock.playing(elapsedMs())
        sink.started(id, trackedTitle, trackedArtist, trackedAlbum)
    }

    private fun closeCurrent(transition: Transition) {
        val id = trackedId ?: return
        val now = elapsedMs()
        val listened = clock.listenedMs(now)
        val dur = trackedDurationMs.takeIf { it > 0L }
            ?: player?.duration?.takeIf { it > 0L && it != C.TIME_UNSET }
            ?: 0L
        val event = ListenEnded(
            mediaId = id,
            title = trackedTitle,
            artist = trackedArtist,
            album = trackedAlbum,
            listenedMs = listened,
            durationMs = dur,
            transition = transition,
            origin = trackedOrigin,
            context = trackedContext,
        )
        trackedId = null
        clock.reset()
        sink.ended(event)
    }
}
