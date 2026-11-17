package com.ikko.aura.reco

/** Every weight and threshold of the smart recommendations, in one place. */
object RecommendationConfig {
    // --- affinity scale (what one event adds to a song's score) ---
    const val MANUAL_START = 3.0
    const val LIKE = 15.0
    const val REPLAY = 2.5
    const val COMPLETED = 1.0
    /** A song the queue reached by itself (the automix, a radio): heard to the end, it only holds its score, it is not a vote. */
    const val COMPLETED_AUTOPLAY = 0.3
    /** A song the listener went and chose (a tap), heard to the end: the clearest "yes". On top of [MANUAL_START]. */
    const val MANUAL_COMPLETED = 2.0
    const val PARTIAL = 0.2
    const val QUICK_SKIP = -1.5
    const val INSTANT_SKIP = -2.5
    /** Share of a song's change that reaches its artist. */
    const val ARTIST_ECHO = 0.3
    /** What was loved fades when it is not played: a score loses half of itself after this many days without a listen. */
    const val AFFINITY_HALF_LIFE_DAYS = 150.0

    const val COMPLETED_FRACTION = 0.8
    const val PARTIAL_FRACTION = 0.3
    const val INSTANT_SKIP_MS = 5_000L
    const val QUICK_SKIP_MS = 15_000L
    /** This many skips in a row, without a complete listen, take a song out. */
    const val MAX_CONSECUTIVE_SKIPS = 5
    /** The exile of [MAX_CONSECUTIVE_SKIPS] lasts this long from the last time the song was left: a mood passes, the song comes back. */
    const val SKIP_EXILE_MS = 60L * 86_400_000L

    // --- session ---
    const val SESSION_TRACKS = 50
    const val SESSION_ARTISTS = 3
    /** How many analysed songs the session keeps to know its rhythm. */
    const val SESSION_ACOUSTICS = 6
    /** Two quick skips (under [QUICK_SKIP_MS]) that share a genre put it aside for the session. */
    const val MOMENTUM_SKIPS = 2
    /** A song left within [QUICK_SKIP_MS] does not come back for this long, and its artist is set back for as long. */
    const val FAST_SKIP_COOLDOWN_MS = 30L * 60_000L
    const val FAST_SKIP_ARTIST_PENALTY = 20.0
    /** An artist played within the last [ARTIST_COOLDOWN_WINDOW] songs costs [ARTIST_COOLDOWN_BASE] * (2^weight - 1), weight fading by [ARTIST_COOLDOWN_DECAY] per song. */
    const val ARTIST_COOLDOWN_WINDOW = 20
    const val ARTIST_COOLDOWN_BASE = 6.0
    const val ARTIST_COOLDOWN_DECAY = 0.9
    const val ARTIST_COOLDOWN_MAX = 60.0
    /** The acoustic profile of the session is only trusted from this many analysed songs. */
    const val COHERENCE_MIN_SAMPLES = 3
    /** The session's tempo counts as settled when the last songs stay within this many BPM of each other. */
    const val COHERENCE_SETTLED_BPM_SPREAD = 25.0
    const val COHERENCE_BPM_TOLERANCE = 12.0
    const val COHERENCE_BPM_PENALTY_PER = 1.2
    /** The energy counts as settled when the last songs stay within this share of their mean. */
    const val COHERENCE_SETTLED_ENERGY_SPREAD = 0.35
    const val COHERENCE_ENERGY_PENALTY = 15.0
    const val COHERENCE_MAX = 30.0

    // --- phase 1: hard filter ---
    const val RECENT_PLAY_MS = 24L * 3_600_000L
    /** With fewer artists than this, the last artists played are not set aside. */
    const val MIN_ARTISTS_FOR_ARTIST_FILTER = 5

