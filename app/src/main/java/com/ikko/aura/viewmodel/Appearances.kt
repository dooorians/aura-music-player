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
    matchOf: (MusicBrainzAppearance) -> YtmAlbumRef?,
): Pair<List<YtmAlbumRef>, Map<String, Int>> {
    if (mb == null) return verified.filter { AppearsOn.keepsByTitle(it.title, it.artist) }.distinctBy { it.id } to emptyMap()
    val byTitle = mb.associateBy { TrackIdentity.titleKey(it.title) }
    val kept = LinkedHashMap<String, YtmAlbumRef>()
    val years = HashMap<String, Int>()
    val matched = HashSet<String>()
    for (ref in verified) {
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
