package com.ikko.aura.player

/** Time actually played, on a monotonic clock. Not thread-safe: the player's thread only. */
class ListenClock {
    private var accumulatedMs = 0L
    private var playingSinceMs: Long? = null

    fun reset() {
        accumulatedMs = 0L
        playingSinceMs = null
    }

    fun playing(nowMs: Long) {
        if (playingSinceMs == null) {
            playingSinceMs = nowMs
        }
    }

    fun paused(nowMs: Long) {
        val since = playingSinceMs ?: return
        accumulatedMs += (nowMs - since).coerceAtLeast(0L)
        playingSinceMs = null
    }

    fun listenedMs(nowMs: Long): Long {
        val active = playingSinceMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L
        return accumulatedMs + active
    }
}
