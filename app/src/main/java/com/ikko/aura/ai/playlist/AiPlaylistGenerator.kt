package com.ikko.aura.ai.playlist

import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.Diversifier
import com.ikko.aura.reco.GenreNormalizer
import com.ikko.aura.reco.PlaylistSequencer
import com.ikko.aura.reco.SeqItem
import com.ikko.aura.reco.Tempo
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.tanh

/** Where the generator reads the library from: Room and the media index on a phone, lists in tests. */
interface AiTrackSource {
    /** The songs of the library. */
    suspend fun library(): List<Track>
    /** [AiPlaylistDao.candidates] for [query]. */
    suspend fun rows(query: TrackQuery): List<AiTrackRow>
    /** [AiPlaylistDao.refusedIds]. */
    suspend fun refused(): Set<String>
    /** [AiPlaylistDao.taggedIds]. */
    suspend fun tagged(): Set<String>
    /** The styles of the artists, by artist key (a JSON array of strings): what a song with no file tags is placed by. */
    suspend fun artistGenres(): Map<String, String> = emptyMap()
    /** The songs the recommendations propose (from the sources, not in the library): offered when the listener asks for them. */
    suspend fun recommended(): List<Track> = emptyList()
}

sealed interface AiPlaylistOutcome {
    data class Ready(val tracks: List<Track>, val totalDurationMs: Long, val plan: AiPlaylistPlan) : AiPlaylistOutcome
    data class NoMatch(val plan: AiPlaylistPlan) : AiPlaylistOutcome
    data object LibraryEmpty : AiPlaylistOutcome
}

/**
 * From an intent to a playlist of the listener's own songs, in four steps:
 *  1. the database is asked for the songs whose tempo fits ([AiPlaylistPlanner] decides the windows); refused genres are
 *     removed, and the asked-for genres kept, from what the files, the stats and the artists' tags say;
 *  2. too few songs (fewer than [MIN_TRACKS], or than the library has), and the constraints are loosened one step at a
 *     time ([AiPlaylistPlanner.relax]): a wider tempo, then any genre, then any tempo. Refused genres never come back;
 *  3. each song is weighed (genre, tempo, energy, the listener's taste) and the set is chosen by MMR ([Diversifier]):
 *     the best songs, but a second song of an artist or an album must beat a song of someone else. The set stops at the
 *     length asked for;
 *  4. the set is ordered by the app's sequencer ([PlaylistSequencer]): the energy follows the plan's arc, tempos follow
 *     each other (half and double time included), and an artist never comes back within three songs.
 */
class AiPlaylistGenerator(private val source: AiTrackSource) {

    private class Candidate(
        val track: Track,
        val bpm: Double?,
        val energy: Double?,
        val genres: List<String>,
        val affinity: Double,
        val liked: Boolean,
        val plays: Int,
    ) {
        val artistKey: String = ArtistNames.primaryKey(track.artist)
        val albumKey: String = if (track.album.isBlank()) "" else ArtistNames.key(track.album) + "|" + artistKey
        var relevance = 0.0
    }

