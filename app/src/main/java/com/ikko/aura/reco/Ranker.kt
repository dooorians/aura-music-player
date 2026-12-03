package com.ikko.aura.reco

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max

/** Everything a selection depends on besides the candidates themselves. */
data class RankContext(
    val profile: TasteProfile,
    val local: TrackIdentity.Index,
    /** Keys of the blocked artists, as the listener blocked them. */
    val blocked: Set<String>,
    /** Track ids and identity keys the listener hid or disliked. */
    val hidden: Set<String>,
    /** Identity key → when it was last proposed. */
    val history: Map<String, Long>,
    val nowMs: Long,
    val zone: ZoneId = ZoneId.systemDefault(),
    /** Changes with the renewal (the day, the week) so two renewals break ties differently. */
    val variation: Long = 0L,
    /** The sources in the listener's order; a duplicate is kept from the earliest. */
    val sourceOrder: List<String> = emptyList(),
    /** Artist key → the title keys of their most played songs, most played first (Last.fm): what tells a hit from a deep cut. */
    val hits: Map<String, List<String>> = emptyMap(),
    /** Artist key → their tags (Last.fm), most telling first: what tells a metal band from a pop star, whatever a source says of their song. */
    val artistTags: Map<String, List<String>> = emptyMap(),
    /** Song identity → what was measured of it (tempo, loudness, the tags of the song): what the ambiances are judged on. */
    val songFeatures: Map<String, SongFeatures> = emptyMap(),
) {
    /** The songs measured, to judge each against the others (see [MoodJudge.PoolStats]). */
    val moodPool: MoodJudge.PoolStats by lazy { MoodJudge.PoolStats.of(songFeatures.values) }

    /** The broad families of what the listener plays, from the genres their library and their artists carry; empty when there is not enough to tell. */
    val likedFamilies: Set<String> by lazy {
        profile.genres.entries.sortedByDescending { it.value }.take(8).mapNotNull { GenreNormalizer.family(it.key) }.toSet()
    }

    val today: LocalDate get() = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
}

enum class Exclusion { BLOCKED_ARTIST, HIDDEN, KNOWN, LOCAL_DUPLICATE, LOCAL_ALBUM, JUNK }

object Eligibility {

