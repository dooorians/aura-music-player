package com.ikko.aura.reco

/** The one set of thresholds that says what a listen was: both the song's score and the listening history read it. Pure. */
object ListenRules {
    const val GLANCE_MS = 1_500L
    const val LONG_ENOUGH_UNKNOWN_MS = 60_000L

    enum class Verdict { REPLAY, COMPLETED, PARTIAL, SKIPPED, SKIPPED_QUICK, SKIPPED_INSTANT, INTERRUPTED, GLANCE }

    /** [playedMs] of a song [durationMs] long (<= 0 when the length is unknown), left by [transition]. */
    fun verdict(playedMs: Long, durationMs: Long, transition: Transition): Verdict {
        val c = RecommendationConfig
        val known = durationMs > 0
        val fraction = if (known) (playedMs.toDouble() / durationMs).coerceIn(0.0, 1.0) else 0.0
        return when {
            transition == Transition.REPEAT -> Verdict.REPLAY
            known && fraction >= c.COMPLETED_FRACTION -> Verdict.COMPLETED
            transition == Transition.AUTO -> if (!known || fraction >= c.PARTIAL_FRACTION) Verdict.COMPLETED else Verdict.INTERRUPTED
            known && fraction >= c.PARTIAL_FRACTION -> Verdict.PARTIAL
            !known && playedMs >= LONG_ENOUGH_UNKNOWN_MS -> Verdict.PARTIAL
            // A replaced queue or an unknown cause is never held against the song.
            transition != Transition.USER_SKIP -> if (playedMs < GLANCE_MS) Verdict.GLANCE else Verdict.INTERRUPTED
            playedMs < c.INSTANT_SKIP_MS -> Verdict.SKIPPED_INSTANT
            playedMs < c.QUICK_SKIP_MS -> Verdict.SKIPPED_QUICK
            else -> Verdict.SKIPPED
        }
    }

    /** What reco_listens.outcome holds; null for a glance, which is not written. */
    fun outcome(verdict: Verdict): Outcome? = when (verdict) {
        Verdict.REPLAY, Verdict.COMPLETED -> Outcome.COMPLETED
        Verdict.PARTIAL -> Outcome.PARTIAL
        Verdict.SKIPPED -> Outcome.SKIPPED
        Verdict.SKIPPED_QUICK, Verdict.SKIPPED_INSTANT -> Outcome.SKIPPED_EARLY
        Verdict.INTERRUPTED -> Outcome.INTERRUPTED
        Verdict.GLANCE -> null
    }
}