    suspend fun generate(intent: PlaylistIntent, seed: String = "", includeRecommended: Boolean = false): AiPlaylistOutcome {
        val job = currentCoroutineContext()[Job]
        val cancel = { job?.ensureActive(); Unit }
        val library = source.library()
        // What the recommendations propose, when asked: songs the listener does not have, drawn on their taste. Never what they refused.
        val offered = if (includeRecommended) source.recommended().filter { r -> library.none { it.id == r.id } } else emptyList()
        if (library.isEmpty() && offered.isEmpty()) return AiPlaylistOutcome.LibraryEmpty
        val byId = (library + offered).associateBy { it.id }
        val offeredIds = offered.mapTo(HashSet()) { it.id }
        val refused = source.refused()
        val tagged = source.tagged()
        val artistStyles = source.artistGenres()
        val genreKeys = HashMap<String, String>()
        val artistGenres = HashMap<String, List<String>>()
        val needed = minOf(MIN_TRACKS, library.count { it.id !in refused }.coerceAtLeast(1))

        val normSeed = RequestReader.normalize(seed)
        val requestedArtists = HashSet<String>()
        val excludedArtists = HashSet<String>()
        if (normSeed.isNotEmpty() && normSeed != "seed") {
            val allTracks = library + offered
            val namesByKey = HashMap<String, MutableSet<String>>()
            for (t in allTracks) {
                val pKey = ArtistNames.primaryKey(t.artist)
                if (pKey.isNotEmpty()) {
                    namesByKey.getOrPut(pKey) { LinkedHashSet() } += ArtistNames.primary(t.artist)
                    for (part in ArtistNames.split(t.artist)) {
                        if (part.isNotBlank()) namesByKey.getOrPut(pKey) { LinkedHashSet() } += part
                    }
                }
            }
            for ((aKey, names) in namesByKey) {
                for (rawName in names) {
                    val n = RequestReader.normalize(rawName)
                    if (n.length < 3 || n in PROMPT_STOP_WORDS) continue
                    val match = RequestReader.findPhrase(normSeed, n)
                    if (match != null) {
                        if (RequestReader.negated(normSeed, match.range.first)) excludedArtists += aKey else requestedArtists += aKey
                    }
                }
            }
            requestedArtists.removeAll(excludedArtists)
        }

        var plan = AiPlaylistPlanner.plan(intent)
        var pool: List<Candidate>
        while (true) {
            currentCoroutineContext().ensureActive()
            val rows = source.rows(plan.query)
            val fromRows = rows.mapNotNull { r ->
                val t = byId[r.trackId] ?: return@mapNotNull null
                if (t.id in refused) return@mapNotNull null
                val pKey = ArtistNames.primaryKey(t.artist)
                Candidate(
                    track = t,
                    bpm = Tempo.sanitize(r.bpm),
                    energy = energyOf(r.replayGainDb),
                    genres = genresOf(r, artistStyles[pKey], genreKeys, artistGenres),
                    affinity = r.affinity,
                    liked = r.liked,
                    plays = r.playCount,
                )
            }
            // Songs whose file has not been read yet: unknown tempo and genre, which no tempo window refuses.
            // Their artist's style, when the app knows it, places them (a song downloaded from a source has no tags of its own).
            val unread = library.filter { it.id !in tagged && it.id !in refused }.map {
                val styles = artistStyles[ArtistNames.primaryKey(it.artist)]
                val genres = styles?.let { json -> artistGenres.getOrPut(json) { parseJsonList(json) } }.orEmpty()
                    .mapNotNull { g -> genreKeys.getOrPut(g) { AiPlaylistPlanner.genreKey(g) }.takeIf { k -> k.isNotEmpty() } }.distinct()
                Candidate(it, null, null, genres, 0.0, false, 0)
            }
            // A recommended song has no file to read: it is placed by its artist's style, as a downloaded one is.
            val proposed = offered.filter { it.id !in refused }.map {
                val styles = artistStyles[ArtistNames.primaryKey(it.artist)]
                val genres = styles?.let { json -> artistGenres.getOrPut(json) { parseJsonList(json) } }.orEmpty()
                    .mapNotNull { g -> genreKeys.getOrPut(g) { AiPlaylistPlanner.genreKey(g) }.takeIf { k -> k.isNotEmpty() } }.distinct()
                Candidate(it, null, null, genres, RECOMMENDED_AFFINITY, false, 0)
            }
            pool = (fromRows + unread + proposed)
                .filterNot { c -> c.artistKey in excludedArtists }
                .filterNot { c -> plan.exclude.any { ex -> c.genres.any { g -> AiPlaylistPlanner.genreMatches(ex, g) } } }
                .filter { c ->
                    !plan.strictGenres ||
                        c.artistKey in requestedArtists ||
                        plan.include.any { want -> c.genres.any { g -> AiPlaylistPlanner.genreMatches(want, g) } }
                }
                .distinctBy { it.track.id }
            if (pool.size >= needed) break
            plan = AiPlaylistPlanner.relax(plan) ?: break
        }
        if (pool.isEmpty()) return AiPlaylistOutcome.NoMatch(plan)

        val inferredGenres = if (plan.include.isEmpty() && requestedArtists.isNotEmpty()) {
            pool.filter { it.artistKey in requestedArtists }.flatMap { it.genres }.distinct()
        } else {
            emptyList()
        }

        for (c in pool) c.relevance = relevance(c, plan, seed, normSeed, requestedArtists, inferredGenres)
        val ranked = pool.sortedWith(compareByDescending<Candidate> { it.relevance }.thenBy { it.track.id })

        // How many to choose: enough songs of the pool's average length to fill the time asked for, with room to spare.
        val meanMs = ranked.map { it.track.durationMs }.filter { it > 0 }.average().takeIf { it.isFinite() && it > 0 } ?: DEFAULT_TRACK_MS
        // No length asked for: thirty songs, whatever they last. A length asked for (47 min, 2 h) is the length, in as many songs as it takes.
        val byLength = intent.targetDurationMinutes != null
        val k = if (byLength) ceil(plan.targetDurationMs / meanMs * 1.25 + 2).toInt().coerceIn(1, MAX_TRACKS) else DEFAULT_TRACKS
        val perArtist = maxOf(MIN_PER_ARTIST, ceil(k * MAX_ARTIST_SHARE).toInt())
        val artistCount = HashMap<String, Int>()
        val maxOffered = ceil(k * OFFERED_SHARE).toInt().coerceAtLeast(1)
        var offeredTaken = 0
        val diverse = Diversifier.select(
            items = ranked,
            k = k,
            lambda = MMR_LAMBDA,
            relevance = { it.relevance },
            similarity = ::similarity,
            admit = { c ->
                val n = artistCount[c.artistKey] ?: 0
                val fromOffered = c.track.id in offeredIds
                // The recommendations are a share of the playlist, not the playlist. Both limits are checked before either is counted: a
                // song turned away for the share of recommendations used to count for its artist all the same.
                val ok = (c.artistKey.isEmpty() || n < perArtist) && (!fromOffered || offeredTaken < maxOffered)
                if (ok) {
                    artistCount[c.artistKey] = n + 1
                    if (fromOffered) offeredTaken++
                }
                ok
            },
            cancel = cancel,
        )

        // The length asked for: songs are taken in MMR order until it is reached (the last may run over by less than a song).
        val chosen = ArrayList<Candidate>()
        var total = 0L
        for (c in diverse) {
            if (if (byLength) total >= plan.targetDurationMs else chosen.size >= DEFAULT_TRACKS) break
            chosen += c
            total += c.track.durationMs.coerceAtLeast(0)
        }

        val ordered = PlaylistSequencer.order(
            chosen.map { c ->
                SeqItem(
                    item = c,
                    key = c.track.id,
                    artist = c.artistKey,
                    album = c.albumKey,
                    bpm = c.bpm,
                    energy = c.energy,
                    relevance = c.relevance,
                    familiar = c.liked || c.plays > 0 || c.affinity > 0,
                )
            },
            plan.arc,
            plan.weights,
            cancel,
        )
        val tracks = ordered.map { it.track }
        return AiPlaylistOutcome.Ready(tracks, tracks.sumOf { it.durationMs.coerceAtLeast(0) }, plan)
    }

