package com.ikko.aura.reco.authority

import com.ikko.aura.data.deezer.DeezerClient
import com.ikko.aura.data.musicbrainz.MusicBrainzArtist
import com.ikko.aura.data.musicbrainz.MusicBrainzClient
import com.ikko.aura.data.deezer.DeezerArtistProfile
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.TrackIdentity
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class DisambiguatedArtist(
    val canonicalKey: String,
    val canonicalName: String,
    val mbid: String?,
    val deezerId: Long?,
    val country: String?,
    val primaryTags: Set<String>,
    val disambiguation: String? = null,
)

@Singleton
class ArtistAuthority(
    private val mbClient: MusicBrainzClient,
    private val deezerClient: DeezerClient,
    private val lastFmTagsProvider: (suspend (String) -> List<String>)? = null,
    private val lastFmMbidProvider: (suspend (String) -> String?)? = null,
    /** The titles of an artist's most played songs on Last.fm: what tells two artists of the same name apart. */
    private val lastFmTopTracksProvider: (suspend (String) -> List<String>)? = null,
    /** The identities settled when the listener chose their artists: asked first, before anything is guessed by name. */
    private val identities: ArtistIdentityStore? = null,
    /** What the catalogues said before, kept on the device between launches. */
    private val persisted: ArtistResolutionStore? = null,
) {
    @Inject
    constructor(
        mbClient: MusicBrainzClient,
        deezerClient: DeezerClient,
        insight: com.ikko.aura.listenbrainz.ListenBrainzInsight,
        identities: ArtistIdentityPrefs,
        persisted: ArtistResolutionRoom,
    ) : this(
        mbClient = mbClient,
        deezerClient = deezerClient,
        lastFmTagsProvider = { insight.tags(it).orEmpty() },
        lastFmMbidProvider = { insight.mbid(it) },
        lastFmTopTracksProvider = { insight.topTracks(it).orEmpty() },
        identities = identities,
        persisted = persisted,
    )
    private val cache = ConcurrentHashMap<String, DisambiguatedArtist>()

    suspend fun resolve(
        name: String,
        listenerContextTags: Set<String> = emptySet(),
    ): DisambiguatedArtist? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val key = ArtistNames.key(clean)
        if (key.isEmpty()) return null
        // "Jäde" and "JADE" share a key once the accents are gone: what is kept is kept under the name with its accents.
        val lookup = lookupKey(clean)

        cache[lookup]?.let { return it }
        // The artist the listener chose, settled then: not guessed again (unless the name asked for is spelt with other accents).
        identities?.get(key)?.takeIf { !hasAccentMismatch(clean, it.canonicalName) }?.let { cache[lookup] = it; return it }
        // Resolved before, in a previous launch: no need to ask MusicBrainz again.
        persisted?.let { store -> runCatching { store.get(lookup, System.currentTimeMillis()) }.getOrNull() }?.let { cache[lookup] = it; return it }

        // 1. Gather external signals: Last.fm MBID and top tags
        val lastFmMbid = runCatching { lastFmMbidProvider?.invoke(clean) }.getOrNull()
        val lastFmTags = runCatching { lastFmTagsProvider?.invoke(clean) }.getOrNull().orEmpty()
            .map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

        val allContextTags = (lastFmTags + listenerContextTags.map { it.trim().lowercase() }).toSet()

        // 2. Query MusicBrainz candidates — only keep candidates that actually match the requested artist name/alias or MBID
        val mbCandidates = runCatching { mbClient.searchArtist(clean) }.getOrDefault(emptyList())
            .filter { cand ->
                val candKey = ArtistNames.key(cand.name)
                candKey == key ||
                    ArtistNames.compatible(candKey, key) ||
                    cand.aliases.any { ArtistNames.key(it) == key } ||
                    (!lastFmMbid.isNullOrEmpty() && cand.mbid.equals(lastFmMbid, ignoreCase = true))
            }

        // Score MusicBrainz candidates
        val bestMb = mbCandidates.maxByOrNull { cand ->
            scoreMbCandidate(cand, clean, key, lastFmMbid, allContextTags)
        }

        // 3. Deezer: the artist of that name, among the namesakes
        val bestDeezer = deezerArtist(clean)

        val canonicalName = bestMb?.name ?: bestDeezer?.name ?: clean
        val combinedTags = LinkedHashSet<String>()
        if (bestMb != null) {
            combinedTags += bestMb.tags.sortedByDescending { it.second }.map { it.first.lowercase() }.take(8)
        }
        combinedTags += lastFmTags

        val resolved = DisambiguatedArtist(
            canonicalKey = ArtistNames.key(canonicalName),
            canonicalName = canonicalName,
            mbid = bestMb?.mbid ?: lastFmMbid,
            deezerId = bestDeezer?.id,
            country = bestMb?.country,
            primaryTags = combinedTags,
            disambiguation = bestMb?.disambiguation,
        )

        cache[lookup] = resolved
        persisted?.let { store -> runCatching { store.put(lookup, resolved, System.currentTimeMillis()) } }
        return resolved
    }

    /**
     * Settles who [name] is, once and for all: looked up afresh with every signal there is (Last.fm, MusicBrainz, Deezer), then kept, so that
     * nothing that follows guesses by name again. Called when the listener chooses an artist. Null (nothing kept) when no catalogue knows them.
     */
    suspend fun pin(name: String, listenerContextTags: Set<String> = emptySet()): DisambiguatedArtist? {
        val key = ArtistNames.key(name.trim())
        if (key.isEmpty()) return null
        identities?.remove(key)
        cache.remove(lookupKey(name.trim()))
        deezerCache.remove(lookupKey(name.trim()))
        val resolved = resolve(name, listenerContextTags) ?: return null
        if (resolved.deezerId == null && resolved.mbid.isNullOrBlank()) return null
        identities?.put(key, resolved)
        return resolved
    }

    /** Whether [name] is an artist the listener chose and whose identity is settled. */
    fun isPinned(name: String): Boolean = identities?.get(ArtistNames.key(name.trim())) != null

    private class DeezerPick(val artist: DeezerArtistProfile?)
    private val deezerCache = ConcurrentHashMap<String, DeezerPick>()

    /** The Deezer artist of [name] if already known on the device (pinned, resolved in Room, or in the HTTP disk cache), without touching the network. */
    suspend fun cachedDeezerArtist(name: String): DeezerArtistProfile? {
        val clean = name.trim()
        val key = ArtistNames.key(clean)
        if (key.isEmpty()) return null
        val lookup = lookupKey(clean)
        deezerCache[lookup]?.let { return it.artist }
        identities?.get(key)?.takeIf { !hasAccentMismatch(clean, it.canonicalName) }?.deezerId?.let { id ->
            val pinned = DeezerArtistProfile(id = id, name = identities.get(key)?.canonicalName ?: clean)
            deezerCache[lookup] = DeezerPick(pinned)
            return pinned
        }
        persisted?.let { store -> runCatching { store.get(lookup, System.currentTimeMillis()) }.getOrNull() }?.let { res ->
            res.deezerId?.let { id ->
                val saved = DeezerArtistProfile(id = id, name = res.canonicalName.ifBlank { clean })
                deezerCache[lookup] = DeezerPick(saved)
                return saved
            }
        }
        val found = deezerClient.cachedSearchArtist(clean, limit = 8)
        if (found.isEmpty()) return null
        val matching = found.filter {
            val candKey = ArtistNames.key(it.name)
            candKey == key || ArtistNames.compatible(candKey, key)
        }
        if (matching.isEmpty()) return null
        val exactAccents = matching.filter { it.name.trim().equals(clean, ignoreCase = true) && !hasAccentMismatch(clean, it.name.trim()) }
        val candidates = exactAccents.ifEmpty { matching }
        return candidates.maxByOrNull { it.nbFan }?.also { deezerCache[lookup] = DeezerPick(it) }
    }

    /**
     * The Deezer artist of [name]. Deezer lists namesakes side by side (two "F5ve": a rapper and a pop group, "Yena" the singer and a
     * band); the first answer, or the most followed, is not proof. Among those that carry exactly the name, the one whose most played
     * songs are the ones Last.fm gives for the name wins; one with no songs at all (a dead profile) comes after one with songs; the
     * fans only break a tie. One artist alone is taken as it is.
     */
    suspend fun deezerArtist(name: String): DeezerArtistProfile? {
        val clean = name.trim()
        val key = ArtistNames.key(clean)
        if (key.isEmpty()) return null
        val lookup = lookupKey(clean)
        deezerCache[lookup]?.let { return it.artist }
        identities?.get(key)?.takeIf { !hasAccentMismatch(clean, it.canonicalName) }?.deezerId?.let { id ->
            val pinned = DeezerArtistProfile(id = id, name = identities.get(key)?.canonicalName ?: clean)
            deezerCache[lookup] = DeezerPick(pinned)
            return pinned
        }
        val found = runCatching { deezerClient.searchArtist(clean, limit = 8) }.getOrDefault(emptyList())
        val matching = found.filter {
            val candKey = ArtistNames.key(it.name)
            candKey == key || ArtistNames.compatible(candKey, key)
        }
        if (matching.isEmpty()) {
            if (found.isNotEmpty()) deezerCache[lookup] = DeezerPick(null)
            return null
        }
        // Prefer exact accent and exact case/name matches if available
        val exactAccents = matching.filter { it.name.trim().equals(clean, ignoreCase = true) && !hasAccentMismatch(clean, it.name.trim()) }
        val candidates = exactAccents.ifEmpty { matching }
        val sameName = candidates.filter { ArtistNames.key(it.name) == key }
        val best = if (sameName.size > 1) {
            val wanted = runCatching { lastFmTopTracksProvider?.invoke(clean) }.getOrNull().orEmpty().mapTo(HashSet()) { TrackIdentity.baseKey(it) }
            sameName.map { cand ->
                val top = runCatching { deezerClient.getArtistTopTracks(cand.id, limit = 25) }.getOrDefault(emptyList())
                val titles = top.mapTo(HashSet()) { TrackIdentity.baseKey(it.title) }
                val overlap = titles.count { it in wanted }
                cand to (overlap * 1000.0 + (if (top.isNotEmpty()) 200.0 else 0.0) + Math.log(cand.nbFan + 1.0) * 10.0)
            }.maxByOrNull { it.second }?.first
        } else candidates.maxByOrNull { it.nbFan }
        // An answer that did not come (no network, a quota) is not kept: the next ask tries again.
        if (found.isNotEmpty()) deezerCache[lookup] = DeezerPick(best)
        return best
    }

    private fun scoreMbCandidate(
        cand: MusicBrainzArtist,
        rawName: String,
        key: String,
        lastFmMbid: String?,
        contextTags: Set<String>,
    ): Int {
        var score = cand.score // base score 0..100 from MusicBrainz search

        // Exact MBID match from Last.fm gives overwhelming priority
        if (!lastFmMbid.isNullOrEmpty() && cand.mbid.equals(lastFmMbid, ignoreCase = true)) {
            score += 500
        }

        // Name match
        val candKey = ArtistNames.key(cand.name)
        if (candKey == key) {
            score += 50
            // Same letters, other accents ("Jade" for "Jäde"): another artist, most likely.
            if (hasAccentMismatch(rawName, cand.name)) score -= 40
        } else if (cand.aliases.any { ArtistNames.key(it) == key }) {
            score += 40
        } else if (ArtistNames.compatible(candKey, key)) {
            score += 25
        }

        // What the listener's context says (tags, a hint in the disambiguation, a country): it breaks a tie between namesakes, it never overturns the
        // catalogue's own ranking. A Japanese "Blood Orange" the search ranked 13 points under Dev Hynes' was taken for him because its tags happened to share a word with
        // his, the two sources not spelling "R&B" the same way.
        val context = tagsContext(cand, contextTags)
        return score + context.coerceAtMost(CONTEXT_CAP)
    }

    /** How much the context favours [cand]: tags in common (spelt the same way on both sides), the disambiguation, the country. */
    private fun tagsContext(cand: MusicBrainzArtist, contextTags: Set<String>): Int {
        fun canon(t: String) = com.ikko.aura.reco.GenreNormalizer.normalize(t)?.lowercase() ?: t.trim().lowercase()
        val context = contextTags.map(::canon).toSet()
        var bonus = 0
        // Tag overlap with Last.fm tags or listener context tags
        bonus += cand.tags.map { canon(it.first) }.toSet().intersect(context).size * 30
        // Disambiguation hint bonus
        if (!cand.disambiguation.isNullOrBlank()) {
            val disLower = cand.disambiguation.lowercase()
            if (contextTags.any { t -> disLower.contains(t) }) bonus += 25
        }
        // Country correlation
        if (cand.country == "KR" && (contextTags.contains("k-pop") || contextTags.contains("korean"))) {
            bonus += 40
        } else if (cand.country == "JP" && (contextTags.contains("j-pop") || contextTags.contains("japanese") || contextTags.contains("anime"))) {
            bonus += 40
        } else if (cand.country == "FR" && (contextTags.contains("french") || contextTags.contains("chanson francaise"))) {
            bonus += 40
        }
        return bonus
    }

    companion object {
        /** The most the listener's context may add to a candidate: less than the gap between a catalogue's best match and its runner-up. */
        const val CONTEXT_CAP = 10

        /**
         * The key what is learnt of [name] is kept under: [ArtistNames.key], plus the accents the name carries, when it carries any. Two artists
         * the key alone confuses ("Jäde", the French rapper; "JADE", the American group) are then two entries; a name without accents keeps
         * its plain key, so nothing kept before is lost.
         */
        fun lookupKey(name: String): String {
            val key = ArtistNames.key(name)
            val marks = java.text.Normalizer.normalize(name.trim(), java.text.Normalizer.Form.NFD)
                .filter { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
            return if (marks.isEmpty()) key else "$key|" + marks.map { it.code.toString(16) }.joinToString(".")
        }

        fun hasAccentMismatch(s1: String, s2: String): Boolean {
            val n1 = java.text.Normalizer.normalize(s1.trim(), java.text.Normalizer.Form.NFD)
            val n2 = java.text.Normalizer.normalize(s2.trim(), java.text.Normalizer.Form.NFD)
            val accents1 = n1.filter { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
            val accents2 = n2.filter { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
            return accents1 != accents2
        }
    }
}
