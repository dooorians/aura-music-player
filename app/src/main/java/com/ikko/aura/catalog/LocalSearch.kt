package com.ikko.aura.catalog

import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import java.text.Normalizer
import java.util.Locale

/**
 * The library's search, without Android in it: the FTS query a typed text becomes, and what the index's hits
 * become on screen.
 *
 * The rule is the same on both sides: every word typed must begin a word of the field, case and accents aside.
 * "beat" finds "The Beatles", "edith piaf" finds "Édith Piaf", "AC/DC" finds "AC/DC".
 */
object LocalSearch {

    /** More words than this add nothing a listener would type, and only cost the index a longer intersection. */
    private const val MAX_TERMS = 8

    data class Results(val tracks: List<Track>, val albums: List<Album>, val artists: List<Artist>) {
        val isEmpty: Boolean get() = tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()
    }

    /**
     * The words of [raw], lowercased, split where unicode61 splits: on anything that is not a letter or a digit.
     * What is left is only letters and digits, so nothing of it can be read as FTS syntax (quotes, `*`, `-`, `:`,
     * parentheses), and lowercase keeps "OR", "AND", "NOT" and "NEAR" plain words.
     */
    fun terms(raw: String): List<String> {
        val out = ArrayList<String>()
        val word = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            if (Character.isLetterOrDigit(cp) || Character.getType(cp) == Character.NON_SPACING_MARK.toInt()) {
                word.appendCodePoint(cp)
            } else if (word.isNotEmpty()) {
                out += word.toString().lowercase(Locale.ROOT)
                word.setLength(0)
            }
            i += Character.charCount(cp)
        }
        if (word.isNotEmpty()) out += word.toString().lowercase(Locale.ROOT)
        return out.distinct().take(MAX_TERMS)
    }

    /** The MATCH expression for [raw]: each word as a prefix, all of them required. Null when there is no word. */
    fun matchExpression(raw: String): String? {
        val terms = terms(raw)
        if (terms.isEmpty()) return null
        return terms.joinToString(" ") { "$it*" }
    }

    /** Lowercase, without accents: what unicode61's remove_diacritics leaves of a Latin word. */
    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .lowercase(Locale.ROOT)

    private val DIACRITICS = Regex("\\p{Mn}+")

    /** Whether every one of [terms] begins a word of [text], case and accents aside. */
    fun startsWords(text: String, terms: List<String>): Boolean {
        if (terms.isEmpty()) return false
        val words = terms(fold(text))
        return terms.all { term -> val t = fold(term); words.any { it.startsWith(t) } }
    }

    /**
     * What the screen lists for [hits] from the index: tracks in the library's own order, then the albums and
     * artists of the matching tracks. Albums and artists are named on screen by their grouped spelling (an album
     * by its most common title, an artist by the main name of "A feat. B"), so each is checked against that name:
     * a song of A featuring B must not list A when B was searched.
     */
    fun fromHits(
        query: String,
        hits: List<SearchHit>,
        tracks: List<Track>,
        albums: List<Album>,
        artists: List<Artist>,
        limits: Limits,
    ): Results {
        val terms = terms(query)
        val trackKeys = HashSet<String>()
        val albumKeys = HashSet<String>()
        val artistKeys = HashSet<String>()
        for (hit in hits) {
            when (hit.field) {
                TrackSearchSql.TITLE -> trackKeys += hit.trackKey
                TrackSearchSql.ARTIST -> { trackKeys += hit.trackKey; albumKeys += hit.trackKey; artistKeys += hit.trackKey }
                TrackSearchSql.ALBUM -> albumKeys += hit.trackKey
            }
        }
        val foundTracks = if (limits.tracks == 0) emptyList() else tracks.asSequence().filter { it.id in trackKeys }.take(limits.tracks).toList()

        val foundAlbums = if (limits.albums == 0 || albumKeys.isEmpty()) emptyList() else {
            val ids = tracks.asSequence().filter { it.id in albumKeys }.mapTo(HashSet()) { it.albumId }
            albums.asSequence()
                .filter { it.id in ids && (startsWords(it.title, terms) || startsWords(it.artist, terms)) }
                .take(limits.albums).toList()
        }

        val foundArtists = if (limits.artists == 0 || artistKeys.isEmpty()) emptyList() else {
            val ids = tracks.asSequence().filter { it.id in artistKeys }.mapTo(HashSet()) { it.artistId }
            artists.asSequence().filter { it.id in ids && startsWords(it.name, terms) }.take(limits.artists).toList()
        }
        return Results(foundTracks, foundAlbums, foundArtists)
    }

    /**
     * Bounded Optimal String Alignment (Damerau-Levenshtein) distance between [a] and [b].
     * Counts single-character insertions, deletions, substitutions, and adjacent transpositions as 1 edit.
     * Returns `maxDistance + 1` early whenever the true distance exceeds [maxDistance].
     */
    fun damerauLevenshtein(a: String, b: String, maxDistance: Int): Int {
        if (a == b) return 0
        val n = a.length
        val m = b.length
        if (kotlin.math.abs(n - m) > maxDistance) return maxDistance + 1
        if (n == 0) return m
        if (m == 0) return n

        var prevPrev = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var curr = IntArray(m + 1)

        for (i in 1..n) {
            curr[0] = i
            var rowMin = curr[0]
            val ai = a[i - 1]
            for (j in 1..m) {
                val bj = b[j - 1]
                val cost = if (ai == bj) 0 else 1
                var best = minOf(
                    prev[j] + 1,
                    curr[j - 1] + 1,
                    prev[j - 1] + cost,
                )
                if (i > 1 && j > 1 && ai == b[j - 2] && a[i - 2] == bj) {
                    best = minOf(best, prevPrev[j - 2] + 1)
                }
                curr[j] = best
                if (best < rowMin) rowMin = best
            }
            if (rowMin > maxDistance) return maxDistance + 1
            val tmp = prevPrev
            prevPrev = prev
            prev = curr
            curr = tmp
        }
        return prev[m]
    }

    private fun wordEditDistance(queryTerm: String, targetWord: String): Int {
        if (targetWord.startsWith(queryTerm)) return 0
        if (queryTerm.length >= 3 && targetWord.contains(queryTerm)) return 1
        val maxDist = when {
            queryTerm.length <= 2 -> return Int.MAX_VALUE
            queryTerm.length == 3 -> if (targetWord.length >= 4 && targetWord[0] == queryTerm[0]) 1 else return Int.MAX_VALUE
            queryTerm.length <= 6 -> 1
            else -> 2
        }
        if (queryTerm.length == 4 && targetWord.length == 3 && targetWord[0] != queryTerm[0]) {
            return Int.MAX_VALUE
        }
        var best = damerauLevenshtein(queryTerm, targetWord, maxDist)
        if (best <= maxDist) return best
        // Also compare against a prefix of longer target words so mid-word typos still match while typing.
        if (targetWord.length > queryTerm.length + 1) {
            val prefixExactLen = damerauLevenshtein(queryTerm, targetWord.substring(0, queryTerm.length), maxDist)
            if (prefixExactLen < best) best = prefixExactLen
            val prefixPlusOne = damerauLevenshtein(queryTerm, targetWord.substring(0, queryTerm.length + 1), maxDist)
            if (prefixPlusOne < best) best = prefixPlusOne
        }
        return if (best <= maxDist) best else Int.MAX_VALUE
    }

    /**
     * Typo-tolerant match score of [query] against [fields]. Lower is better:
     * - `0`: exact folded substring or exact compacted-word match (e.g. "daftpunk" -> "Daft Punk")
     * - `1..N`: fuzzy match (all query words matched within Damerau-Levenshtein threshold)
     * - `null`: no match.
     */
    fun fuzzyScore(query: String, vararg fields: String): Int? {
        val needle = fold(query.trim())
        if (needle.isEmpty()) return null
        val foldedFields = fields.mapNotNull { f -> fold(f).takeIf { it.isNotEmpty() } }
        if (foldedFields.isEmpty()) return null
        if (foldedFields.any { it.contains(needle) }) return 0

        // Handle missing-space queries such as "daftpunk" -> "Daft Punk".
        val compactNeedle = needle.filter { it.isLetterOrDigit() }
        if (compactNeedle.length >= 5) {
            for (f in foldedFields) {
                val compactField = f.filter { it.isLetterOrDigit() }
                if (compactField.contains(compactNeedle)) return 0
                val maxCompactDist = if (compactNeedle.length >= 8) 2 else 1
                if (compactField.length >= compactNeedle.length - maxCompactDist &&
                    compactField.length <= compactNeedle.length + maxCompactDist &&
                    damerauLevenshtein(compactNeedle, compactField, maxCompactDist) <= maxCompactDist
                ) {
                    return 2
                }
            }
        }

        val queryTerms = terms(needle)
        if (queryTerms.isEmpty()) return null

        val allWords = ArrayList<String>(8)
        for (f in foldedFields) {
            allWords += terms(f)
        }
        if (allWords.isEmpty()) return null

        var totalDist = 0
        for (qt in queryTerms) {
            var bestForTerm = Int.MAX_VALUE
            for (w in allWords) {
                val d = wordEditDistance(qt, w)
                if (d < bestForTerm) {
                    bestForTerm = d
                    if (d == 0) break
                }
            }
            if (bestForTerm == Int.MAX_VALUE) return null
            totalDist += bestForTerm
        }
        return totalDist + 1
    }

    /** Whether [query] matches any of [fields] directly or with minor spelling typos. */
    fun fuzzyMatches(query: String, vararg fields: String): Boolean = fuzzyScore(query, *fields) != null

    /**
     * The search without the index, for when it cannot answer or finds nothing: exact substring matches come first
     * (accents and case aside), followed by typo-tolerant fuzzy matches when exact hits are sparse or absent.
     */
    fun scan(query: String, tracks: List<Track>, albums: List<Album>, artists: List<Artist>, limits: Limits): Results {
        val needle = fold(query.trim())
        if (needle.isEmpty()) return Results(emptyList(), emptyList(), emptyList())
        fun has(text: String) = fold(text).contains(needle)

        val exactTracks = if (limits.tracks == 0) emptyList() else tracks.asSequence().filter { has(it.title) || has(it.artist) }.take(limits.tracks).toList()
        val exactAlbums = if (limits.albums == 0) emptyList() else albums.asSequence().filter { has(it.title) || has(it.artist) }.take(limits.albums).toList()
        val exactArtists = if (limits.artists == 0) emptyList() else artists.asSequence().filter { has(it.name) }.take(limits.artists).toList()

        val foundTracks = if (limits.tracks == 0 || exactTracks.size >= limits.tracks || exactTracks.size >= 3) {
            exactTracks
        } else {
            val seen = exactTracks.mapTo(HashSet(exactTracks.size)) { it.id }
            val fuzzy = tracks.asSequence()
                .filter { it.id !in seen }
                .mapNotNull { t -> fuzzyScore(query, t.title, t.artist)?.let { score -> t to score } }
                .sortedBy { it.second }
                .take(limits.tracks - exactTracks.size)
                .map { it.first }
                .toList()
            exactTracks + fuzzy
        }

        val foundAlbums = if (limits.albums == 0 || exactAlbums.size >= limits.albums || exactAlbums.size >= 3) {
            exactAlbums
        } else {
            val seen = exactAlbums.mapTo(HashSet(exactAlbums.size)) { it.id }
            val fuzzy = albums.asSequence()
                .filter { it.id !in seen }
                .mapNotNull { a -> fuzzyScore(query, a.title, a.artist)?.let { score -> a to score } }
                .sortedBy { it.second }
                .take(limits.albums - exactAlbums.size)
                .map { it.first }
                .toList()
            exactAlbums + fuzzy
        }

        val foundArtists = if (limits.artists == 0 || exactArtists.size >= limits.artists || exactArtists.size >= 3) {
            exactArtists
        } else {
            val seen = exactArtists.mapTo(HashSet(exactArtists.size)) { it.id }
            val fuzzy = artists.asSequence()
                .filter { it.id !in seen }
                .mapNotNull { a -> fuzzyScore(query, a.name)?.let { score -> a to score } }
                .sortedBy { it.second }
                .take(limits.artists - exactArtists.size)
                .map { it.first }
                .toList()
            exactArtists + fuzzy
        }

        return Results(foundTracks, foundAlbums, foundArtists)
    }

    /** How many of each the screen shows; 0 for a kind the filter hides. */
    data class Limits(val tracks: Int, val albums: Int, val artists: Int)
}
