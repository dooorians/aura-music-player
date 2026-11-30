package com.ikko.aura.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentSearchItemTest {

    @Test
    fun `roundtrips every recent search item kind including special characters`() {
        val items = listOf(
            RecentSearchItem.LocalArtist(artistId = 42L, name = "Daft Punk"),
            RecentSearchItem.RemoteArtist(sourceId = "unified", name = "Reol\t100%\nLive"),
            RecentSearchItem.LocalAlbum(
                albumId = 77L,
                title = "Random Access Memories",
                artist = "Daft Punk",
                artworkUri = "content://media/external/audio/albumart/77",
            ),
            RecentSearchItem.RemoteAlbum(
                remoteId = "MPREb_12345",
                title = "Hold The Girl",
                artist = "Rina Sawayama",
                thumbnailUrl = "https://lh3.googleusercontent.com/cover=w544-h544",
            ),
            RecentSearchItem.TrackEntry(
                id = "ytm:abc123",
                title = "Send My Love To John",
                artist = "Rina Sawayama",
                album = "Hold The Girl",
                artistId = 10L,
                albumId = 20L,
                artworkUri = "https://lh3.googleusercontent.com/thumb",
                contentUri = "ytm://abc123",
                durationMs = 205_000L,
                remoteAlbumId = "MPREb_12345",
                sourceLabel = "YouTube Music",
            ),
        )

        val encoded = RecentSearchItem.encodeList(items)
        val decoded = RecentSearchItem.decodeList(encoded)
        assertEquals(items, decoded)
    }

    @Test
    fun `decodes legacy plain text queries alongside v2 rich items`() {
        val album = RecentSearchItem.LocalAlbum(9L, "CRASH", "Charli xcx", null)
        val raw = listOf(
            RecentSearchItem.encode(album),
            "Charli xcx",
            "",
            "   ",
            "Kavinsky",
        ).joinToString("\n")

        val decoded = RecentSearchItem.decodeList(raw)
        assertEquals(
            listOf(
                album,
                RecentSearchItem.Query("Charli xcx"),
                RecentSearchItem.Query("Kavinsky"),
            ),
            decoded,
        )
    }

    @Test
    fun `upsert promotes duplicate to top and enforces max size`() {
        val a = RecentSearchItem.LocalArtist(1L, "Artist A")
        val b = RecentSearchItem.LocalAlbum(2L, "Album B", "Artist B", null)
        val c = RecentSearchItem.RemoteArtist("unified", "Artist C")

        val step1 = RecentSearchItem.upsert(emptyList(), a, maxSize = 2)
        val step2 = RecentSearchItem.upsert(step1, b, maxSize = 2)
        val step3 = RecentSearchItem.upsert(step2, a, maxSize = 2)
        assertEquals(listOf(a, b), step3)

        val step4 = RecentSearchItem.upsert(step3, c, maxSize = 2)
        assertEquals(listOf(c, a), step4)
    }

    @Test
    fun `ignores malformed v2 lines safely`() {
        assertNull(RecentSearchItem.decode("v2\tunknown\tfoo"))
        assertNull(RecentSearchItem.decode("v2\tla\tnot_a_number\tName"))
        assertNull(RecentSearchItem.decode("   "))
    }
}