    private val WHITESPACE = Regex("\\s+")
    private val JUNK_TITLE = Regex(
        "\\b(?:karaoke|karaoké|8[- ]?bit|16[- ]?bit|tribute|ringtone|sonnerie|nightcore|made famous by|originally performed|" +
            "in the style of|backing track|midi version|lullaby (?:version|rendition)|music box|full album|\\d+ hours?|hours? of|" +
            "clip officiel|vid[ée]o ?clip|video oficial|video musical|official (?:music )?video|music video|m/?v|teaser|dance practice|performance video|making of|short film)\\b|" +
            "[(\\[]\\s*(?:official\\s+)?(?:lyrics?|lyric video|music video|video|visuali[sz]er|live)\\s*[)\\]]|" +
            // "Song - Lyrics", "Song lyrics video": a lyric video, not a song called "Lyrics" or a title that mentions them.
            "(?:[-–|]\\s*|\\s)lyrics?(?:\\s+video)?\\s*$",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Words of videos, talks and tutorials that are also titles of songs ("Breakdown", "Routine", "Reaction"): held against a title only
     * when it has three words or more, as a video's title has and a song's rarely does.
     */
    private val JUNK_TITLE_VIDEO = Regex(
        "\\b(?:clip|routine|skincare|podcast|interview|episode|reaction|tutorial|vlog|unboxing|explained|breakdown|rip off)\\b",
        RegexOption.IGNORE_CASE,
    )

    private fun videoLike(title: String): Boolean = JUNK_TITLE_VIDEO.containsMatchIn(title) && title.trim().split(WHITESPACE).size >= 3

    /** Channels that publish playlists-in-disguise: cover bands, "workout" and "lofi" compilations, sleep/AI content farms. */
    private val JUNK_ARTIST = Regex(
        "\\b(?:karaoke|karaoké|8[- ]?bit arcade|tribute|cover band|backing tracks?|piano tribute|lullaby renditions?|running music|" +
            "lo-?fi|meditation|reiki|spa music|nature sounds?|dance hits|hits \\d{4}|\\d{4} hits|" +
            "music academy|music collective|music experience|sound series|lyrics?|playlist|tiefenentspannung|" +
            "white noise|binaural beats?|rain sounds?|study beats?|sleep sounds?|baby sleep|music box lullab(?:y|ies)|" +
            "piano covers?|guitar covers?|acoustic covers?|instrumental hits|orchestra tribute|symphony tribute)\\b|" +
            // AI/stock music farms and mood-labeled upload factories.
            "\\b(?:ai|artificial intelligence)\\s+(?:music|band|singer|artist|generated|beats|sounds?|songs?)\\b|" +
            "\\b(?:beats\\s+to\\s+(?:study|relax|sleep|chill)|music\\s+for\\s+(?:studying|sleeping|relaxing|working|focus))\\b|" +
            // A generic word alone is a band's name ("Sleep Token", "Beats Antique", "The Study"); it is a channel's when it describes its content.
            "\\b(?:sleep|study|relax(?:ing|ation)?|chill(?:out)?|focus|workout|yoga|spa|lo-?fi|ambient|background|coffee\\s+shop|healing|zen|deep\\s+sleep)\\s+" +
            "(?:music|sounds?|beats|playlists?|sessions?|vibes|hits|tunes|radio|channel|project|collective|academy|therapy|frequencies?|lab|factory|vault|station|fm|hub|zone|cafe|café)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val GENERIC_PLACEHOLDER_ARTISTS = setOf(
        "various artists", "various", "unknown artist", "unknown", "artiste inconnu",
        // Not "topic", "release" nor "va": Topic is an artist ("Breaking Me"), and a channel's " - Topic" is taken off its name before this.
        "auto-generated", "soundtrack",
    )

    /** Whether [artist] looks like a content farm, karaoke/cover factory, AI-slop channel, or placeholder name. */
    fun isJunkArtist(artist: String): Boolean {
        val clean = artist.trim()
        if (clean.isEmpty()) return true
        if (clean.lowercase() in GENERIC_PLACEHOLDER_ARTISTS) return true
        return JUNK_ARTIST.containsMatchIn(clean)
    }

    const val MIN_DURATION_MS = 45_000L
    const val MAX_DURATION_MS = 15 * 60_000L

    /**
     * Whether a candidate is junk (a karaoke, a clip, a content farm), remembered: a dozen regular expressions that depend on the song alone, asked
     * for every playlist, every attempt and every funnel of a renewal. Keyed by everything they read, so a song whose page renamed it is judged again.
     */
    private val junkMemo = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private const val JUNK_MEMO_MAX = 50_000

    fun isJunk(c: Candidate): Boolean {
        val key = "${c.title}\u0000${c.artist}\u0000${c.album}\u0000${c.durationMs}"
        junkMemo[key]?.let { return it }
        val junk = c.durationMs in 1 until MIN_DURATION_MS || c.durationMs > MAX_DURATION_MS ||
            JUNK_TITLE.containsMatchIn(c.title) || videoLike(c.title) || isJunkArtist(c.artist) || JUNK_TITLE.containsMatchIn(c.album) ||
            com.ikko.aura.reco.authority.CompilationTitles.matches(c.title) || com.ikko.aura.reco.authority.CompilationTitles.matches(c.album)
        if (junkMemo.size > JUNK_MEMO_MAX) junkMemo.clear()
        junkMemo[key] = junk
        return junk
    }

    fun excluded(c: Candidate, ctx: RankContext): Exclusion? {
        if (ArtistNames.involves(c.credits, c.artist, ctx.blocked) ||
            c.extraCredits.any { ArtistNames.key(it) in ctx.blocked }
        ) return Exclusion.BLOCKED_ARTIST
        if (c.id in ctx.hidden || c.identity in ctx.hidden) return Exclusion.HIDDEN
        // An album the listener refused: none of its songs, however the source numbers them.
        if (ctx.hidden.isNotEmpty() && AlbumKeys.of(c.albumRef, c.album, c.artist).any { it in ctx.hidden }) return Exclusion.HIDDEN
        if (isJunk(c)) return Exclusion.JUNK
        if (c.identity in ctx.profile.knownTracks) return Exclusion.KNOWN
        if (ctx.local.contains(TrackIdentity.Entry(c.title, c.artist, c.durationMs, c.extraCredits))) return Exclusion.LOCAL_DUPLICATE
        // An album the listener has: its other songs are not a discovery either.
        if (c.album.isNotBlank() && ctx.local.hasAlbum(c.album, c.credits)) return Exclusion.LOCAL_ALBUM
        return null
    }
}

/** Collapses the same recording found by several sources, or by several queries, into one candidate. */
object CandidateMerger {
    fun merge(candidates: List<Candidate>, sourceOrder: List<String>): List<Candidate> {
        fun rank(sourceId: String): Int = sourceOrder.indexOf(sourceId).let { if (it < 0) Int.MAX_VALUE else it }
        val groups = LinkedHashMap<String, MutableList<Candidate>>()
        for (c in candidates) {
            val list = groups.getOrPut(c.identity) { ArrayList() }
            // Same title and artist but a very different length is another recording (a live cut, an edit).
            val existing = list.firstOrNull { TrackIdentity.sameLength(it.durationMs, c.durationMs, 15_000L) }
            if (existing == null) list += c else {
                val i = list.indexOf(existing)
                list[i] = combine(existing, c, ::rank)
            }
        }
        return groups.values.flatten()
    }

