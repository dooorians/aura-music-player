package com.ikko.aura.viewmodel

import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritesQueueTest {
    private val uri = android.net.TestUri.INSTANCE

    private fun album(id: Long) = Album(id = id, title = "A$id", artist = "X", artistId = 1, artworkUri = null, trackCount = 2, year = 0)

    private fun track(id: String, albumId: Long) =
        Track(id = id, title = id, artist = "X", album = "", artistId = 1, albumId = albumId, artworkUri = null, contentUri = uri, durationMs = 1)

    private val songs = mapOf(
        1L to listOf(track("a1", 1), track("a2", 1)),
        2L to listOf(track("b1", 2), track("b2", 2)),
    )

    @Test fun albumsFirstThenSongs() {
        val q = favoritesQueue(listOf(album(1), album(2)), { songs[it].orEmpty() }, listOf(track("s1", 9)))
        assertEquals(listOf("a1", "a2", "b1", "b2", "s1"), q.map { it.id })
    }

    @Test fun noSongTwice() {
        val q = favoritesQueue(listOf(album(1)), { songs[it].orEmpty() }, listOf(track("s1", 9), track("a2", 1)))
        assertEquals(listOf("a1", "a2", "s1"), q.map { it.id })
    }

    @Test fun albumWithNoKnownSongsIsSkipped() {
        val q = favoritesQueue(listOf(album(7), album(2)), { songs[it].orEmpty() }, emptyList())
        assertEquals(listOf("b1", "b2"), q.map { it.id })
    }

    private fun numbered(id: String, albumId: Long, disc: Int, no: Int) = track(id, albumId).copy(discNumber = disc, trackNumber = no)

    @Test fun knownButNotKeptSongsPlayTheirAlbum() {
        val device = listOf(numbered("d2", 1, 1, 2), numbered("d1", 1, 1, 1))
        val known = listOf(numbered("k2", 5, 1, 2), numbered("k1", 5, 1, 1), numbered("d1", 1, 1, 1))
        val songs = albumSongsOf(device, known, setOf(1L, 5L))
        assertEquals(listOf("d1", "d2"), songs[1L].orEmpty().map { it.id })
        assertEquals(listOf("k1", "k2"), songs[5L].orEmpty().map { it.id })
        val q = favoritesQueue(listOf(album(5)), { songs[it].orEmpty() }, emptyList())
        assertEquals(listOf("k1", "k2"), q.map { it.id })
    }

    @Test fun onlyTheAsked() = assertEquals(setOf(1L), albumSongsOf(listOf(track("a", 1), track("b", 2)), emptyList(), setOf(1L)).keys)
}
