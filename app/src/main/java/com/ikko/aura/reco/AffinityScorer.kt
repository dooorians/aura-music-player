package com.ikko.aura.reco

import java.time.Instant
import java.time.ZoneId
import kotlin.math.pow

/** What happened to a song when it was left. */
data class ListenEvent(
    val playedMs: Long,
    val durationMs: Long,
    val transition: Transition,
    /** The listener started it (a tap), as opposed to the queue reaching it. */
    val manualStart: Boolean,
    val atMs: Long,
    /** The queue reached it by itself (the automix, a radio): a complete listen then says little of the listener's taste. */
    val autoplay: Boolean = false,
) {
    val origin: PlayOrigin get() = PlayOrigin.of(manualStart, autoplay)
}

/** The bands of the day plays are counted in. */
enum class DayPart { MORNING, AFTERNOON, EVENING, NIGHT;
    companion object {
        /** 05:00-11:59 morning, 12:00-17:59 afternoon, 18:00-22:59 evening, 23:00-04:59 night. */
        fun of(hour: Int) = when (hour) { in 5..11 -> MORNING; in 12..17 -> AFTERNOON; in 18..22 -> EVENING; else -> NIGHT }
        fun at(ms: Long, zone: ZoneId = ZoneId.systemDefault()) = of(Instant.ofEpochMilli(ms).atZone(zone).hour)
    }
}

/** How a score fades with the time since it was last fed. */
object AffinityDecay {
    private const val DAY_MS = 86_400_000.0

    /** 1.0 when never fed (nothing to fade) or fed just now; 0.5 after one half-life. */
    fun factor(sinceMs: Long, nowMs: Long): Double {
        if (sinceMs <= 0L || nowMs <= sinceMs) return 1.0
        return 0.5.pow((nowMs - sinceMs) / DAY_MS / RecommendationConfig.AFFINITY_HALF_LIFE_DAYS)
    }

    fun of(score: Double, sinceMs: Long, nowMs: Long): Double = score * factor(sinceMs, nowMs)
}

/** The scale of [RecommendationConfig] applied to one listen. Pure. */
object AffinityScorer {

    class Result(val stats: TrackStatsEntity, val delta: Double)

    fun isGlance(e: ListenEvent): Boolean =
        ListenRules.verdict(e.playedMs, e.durationMs, e.transition) == ListenRules.Verdict.GLANCE

    fun apply(before: TrackStatsEntity, e: ListenEvent, zone: ZoneId = ZoneId.systemDefault()): Result {
        val verdict = ListenRules.verdict(e.playedMs, e.durationMs, e.transition)
        if (verdict == ListenRules.Verdict.GLANCE) return Result(before, 0.0)
        // What was earned long ago has faded by now: the new listen adds to what is left of it.
        var s = before.copy(affinityScore = AffinityDecay.of(before.affinityScore, before.scoreClock, e.atMs))
        var delta = 0.0
        when (verdict) {
            ListenRules.Verdict.REPLAY -> {
                delta += RecommendationConfig.REPLAY
                s = s.copy(replayCount = s.replayCount + 1, completedCount = s.completedCount + 1, consecutiveSkips = 0)
            }
            ListenRules.Verdict.COMPLETED -> {
                delta += if (e.origin == PlayOrigin.AUTOPLAY) RecommendationConfig.COMPLETED_AUTOPLAY else RecommendationConfig.COMPLETED
                if (e.origin == PlayOrigin.MANUAL) delta += RecommendationConfig.MANUAL_COMPLETED
                s = s.copy(completedCount = s.completedCount + 1, consecutiveSkips = 0)
            }
            ListenRules.Verdict.PARTIAL -> delta += RecommendationConfig.PARTIAL
            ListenRules.Verdict.SKIPPED_INSTANT -> {
                delta += RecommendationConfig.INSTANT_SKIP
                s = s.copy(earlySkipCount = s.earlySkipCount + 1, consecutiveSkips = s.consecutiveSkips + 1)
            }
            ListenRules.Verdict.SKIPPED_QUICK -> {
                delta += RecommendationConfig.QUICK_SKIP
                s = s.copy(earlySkipCount = s.earlySkipCount + 1, consecutiveSkips = s.consecutiveSkips + 1)
            }
            ListenRules.Verdict.SKIPPED, ListenRules.Verdict.INTERRUPTED, ListenRules.Verdict.GLANCE -> Unit
        }
        val heardPart = verdict == ListenRules.Verdict.REPLAY || verdict == ListenRules.Verdict.COMPLETED || verdict == ListenRules.Verdict.PARTIAL
        if (e.manualStart && (delta >= 0.0 || heardPart)) {
            delta += RecommendationConfig.MANUAL_START
            s = s.copy(manualStartCount = s.manualStartCount + 1)
        }
        s = s.copy(playCount = s.playCount + 1, lastPlayedTimestamp = e.atMs, affinityAtMs = e.atMs)
        s = when (DayPart.at(e.atMs, zone)) {
            DayPart.MORNING -> s.copy(playsMorning = s.playsMorning + 1)
            DayPart.AFTERNOON -> s.copy(playsAfternoon = s.playsAfternoon + 1)
            DayPart.EVENING -> s.copy(playsEvening = s.playsEvening + 1)
            DayPart.NIGHT -> s.copy(playsNight = s.playsNight + 1)
        }
        val day = java.time.Instant.ofEpochMilli(e.atMs).atZone(zone).dayOfWeek
        val weekend = day == java.time.DayOfWeek.SATURDAY || day == java.time.DayOfWeek.SUNDAY
        s = if (weekend) s.copy(playsWeekend = s.playsWeekend + 1) else s.copy(playsWeekday = s.playsWeekday + 1)
        return Result(s.copy(affinityScore = s.affinityScore + delta), delta)
    }

    /** A like: a fixed bonus, and the song is no longer a dislike. */
    fun liked(before: TrackStatsEntity, nowMs: Long = before.scoreClock): Result {
        val current = AffinityDecay.of(before.affinityScore, before.scoreClock, nowMs)
        return Result(
            before.copy(isLiked = true, isDisliked = false, affinityScore = current + RecommendationConfig.LIKE, consecutiveSkips = 0, affinityAtMs = nowMs),
            RecommendationConfig.LIKE,
        )
    }

    fun unliked(before: TrackStatsEntity, nowMs: Long = before.scoreClock): Result {
        val current = AffinityDecay.of(before.affinityScore, before.scoreClock, nowMs)
        return Result(
            before.copy(isLiked = false, affinityScore = current - RecommendationConfig.LIKE, affinityAtMs = nowMs),
            -RecommendationConfig.LIKE,
        )
    }

    /** "Je n'aime pas": out of the proposals, and what the song had earned is taken back. */
    fun disliked(before: TrackStatsEntity, nowMs: Long = before.scoreClock): Result {
        val current = AffinityDecay.of(before.affinityScore, before.scoreClock, nowMs)
        return Result(
            before.copy(isDisliked = true, isLiked = false, affinityScore = minOf(current, 0.0) + RecommendationConfig.INSTANT_SKIP, affinityAtMs = nowMs),
            RecommendationConfig.INSTANT_SKIP,
        )
    }
}
