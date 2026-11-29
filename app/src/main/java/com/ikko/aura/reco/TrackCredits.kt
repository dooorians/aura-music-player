package com.ikko.aura.reco

/**
 * Who is on a song, and the line under its title that says so ("Angèle feat. Dua Lipa"). From three sources: the song's artist field
 * ("A feat. B"), the "feat." of its title ("Fever (feat. Dua Lipa)"), and the names its page lists ([read], see `TrackCreditsStore`).
 * Names are compared by [ArtistNames.key], name for name: "Ariana" is never "Ariana Grande".
 */
object TrackCredits {
    /** A credit at the end of a title: "(feat. X)", "[ft. X & Y]", "(with X)". */
    private val TITLE_FEATURING = Regex(
        "\\s*[(\\[]\\s*(?:feat\\.?|ft\\.?|featuring|with|avec)\\s+([^)\\]]+?)\\s*[)\\]]\\s*$",
        RegexOption.IGNORE_CASE,
    )

    /** Where an artist field names its guests: "A feat. B", "A ft. B", "A featuring B" (a band's own "&" or "," is left whole). */
    private val FIELD_FEATURING = Regex("\\s+(?:feat\\.?|ft\\.?|featuring)\\s+", RegexOption.IGNORE_CASE)

    /** The artists the library knows, by [ArtistNames.key]: two short names joined by "&" are a duet when both are known. */
    @Volatile
    var libraryArtists: Set<String> = emptySet()
        set(value) {
            field = value
            libraryArtistsVersion.incrementAndGet()
        }

    private val libraryArtistsVersion = java.util.concurrent.atomic.AtomicInteger(0)
    private val CLEAN_TITLE_CACHE = com.ikko.aura.util.BoundedCache<String, String>(4096)
    private data class CreditsCacheKey(val version: Int, val title: String, val artist: String, val read: List<String>?)
    private val NAMES_CACHE = com.ikko.aura.util.BoundedCache<CreditsCacheKey, List<String>>(4096)
    private val LIBRARY_LINE_CACHE = com.ikko.aura.util.BoundedCache<CreditsCacheKey, String>(4096)

    /** Between the artists of a duet written without "feat.": "A & B", "A and B", "A, B", "A et B", "A x B", "A with B". */
    private val DUET = Regex("""\s*(?:,|&|\band\b|\bet\b|\bx\b|\bwith\b)\s*""", RegexOption.IGNORE_CASE)

    /**
     * [main] cut into the artists of a duet when it is one: every part a full name of two words or more (not a band's "The …"), or every
     * part an artist [known]. "Rina Sawayama and Pabllo Vittar" is two; "Simon & Garfunkel", "Earth, Wind & Fire", "Tyler, The Creator" are one.
     */
    private fun duet(main: String, known: (String) -> Boolean): List<String> {
        val parts = main.split(DUET).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return listOf(main)
        val fullNames = parts.all { p -> p.split(' ').count { it.isNotBlank() } >= 2 && !p.startsWith("the ", ignoreCase = true) }
        val allKnown = parts.all { known(ArtistNames.key(it)) }
        return if (fullNames || allKnown) parts else listOf(main)
    }

    /** Between two guests (same separator set as [ArtistNames]): "B, C", "B; C", "B & C", "B x C", "B / C", "B and C", "B et C". */
    private val GUESTS = Regex(
        "\\s*(?:,|;|&|\\+|×|\\s/\\s|\\bx\\b|\\bwith\\b|\\bvs\\.?|\\band\\b|\\bet\\b)\\s*",
        RegexOption.IGNORE_CASE,
    )

    /** The title without a trailing "(feat. …)": the guests are said under it. */
    fun cleanTitle(title: String): String = CLEAN_TITLE_CACHE.getOrPut(title) {
        val match = TITLE_FEATURING.find(title) ?: return@getOrPut title
        title.removeRange(match.range).trim().ifEmpty { title }
    }