    /**
     * 0..1: how well a song answers the plan. Each constraint the plan has weighs in; one it does not have does not
     * (a request with no tempo does not favour songs with one). The listener's taste always counts a little, and a
     * non-linear jitter drawn from [seed] (the request) breaks ties differently for different requests, deterministically.
     */
    private fun relevance(
        c: Candidate,
        plan: AiPlaylistPlan,
        seed: String,
        normSeed: String = "",
        requestedArtists: Set<String> = emptySet(),
        inferredGenres: List<String> = emptyList(),
    ): Double {
        var constraintSum = 0.0
        var constraintWeight = 0.0
        val effectiveInclude = plan.include.ifEmpty { inferredGenres }
        if (effectiveInclude.isNotEmpty()) {
            constraintSum += W_GENRE * genreFit(c.genres, effectiveInclude)
            constraintWeight += W_GENRE
        }
        val target = plan.targetBpm
        val tolerance = plan.tolerance
        if (target != null && tolerance != null) {
            val effectiveBpm = c.bpm ?: impliedBpm(c.genres)
            constraintSum += W_TEMPO * tempoFit(effectiveBpm, target, tolerance)
            constraintWeight += W_TEMPO
        }
        plan.energyTarget?.let { e ->
            val effectiveEnergy = c.energy ?: impliedEnergy(c.genres)
            constraintSum += W_ENERGY * (effectiveEnergy?.let { 1.0 - abs(it - e) } ?: NEUTRAL)
            constraintWeight += W_ENERGY
        }
        plan.intent.mood?.let { m ->
            moodFit(c.genres, m)?.let { fit ->
                constraintSum += W_MOOD * fit
                constraintWeight += W_MOOD
            }
        }
        val baseFit = if (constraintWeight > 0.0) constraintSum / constraintWeight else NEUTRAL
        val artistBonus = if (c.artistKey in requestedArtists) 0.35 else 0.0
        val titleBonus = if (normSeed.length >= 4 && normSeed != "seed" && matchesTitleOrAlbum(c.track, normSeed)) 0.20 else 0.0
        val taste = (if (c.liked) 0.6 else 0.0) + 0.4 * tanh(c.affinity.coerceAtLeast(0.0) / 3.0)
        val jitter = promptJitter(c.track.id, seed) * JITTER
        return baseFit + artistBonus + titleBonus + W_TASTE * taste + jitter
    }

