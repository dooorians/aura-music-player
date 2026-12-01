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
}
