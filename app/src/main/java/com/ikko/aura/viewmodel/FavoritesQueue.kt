package com.ikko.aura.viewmodel

import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track

/**
 * Every favourite, to play from the Favoris page: the songs of the favourite [albums] (in their order, each in its own, as [tracksOf] gives
 * them), then the [favoriteTracks], each song once. An album whose songs Wisp does not know yet adds nothing: nothing is fetched to play.
 */
internal fun favoritesQueue(albums: List<Album>, tracksOf: (Long) -> List<Track>, favoriteTracks: List<Track>): List<Track> {
    val seen = HashSet<String>()
    val out = ArrayList<Track>()
    for (album in albums) for (t in tracksOf(album.id)) if (seen.add(t.id)) out += t
    for (t in favoriteTracks) if (seen.add(t.id)) out += t
    return out
}

/**
 * The songs of each of [albumIds], in the album's order (disc, then track): the library's ([tracks]: the device's and the kept streams) and
 * the streams Wisp knows without keeping them ([known]), which the library's grouping leaves out. A starred streamed album that was only
 * listened to plays too.
 */
internal fun albumSongsOf(tracks: List<Track>, known: List<Track>, albumIds: Set<Long>): Map<Long, List<Track>> {
    if (albumIds.isEmpty()) return emptyMap()
    return (tracks + known).asSequence().filter { it.albumId in albumIds }.distinctBy { it.id }.toList()
        .groupBy { it.albumId }
        .mapValues { (_, songs) -> songs.sortedWith(compareBy({ it.discNumber }, { it.trackNumber })) }
}