    private fun genreFit(genres: List<String>, wanted: List<String>): Double {
        if (wanted.isEmpty()) return NEUTRAL
        if (genres.isEmpty()) return UNKNOWN_GENRE
        if (wanted.any { want -> genres.any { g -> AiPlaylistPlanner.genreMatches(want, g) } }) return 1.0
        return wanted.maxOf { want -> genres.maxOf { g -> GenreNormalizer.similarity(want, g) } }
    }

    private fun moodFit(genres: List<String>, mood: String): Double? {
        val profile = MOOD_PROFILES[mood] ?: return null
        if (genres.isEmpty()) return NEUTRAL
        val preferredHit = genres.any { g -> profile.preferred.any { want -> AiPlaylistPlanner.genreMatches(want, g) || GenreNormalizer.similarity(want, g) >= 0.65 } }
        val avoidedHit = genres.any { g -> profile.avoided.any { bad -> AiPlaylistPlanner.genreMatches(bad, g) } }
        return when {
            preferredHit && !avoidedHit -> 1.0
            preferredHit && avoidedHit -> 0.55
            avoidedHit -> 0.05
            else -> 0.45
        }
    }

    private fun impliedEnergy(genres: List<String>): Double? {
        if (genres.isEmpty()) return null
        var sum = 0.0
        var count = 0
        for (g in genres) {
            val e = GENRE_ENERGY[g] ?: continue
            sum += e
            count++
        }
        return if (count > 0) sum / count else null
    }

    private fun impliedBpm(genres: List<String>): Double? {
        if (genres.isEmpty()) return null
        var sum = 0.0
        var count = 0
        for (g in genres) {
            val b = GENRE_BPM[g] ?: continue
            sum += b
            count++
        }
        return if (count > 0) sum / count else null
    }

    private fun matchesTitleOrAlbum(track: Track, normSeed: String): Boolean {
        val normTitle = RequestReader.normalize(track.title)
        if (normTitle.length >= 4 && normTitle !in PROMPT_STOP_WORDS && RequestReader.findPhrase(normSeed, normTitle) != null) return true
        val normAlbum = RequestReader.normalize(track.album)
        if (normAlbum.length >= 4 && normAlbum !in PROMPT_STOP_WORDS && RequestReader.findPhrase(normSeed, normAlbum) != null) return true
        return false
    }

    /** 1 on the tempo asked for, falling to ½ at the edge of the tolerance, ¼ beyond; an octave apart counts as close. */
    private fun tempoFit(bpm: Double?, target: Double, tolerance: Double): Double {
        if (bpm == null) return UNKNOWN_TEMPO
        val d = listOf(bpm, bpm * 2, bpm / 2).minOf { abs(it - target) * (if (it == bpm) 1.0 else 1.0 / Tempo.OCTAVE_FACTOR) }
        return if (d <= tolerance) 1.0 - 0.5 * d / tolerance else 0.25
    }

