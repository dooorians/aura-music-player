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
    @Volatile var libraryArtists: Set<String> = emptySet()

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

    /** Between two guests: "B, C", "B & C", "B and C", "B et C". */
    private val GUESTS = Regex("\\s*(?:,|&|\\band\\b|\\bet\\b)\\s*", RegexOption.IGNORE_CASE)

    /** The title without a trailing "(feat. …)": the guests are said under it. */
    fun cleanTitle(title: String): String {
        val match = TITLE_FEATURING.find(title) ?: return title
        return title.removeRange(match.range).trim().ifEmpty { title }
    }

    private fun guests(text: String): List<String> = text.split(GUESTS).map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Every artist of the song, as written, the main one first, each once. [read] (the page's list) is taken as it is when it holds every
     * artist of the field; otherwise the field comes first and [read] completes it.
     */
    fun names(title: String, artist: String, read: List<String>?, known: (String) -> Boolean = { it in libraryArtists }): List<String> {
        val field = artist.split(FIELD_FEATURING, limit = 2).let { parts ->
            duet(parts[0].trim(), known) + parts.getOrNull(1)?.let(::guests).orEmpty()
        }.filter { it.isNotEmpty() }
        val readKeys = read.orEmpty().mapTo(HashSet()) { ArtistNames.key(it) }
        val covered = read != null && read.isNotEmpty() && ArtistNames.split(artist).all { it in readKeys }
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
        val all = names(title, artist, read)
        val main = all.firstOrNull() ?: return artist
        val others = all.drop(1)
        return if (others.isEmpty()) main else "$main ${feat(others)}"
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
