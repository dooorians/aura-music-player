package com.ikko.aura.viewmodel

import android.net.TestUri
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.ytm.AlbumOnDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumOpeningTest {

    private fun song(id: String, number: Int = 0) = Track(
        id = "ytm:$id", title = id, artist = "a", album = "al", artistId = 0, albumId = 1, artworkUri = null,
        contentUri = TestUri.INSTANCE, durationMs = 1_000, trackNumber = number, remoteAlbumId = "ALB",
    )

    private val wholeAlbum = AlbumOnDevice.of(listOf(song("b", 2), song("a", 1)), doneKeys = setOf("ytm:a", "ytm:b"))
    private val partOfIt = AlbumOnDevice.of(listOf(song("b", 2), song("a", 1)), doneKeys = setOf("ytm:a"))
    private val onlyKnown = AlbumOnDevice.of(listOf(song("b", 2), song("a", 1)), doneKeys = emptySet())

    @Test
    fun `a downloaded album opened from the device is its final page at once, with no page of other songs before it`() {
        val opening = AlbumOpening.of(wholeAlbum, online = false, keepPage = false)
        assertTrue(opening is AlbumOpening.OnDevice)
        assertEquals(listOf("ytm:a", "ytm:b"), (opening as AlbumOpening.OnDevice).tracks.map { it.id })
    }

    @Test
    fun `an album downloaded in part opens on the downloaded songs, as it always did once they were read`() {
        val opening = AlbumOpening.of(partOfIt, online = false, keepPage = false)
        assertEquals(listOf("ytm:a"), (opening as AlbumOpening.OnDevice).tracks.map { it.id })
    }

    @Test
    fun `the source's side shows what is known while the source answers`() {
        val opening = AlbumOpening.of(wholeAlbum, online = true, keepPage = false)
        assertEquals(listOf("ytm:b", "ytm:a"), (opening as AlbumOpening.Provisional).tracks.map { it.id })
    }

    @Test
    fun `an album with nothing downloaded opens on what is known`() {
        assertTrue(AlbumOpening.of(onlyKnown, online = false, keepPage = false) is AlbumOpening.Provisional)
    }

    @Test
    fun `switching source keeps the page that is there instead of showing what is known`() {
        assertEquals(AlbumOpening.Waiting, AlbumOpening.of(onlyKnown, online = true, keepPage = true))
        assertTrue(AlbumOpening.of(wholeAlbum, online = false, keepPage = true) is AlbumOpening.OnDevice)
    }

    @Test
    fun `an album the app has never met waits for its source`() {
        assertEquals(AlbumOpening.Waiting, AlbumOpening.of(AlbumOnDevice.None, online = false, keepPage = false))
    }
}
