package com.ikko.aura.catalog

import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.Eligibility
import com.ikko.aura.reco.authority.CompilationTitles
import com.ikko.aura.source.ytm.YtmArtistRef

/**
 * Pure relevance ranking and anti-spam filtering for unified online search results.
 *
 * Prevents JioSaavn's hardcoded 320 kbps metadata from burying YouTube Music's server-ranked
 * (and typo-corrected) results, and removes obvious content-farm / low-signal ghost artist channels.
 */
object OnlineSearchRanker {

    /** Minimum subscribers for an unverified YouTube Music artist channel when stronger artists exist. */
    const val MIN_UNVERIFIED_SUBSCRIBERS = 1_000L

    /** What an artist the listener loves adds to a result: under the gap between a good match and a worse one, so the words typed still decide. */
    private const val TASTE_BONUS = 16.0

    private enum class SourceKind(val tierBonus: Double) {
        REMOTE_SERVER(6.0),
        YOUTUBE_MUSIC(4.0),
        JIOSAAVN(0.0),
    }

    private data class RankedTrack(
        val track: Track,
        val source: SourceKind,
        val sourcePos: Int,
        val score: Double,
    )

    fun mergeSongs(
        query: String,
        ytmSongs: List<Track>,
        jioSaavnSongs: List<Track>,
        remoteSongs: List<Track>,
        taste: SearchTaste = SearchTaste.None,
        intent: SearchTaste.Intent? = null,
    ): List<Track> {
        val trimmedQuery = query.trim()
        val tagged = ArrayList<RankedTrack>(ytmSongs.size + jioSaavnSongs.size + remoteSongs.size)

        fun addSource(list: List<Track>, kind: SourceKind) {
            list.forEachIndexed { idx, track ->
                tagged += RankedTrack(
                    track = track,
                    source = kind,
                    sourcePos = idx,
                    score = songScore(trimmedQuery, track, kind, idx) + TASTE_BONUS * taste.weight(track.artist),
                )
            }
        }

        addSource(remoteSongs, SourceKind.REMOTE_SERVER)
        addSource(ytmSongs, SourceKind.YOUTUBE_MUSIC)
        addSource(jioSaavnSongs, SourceKind.JIOSAAVN)

        if (tagged.isEmpty()) return emptyList()

        // Filter out obvious content-farm / karaoke / slowed spam unless the user explicitly asked for it.
        val queryIsJunk = trimmedQuery.isNotBlank() && Eligibility.isJunkArtist(trimmedQuery)
        val cleaned = tagged.filter { entry ->
            val junkArtist = !queryIsJunk && taste.weight(entry.track.artist) <= 0.0 && Eligibility.isJunkArtist(entry.track.artist)
            val junkTitle = CompilationTitles.matches(entry.track.title, trimmedQuery)
            !junkArtist && !junkTitle
        }.ifEmpty { tagged }

        // Deduplicate identical (title, artist) across sources: keep the highest-scoring copy (preferring user server > YTM > JioSaavn on ties).
        val deduped = cleaned
            .groupBy { LocalSearch.fold(it.track.title.trim()) + "|" + LocalSearch.fold(it.track.artist.trim()) }
            .values
            .map { group ->
                group.maxWith(
                    compareBy<RankedTrack> { it.score }
                        .thenBy { it.source.tierBonus }
                        .thenBy { it.track.bitrateKbps },
                )
            }

        val ranked = deduped
            .sortedWith(
                compareByDescending<RankedTrack> { it.score }
                    .thenBy { it.sourcePos },
            )
            .map { it.track }
        return taste.arrangeSongs(trimmedQuery, intent, ranked)
    }