    private fun combine(a: Candidate, b: Candidate, rank: (String) -> Int): Candidate {
        // The kept copy is the one that is verified, then the one from the listener's preferred source.
        val keep = when {
            a.playability != b.playability -> if (a.playability == Playability.VERIFIED) a else b
            rank(a.sourceId) != rank(b.sourceId) -> if (rank(a.sourceId) < rank(b.sourceId)) a else b
            else -> a
        }
        val other = if (keep === a) b else a
        // A date one source knows is a date for the song: the most reliable of the two is kept.
        val release = if (reliabilityOf(other.release) > reliabilityOf(keep.release)) other.release else keep.release
        return keep.copy(
            release = release,
            provenance = (keep.provenance + other.provenance).distinct(),
            tags = (keep.tags + other.tags).distinct(),
            extraCredits = (keep.extraCredits + other.extraCredits).distinct(),
            artworkUrl = keep.artworkUrl ?: other.artworkUrl,
            durationMs = if (keep.durationMs > 0) keep.durationMs else other.durationMs,
        )
    }

    private fun reliabilityOf(r: Release) = when (r.reliability) { DateReliability.EXACT -> 2; DateReliability.YEAR -> 1; DateReliability.UNKNOWN -> 0 }
}

/** Per-playlist selection. */
object Ranker {

    /** What a playlist asks of its songs and how many it wants. */
    data class Spec(val target: Int, val minimum: Int, val maxPerArtist: Int, val floor: Int = 10) {
        /** The fewest songs worth a playlist: what it needs at least, and [floor]; fewer leaves the previous one in place rather than show three titles. */
        val acceptable: Int get() = maxOf(floor, minimum)
    }

    fun specOf(kind: RecoKind) = when (kind) {
        RecoKind.DAILY -> Spec(target = 30, minimum = 8, maxPerArtist = 1)
        RecoKind.DISCOVERY -> Spec(target = 30, minimum = 6, maxPerArtist = 2)
        RecoKind.NEW -> Spec(target = 30, minimum = 4, maxPerArtist = 2, floor = 5)
        else -> Spec(target = 30, minimum = 6, maxPerArtist = 2)
    }

    /** A release this recent is "new": a stated release date within [NEW_DAYS] days. */
    const val NEW_DAYS = 120
    private const val EXTENDED_NEW_DAYS = 365

