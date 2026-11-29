package com.ikko.aura.viewmodel

import com.ikko.aura.data.musicbrainz.MusicBrainzAppearance
import com.ikko.aura.reco.TrackIdentity
import com.ikko.aura.reco.authority.AppearsOn
import com.ikko.aura.source.ytm.YtmAlbumRef

/**
 * « Apparaît sur », sorted: the albums found on YouTube Music and checked to credit the artist ([verified]), against what MusicBrainz
 * lists ([mb], already kept by its types; null when MusicBrainz does not know the artist).
 *
 * - Without MusicBrainz, the titles decide ([AppearsOn.keepsByTitle]).
 * - A verified album MusicBrainz lists is kept, with its year; one it does not list follows the titles.
 * - What MusicBrainz lists and YouTube Music did not find is looked for with [matchOf], and joins when found (it could not be opened
 *   otherwise).
 *
 * An album and an appearance are the same by their title alone: a soundtrack's main artist is written differently by each ("Various
 * Artists" on one, its composers on the other). Returns the albums, one an id, and the year of those MusicBrainz dates.
 */
internal fun sortAppearances(
    verified: List<YtmAlbumRef>,
    mb: List<MusicBrainzAppearance>?,
    /** The titles (as [TrackIdentity.titleKey]) MusicBrainz files as what the section leaves out: a commercial compilation, a DJ mix. */
    rejected: Set<String> = emptySet(),
    matchOf: (MusicBrainzAppearance) -> YtmAlbumRef?,
): Pair<List<YtmAlbumRef>, Map<String, Int>> {
    val candidates = verified.filter { TrackIdentity.titleKey(it.title) !in rejected }
    if (mb == null) return candidates.filter { AppearsOn.keepsByTitle(it.title, it.artist) }.distinctBy { it.id } to emptyMap()
    val byTitle = mb.associateBy { TrackIdentity.titleKey(it.title) }
    val kept = LinkedHashMap<String, YtmAlbumRef>()
    val years = HashMap<String, Int>()
    val matched = HashSet<String>()
    for (ref in candidates) {
        val listed = byTitle[TrackIdentity.titleKey(ref.title)]
        if (listed != null) {
            matched += listed.releaseGroupId
            kept.putIfAbsent(ref.id, ref)
            if (listed.year > 0) years[ref.id] = listed.year
        } else if (AppearsOn.keepsByTitle(ref.title, ref.artist)) {
            kept.putIfAbsent(ref.id, ref)
        }
    }
    for (a in mb) if (a.releaseGroupId !in matched) {
        val ref = matchOf(a) ?: continue
        kept.putIfAbsent(ref.id, ref)
        if (a.year > 0) years.putIfAbsent(ref.id, a.year)
    }
    return kept.values.toList() to years
}

/**
 * The album a search on the source answered for [a], what MusicBrainz alone listed: the same title, someone else's (never [artistName]'s
 * own album of that name), and none of the page's own albums ([ownIds]).
 */
internal fun pickSearchHit(hits: List<YtmAlbumRef>, a: MusicBrainzAppearance, artistName: String, ownIds: Set<String>): YtmAlbumRef? =
    hits.firstOrNull {
        it.id !in ownIds &&
            TrackIdentity.titleKey(it.title) == TrackIdentity.titleKey(a.title) &&
            AppearsOn.isOtherArtist(artistName, it.artist.removeSuffix(" - Topic"))
    }

/**
 * « Apparaît sur » from the library: the albums of others ([albums] whose artist is not [artistName], [artistId] apart) holding a song
 * that credits the artist, sorted as [sortAppearances] does (MusicBrainz's list when there is one, the titles otherwise), the most recent
 * first. A year the files do not give is MusicBrainz's.
 */
internal fun localAppearances(
    artistName: String,
    artistId: Long,
    tracks: List<com.ikko.aura.data.model.Track>,
    albums: List<com.ikko.aura.data.model.Album>,
    mb: List<MusicBrainzAppearance>?,
    /** The titles MusicBrainz files as a commercial compilation or a DJ mix (see [sortAppearances]). */
    rejected: Set<String> = emptySet(),
): List<com.ikko.aura.data.model.Album> {
    if (artistName.isBlank()) return emptyList()
    val credited = tracks.asSequence()
        .filter { AppearsOn.creditsSong(artistName, it.artist, it.title) }
        .mapTo(HashSet()) { it.albumId }
    val byTitle = mb?.associateBy { TrackIdentity.titleKey(it.title) }
    return albums.asSequence()
        .filter { it.artistId != artistId && it.id in credited && AppearsOn.isOtherArtist(artistName, it.artist) }
        .filter { TrackIdentity.titleKey(it.title) !in rejected }
        .mapNotNull { a ->
            val listed = byTitle?.get(TrackIdentity.titleKey(a.title))
            when {
                listed != null -> if (a.year == 0 && listed.year > 0) a.copy(year = listed.year) else a
                AppearsOn.keepsByTitle(a.title, a.artist) -> a
                else -> null
            }
        }
        .sortedByDescending { it.year }
        .toList()
}
