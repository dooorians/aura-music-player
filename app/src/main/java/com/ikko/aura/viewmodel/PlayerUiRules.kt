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

    private companion object {
        const val WINDOW_MS = 3_000L
    }
}