    /**
     * Whether a candidate is a real recent release. Only an exact release date counts. A year alone does not: it cannot
     * tell a new song from an old one on a compilation or a reissue dated this year, and a date that is when a file was
     * uploaded or added to a catalogue is not a release date at all. A source that gives none leaves the song out.
     */
    fun isRecentRelease(c: Candidate, ctx: RankContext, maxDays: Int = NEW_DAYS): Boolean {
        val r = c.release
        return r.reliability == DateReliability.EXACT && r.date != null && !r.date.isAfter(ctx.today.plusDays(1)) &&
            r.date.isAfter(ctx.today.minusDays(maxDays.toLong()))
    }

    private fun recency(c: Candidate, ctx: RankContext): Double = when (c.release.reliability) {
        DateReliability.EXACT -> c.release.date?.let { 1.0 - (java.time.temporal.ChronoUnit.DAYS.between(it, ctx.today).coerceIn(0, NEW_DAYS.toLong()) / NEW_DAYS.toDouble()) } ?: 0.0
        DateReliability.YEAR -> 0.4
        DateReliability.UNKNOWN -> 0.0
    }

    private const val MOOD_MIN_TASTE = 0.12

    private class Scored(val c: Candidate, val score: Double, val reason: Reason, val cluster: String) {
        val primary: String = c.credits.firstOrNull().orEmpty()
        val albumKey: String = if (c.album.isBlank()) "" else ArtistNames.key(c.album) + "|" + primary
    }

    /**
     * How much MMR trades relevance for variety (see [Diversifier]): 1 is the plain ranking, 0 variety alone. At 0.75 a second song of the same seed
     * comes in only when it is clearly better than a song from somewhere else.
     */
    private const val MMR_LAMBDA = 0.75

    /** How alike two candidates are for the purpose of a varied list: same artist, same album, same seed, same family of styles. */
    private fun likeness(a: Scored, b: Scored, families: (String) -> Set<String>): Double {
        if (a.primary.isNotEmpty() && a.primary == b.primary) return 1.0
        if (a.albumKey.isNotEmpty() && a.albumKey == b.albumKey) return 0.8
        var s = if (a.cluster.isNotEmpty() && a.cluster == b.cluster) 0.45 else 0.0
        val fa = families(a.primary)
        val fb = families(b.primary)
        if (fa.isNotEmpty() && fb.isNotEmpty()) {
            val inter = fa.count { it in fb }
            if (inter > 0) s = maxOf(s, 0.3 * inter / (fa.size + fb.size - inter))
        }
        return s
    }

