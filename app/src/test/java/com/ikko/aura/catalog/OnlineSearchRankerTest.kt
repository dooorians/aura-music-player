package com.ikko.aura.catalog

import android.net.TestUri
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.ytm.YtmArtistRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineSearchRankerTest {

    private fun track(id: String, title: String, artist: String, bitrateKbps: Int = 0) = Track(
        id = id,
        title = title,
        artist = artist,
        album = "",
        artistId = 0,
        albumId = 0,
        artworkUri = null,
        contentUri = TestUri.INSTANCE,
        durationMs = 200_000,
        bitrateKbps = bitrateKbps,
    )

    @Test
    fun `jiosaavn 320kbps does not bury relevant or typo-corrected YouTube Music hits`() {
        val ytm = listOf(
            track("ytm:1", "Get Lucky", "Daft Punk", bitrateKbps = 0),
            track("ytm:2", "Instant Crush", "Daft Punk", bitrateKbps = 0),
        )
        val jio = listOf(
            track("jiosaavn:1", "Random Bollywood Song", "Some Singer", bitrateKbps = 320),
            track("jiosaavn:2", "Another Unrelated Track", "Other Singer", bitrateKbps = 320),
        )

        val merged = OnlineSearchRanker.mergeSongs("daft pnk", ytmSongs = ytm, jioSaavnSongs = jio, remoteSongs = emptyList())
        assertEquals(listOf("ytm:1", "ytm:2"), merged.take(2).map { it.id })
    }

    @Test
    fun `ai slop and karaoke content farms are filtered out unless explicitly searched`() {
        val ytm = listOf(
            track("ytm:real", "Midnight City", "M83"),
            track("ytm:ai", "Midnight Vibes", "AI Music Generated"),
            track("ytm:lofi", "Study Session", "Chill Beats Radio"),
            track("ytm:karaoke", "Midnight City (Karaoke)", "M83"),
        )
        val merged = OnlineSearchRanker.mergeSongs("midnight city", ytmSongs = ytm, jioSaavnSongs = emptyList(), remoteSongs = emptyList())
        assertEquals(listOf("ytm:real"), merged.map { it.id })
    }

    @Test
    fun `artist filter drops AI farms and tiny unverified ghost channels when real artists exist`() {
        val ytmArtists = listOf(
            YtmArtistRef("Stromae", null, subscriberCount = 5_000_000L, verified = true),
            YtmArtistRef("Stromae AI Music", null, subscriberCount = 42L, verified = false),
            YtmArtistRef("Fake Ghost Uploader", null, subscriberCount = 12L, verified = false),
            YtmArtistRef("Lo-Fi Study Beats", null, subscriberCount = 50_000L, verified = false),
        )
        val artists = OnlineSearchRanker.filterArtists("stromae", ytmArtists, emptyList())
        assertEquals(listOf("Stromae"), artists)
    }

    @Test
    fun `niche artist explicitly searched is kept when no major artists exist`() {
        val ytmArtists = listOf(
            YtmArtistRef("Petit Groupe Indie", null, subscriberCount = 240L, verified = false),
        )
        val artists = OnlineSearchRanker.filterArtists("petit groupe indie", ytmArtists, emptyList())
        assertEquals(listOf("Petit Groupe Indie"), artists)
        assertFalse(artists.isEmpty())
        assertTrue(artists.first() == "Petit Groupe Indie")
    }
}
