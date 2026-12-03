package com.ikko.aura.reco

import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** Where the pipeline reads what it knows and writes what it makes. Nothing in it reaches the player. */
interface RecoStore {
    suspend fun profileInputs(nowMs: Long): ProfileInputs
    suspend fun localIndex(): TrackIdentity.Index
    /** Keys of the blocked artists. */
    suspend fun blockedArtists(): Set<String>
    /** The names of the blocked artists, as the listener blocked them: what the catalogues are asked about. */
    suspend fun blockedNames(): List<String> = emptyList()
    /** Ids and identity keys of what the listener hid, disliked or called known. */
    suspend fun hidden(): Set<String>
    suspend fun history(): Map<String, Long>
    /** Kind → when it was last generated (0 if never). */
    suspend fun generatedAt(): Map<RecoKind, Long>
    /** Kind → when a renewal last tried, whatever came of it (0 if never). */
    suspend fun attemptedAt(): Map<RecoKind, Long>
    suspend fun sourceOrder(): List<String>
    /** Replaces a playlist with [picks] and records them as proposed. */
    suspend fun commit(kind: RecoKind, picks: List<Pick>, nowMs: Long)
    /** Records that an attempt left the previous playlist in place. */
    suspend fun keep(kind: RecoKind, status: String, nowMs: Long)
}

/** A renewal that found no source to ask or no answer: not counted as a try, so the next opening tries again. */
const val STATUS_UNAVAILABLE = "unavailable"

enum class RunStatus { UPDATED, NOTHING_DUE, NO_SOURCE, NO_PROFILE, SOURCES_FAILED }

data class RunResult(val status: RunStatus, val updated: Set<RecoKind> = emptySet(), val kept: Set<RecoKind> = emptySet())

/**
 * One renewal, end to end: signals → profile → candidates → filter → rank → write. Everything it touches is behind
 * [RecoStore] and [CandidateSource], so it runs the same on a phone and in a test. It never calls the player: a
 * renewal only replaces the rows of playlists, and a queue the listener is playing keeps its own songs.
 */