    private fun guests(text: String): List<String> = text.split(GUESTS).map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Every artist of the song, as written, the main one first, each once. [read] (the page's list) is taken as it is when it holds every
     * artist of the field; otherwise the field comes first and [read] completes it.
     */
    fun names(title: String, artist: String, read: List<String>?): List<String> {
        val key = CreditsCacheKey(libraryArtistsVersion.get(), title, artist, read)
        return NAMES_CACHE.getOrPut(key) { computeNames(title, artist, read) { it in libraryArtists } }
    }

    fun names(title: String, artist: String, read: List<String>?, known: (String) -> Boolean): List<String> =
        computeNames(title, artist, read, known)

    private fun computeNames(title: String, artist: String, read: List<String>?, known: (String) -> Boolean): List<String> {
        val readKeys = read.orEmpty().mapTo(HashSet()) { ArtistNames.key(it) }
        val field = artist.split(FIELD_FEATURING, limit = 2).let { parts ->
            val main = parts[0].trim()
            // When the page's own credit names the whole main artist (e.g. "Black Country, New Road",
            // "Daryl Hall & John Oates"), keep it whole and veto the duet heuristic.
            val mainNames = if (main.isNotEmpty() && ArtistNames.key(main) in readKeys) listOf(main) else duet(main, known)
            mainNames + parts.getOrNull(1)?.let(::guests).orEmpty()
        }.filter { it.isNotEmpty() }
        val covered = read != null && read.isNotEmpty() &&
            (ArtistNames.key(artist) in readKeys || ArtistNames.split(artist).all { it in readKeys })
        val base = if (covered) read.orEmpty() else field + read.orEmpty()
        val fromTitle = TITLE_FEATURING.find(title)?.groupValues?.get(1)?.let(::guests).orEmpty()
        val seen = HashSet<String>()
        return (base + fromTitle).filter { it.isNotBlank() && seen.add(ArtistNames.key(it)) }
    }

    /**
     * [names], for a page about [who]: a field that names [who] among others with no "feat." ("Rina Sawayama and Pabllo Vittar") is a
     * duet, and is split at its "&", ",", "and" too. A field that is [who]'s whole name ("Earth, Wind & Fire") stays whole.
     */
    private fun namesFor(title: String, artist: String, read: List<String>?, who: String): List<String> {
        val whoKey = ArtistNames.key(who)
        val duet = ArtistNames.key(artist) != whoKey && whoKey in ArtistNames.split(artist)
        if (!duet) return names(title, artist, read)
        val parts = artist.split(FIELD_FEATURING).flatMap(::guests)
        val seen = HashSet<String>()
        return (names(title, parts.joinToString(" feat. "), read)).filter { seen.add(ArtistNames.key(it)) }
    }

    private fun isOf(name: String, who: String): Boolean {
        val key = ArtistNames.key(name)
        return key == ArtistNames.key(who) || key in ArtistNames.split(who)
    }

    private fun feat(others: List<String>) = "feat. " + others.joinToString(", ")

    /** The line of a list of songs: the main artist, then its guests ("Angèle feat. Dua Lipa"). */
    fun libraryLine(title: String, artist: String, read: List<String>?): String {
        val key = CreditsCacheKey(libraryArtistsVersion.get(), title, artist, read)
        return LIBRARY_LINE_CACHE.getOrPut(key) {
            val all = names(title, artist, read)
            val main = all.firstOrNull() ?: return@getOrPut artist
            val others = all.drop(1)
            if (others.isEmpty()) main else "$main ${feat(others)}"
        }
    }

    /**
     * The line of an album's page: "feat. …" when the album's artist is on the song with others, nothing when it is theirs alone, and
     * the song's own line when it is somebody else's (a soundtrack's).
     */
    fun albumLine(title: String, artist: String, read: List<String>?, albumArtist: String): String? {
        val all = namesFor(title, artist, read, albumArtist)
        if (all.none { isOf(it, albumArtist) }) return libraryLine(title, artist, read)
        val others = all.filterNot { isOf(it, albumArtist) }
        return if (others.isEmpty()) null else feat(others)
    }

    /**
     * What an artist's page says before a song's own line: "feat. …" (its guests) when the song is [pageArtist]'s, the main artist (and
     * the other guests) when [pageArtist] is a guest on it, nothing when it is theirs alone. A song [pageArtist] is not on (a namesake's)
     * gets its whole line.
     */
    fun artistLead(title: String, artist: String, read: List<String>?, pageArtist: String): String? {
        val all = namesFor(title, artist, read, pageArtist)
        val main = all.firstOrNull() ?: return null
        if (all.none { isOf(it, pageArtist) }) return libraryLine(title, artist, read)
        if (isOf(main, pageArtist)) {
            val others = all.drop(1).filterNot { isOf(it, pageArtist) }
            return if (others.isEmpty()) null else feat(others)
        }
        val others = all.drop(1).filterNot { isOf(it, pageArtist) }
        return if (others.isEmpty()) main else "$main ${feat(others)}"
    }
}
