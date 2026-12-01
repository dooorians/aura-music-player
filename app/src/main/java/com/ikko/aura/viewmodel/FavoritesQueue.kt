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
