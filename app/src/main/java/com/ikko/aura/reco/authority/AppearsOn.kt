package com.ikko.aura.reco.authority

import com.ikko.aura.reco.ArtistNames

/**
 * The rules of an artist page's « Apparaît sur »: the albums of other artists the artist is credited on, and soundtracks, without the
 * commercial compilations (« NRJ Hits », best-ofs, moods).
 */
object AppearsOn {
    /**
     * Whether [artist] is one of the artists [credit] names. Exactly, name for name: an alias match ("ariana" for "ariana grande", as
     * [ArtistNames.compatible] allows) would put a namesake's features on the page.
     */
    fun credits(artist: String, credit: String): Boolean = names(artist, ArtistNames.split(credit))

    /**
     * Whether [credited] (keys, in order) names [artist]. A name that holds a separator itself ("Tyler, The Creator", "Earth, Wind & Fire")
     * splits into several keys: all of them must follow one another in the credits, or "Fire" alone would be taken for the band.
     */
    private fun names(artist: String, credited: List<String>): Boolean {
        val mine = ArtistNames.split(artist)
        if (mine.isEmpty()) return false
        if (mine.size == 1) return mine[0] in credited
        return java.util.Collections.indexOfSubList(credited, mine) >= 0 || ArtistNames.key(artist) in credited
    }

    /** Whether a song credits [artist]: by its artist field, or by the "feat." of its title (where an album's page often writes it). */
    fun creditsSong(artist: String, songArtist: String, songTitle: String): Boolean {
        if (credits(artist, songArtist)) return true
        // Most titles credit nobody: the regular expression of the "feat." is only run on those that could (a library is read whole).
        val low = songTitle.lowercase()
        if (TITLE_CREDIT_HINTS.none { low.contains(it) }) return false
        return names(artist, ArtistNames.featuredIn(songTitle))
    }

    /** What a title that credits someone holds ("feat.", "ft.", "featuring", "with", "avec"). */
    private val TITLE_CREDIT_HINTS = listOf("feat", "ft", "with", "avec")

    /** Whether an album credited to [albumArtist] is someone else's: [artist] is not one of its credits (an album "A & B" is B's too). */
    fun isOtherArtist(artist: String, albumArtist: String): Boolean = !credits(artist, albumArtist)

    private val SOUNDTRACK = Regex(
        "soundtrack|original score|\\bost\\b|bande originale|from the motion picture|from the (?:animated |tv |netflix )?series|from the (?:video )?game|music from",
        RegexOption.IGNORE_CASE,
    )

    /** A title that says it is a soundtrack (of a film, a series or a game). */
    fun isSoundtrackTitle(title: String): Boolean = SOUNDTRACK.containsMatchIn(title)

    /** What the artist page already leaves out of an artist's albums. */
    private val UNWANTED = listOf("tribute", "karaoke", "cover", "instrumental", "parody", "lullaby")

    /** The names under which nobody in particular is credited. */
    private val NOBODY by lazy { listOf("Various Artists", "Multi-interprètes", "Artistes divers", "Various").map(ArtistNames::key).toSet() }

    /** Without MusicBrainz: kept unless the title says compilation or one of the unwanted kinds, or nobody is credited and it is no soundtrack. */
    fun keepsByTitle(title: String, albumArtist: String): Boolean {
        val soundtrack = isSoundtrackTitle(title)
        val low = title.lowercase()
        if (UNWANTED.any { low.contains(it) }) return false
        if (!soundtrack && CompilationTitles.matches(title)) return false
        if (!soundtrack && ArtistNames.key(albumArtist) in NOBODY) return false
        return true
    }

    /** With MusicBrainz: an album, an EP or a single; not a DJ mix; not a compilation unless it is also a soundtrack. */
    fun keepsByTypes(primaryType: String?, secondaryTypes: List<String>): Boolean {
        if (primaryType !in setOf("Album", "EP", "Single")) return false
        val secondary = secondaryTypes.map { it.lowercase() }
        if ("dj-mix" in secondary) return false
        if ("compilation" in secondary && "soundtrack" !in secondary) return false
        return true
    }
}
