package com.ikko.aura.player

/**
 * When the notification of the playback is built again. Skipping a few songs a second asked for one at every song, and each one holds the main
 * thread for 20 to 70 ms (the notification is built, its cover is copied to the system, which answers when it has done): the screen lost a quarter of its
 * frames. The first goes at once; the ones that follow within [GAP_MS] are merged into a single one, made when the gap has passed, with what is
 * known then.
 */
internal object NotificationBurst {
    const val GAP_MS = 600L

    /** How long to wait before an update asked for at [nowMs], the last having been made at [lastMs] (0 when none was). */
    fun waitMs(nowMs: Long, lastMs: Long, gapMs: Long = GAP_MS): Long {
        if (lastMs == 0L) return 0L
        return (gapMs - (nowMs - lastMs)).coerceIn(0L, gapMs)
    }
}