    private fun songScore(query: String, track: Track, source: SourceKind, pos: Int): Double {
        val rankWeight = when (source) {
            SourceKind.REMOTE_SERVER -> 34.0 / (1.0 + pos * 0.22)
            SourceKind.YOUTUBE_MUSIC -> 32.0 / (1.0 + pos * 0.22)
            SourceKind.JIOSAAVN -> 12.0 / (1.0 + pos * 0.35)
        }
        val relevance = if (query.isBlank()) {
            0.0
        } else {
            val match = LocalSearch.fuzzyScore(query, track.title, track.artist)
            when {
                match == null -> if (source == SourceKind.JIOSAAVN) -18.0 else 18.0
                match == 0 -> 100.0
                match == 1 -> 80.0
                match == 2 -> 62.0
                else -> (50.0 - match * 6.0).coerceAtLeast(24.0)
            }
        }
        return relevance + rankWeight + source.tierBonus
    }

    /**
     * Filters and ranks online artists: drops obvious AI/content-farm channels and low-signal unverified
     * ghost channels when genuine artists exist, while keeping exact matches for niche artists the user named.
     */
    fun filterArtists(
        query: String,
        ytmArtists: List<YtmArtistRef>,
        otherArtists: List<String>,
        taste: SearchTaste = SearchTaste.None,
    ): List<String> {
        val trimmedQuery = query.trim()
        val queryIsJunk = trimmedQuery.isNotBlank() && Eligibility.isJunkArtist(trimmedQuery)

        val hasStrongYtm = ytmArtists.any { ref ->
            !Eligibility.isJunkArtist(ref.name) &&
                (ref.verified || ref.subscriberCount >= MIN_UNVERIFIED_SUBSCRIBERS || ref.subscriberCount < 0L)
        }

        val keptYtm = ytmArtists.filter { ref ->
            val name = ref.name.trim()
            if (name.isEmpty()) return@filter false
            if (taste.weight(name) > 0.0) return@filter true
            if (!queryIsJunk && Eligibility.isJunkArtist(name)) return@filter false
            val lowSubsUnverified = !ref.verified && ref.subscriberCount in 0L until MIN_UNVERIFIED_SUBSCRIBERS
            if (!lowSubsUnverified) return@filter true
            // Keep a tiny unverified channel only if there are no stronger artists AND its name closely matches the query.
            !hasStrongYtm && (trimmedQuery.isBlank() || LocalSearch.fuzzyScore(trimmedQuery, name)?.let { it <= 1 } == true)
        }

        val scored = ArrayList<Pair<String, Double>>(keptYtm.size + otherArtists.size)
        keptYtm.forEachIndexed { idx, ref ->
            val matchScore = artistQueryScore(trimmedQuery, ref.name)
            val authorityBonus = (if (ref.verified) 16.0 else 0.0) +
                if (ref.subscriberCount > 0L) kotlin.math.ln(ref.subscriberCount.toDouble() + 1.0) * 1.5 else 4.0
            val posBonus = 18.0 / (1.0 + idx * 0.25)
            scored += ref.name.trim() to (matchScore + authorityBonus + posBonus + TASTE_BONUS * taste.weight(ref.name))
        }
        otherArtists.forEachIndexed { idx, name ->
            val clean = name.trim()
            if (clean.isEmpty()) return@forEachIndexed
            if (!queryIsJunk && Eligibility.isJunkArtist(clean)) return@forEachIndexed
            val matchScore = artistQueryScore(trimmedQuery, clean)
            val posBonus = 14.0 / (1.0 + idx * 0.25)
            scored += clean to (matchScore + 6.0 + posBonus + TASTE_BONUS * taste.weight(clean))
        }

        return scored
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { LocalSearch.fold(it) }
    }

    private fun artistQueryScore(query: String, artistName: String): Double {
        if (query.isBlank()) return 0.0
        val foldedQuery = LocalSearch.fold(query)
        val foldedName = LocalSearch.fold(artistName)
        if (foldedName == foldedQuery) return 120.0
        val fuzzy = LocalSearch.fuzzyScore(query, artistName) ?: return 12.0
        return when (fuzzy) {
            0 -> 95.0
            1 -> 75.0
            2 -> 55.0
            else -> 35.0
        }
    }
}