    /**
     * The songs of [kind] chosen from [pool] (already merged), in order. [used] holds the identities taken by playlists
     * chosen before this one in the same renewal, so the seven are not copies; the picks are added to it.
     *
     * [already] are songs this playlist holds already (a first pass, completed by this one): they count against the limits per artist
     * and per seed as if chosen here, so a completion cannot give an artist two more songs; only the new picks are returned.
     */
    fun select(kind: RecoKind, pool: List<Candidate>, ctx: RankContext, used: MutableSet<String>, already: List<Pick> = emptyList()): List<Pick> {
        val spec = specOf(kind)
        val profile = ctx.profile
        val held = already.mapTo(HashSet()) { it.candidate.identity }
        val scored = ArrayList<Scored>()
        for (c in pool) {
            if (c.identity in used || c.identity in held) continue
            if (Eligibility.excluded(c, ctx) != null) continue
            scoreFor(kind, c, ctx)?.let { scored += it }
        }
        scored.sortByDescending { it.score }

        val perArtist = HashMap<String, Int>()
        val perCluster = HashMap<String, Int>()
        for (p in already) {
            perArtist.merge(p.candidate.credits.firstOrNull().orEmpty(), 1, Int::plus)
            scoreFor(kind, p.candidate, ctx)?.let { perCluster.merge(it.cluster, 1, Int::plus) }
        }
        val room = (spec.target - already.size).coerceAtLeast(0)
        val clusterCap = if (kind == RecoKind.DAILY) 4 else 6
        fun knownArtist(c: Candidate) = c.credits.any { it in profile.knownArtists || ctx.local.hasArtist(it) }
        fun admit(s: Scored): Boolean {
            val primary = s.c.credits.firstOrNull().orEmpty()
            if ((perArtist[primary] ?: 0) >= spec.maxPerArtist) return false
            if ((perCluster[s.cluster] ?: 0) >= clusterCap) return false
            perArtist.merge(primary, 1, Int::plus)
            perCluster.merge(s.cluster, 1, Int::plus)
            return true
        }
        // The styles of each artist, by their own tags: what tells two artists of one family from two of different worlds.
        val familyMemo = HashMap<String, Set<String>>()
        val families: (String) -> Set<String> = { k -> familyMemo.getOrPut(k) { ctx.artistTags[k]?.let { StyleFit.families(it) }.orEmpty() } }
        val alike: (Scored, Scored) -> Double = { a, b -> likeness(a, b, families) }
        val chosen = ArrayList<Scored>()
        // The set is chosen by MMR — the best songs, but a second song of the same artist, album or seed must earn its place against a song
        // from elsewhere — and then given back best first, which is what the explanations and the sequencing read.
        if (kind == RecoKind.DISCOVERY) {
            // A discovery is mostly artists the listener does not know: those are taken first, and the ones they do
            // know are a minority of the list (30 %), however few strangers there are.
            val strangers = scored.filter { !knownArtist(it.c) }
            chosen += Diversifier.select(strangers, room, MMR_LAMBDA, { it.score }, alike, ::admit)
            val allowedKnown = minOf((chosen.size * 3) / 7, room - chosen.size)
            chosen += Diversifier.select(scored.filter { knownArtist(it.c) }, allowedKnown, MMR_LAMBDA, { it.score }, alike, ::admit)
        } else {
            chosen += Diversifier.select(scored, room, MMR_LAMBDA, { it.score }, alike, ::admit)
        }
        // If strict artist/cluster caps left the playlist short of target, relax caps to fill up to target.
        if (chosen.size < room && kind == RecoKind.NEW) {
            val chosenIds = chosen.mapTo(HashSet()) { it.c.identity }
            for (c in pool) {
                if (c.identity in used || c.identity in chosenIds) continue
                if (Eligibility.excluded(c, ctx) != null) continue
                if (scored.any { it.c.identity == c.identity }) continue
                scoreFor(kind, c, ctx, maxNewDays = EXTENDED_NEW_DAYS)?.let { scored += it }
            }
            scored.sortByDescending { it.score }
        }
        if (chosen.size < room && scored.size > chosen.size) {
            val chosenIds = chosen.mapTo(HashSet()) { it.c.identity }
            val remaining = scored.filter { it.c.identity !in chosenIds }
            val relaxedClusterCap = clusterCap * 2
            fun admitRelaxedCluster(s: Scored): Boolean {
                val primary = s.c.credits.firstOrNull().orEmpty()
                if ((perArtist[primary] ?: 0) >= spec.maxPerArtist) return false
                if ((perCluster[s.cluster] ?: 0) >= relaxedClusterCap) return false
                perArtist.merge(primary, 1, Int::plus)
                perCluster.merge(s.cluster, 1, Int::plus)
                return true
            }
            fun admitAnyCluster(s: Scored): Boolean {
                val primary = s.c.credits.firstOrNull().orEmpty()
                if ((perArtist[primary] ?: 0) >= spec.maxPerArtist) return false
                perArtist.merge(primary, 1, Int::plus)
                return true
            }
            val pool2 = if (kind == RecoKind.DISCOVERY) {
                val maxTotalKnown = (spec.target * 3) / 10
                val currentKnown = chosen.count { knownArtist(it.c) } + already.count { knownArtist(it.candidate) }
                var knownLeft = (maxTotalKnown - currentKnown).coerceAtLeast(0)
                remaining.filter { !knownArtist(it.c) } + remaining.filter { knownArtist(it.c) }.filter {
                    if (knownLeft > 0) { knownLeft--; true } else false
                }
            } else remaining
            val extra = Diversifier.select(pool2, room - chosen.size, MMR_LAMBDA, { it.score }, alike, ::admitRelaxedCluster)
            chosen += extra
            extra.forEach { chosenIds += it.c.identity }
            if (chosen.size < room) {
                val more = Diversifier.select(pool2.filter { it.c.identity !in chosenIds }, room - chosen.size, MMR_LAMBDA, { it.score }, alike, ::admitAnyCluster)
                chosen += more
            }
        }
        chosen.sortByDescending { it.score }
        val picks = chosen.map { Pick(it.c, it.reason, it.score) }
        // A cold profile cannot fill a playlist honestly: fewer songs than the minimum is left to the caller, which
        // keeps the previous list rather than padding it.
        picks.forEach { used += it.candidate.identity }
        return picks
    }

