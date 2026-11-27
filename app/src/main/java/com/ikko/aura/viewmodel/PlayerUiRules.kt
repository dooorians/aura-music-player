package com.ikko.aura.viewmodel

import androidx.media3.common.Player

/**
 * Whether the screens show the music as playing (the pause button of the mini player, the moving bars of the song's row).
 *
 * Changing songs replaces the player's queue: for 100 to 250 ms the player is loading the new song, not playing, though nothing was paused. Read as
 * the player says it, the pause button turned into the play button and the bars stopped at each change, then both came back. A player that is
 * loading with the wish to play is still shown as playing; paused by the user, ended or idle it is not.
 */
internal fun shownAsPlaying(isPlaying: Boolean, playWhenReady: Boolean, playbackState: Int): Boolean =
    isPlaying || (playWhenReady && playbackState == Player.STATE_BUFFERING)

/**
 * Asked for a queue while the song that plays is fading out, the player goes on naming that song until the fade is over and the new queue is
 * in. Listened to as it said, the screens went back to the old song for a moment, then to the one asked for. While a song asked for has not
 * arrived (and for [windowMs] at most, in case it never does), what the player names that is not it is stale.
 */
internal class PendingQueueGuard(private val windowMs: Long = WINDOW_MS) {
    private var pendingId: String? = null
    private var askedAtMs = 0L

    /** A queue starting on [trackId] has just been asked for. */
    fun expect(trackId: String, nowMs: Long) {
        pendingId = trackId
        askedAtMs = nowMs
    }

    /** Whether the player naming [mediaId] is only repeating the song it had before the queue asked for. */
    fun isStale(mediaId: String?, nowMs: Long): Boolean {
        val pending = pendingId ?: return false
        if (mediaId == pending) {
            pendingId = null
            return false
        }
        if (nowMs - askedAtMs < windowMs) return true
        pendingId = null
        return false
    }

    /** Whether a newly requested queue is still settling and shouldn't flash a pause state. */
    fun isExpecting(nowMs: Long): Boolean {
        if (pendingId == null) return false
        if (nowMs - askedAtMs < windowMs) return true
        pendingId = null
        return false
    }

    fun clear() {
        pendingId = null
    }

    private companion object {
        const val WINDOW_MS = 3_000L
    }
}

/**
 * The screens read the song playing from a controller that receives the service's state a little late. Pressing "next" a few times a second, the controller
 * named, in between, songs it had already gone past (position 163, then 161, 162, 163; 167, 166, 167): the queue's list stepped back and forth, and the
 * names and the covers were drawn again at every step, one over the other. After a press on "next" a position behind the one shown is one of those late
 * pictures, not a request: it is let go (for [windowMs] after the last press, so that a screen that is really behind is corrected afterwards), unless something
 * else was asked for since (a row of the queue, a new queue), or the queue goes round from its last song to its first.
 *
 * The same, the other way, for "previous": a position ahead of the one shown is a late picture (and the queue goes round from its first song to its last).
 */
internal class SkipRegressionGuard(private val windowMs: Long = WINDOW_MS) {
    private var pressedAtMs = NONE
    private var direction = 0

    fun pressedNext(nowMs: Long) {
        pressedAtMs = nowMs
        direction = 1
    }

    /** A press on "previous" that takes the player to the song before (one that only starts the song again moves nothing, and is [pressedOther]). */
    fun pressedPrevious(nowMs: Long) {
        pressedAtMs = nowMs
        direction = -1
    }

    /** Something that may take the player somewhere else was asked for. */
    fun pressedOther() {
        pressedAtMs = NONE
        direction = 0
    }

    fun isStale(newIndex: Int, shownIndex: Int, lastIndex: Int, nowMs: Long): Boolean {
        if (pressedAtMs == NONE || nowMs - pressedAtMs >= windowMs) return false
        return when (direction) {
            1 -> newIndex < shownIndex && !(shownIndex == lastIndex && newIndex == 0)
            -1 -> newIndex > shownIndex && !(shownIndex == 0 && newIndex == lastIndex)
            else -> false
        }
    }

    private companion object {
        const val NONE = Long.MIN_VALUE
        const val WINDOW_MS = 1_500L
    }
}
