package com.ikko.aura.reco

/** How the player left a song, as far as the app can tell. */
enum class Transition {
    /** It played to its end and the next one started. */
    AUTO,
    /** The listener moved on (next, or a tap on another song of the queue). */
    USER_SKIP,
    /** Another queue was started: the song was not rejected, it was put aside. */
    QUEUE_REPLACED,
    /** It started again (repeat one). */
    REPEAT,
    /** The player did not say. */
    UNKNOWN,
}

/** Who chose the song: the listener's own tap, a queue they built or started, or the app's automix / radio. */
enum class PlayOrigin { MANUAL, QUEUE, AUTOPLAY;
    companion object {
        fun of(manualStart: Boolean, autoplay: Boolean) = when {
            manualStart -> MANUAL
            autoplay -> AUTOPLAY
            else -> QUEUE
        }
    }
}

/** Tells a rejection from an interruption, and a listen from a glance. */
object ListenClassifier {

    fun classify(playedMs: Long, durationMs: Long, transition: Transition): Outcome =
        ListenRules.outcome(ListenRules.verdict(playedMs, durationMs, transition)) ?: Outcome.INTERRUPTED
}