    /** Where a playlist's candidates are lost, stage by stage: what a short list was short of. For the log and the playlist's status. */
    fun funnel(kind: RecoKind, pool: List<Candidate>, ctx: RankContext, used: Set<String>): String {
        val free = pool.filter { it.identity !in used }
        val eligible = free.filter { Eligibility.excluded(it, ctx) == null }
        val measured = eligible.count { ctx.songFeatures.containsKey(it.identity) }
        val scored = eligible.count { scoreFor(kind, it, ctx) != null }
        val artists = eligible.mapNotNull { c -> scoreFor(kind, c, ctx)?.let { c.credits.firstOrNull() } }.toSet().size
        return "free=${free.size} eligible=${eligible.size} measured=$measured judged=$scored artists=$artists"
    }

    private fun jitter(c: Candidate, ctx: RankContext): Double {
        var z = c.identity.hashCode().toLong() * -0x61c8864680b583ebL + ctx.variation * -0x340d631b7bdddcdbL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        z = z xor (z ushr 31)
        return ((z ushr 16) and 0xFFFFL) / 65535.0 * 0.06
    }

    private fun historyPenalty(c: Candidate, ctx: RankContext): Double {
        val shown = ctx.history[c.identity] ?: return 0.0
        val days = (ctx.nowMs - shown) / 86_400_000.0
        return when { days < 14 -> 0.4; days < 60 -> 0.18; else -> 0.0 }
    }

    /** How many of an artist's top songs are called hits, and how many must be known before a song missing from them counts as deep. */
    private const val HIT_RANKS = 3
    private const val DEEP_AFTER = 15
    private const val HIT_PENALTY = 0.08
    private const val DEEP_BONUS = 0.03

    /** A hit of its artist is what an anonymous catalogue offers first: a little against it, and a little for what lies deeper. */
    internal fun depthAdjust(c: Candidate, ctx: RankContext): Double {
        val top = c.credits.firstOrNull()?.let { ctx.hits[it] } ?: return 0.0
        val rank = top.indexOf(TrackIdentity.titleKey(c.title))
        return when {
            rank in 0 until HIT_RANKS -> -HIT_PENALTY
            rank < 0 && top.size >= DEEP_AFTER -> DEEP_BONUS
            else -> 0.0
        }
    }

    /** Ambiances an artist is plainly not of: a metal band is not "Chill" or "Nuit", a symphony is not "Ça bouge !". */
    private val FORBIDDEN = mapOf(
        RecoKind.CHILL to setOf("metal", "punk"), RecoKind.NIGHT to setOf("metal", "punk"), RecoKind.ENERGY to setOf("classical", "soundtrack"),
    )

    /**
     * Whether a candidate's artist is of the playlist's style: "Dans ton style" holds the families the listener plays; the ambiances turn away an artist
     * plainly of another world. An artist whose tags are not known is not turned away: the rest of the ranking still has to find them close to the listener.
     */
    internal fun suits(kind: RecoKind, c: Candidate, ctx: RankContext): Boolean {
        val tags = c.credits.firstOrNull()?.let { ctx.artistTags[it] }.orEmpty()
        if (tags.isEmpty()) return true
        FORBIDDEN[kind]?.let { if (StyleFit.forbidden(it, tags)) return false }
        if (kind == RecoKind.STYLE && ctx.likedFamilies.isNotEmpty()) return StyleFit.belongs(ctx.likedFamilies, tags, unknownOk = true)
        return true
    }

