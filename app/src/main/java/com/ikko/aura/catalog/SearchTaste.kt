package com.ikko.aura.catalog

import androidx.compose.runtime.Immutable
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.source.ytm.YtmAlbumRef

/**
 * What the online search knows of the listener: who they listen to ([affinity], artist key to 0..1, from the same profile as the
 * recommendations), how those names are written, and who they blocked. An artist typed by name that they listen to is the one they mean:
 * they lead, and the artists close to them take the place of the strangers who only share a word of their name.
 *
 * Pure: the close artists are found by the caller.
 */
@Immutable
class SearchTaste(
    private val affinity: Map<String, Double> = emptyMap(),
    private val names: Map<String, String> = emptyMap(),
    private val blocked: Set<String> = emptySet(),
) {
    /** The artist a search is about. [known]: listened to. [exact]: typed in full, and either listened to or the first the sources found: nobody else is meant. */
    data class Intent(val key: String, val name: String, val known: Boolean, val exact: Boolean)

    /** The artists to show: those the search names, then those [close] to the one it is about. */
    data class Artists(val matching: List<String>, val close: List<String>)

    /** How much the listener likes the best liked of the artists [line] credits, 0..1. */
    fun weight(line: String): Double =
        maxOf(affinity[ArtistNames.key(line)] ?: 0.0, ArtistNames.split(line).maxOfOrNull { affinity[it] ?: 0.0 } ?: 0.0)

    /** The artist [query] is about, [online] being the artists the sources found, best first. Null when it names none. */
    fun intentOf(query: String, online: List<String>): Intent? {
        val typed = ArtistNames.key(query)
        if (typed.length < 2) return null
        fun known(key: String) = (affinity[key] ?: 0.0) >= KNOWN
        val exact = listOf(typed, "the $typed").firstOrNull(::known)
        if (exact != null) return Intent(exact, nameOf(exact, online) ?: query.trim(), known = true, exact = true)
        // Most of a name, from its beginning: still being typed. Of two, the one listened to most.
        val begun = affinity.entries.filter { it.value >= KNOWN && isBegun(typed, it.key) }.sortedByDescending { it.value }
            .firstNotNullOfOrNull { e -> nameOf(e.key, online)?.let { Intent(e.key, it, known = true, exact = false) } }
        if (begun != null) return begun
        // A mistyped name: only when the sources found that artist too, so a song's title is not read as a name.
        val near = online.filter { val k = ArtistNames.key(it); known(k) && isMistyped(typed, k) }.maxByOrNull { weight(it) }
        if (near != null) return Intent(ArtistNames.key(near), near, known = true, exact = false)
        val named = online.firstOrNull { ArtistNames.key(it) == typed } ?: return null
        return Intent(typed, named, known = false, exact = named == online.first())
    }

    /**
     * [online] (best first) arranged round [intent]. [close] are the artists close to it, closest first; null while they are looked for,
     * empty when there are none (no network, an artist the catalogue does not know): the other results then stay.
     */
    fun arrangeArtists(query: String, intent: Intent?, online: List<String>, close: List<String>?): Artists {
        if (intent == null) return Artists(online, emptyList())
        val others = online.filter { ArtistNames.key(it) != intent.key }
        if (close != null && close.isEmpty()) return Artists(listOf(intent.name) + others, emptyList())
        val namesakes = if (intent.exact) emptyList() else others.filter { LocalSearch.fuzzyScore(query, it) != null }.take(MAX_NAMESAKES)
        val shown = namesakes.mapTo(hashSetOf(intent.key)) { ArtistNames.key(it) }
        val kept = close.orEmpty()
            .filter { val k = ArtistNames.key(it); k.isNotEmpty() && k !in blocked && shown.add(k) }
            // Those the listener already likes first, the closest first among each.
            .sortedByDescending { weight(it) >= KNOWN }
            .take(MAX_CLOSE)
        return Artists(listOf(intent.name) + namesakes, kept)
    }

    /** When a listened artist's name was typed in full, their songs first, and others only for their title. */
    fun arrangeSongs(query: String, intent: Intent?, songs: List<Track>): List<Track> =
        arrange(query, intent, songs, { ArtistNames.creditsOf(it.artist, it.title) + ArtistNames.key(it.artist) }, { it.title })

    /** The same for albums and singles. */
    fun arrangeAlbums(query: String, intent: Intent?, albums: List<YtmAlbumRef>): List<YtmAlbumRef> =
        arrange(query, intent, albums, { ArtistNames.split(it.artist) + ArtistNames.key(it.artist) }, { it.title })

    private fun <T> arrange(query: String, intent: Intent?, items: List<T>, credits: (T) -> List<String>, title: (T) -> String): List<T> {
        if (intent == null || !intent.known || !intent.exact) return items
        val (own, others) = items.partition { intent.key in credits(it) }
        if (own.isEmpty()) return items
        return own + others.filter { LocalSearch.fuzzyScore(query, title(it)) == 0 }
    }

    private fun nameOf(key: String, online: List<String>): String? =
        online.firstOrNull { ArtistNames.key(it) == key } ?: names[key]?.takeIf { ArtistNames.key(it) == key }

    private fun isBegun(typed: String, name: String): Boolean {
        val bare = name.removePrefix("the ")
        return typed.length >= 4 && typed.length * 10 >= bare.length * 6 && (bare.startsWith(typed) || name.startsWith(typed))
    }

    private fun isMistyped(typed: String, name: String): Boolean {
        if (typed.length < 5) return false
        val allowed = if (typed.length >= 8) 2 else 1
        return LocalSearch.damerauLevenshtein(typed, name.removePrefix("the "), allowed) <= allowed ||
            LocalSearch.damerauLevenshtein(typed, name, allowed) <= allowed
    }

    companion object {
        val None = SearchTaste()

        /** From here an artist is one the listener listens to: an album of theirs in the library, or a song heard to the end. */
        private const val KNOWN = 0.1
        private const val MAX_NAMESAKES = 3
        private const val MAX_CLOSE = 12
    }
}