    private fun similarity(a: Candidate, b: Candidate): Double = when {
        a.artistKey.isNotEmpty() && a.artistKey == b.artistKey -> 0.55
        a.albumKey.isNotEmpty() && a.albumKey == b.albumKey -> 0.45
        a.genres.isNotEmpty() && b.genres.any { it in a.genres } -> 0.10
        else -> 0.0
    }

    private fun genresOf(
        r: AiTrackRow,
        fallbackArtistJson: String?,
        keys: HashMap<String, String>,
        artistCache: HashMap<String, List<String>>,
    ): List<String> {
        val raw = ArrayList<String>()
        r.tagGenres.split('\u0000').filterTo(raw) { it.isNotBlank() }
        r.statGenres.split('\u0000', ',', ';').filterTo(raw) { it.isNotBlank() }
        raw += artistCache.getOrPut(r.artistGenres) { parseJsonList(r.artistGenres) }
        if (fallbackArtistJson != null && fallbackArtistJson != r.artistGenres) {
            raw += artistCache.getOrPut(fallbackArtistJson) { parseJsonList(fallbackArtistJson) }
        }
        return raw.mapNotNull { g -> keys.getOrPut(g) { AiPlaylistPlanner.genreKey(g) }.takeIf { it.isNotEmpty() } }.distinct()
    }

