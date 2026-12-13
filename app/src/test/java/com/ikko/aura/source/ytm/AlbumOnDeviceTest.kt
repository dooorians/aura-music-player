package com.ikko.aura.source.ytm

import android.net.TestUri
import com.ikko.aura.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumOnDeviceTest {

    private fun song(id: String, number: Int = 0) = Track(
        id = "ytm:$id", title = id, artist = "a", album = "al", artistId = 0, albumId = 1, artworkUri = null,
        contentUri = TestUri.INSTANCE, durationMs = 1_000, trackNumber = number, remoteAlbumId = "ALB",
    )

    @Test
    fun `an album whose every known song is downloaded is complete`() {
        val view = AlbumOnDevice.of(listOf(song("a"), song("b")), doneKeys = setOf("ytm:a", "ytm:b"))
        assertTrue(view.hasLocal)
        assertTrue(view.complete)
    }

    @Test
    fun `one song still to download keeps the source switch`() {
        val view = AlbumOnDevice.of(listOf(song("a"), song("b")), doneKeys = setOf("ytm:a"))
        assertTrue(view.hasLocal)
        assertFalse(view.complete)
    }

    @Test
    fun `nothing downloaded has nothing on the device and is never complete`() {
        val view = AlbumOnDevice.of(listOf(song("a")), doneKeys = emptySet())
        assertFalse(view.hasLocal)
        assertFalse(view.complete)
        assertEquals(1, view.known.size)
    }

    @Test
    fun `an album the app does not know is not complete, whatever is downloaded elsewhere`() {
        val view = AlbumOnDevice.of(emptyList(), doneKeys = setOf("ytm:other"))
        assertFalse(view.hasLocal)
        assertFalse(view.complete)
        assertEquals(AlbumOnDevice.None.known, view.known)
    }

    @Test
    fun `the downloaded songs come in album order and the known ones as they were given`() {
        val view = AlbumOnDevice.of(listOf(song("c", 3), song("a", 1), song("b", 2)), doneKeys = setOf("ytm:a", "ytm:b", "ytm:c"))
        assertEquals(listOf("ytm:a", "ytm:b", "ytm:c"), view.downloaded.map { it.id })
        assertEquals(listOf("ytm:c", "ytm:a", "ytm:b"), view.known.map { it.id })
    }

    @Test
    fun `a downloaded song with no known place comes after the numbered ones, not before`() {
        val view = AlbumOnDevice.of(listOf(song("x"), song("b", 2), song("a", 1)), doneKeys = setOf("ytm:a", "ytm:b", "ytm:x"))
        assertEquals(listOf("ytm:a", "ytm:b", "ytm:x"), view.downloaded.map { it.id })
    }

    @Test
    fun `a download of another album changes nothing`() {
        val view = AlbumOnDevice.of(listOf(song("a")), doneKeys = setOf("ytm:a", "ytm:zzz"))
        assertEquals(listOf("ytm:a"), view.downloaded.map { it.id })
        assertTrue(view.complete)
    }
}