    // --- phase 2: score ---
    const val AFFINITY_KNEE = 20.0
    const val W_TRACK = 0.35
    const val W_ARTIST_ALBUM = 0.15
    const val W_CONTEXT = 30.0
    const val W_HOUR = 10.0
    /** Weekday vs weekend is a weaker habit signal than the hour of day. */
    const val W_WEEK = 5.0
    /** Habits (hour, weekday) and completion are shrunk toward what is expected by chance with this many imaginary plays: one listen proves nothing. */
    const val SMOOTHING_PLAYS = 4.0
    const val COMPLETION_PRIOR = 0.7
    const val COMPLETION_PRIOR_PLAYS = 3.0
    const val WEEKDAY_SHARE = 5.0 / 7.0
    const val CTX_LASTFM = 0.35
    const val CTX_PLAYLIST = 0.25
    const val CTX_GENRE = 0.20
    const val CTX_CHAINED = 0.20
    const val ARTIST_PART = 0.7
    const val ALBUM_PART = 0.3
    const val LIKE_BONUS = 15.0
    const val REDISCOVERY_BONUS = 8.0
    const val REDISCOVERY_AFTER_MS = 30L * 86_400_000L
    const val REDISCOVERY_COMPLETION = 0.75
    const val NEW_BONUS = 6.0
    const val NEW_MAX_PLAYS = 3
    const val NEW_WITHIN_MS = 14L * 86_400_000L
    const val RECENT_PENALTY_DAYS = 3.0
    const val RECENT_PENALTY_PER_DAY = 5.0
    /** What is loved (affinity) is not what is fresh (availability): a song just heard keeps this share of its long-term score, the rest comes back with the hours. */
    const val MIN_AVAILABILITY = 0.5
    const val AVAILABILITY_HOURS = 12.0
    const val SESSION_GENRE_PENALTY = 25.0
    /** An artist Last.fm lists as close to one the listener blocked: it is much less likely to please. */
    const val BLOCKED_NEIGHBOR_PENALTY = 30.0

    /**
     * Skip rate, smoothed: (early skips + [SKIP_PRIOR]·[SKIP_PRIOR_PLAYS]) / (plays + [SKIP_PRIOR_PLAYS]). What it is above the prior costs
     * [W_SKIP_RATE] per unit: a song left early four times out of five is set back, one left once in ten plays is not.
     */
    const val W_SKIP_RATE = 6.0
    const val SKIP_PRIOR = 0.15
    const val SKIP_PRIOR_PLAYS = 4.0
    /**
     * Cold start: a song never played inherits what its styles earned, the mean affinity of the songs of each of its genres (shrunk toward zero with
     * [COLD_GENRE_SHRINK] imaginary songs), times [W_COLD_START]. Clamped to [COLD_GENRE_MIN]..[COLD_GENRE_MAX] affinity points.
     */
    const val W_COLD_START = 0.35
    const val COLD_GENRE_SHRINK = 5.0
    const val COLD_GENRE_MIN = -10.0
    const val COLD_GENRE_MAX = 18.0
    /**
     * Serendipity: an upper-confidence bonus for what was rarely heard, [W_UCB] · √(ln(1 + plays of the library) / (1 + plays of the song)),
     * capped at [UCB_MAX]: the less a song was heard, the less is known of it, and the more a listen of it teaches.
     */
    const val W_UCB = 1.5
    const val UCB_MAX = 5.0
    /**
     * Transition from the song playing to the next one: [W_TRANSITION_TEMPO] · (tempo affinity − ½) (see [Tempo], half and double time included),
     * [W_TRANSITION_ENERGY] · (energy fit − ½). A side whose tempo or energy is unknown adds exactly nothing.
     */
    const val W_TRANSITION_TEMPO = 8.0
    const val W_TRANSITION_ENERGY = 4.0
    /** Two energies whose relative gap is this share keep e⁻¹ of their fit. */
    const val TRANSITION_ENERGY_SIGMA = 0.35

    // --- phase 3: distribution ---
    const val SHARE_EXPLOIT = 0.70
    const val SHARE_EXPLORE = 0.20
    /** One genre's ceiling in the queue: once a genre passes this share of what is picked, it is set aside. */
    const val MAX_GENRE_SHARE = 0.40
    /** Below this completion rate, with this many plays and no like, a song leaves the exploit pool. */
    const val LOW_ENGAGEMENT_PLAYS = 3
    const val LOW_ENGAGEMENT_COMPLETION = 0.40
    const val POOL_SIZE = 15
    const val EXPLORE_MAX_PLAYS = 5
    const val EXPLORE_TOP_SHARE = 0.20
    const val GEM_AFTER_MS = 30L * 86_400_000L
    const val GEM_MIN_AFFINITY = 5.0

    // --- phase 4: draw ---
    /** Softmax temperature: low sticks to the best, high flattens the draw. */
    const val TEMPERATURE = 4.0

    // --- queue ---
    const val REFILL_BELOW = 3
    const val REFILL_COUNT = 5
    /** Share of a refill that may come from streaming sources when Automix is on and the network is there. */
    const val STREAM_SHARE = 0.3

    // --- Last.fm graph ---
    const val LASTFM_TTL_MS = 30L * 86_400_000L
}