    companion object {
        /** A playlist shorter than this is loosened before it is offered (or the library's size, if smaller). */
        const val MIN_TRACKS = 8
        /** What a playlist holds when its length was not asked for. */
        const val DEFAULT_TRACKS = 30
        const val MAX_TRACKS = 150
        const val MMR_LAMBDA = 0.72
        /** No artist takes more than this share of the playlist (and at least two songs are always allowed). */
        const val MAX_ARTIST_SHARE = 0.2
        const val MIN_PER_ARTIST = 2
        /** At most this share of a playlist comes from the recommendations, when they are asked for. */
        const val OFFERED_SHARE = 0.4
        private const val RECOMMENDED_AFFINITY = 1.5
        private const val DEFAULT_TRACK_MS = 210_000.0
        private const val W_GENRE = 0.40
        private const val W_TEMPO = 0.25
        private const val W_ENERGY = 0.20
        private const val W_MOOD = 0.25
        private const val W_TASTE = 0.08
        private const val NEUTRAL = 0.5
        private const val UNKNOWN_GENRE = 0.2
        private const val UNKNOWN_TEMPO = 0.45
        private const val JITTER = 0.16

        private class MoodProfile(val preferred: Set<String>, val avoided: Set<String>)

        private val MOOD_PROFILES: Map<String, MoodProfile> = mapOf(
            "focus" to MoodProfile(
                preferred = setOf("ambient", "lo-fi", "classical", "instrumental", "piano", "soundtrack", "jazz", "downtempo", "chillout", "acoustic"),
                avoided = setOf("metal", "metalcore", "deathcore", "punk", "hard rock", "drill", "trap", "rap", "french rap", "hyperpop"),
            ),
            "sleep" to MoodProfile(
                preferred = setOf("ambient", "lo-fi", "classical", "piano", "instrumental", "acoustic", "folk", "chillout", "dream pop", "downtempo", "soundtrack"),
                avoided = setOf("metal", "metalcore", "deathcore", "punk", "hard rock", "drum and bass", "techno", "edm", "drill", "trap", "hyperpop", "club", "dance"),
            ),
            "chill" to MoodProfile(
                preferred = setOf("lo-fi", "ambient", "chillout", "indie", "indie pop", "dream pop", "bedroom pop", "folk", "acoustic", "jazz", "soul", "neo-soul", "r&b", "downtempo", "trip-hop", "piano", "reggae"),
                avoided = setOf("metal", "metalcore", "deathcore", "punk", "hard rock", "drill", "drum and bass", "techno", "edm"),
            ),
            "melancholy" to MoodProfile(
                preferred = setOf("indie", "dream pop", "shoegaze", "emo", "post-punk", "alternative", "folk", "acoustic", "piano", "classical", "ambient", "lo-fi", "soul", "r&b", "blues", "chanson", "soundtrack"),
                avoided = setOf("edm", "club", "dance", "disco", "reggaeton", "dancehall"),
            ),
            "romantic" to MoodProfile(
                preferred = setOf("r&b", "soul", "neo-soul", "jazz", "pop", "french pop", "chanson", "indie pop", "dream pop", "bedroom pop", "acoustic", "folk", "piano", "latin"),
                avoided = setOf("metal", "metalcore", "deathcore", "punk", "drill", "techno", "drum and bass"),
            ),
            "night" to MoodProfile(
                preferred = setOf("synthwave", "electronic", "electropop", "synthpop", "deep house", "house", "uk garage", "trip-hop", "downtempo", "lo-fi", "ambient", "dream pop", "post-punk", "new wave", "shoegaze", "r&b", "neo-soul", "trap", "hip-hop", "french rap", "jazz"),
                avoided = setOf("country", "folk"),
            ),
            "workout" to MoodProfile(
                preferred = setOf("electronic", "electro", "edm", "drum and bass", "jungle", "techno", "house", "tech house", "trance", "hyperpop", "dance", "club", "hip-hop", "rap", "french rap", "trap", "drill", "rock", "hard rock", "metal", "metalcore", "punk", "pop", "dance-pop", "k-pop", "afrobeats", "reggaeton"),
                avoided = setOf("ambient", "classical", "piano", "folk", "acoustic", "chillout", "lo-fi"),
            ),
            "party" to MoodProfile(
                preferred = setOf("dance", "club", "house", "deep house", "tech house", "edm", "electro", "electronic", "pop", "dance-pop", "electropop", "hyperpop", "disco", "funk", "hip-hop", "rap", "french rap", "trap", "reggaeton", "dancehall", "afrobeats", "amapiano", "latin", "uk garage", "k-pop", "r&b"),
                avoided = setOf("ambient", "classical", "folk", "acoustic", "lo-fi", "chillout", "soundtrack", "piano", "instrumental"),
            ),
            "upbeat" to MoodProfile(
                preferred = setOf("pop", "dance-pop", "indie pop", "electropop", "synthpop", "funk", "disco", "soul", "house", "electronic", "dance", "rock", "indie rock", "afrobeats", "latin", "reggaeton", "k-pop", "j-pop", "hip-hop"),
                avoided = setOf("ambient", "classical", "lo-fi", "shoegaze"),
            ),
        )

        private val GENRE_ENERGY: Map<String, Double> = mapOf(
            "metal" to 0.88, "metalcore" to 0.90, "deathcore" to 0.92, "hard rock" to 0.84, "punk" to 0.85,
            "drum and bass" to 0.88, "jungle" to 0.85, "techno" to 0.84, "edm" to 0.86, "electro" to 0.80,
            "hyperpop" to 0.85, "dance" to 0.80, "club" to 0.82, "trance" to 0.82, "drill" to 0.80, "trap" to 0.75,
            "house" to 0.74, "tech house" to 0.78, "deep house" to 0.65, "uk garage" to 0.72, "electronic" to 0.68,
            "electropop" to 0.70, "synthpop" to 0.65, "dance-pop" to 0.74, "synthwave" to 0.62,
            "hip-hop" to 0.68, "rap" to 0.70, "french rap" to 0.68, "rock" to 0.70, "indie rock" to 0.64,
            "alternative rock" to 0.66, "alternative" to 0.60, "post-punk" to 0.60, "new wave" to 0.60,
            "pop" to 0.64, "k-pop" to 0.74, "j-pop" to 0.70, "j-rock" to 0.74, "funk" to 0.72, "disco" to 0.74,
            "afrobeats" to 0.70, "amapiano" to 0.66, "dancehall" to 0.74, "reggaeton" to 0.74, "latin" to 0.68,
            "indie" to 0.45, "indie pop" to 0.48, "french pop" to 0.50, "dream pop" to 0.34, "bedroom pop" to 0.36,
            "shoegaze" to 0.48, "emo" to 0.58, "r&b" to 0.46, "soul" to 0.46, "neo-soul" to 0.40,
            "trip-hop" to 0.36, "downtempo" to 0.30, "reggae" to 0.44, "dub" to 0.40, "blues" to 0.42,
            "country" to 0.48, "chanson" to 0.38, "folk" to 0.28, "acoustic" to 0.24, "jazz" to 0.32,
            "lo-fi" to 0.20, "chillout" to 0.22, "ambient" to 0.14, "classical" to 0.20, "piano" to 0.18,
            "instrumental" to 0.24, "soundtrack" to 0.32,
        )

        private val GENRE_BPM: Map<String, Double> = mapOf(
            "drum and bass" to 170.0, "jungle" to 165.0, "techno" to 132.0, "trance" to 136.0,
            "edm" to 128.0, "electro" to 128.0, "house" to 124.0, "deep house" to 122.0, "tech house" to 126.0,
            "uk garage" to 132.0, "dance" to 124.0, "club" to 126.0, "disco" to 120.0, "hyperpop" to 142.0,
            "synthwave" to 108.0, "electronic" to 116.0, "electropop" to 118.0, "synthpop" to 114.0,
            "trap" to 140.0, "drill" to 142.0, "hip-hop" to 94.0, "rap" to 96.0, "french rap" to 98.0,
            "pop" to 114.0, "dance-pop" to 120.0, "indie" to 104.0, "indie pop" to 106.0, "dream pop" to 90.0,
            "folk" to 84.0, "acoustic" to 82.0, "lo-fi" to 78.0, "ambient" to 72.0, "chillout" to 80.0,
            "downtempo" to 84.0, "r&b" to 90.0, "soul" to 88.0, "jazz" to 86.0, "classical" to 76.0, "piano" to 74.0,
        )

        private val PROMPT_STOP_WORDS = setOf(
            "seed", "mix", "playlist", "musique", "music", "songs", "tracks", "morceaux", "titres", "chansons",
            "session", "focus", "night", "drive", "workout", "matin", "doux", "calme", "lent", "rapide",
            "moyen", "tempo", "bpm", "min", "minutes", "heure", "heures", "pour", "avec", "sans", "dans",
            "les", "des", "une", "mon", "mes", "aux", "sur", "par", "plus", "tres", "bien", "bon", "bonne",
            "soiree", "journee", "nuit", "soir", "travail", "travailler", "dormir", "sport", "courir",
            "chill", "relax", "study", "sleep", "party", "running", "gym", "energy", "energie", "energique",
        )

        private val json = Json { isLenient = true }

        /** Non-linear 64-bit SplitMix64 hash of [trackId] and [seed] mapped to 0.0..1.0. */
        internal fun promptJitter(trackId: String, seed: String): Double {
            var h = -0x340d631b7bdddcdbL
            for (i in 0 until seed.length) {
                h = (h xor seed[i].code.toLong()) * -0x5073742d1a4b681bL
                h = h xor (h ushr 31)
            }
            h = (h xor 0xffL) * -0x5073742d1a4b681bL
            for (i in 0 until trackId.length) {
                h = (h xor trackId[i].code.toLong()) * -0x5073742d1a4b681bL
                h = h xor (h ushr 31)
            }
            h = (h xor (h ushr 30)) * -0x40a7b892e31b1a47L
            h = (h xor (h ushr 27)) * -0x6b2fb644ecceee15L
            h = h xor (h ushr 31)
            return (h ushr 11).toDouble() / (1L shl 53).toDouble()
        }

        /**
         * 0..1 from the track's ReplayGain: the gain a player applies to bring it to the reference level, so a loud
         * master has a strongly negative gain. -1 dB and above is quiet (0), -12 dB and below is loud (1). Null when
         * the file carries none: the sequencer then treats the song as average, never as calm.
         */
        fun energyOf(replayGainDb: Double?): Double? =
            replayGainDb?.takeIf { it.isFinite() }?.let { ((-it - 1.0) / 11.0).coerceIn(0.0, 1.0) }

        private fun parseJsonList(text: String): List<String> {
            if (text.isBlank() || text == "[]") return emptyList()
            val arr = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonArray ?: return emptyList()
            return arr.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        }
    }
}