    private fun decadeMatch(c: Candidate, profile: TasteProfile): Double {
        val year = c.release.year.takeIf { it > 0 } ?: return 0.0
        return profile.decades[year / 10 * 10] ?: 0.0
    }

    private fun scoreFor(kind: RecoKind, c: Candidate, ctx: RankContext, maxNewDays: Int = NEW_DAYS): Scored? {
        val profile = ctx.profile
        val credits = c.credits
        val aff = profile.creditAffinity(credits)
        val prov = c.provenance.maxByOrNull { it.seedAffinity * (if (it.kind == ProvKind.ARTIST) 1.0 else 0.65) }
        val provAff = c.provenance.maxOfOrNull { p ->
            when (p.kind) {
                ProvKind.ARTIST -> p.seedAffinity
                ProvKind.RELATED_TRACK -> p.seedAffinity * 0.65
                ProvKind.COLLAB -> p.seedAffinity * 0.7
                ProvKind.GENRE -> p.seedAffinity * 0.3
                ProvKind.MOOD_QUERY -> 0.0
            }
        } ?: 0.0
        // Found several ways is a stronger tie than found one way.
        val agreement = (c.provenance.map { it.kind to it.seed }.distinct().size - 1).coerceIn(0, 2) * 0.05
        val taste = (max(aff, provAff) + agreement).coerceIn(0.0, 1.0)
        val artistKnown = credits.any { it in profile.knownArtists || ctx.local.hasArtist(it) }
        val novelty = if (artistKnown) 0.3 else 1.0
        val dislike = profile.dislike(credits, kind.key)
        // A "related" entry not yet known to be a song is ranked behind the ones that are: it is checked before it is offered.
        val depth = if (kind == RecoKind.DISCOVERY || kind == RecoKind.STYLE || kind == RecoKind.DAILY) depthAdjust(c, ctx) else 0.0
        val base = taste - 0.5 * dislike - historyPenalty(c, ctx) + jitter(c, ctx) + depth - if (c.confirmedSong) 0.0 else 0.1
        val cluster = prov?.seed?.let(ArtistNames::key)?.ifEmpty { null } ?: credits.firstOrNull().orEmpty()
        val seedName = prov?.seed.orEmpty()
        val artistName = credits.firstOrNull()?.let { profile.nameOf(it) }.orEmpty()
        val bestCredit = credits.maxByOrNull { profile.affinity(it) }

        fun tasteReason(): Reason = when {
            aff >= 0.2 && bestCredit != null -> Reason(ReasonCode.LISTENED_ARTIST, profile.nameOf(bestCredit))
            prov?.kind == ProvKind.COLLAB -> Reason(ReasonCode.COLLAB, seedName)
            prov?.kind == ProvKind.RELATED_TRACK -> Reason(ReasonCode.RELATED_TO, seedName)
            prov?.kind == ProvKind.GENRE -> Reason(ReasonCode.GENRE, seedName)
            prov?.kind == ProvKind.ARTIST && prov.seedAffinity >= 0.15 -> Reason(ReasonCode.LISTENED_ARTIST, seedName)
            aff > 0.0 -> Reason(ReasonCode.LIBRARY_ARTIST, artistName)
            else -> Reason(ReasonCode.NONE)
        }

        // A remix, a live cut or an acoustic take of a song the listener already has is not new to them: kept for the
        // energetic playlist only, where a remix is the point.
        val variantOfKnown = TrackIdentity.baseIdentity(c.title, c.artist) in profile.knownBases
        if (variantOfKnown && kind != RecoKind.ENERGY) return null

        // The playlist's own style, judged as Home judges its rows: on the artist's tags.
        if (!suits(kind, c, ctx)) return null

        return when (kind) {
            RecoKind.DISCOVERY -> {
                if (taste < 0.2) return null
                // Mostly artists the listener does not know; a known artist's unheard song is a lesser discovery.
                val score = 0.5 * novelty + 0.45 * taste + 0.05 * decadeMatch(c, profile) + (base - taste)
                val reason = if (!artistKnown && seedName.isNotEmpty() && prov?.kind != ProvKind.GENRE) Reason(ReasonCode.EXPLORATION, seedName) else tasteReason()
                Scored(c, score, reason, cluster)
            }
            RecoKind.STYLE -> {
                if (taste < 0.25) return null
                val score = 0.7 * taste + 0.15 * novelty + 0.15 * decadeMatch(c, profile) + (base - taste)
                Scored(c, score, tasteReason(), cluster)
            }
            RecoKind.DAILY -> {
                if (taste < 0.1) return null
                val score = 0.5 * taste + 0.3 * novelty + 0.2 * decadeMatch(c, profile) + (base - taste)
                Scored(c, score, tasteReason(), cluster)
            }
            RecoKind.NEW -> {
                if (!isRecentRelease(c, ctx, maxNewDays)) return null
                if (taste < 0.15) return null
                val score = 0.5 * taste + 0.35 * recency(c, ctx) + 0.15 * novelty + (base - taste)
                val reason = if (aff >= 0.25 && bestCredit != null) Reason(ReasonCode.NEW_FROM_ARTIST, profile.nameOf(bestCredit)) else Reason(ReasonCode.NEW_RELEASE)
                Scored(c, score, reason, cluster)
            }
            RecoKind.ENERGY, RecoKind.CHILL, RecoKind.NIGHT -> {
                val mood = when (kind) { RecoKind.ENERGY -> Mood.ENERGY; RecoKind.CHILL -> Mood.CHILL; else -> Mood.NIGHT }
                // The ambience is judged on what the song is (its tempo, its loudness, the tags of the song and of the artist), never on its name alone: a loud
                // K-pop song called "All Night" is no calm night song. Night is the stricter of the calm ones, so a song fits one and is kept from the other.
                val features = ctx.songFeatures[c.identity] ?: c.bpm?.let { SongFeatures(bpm = it) }
                val artistTags = c.credits.firstOrNull()?.let { ctx.artistTags[it] }.orEmpty()
                val verdict = MoodJudge.verdict(mood, features, artistTags, c.title, ctx.moodPool) ?: return null
                // Known artist-tag family match gives genre+mood discoveries a genuine taste tie, while untagged farmed uploads remain excluded.
                val familyTie = if (ctx.likedFamilies.isNotEmpty() && artistTags.isNotEmpty() && StyleFit.families(artistTags).any { it in ctx.likedFamilies }) 0.25 else 0.0
                val effectiveTaste = max(taste, familyTie)
                if (effectiveTaste < MOOD_MIN_TASTE) return null
                val score = 0.55 * verdict + 0.45 * effectiveTaste + (base - taste)
                val code = when (mood) { Mood.CHILL -> ReasonCode.CALM; Mood.NIGHT -> ReasonCode.NIGHT; Mood.ENERGY -> ReasonCode.ENERGETIC }
                Scored(c, score, Reason(code), cluster)
            }
        }
    }
}

/** When a playlist is due again. */
object Renewal {
    /** A daily playlist is due on a new calendar day; a weekly one after seven days. */
    fun isDue(cadence: Cadence, lastAtMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (lastAtMs <= 0L) return true
        if (nowMs < lastAtMs) return false
        return when (cadence) {
            Cadence.DAILY -> {
                val last = java.time.Instant.ofEpochMilli(lastAtMs).atZone(zone).toLocalDate()
                val now = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
                now.isAfter(last)
            }
            Cadence.WEEKLY -> nowMs - lastAtMs >= 7L * 86_400_000L
        }
    }

    /** The value tie-breaking varies with: the day for the daily mix, the week number for the others. */
    fun variationOf(kind: RecoKind, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val day = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().toEpochDay()
        return if (kind.cadence == Cadence.DAILY) day else Math.floorDiv(day, 7L)
    }
}