class RecoPipeline(
    private val store: RecoStore,
    private val sources: suspend () -> List<CandidateSource>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    /** Diagnostics only: what was asked and found. Never carries anything the listener did not already have on the device. */
    private val log: (String) -> Unit = {},
    /** What an outside catalogue says of artists: keeps out what has nothing to do with the listener's taste. */
    private val insight: ArtistInsight? = null,
    private val authority: com.ikko.aura.reco.authority.ArtistAuthority? = null,
    private val verifier: com.ikko.aura.reco.authority.DiscographyVerifier? = null,
    private val deezerClient: com.ikko.aura.data.deezer.DeezerClient? = null,
    /** What can be measured of a song (tempo, loudness, its tags): what the ambiances are judged on. */
    private val features: SongFeatureSource? = null,
    /** The fewest songs a playlist needs to replace the previous one; null for each playlist's own (see [Ranker.Spec.acceptable]). */
    private val playlistFloor: Int? = null,
) {
    /**
     * Most specific first: a song fits the narrowest playlist it can, the broad ones take what is left. Discovery comes
     * before style because strangers are what is scarce: style has the listener's own artists to draw on.
     */
    private val order = listOf(RecoKind.NEW, RecoKind.ENERGY, RecoKind.NIGHT, RecoKind.CHILL, RecoKind.DISCOVERY, RecoKind.STYLE, RecoKind.DAILY)

    suspend fun refresh(requested: Set<RecoKind>? = null, force: Boolean = false): RunResult {
        val now = clock()
        val generated = store.generatedAt()
        val attempted = store.attemptedAt()
        val kinds = (requested ?: RecoKind.entries.toSet()).filter { k ->
            // Due by its cadence — and not tried again at every opening of the app when the last try found too little.
            force || (Renewal.isDue(k.cadence, generated[k] ?: 0L, now, zone) && now - (attempted[k] ?: 0L) >= RETRY_AFTER_MS)
        }.toSet()
        if (kinds.isEmpty()) return RunResult(RunStatus.NOTHING_DUE)

        val live = sources().filter { runCatching { it.available() }.getOrDefault(false) }
        if (live.isEmpty()) {
            kinds.forEach { store.keep(it, STATUS_UNAVAILABLE, now) }
            return RunResult(RunStatus.NO_SOURCE, kept = kinds)
        }

        val inputs = store.profileInputs(now)
        val profile = TasteProfileBuilder.build(inputs)
        val blocked = store.blockedArtists()
        if (profile.artists.isEmpty() && profile.seeds.isEmpty()) {
            kinds.forEach { store.keep(it, "none", now) }
            return RunResult(RunStatus.NO_PROFILE, kept = kinds)
        }

        val variation = kinds.maxOf { Renewal.variationOf(it, now, zone) }
        // Similar artists from Last.fm and Deezer related graphs: verified and deduplicated
        val similarQueries = runCatching { similarArtistQueries(insight, profile, blocked, variation) }.getOrDefault(emptyList())
        val (recentQueries, recentDates) = if (RecoKind.NEW in kinds) {
            runCatching { recentReleaseQueries(profile, blocked, similarQueries, now) }.getOrDefault(emptyList<RecoQuery>() to emptyMap())
        } else emptyList<RecoQuery>() to emptyMap()
        val queries = (similarQueries + recentQueries + QueryPlan.build(profile, kinds, variation, blocked))
            .distinctBy { it.javaClass to it.text.lowercase() }
        val gathered = CandidateGatherer.gather(live, queries)
        if (gathered.candidates.isEmpty()) {
            kinds.forEach { store.keep(it, STATUS_UNAVAILABLE, now) }
            return RunResult(RunStatus.SOURCES_FAILED, kept = kinds)
        }

        log("queries=${queries.size} candidates=${gathered.candidates.size} health=${gathered.health}")
        val sourceOrder = store.sourceOrder()
        val hidden = store.hidden()
        // What the artists' best-known songs are, so that a discovery is not their hit again.
        val hits = insight?.let { i -> runCatching { hitsOf(i, gathered.candidates) }.getOrDefault(emptyMap()) }.orEmpty()
        val ctxBase0 = RankContext(
            profile = profile,
            local = store.localIndex(),
            blocked = blocked,
            hidden = hidden,
            history = store.history(),
            nowMs = now,
            zone = zone,
            variation = variation,
            sourceOrder = sourceOrder,
            hits = hits,
        )
        val sourcesById = live.associateBy { it.id }
        // What each source said about a song when asked, kept for the whole renewal: a song is looked up once.
        val checked = HashMap<String, Verification>()
        var pool = withCollabs(CandidateMerger.merge(gathered.candidates, sourceOrder), profile).map { c ->
            if (c.release.reliability != DateReliability.EXACT) {
                recentDates[c.identity]?.let { d -> c.copy(release = Release.ofDate(d)) } ?: c
            } else c
        }
        insight?.let { i ->
            val before = pool.size
            pool = runCatching { TasteGate(i, profile, store.blockedNames()).apply(pool) }.getOrDefault(pool)
            log("taste gate: $before -> ${pool.size}")
        }
        // What the artists of the candidates are, by their own tags: what every playlist judges its style on (see [StyleFit]).
        val artistTags = runCatching { tagsOf(insight, pool, profile) }.getOrDefault(emptyMap())
        // The songs the ambiances may draw from are measured (their tempo, their loudness, the tags of the song): the closest to the listener first.
        val moodsAsked = kinds.any { it == RecoKind.ENERGY || it == RecoKind.NIGHT || it == RecoKind.CHILL }
        val songFeatures = if (moodsAsked && features != null) {
            // From as many artists as possible, the closest (or genre-matched for mood queries) first.
            val toMeasure = FeatureSelection.spread(
                pool.filter { Eligibility.excluded(it, ctxBase0) == null },
                MAX_FEATURE_LOOKUPS,
                perArtist = 4,
            ) { c ->
                val fam = c.credits.firstOrNull()?.let { artistTags[it] }
                    ?.let { if (ctxBase0.likedFamilies.isNotEmpty() && StyleFit.families(it).any { f -> f in ctxBase0.likedFamilies }) 0.25 else 0.0 }
                    ?: 0.0
                maxOf(tieOf(c, profile), fam)
            }
            runCatching { features?.featuresOf(toMeasure, FEATURE_BUDGET_MS) }.getOrNull().orEmpty()
        } else emptyMap()
        log("tags=${artistTags.size} measured=${songFeatures.size} heard=${songFeatures.values.count { it.probe != null }}")
        val ctxBase = ctxBase0.copy(artistTags = artistTags, songFeatures = songFeatures)
        // Dates of recent releases are not in a search result: asked for the few that could be new.
        if (RecoKind.NEW in kinds) {
            lookUp(pool.filter { needsDate(it, ctxBase) }.sortedByDescending { tieOf(it, profile) }.take(MAX_DATE_LOOKUPS), sourcesById, checked)
            val seen = pool.map { applied(it, checked[it.id]) }
            log(
                "pool=${seen.size} dated=${seen.count { it.release.reliability == DateReliability.EXACT }} " +
                    "recent=${seen.count { Ranker.isRecentRelease(it, ctxBase) }}",
            )
        }

        // Entries a source lists beside a song may be clips or talks: those with a tie to the listener are asked about
        // first, so the songs among them are known — with their album and artists — before anything is chosen.
        lookUp(
            pool.filter { it.sourceId == "ytm" && !it.confirmedSong && Eligibility.excluded(it, ctxBase) == null }
                .sortedByDescending { tieOf(it, profile) }.take(MAX_SONG_CHECKS),
            sourcesById, checked,
        )

        val used = HashSet<String>()
        // Songs a source refused, that are not songs, or that the listener has (found out by asking): out of every playlist.
        val rejected = HashSet<String>()
        val updated = LinkedHashSet<RecoKind>()
        val kept = LinkedHashSet<RecoKind>()
        // The ranking itself is CPU work: off the I/O threads the renewal is launched on, and stopped between two steps if nobody waits for it.
        val job = currentCoroutineContext()[Job]
        val cancel: () -> Unit = { job?.ensureActive() }
        for (kind in order.filter { it in kinds }) {
            val spec = Ranker.specOf(kind)
            // Ties are broken by the playlist's own cadence: the day for the daily mix, the week for the others. The renewal's shared value
            // was the largest of them (the day), which made a weekly playlist renewed with the daily one change its ties every day.
            val ctxKind = ctxBase.copy(variation = Renewal.variationOf(kind, now, zone))
            var picks: List<Pick> = emptyList()
            for (attempt in 0 until 15) {
                currentCoroutineContext().ensureActive()
                val ctx = ctxKind.copy(hidden = hidden + rejected)
                val usedNow = HashSet(used)
                val selected = withContext(Dispatchers.Default) {
                    val primary = Ranker.select(kind, pool.map { applied(it, checked[it.id]) }, ctx, usedNow)
                    if (primary.size >= spec.target || used.isEmpty()) {
                        primary
                    } else {
                        // Prefer unused tracks across mixes, but top up from already-used tracks when a mix would otherwise fall short of 30.
                        // The first pass counts against the limits per artist and per seed: the completion does not start them again.
                        val takenIds = primary.mapTo(HashSet()) { it.candidate.identity }
                        val extra = Ranker.select(kind, pool.map { applied(it, checked[it.id]) }, ctx, takenIds, already = primary)
                        (primary + extra).sortedByDescending { it.score }.take(spec.target)
                    }
                }
                lookUp(selected.map { it.candidate }, sourcesById, checked)
                val verified = selected.map { p -> p.copy(candidate = applied(p.candidate, checked[p.candidate.id])) }
                val bad = ArrayList<Pick>()
                for (p in verified) {
                    if (!acceptable(p.candidate, checked[p.candidate.id], ctx)) {
                        bad += p
                    }
                }
                picks = verified - bad.toSet()
                log("${kind.key} attempt=$attempt selected=${selected.size} refused=${bad.size} kept=${picks.size}")
                if (bad.isEmpty()) break
                rejected += bad.map { it.candidate.identity }
            }
            // A short list is kept short rather than padded; a very short one is not worth replacing the last one with.
            if (picks.size >= (playlistFloor?.let { maxOf(it, spec.minimum / 2) } ?: spec.acceptable)) {
                picks.forEach { used += it.candidate.identity }
                // Chosen best first; heard in the order that flows (see [PlaylistFlow]).
                val ordered = withContext(Dispatchers.Default) {
                    try { PlaylistFlow.sequence(kind, picks, ctxKind, cancel) } catch (e: CancellationException) { throw e } catch (e: Exception) { picks }
                }
                store.commit(kind, ordered, now)
                updated += kind
            } else {
                // What the list was short of, kept with the status (the screen reads its beginning) and in the log.
                val why = withContext(Dispatchers.Default) {
                    runCatching { Ranker.funnel(kind, pool.map { applied(it, checked[it.id]) }, ctxKind.copy(hidden = hidden + rejected), used) }.getOrDefault("?")
                }
                log("${kind.key} short: ${picks.size} of ${spec.acceptable} ($why)")
                store.keep(kind, "kept|${picks.size}/${spec.acceptable} $why", now)
                kept += kind
            }
        }
        return RunResult(RunStatus.UPDATED, updated, kept)
    }

    /**
     * Artists close to the listener's top ones, by Last.fm and Deezer: those named by several of them first, and the closest of each; never
     * one the listener already has, nor a blocked one.
     */
    private suspend fun similarArtistQueries(
        insight: ArtistInsight?,
        profile: TasteProfile,
        blocked: Set<String>,
        variation: Long = 0L,
    ): List<RecoQuery> = coroutineScope {
        val core = profile.topArtists(10, excluding = blocked)
        val poolRest = profile.topArtists(32, excluding = blocked + core.toSet())
        val rotated = if (poolRest.isEmpty()) emptyList() else List(minOf(8, poolRest.size)) { i ->
            poolRest[((variation + i * 5) % poolRest.size).toInt().coerceAtLeast(0)]
        }.distinct()
        val tops = (core + rotated).distinct()
        val lastFmLists = if (insight != null) {
            tops.map { k -> async { k to withTimeoutOrNull(8_000L) { insight.similar(profile.nameOf(k)) }.orEmpty() } }.awaitAll()
        } else emptyList()

        val deezerLists = if (deezerClient != null && authority != null) {
            tops.map { k ->
                async {
                    val name = profile.nameOf(k)
                    val resolved = authority.resolve(name, profile.genres.keys)
                    val dId = resolved?.deezerId
                    if (dId != null && dId > 0) {
                        val related = runCatching { deezerClient.getRelatedArtists(dId, limit = 20) }.getOrDefault(emptyList())
                            .filter { it.nbFan >= MIN_DEEZER_RELATED_FANS && !Eligibility.isJunkArtist(it.name) }
                        k to related.map { it.name }
                    } else {
                        k to emptyList()
                    }
                }
            }.awaitAll()
        } else emptyList()

        val score = HashMap<String, Double>()
        val names = HashMap<String, String>()
        val seedOf = HashMap<String, String>()
        for ((seed, similar) in lastFmLists) {
            similar.take(15).forEachIndexed { i, name ->
                val key = ArtistNames.key(name)
                if (key.isEmpty() || key in profile.knownArtists || key in blocked || profile.affinity(key) > 0.0) return@forEachIndexed
                score.merge(key, profile.affinity(seed) * (1.0 - i / 20.0), Double::plus)
                names.putIfAbsent(key, name)
                seedOf.putIfAbsent(key, profile.nameOf(seed))
            }
        }
        for ((seed, related) in deezerLists) {
            related.take(15).forEachIndexed { i, name ->
                val key = ArtistNames.key(name)
                if (key.isEmpty() || key in profile.knownArtists || key in blocked || profile.affinity(key) > 0.0) return@forEachIndexed
                score.merge(key, profile.affinity(seed) * (1.0 - i / 20.0), Double::plus)
                names.putIfAbsent(key, name)
                seedOf.putIfAbsent(key, profile.nameOf(seed))
            }
        }

        // Degree-2 expansion: explore neighbors of the top 10 degree-1 discoveries (rotated by variation) so recommendations do not loop on the same circle.
        val degree1Seeds = score.entries.sortedByDescending { it.value }.take(14)
            .let { list ->
                if (list.size <= 8) list else List(8) { i -> list[((variation + i * 3) % list.size).toInt().coerceAtLeast(0)] }.distinctBy { it.key }
            }
        if (degree1Seeds.isNotEmpty() && (insight != null || (deezerClient != null && authority != null))) {
            withTimeoutOrNull(6_000L) {
                degree1Seeds.map { (deg1Key, deg1Score) ->
                    async {
                        val deg1Name = names.getValue(deg1Key)
                        val rootSeed = seedOf.getValue(deg1Key)
                        val lfm = if (insight != null) runCatching { insight.similar(deg1Name) }.getOrDefault(emptyList()).orEmpty() else emptyList()
                        val dz = if (deezerClient != null && authority != null) {
                            val dId = authority.resolve(deg1Name, profile.genres.keys)?.deezerId
                            if (dId != null && dId > 0) {
                                runCatching { deezerClient.getRelatedArtists(dId, limit = 12) }.getOrDefault(emptyList())
                                    .filter { it.nbFan >= MIN_DEEZER_HOP2_FANS && !Eligibility.isJunkArtist(it.name) }
                                    .map { it.name }
                            } else emptyList()
                        } else emptyList()
                        Triple(rootSeed, deg1Score, (lfm.take(8) + dz.take(8)).distinct())
                    }
                }.awaitAll()
            }.orEmpty().forEach { (rootSeed, deg1Score, hop2) ->
                hop2.forEachIndexed { i, name ->
                    val key = ArtistNames.key(name)
                    if (key.isEmpty() || key in profile.knownArtists || key in blocked || profile.affinity(key) > 0.0) return@forEachIndexed
                    score.merge(key, deg1Score * 0.55 * (1.0 - i / 20.0), Double::plus)
                    names.putIfAbsent(key, name)
                    seedOf.putIfAbsent(key, rootSeed)
                }
            }
        }

        val topSimilar = score.entries.sortedByDescending { it.value }.take(MAX_SIMILAR_ARTISTS)
        val verifiedSimilar = ArrayList<RecoQuery>()
        for ((key, s) in topSimilar) {
            val candidateName = names.getValue(key)
            val seedName = seedOf.getValue(key)
            if (Eligibility.isJunkArtist(candidateName)) continue
            if (authority != null) {
                val resolved = authority.resolve(candidateName, profile.genres.keys)
                val identified = resolved != null && (resolved.deezerId != null || !resolved.mbid.isNullOrBlank())
                if (!identified) continue
                if (resolved != null && resolved.mbid.isNullOrBlank() && resolved.deezerId != null) {
                    val dz = authority.deezerArtist(candidateName)
                    if (dz != null && dz.nbFan < MIN_DEEZER_RELATED_FANS) continue
                }
                if (resolved != null && resolved.primaryTags.isNotEmpty() && profile.genres.isNotEmpty()) {
                    val hasMatch = resolved.primaryTags.any { t -> profile.genres.containsKey(t) }
                    if (!hasMatch && (resolved.primaryTags.contains("spoken word") || resolved.primaryTags.contains("comedy") || resolved.primaryTags.contains("religious"))) {
                        continue
                    }
                }
            }
            verifiedSimilar += RecoQuery.SimilarArtist(candidateName, seedName, (0.45 + s * 0.2).coerceAtMost(0.8))
        }
        verifiedSimilar
    }

    /** Recent albums/singles/EPs released in the last [Ranker.NEW_DAYS] days by the listener's top artists and similar artists (via Deezer). */
    private suspend fun recentReleaseQueries(
        profile: TasteProfile,
        blocked: Set<String>,
        similarQueries: List<RecoQuery>,
        nowMs: Long,
    ): Pair<List<RecoQuery>, Map<String, java.time.LocalDate>> = coroutineScope {
        val auth = authority ?: return@coroutineScope emptyList<RecoQuery>() to emptyMap()
        val dz = deezerClient ?: return@coroutineScope emptyList<RecoQuery>() to emptyMap()
        val today = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val cutoff = today.minusDays(Ranker.NEW_DAYS.toLong())
        val officialTypes = setOf("album", "single", "ep")
        val topSeeds = profile.topArtists(24, excluding = blocked).map { k -> profile.nameOf(k) to profile.affinity(k) }
        val similarSeeds = similarQueries.filterIsInstance<RecoQuery.SimilarArtist>().take(30).map { it.name to it.affinity }
        val artistsToCheck = (topSeeds + similarSeeds).distinctBy { ArtistNames.key(it.first) }
        val gate = Semaphore(6)
        val recentAlbums = withTimeoutOrNull(14_000L) {
            artistsToCheck.map { (name, aff) ->
                async {
                    gate.withPermit {
                        val dId = auth.resolve(name, profile.genres.keys)?.deezerId ?: return@withPermit emptyList()
                        runCatching { dz.getArtistAlbums(dId, limit = 100) }.getOrDefault(emptyList())
                            .mapNotNull { alb ->
                                if (alb.recordType !in officialTypes) return@mapNotNull null
                                val d = alb.releaseDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
                                if (!d.isAfter(cutoff) || d.isAfter(today.plusDays(1))) return@mapNotNull null
                                Triple(name, aff, alb to d)
                            }
                            .sortedByDescending { it.third.second }
                            .take(2)
                    }
                }
            }.awaitAll().flatten()
        }.orEmpty().sortedByDescending { it.third.second }.take(48)

        val queries = ArrayList<RecoQuery>()
        val dates = HashMap<String, java.time.LocalDate>()
        withTimeoutOrNull(12_000L) {
            recentAlbums.map { (artistName, aff, albPair) ->
                async {
                    gate.withPermit {
                        val (alb, date) = albPair
                        val tracks = runCatching { dz.getAlbumTracks(alb.id) }.getOrDefault(emptyList()).take(2)
                        Triple(artistName, aff, tracks to date)
                    }
                }
            }.awaitAll()
        }.orEmpty().forEach { (artistName, aff, pair) ->
            val (tracks, date) = pair
            for (t in tracks) {
                queries += RecoQuery.ByArtist(artistName, aff, t.title)
                dates[TrackIdentity.key(t.title, artistName)] = date
            }
        }
        queries.take(64) to dates
    }

    /** The tags of the artists the candidates are by, the ones with the closest tie to the listener first. */
    private suspend fun tagsOf(insight: ArtistInsight?, pool: List<Candidate>, profile: TasteProfile): Map<String, List<String>> = coroutineScope {
        if (insight == null) return@coroutineScope emptyMap()
        val gate = Semaphore(6)
        pool.groupBy { it.credits.firstOrNull().orEmpty() }.filterKeys { it.isNotEmpty() }.entries
            .sortedByDescending { (_, list) ->
                list.maxOf { c -> maxOf(tieOf(c, profile), if (c.provenance.any { it.kind == ProvKind.MOOD_QUERY }) 0.15 else 0.0) }
            }.take(MAX_TAG_LOOKUPS)
            .map { (key, list) ->
                async { gate.withPermit { key to withTimeoutOrNull(6_000L) { insight.tags(ArtistNames.primary(list.first().artist)) } } }
            }.awaitAll()
            .mapNotNull { (key, tags) -> tags?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }?.let { key to it } }.toMap()
    }

    /** The most played songs of the artists the candidates are by (the most represented first), as title keys. */
    private suspend fun hitsOf(insight: ArtistInsight, candidates: List<Candidate>): Map<String, List<String>> = coroutineScope {
        val gate = Semaphore(4)
        candidates.groupBy { it.credits.firstOrNull().orEmpty() }.filterKeys { it.isNotEmpty() }.entries
            .sortedByDescending { it.value.size }.take(MAX_HIT_LOOKUPS)
            .map { (key, list) ->
                async { gate.withPermit { key to withTimeoutOrNull(6_000L) { insight.topTracks(ArtistNames.primary(list.first().artist)) } } }
            }.awaitAll()
            .mapNotNull { (key, top) -> top?.takeIf { it.isNotEmpty() }?.let { key to it.map(TrackIdentity::titleKey) } }.toMap()
    }

    /** The candidate as what its source said when asked adds to it: the album its page names, a stated date, a song. */
    private fun applied(c: Candidate, v: Verification?): Candidate {
        if (v == null) return c
        val release = v.release?.takeIf { it.reliability != DateReliability.UNKNOWN }
        // The page of an official release names who the song is by, collaborations included: better than a channel's name.
        val artists = v.artists.filter { it.isNotBlank() }
        return c.copy(
            artist = if (artists.isNotEmpty()) artists.first() else c.artist,
            extraCredits = if (artists.size > 1) (c.extraCredits + artists.drop(1)).distinct() else c.extraCredits,
            album = if (c.album.isBlank() && !v.album.isNullOrBlank()) v.album else c.album,
            release = if (release != null && rank(release) > rank(c.release)) release else c.release,
            tags = (c.tags + v.tags).distinct(),
            // The page has the last word: an official release's description makes it a song, any other page is a video
            // (a clip, a session, a talk) whatever list it was found in. Only when the page could not be read does the
            // list it came from (a search of songs) stand.
            confirmedSong = v.isSong ?: c.confirmedSong,
            playability = if (v.playable == true) Playability.VERIFIED else c.playability,
        )
    }

    private fun rank(r: Release) = when (r.reliability) { DateReliability.EXACT -> 2; DateReliability.YEAR -> 1; DateReliability.UNKNOWN -> 0 }

    /**
     * Whether a song can be offered once its source has been asked: not refused, a song and not a video, and not a
     * song of an album (or a recording) the listener has — which the page may only reveal now.
     * Enforces strict verified discography integrity and disambiguation.
     */
    private suspend fun acceptable(c: Candidate, v: Verification?, ctx: RankContext): Boolean {
        if (v?.playable == false) return false
        // Of the sources, only YouTube Music mixes videos in with songs: its songs must be vouched for, by an official
        // release's own description, or — when the page could not be read — by the search of songs they came from.
        if (c.sourceId == "ytm" && !c.confirmedSong) return false
        if (Eligibility.excluded(c, ctx) != null) return false

        // Discography integrity and anti-fake-artist verification:
        // - For identified artists: verify the track/album belongs to their official catalogue.
        // - For unknown strangers coming solely from noisy discovery queries (mood, genre, YouTube "up next"):
        //   require that the artist actually exists in MusicBrainz or has a real Deezer audience (>= MIN_DEEZER_DISCOVERY_FANS),
        //   keeping AI slop and non-existent uploaders out of recommendations.
        if (authority != null && verifier != null) {
            val primaryArtist = ArtistNames.primary(c.artist, beforeAmpersand = true)
            val primaryKey = ArtistNames.key(primaryArtist)
            if (primaryArtist.isNotEmpty()) {
                val resolved = authority.resolve(primaryArtist, ctx.profile.genres.keys)
                val identified = resolved != null && (resolved.deezerId != null || !resolved.mbid.isNullOrBlank())
                val isStranger = primaryKey.isNotEmpty() &&
                    ctx.profile.affinity(primaryKey) <= 0.0 &&
                    primaryKey !in ctx.profile.knownArtists &&
                    !ctx.local.hasArtist(primaryKey)
                val onlyNoisyDiscovery = c.provenance.isNotEmpty() && c.provenance.all {
                    it.kind == ProvKind.MOOD_QUERY || it.kind == ProvKind.GENRE || it.kind == ProvKind.RELATED_TRACK
                }
                if (isStranger && onlyNoisyDiscovery) {
                    if (!identified) {
                        log("Excluded unverified stranger from discovery: ${c.artist} - ${c.title}")
                        return false
                    }
                    if (resolved != null && resolved.mbid.isNullOrBlank() && resolved.deezerId != null) {
                        val dz = authority.deezerArtist(primaryArtist)
                        if (dz != null && dz.nbFan < MIN_DEEZER_DISCOVERY_FANS) {
                            log("Excluded low-signal stranger (${dz.nbFan} fans): ${c.artist} - ${c.title}")
                            return false
                        }
                    }
                }
                if (resolved != null && identified) {
                    val selfTitledSingle = c.confirmedSong && c.album.isNotBlank() &&
                        !verifier.isKnownCompilationOrPlaylist(c.album) &&
                        !verifier.isKnownCompilationOrPlaylist(c.title) &&
                        TrackIdentity.baseKey(c.album) == TrackIdentity.baseKey(c.title)
                    val isOfficial = verifier.isOfficialTrackAndRelease(resolved, c.title, c.album) ||
                        (c.confirmedSong && c.album.isNotBlank() && verifier.isOfficialAlbum(resolved, c.album)) ||
                        selfTitledSingle ||
                        // A catalogue that knows a handful of titles (a namesake's, a truncated one) cannot say a song is not the artist's.
                        (c.confirmedSong && !verifier.knowsEnough(resolved))
                    if (!isOfficial) {
                        log("Excluded non-official candidate: ${c.artist} - ${c.title} on [${c.album}]")
                        return false
                    }
                }
            }
        }
        return true
    }

    private fun tieOf(c: Candidate, profile: TasteProfile): Double =
        maxOf(profile.creditAffinity(c.credits), c.provenance.maxOfOrNull { it.seedAffinity } ?: 0.0)

    /** A song whose date could settle whether it is new: undated or dated this year, with a tie to the listener. */
    private fun needsDate(c: Candidate, ctx: RankContext): Boolean =
        (c.release.reliability == DateReliability.UNKNOWN || (c.release.reliability == DateReliability.YEAR && c.release.year >= ctx.today.year)) &&
            Eligibility.excluded(c, ctx) == null && tieOf(c, ctx.profile) >= 0.15

    /** Asks the sources about [candidates] not asked about yet, a few at a time. */
    private suspend fun lookUp(candidates: List<Candidate>, sources: Map<String, CandidateSource>, into: MutableMap<String, Verification>) = coroutineScope {
        val gate = Semaphore(5)
        candidates.filter { it.id !in into }.distinctBy { it.id }.map { c ->
            async {
                // A source that lists a song as playable (a server's own file) needs no asking.
                val source = sources[c.sourceId]
                val v = when {
                    source == null -> Verification(null)
                    c.playability == Playability.VERIFIED && c.confirmedSong -> Verification(true)
                    else -> gate.withPermit {
                        try { withTimeoutOrNull(15_000L) { source.verify(c) } } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                    } ?: Verification(null)
                }
                c.id to v
            }
        }.awaitAll().forEach { (id, v) -> into[id] = v }
    }

    /** Songs credited with one of the listener's artists that is not their primary one: a tie worth saying. */
    private fun withCollabs(pool: List<Candidate>, profile: TasteProfile): List<Candidate> = pool.map { c ->
        val extra = c.credits.drop(1).filter { profile.affinity(it) >= 0.2 }
        if (extra.isEmpty()) c else {
            val best = extra.maxBy { profile.affinity(it) }
            c.copy(provenance = c.provenance + Provenance(ProvKind.COLLAB, profile.nameOf(best), profile.affinity(best)))
        }
    }

    private companion object {
        /** After an attempt that kept the previous playlist, the next automatic one waits this long. */
        const val RETRY_AFTER_MS = 6L * 60 * 60 * 1000
        const val MAX_DATE_LOOKUPS = 250
        const val MAX_SONG_CHECKS = 120
        const val MAX_SIMILAR_ARTISTS = 70
        const val MAX_HIT_LOOKUPS = 16
        const val MAX_TAG_LOOKUPS = 260
        const val MAX_FEATURE_LOOKUPS = 800
        const val FEATURE_BUDGET_MS = 45_000L
        /** Minimum Deezer fan count for unverified/non-MBID artists entering discovery or similar-artist expansion. */
        const val MIN_DEEZER_RELATED_FANS = 500
        const val MIN_DEEZER_HOP2_FANS = 1_500
        const val MIN_DEEZER_DISCOVERY_FANS = 500
    }
}
