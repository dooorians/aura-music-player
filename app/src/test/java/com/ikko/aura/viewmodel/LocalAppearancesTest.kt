package com.ikko.aura.viewmodel

import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.musicbrainz.MusicBrainzAppearance
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalAppearancesTest {
    private val uri = android.net.TestUri.INSTANCE
    private val me = 1L

    private fun album(id: Long, title: String, artist: String, artistId: Long, year: Int = 0) =
        Album(id = id, title = title, artist = artist, artistId = artistId, artworkUri = null, trackCount = 1, year = year)

    private fun track(albumId: Long, title: String, artist: String, artistId: Long) =
        Track(id = "t$albumId$title", title = title, artist = artist, album = "", artistId = artistId, albumId = albumId, artworkUri = null, contentUri = uri, durationMs = 1)

    @Test fun featureOnAnotherAlbum() {
        val albums = listOf(album(10, "SNEAKY", "Someone", 2))
        val tracks = listOf(track(10, "Song", "Someone feat. Rina Sawayama", 3))
        assertEquals(listOf(10L), localAppearances("Rina Sawayama", me, tracks, albums, null).map { it.id })
    }

    @Test fun ownAlbumNotAppearance() {
        val albums = listOf(album(10, "SAWAYAMA", "Rina Sawayama", me))
        val tracks = listOf(track(10, "XS", "Rina Sawayama", me))
        assertEquals(emptyList<Long>(), localAppearances("Rina Sawayama", me, tracks, albums, null).map { it.id })
    }

    @Test fun variousArtistsWithoutSoundtrackDropped() {
        val albums = listOf(album(10, "NRJ Hits 2024", "Various Artists", 9))
        val tracks = listOf(track(10, "XS", "Rina Sawayama", me))
        assertEquals(emptyList<Long>(), localAppearances("Rina Sawayama", me, tracks, albums, null).map { it.id })
    }

    @Test fun soundtrackKept() {
        val albums = listOf(album(10, "John Wick: Chapter 4 (Original Motion Picture Soundtrack)", "Various Artists", 9))
        val tracks = listOf(track(10, "Eye For An Eye", "Rina Sawayama", me))
        assertEquals(listOf(10L), localAppearances("Rina Sawayama", me, tracks, albums, null).map { it.id })
    }

    @Test fun whatMusicBrainzCallsACompilationGoes() {
        val albums = listOf(album(10, "Now 100", "Someone", 9))
        val tracks = listOf(track(10, "XS", "Rina Sawayama", me))
        val found = localAppearances("Rina Sawayama", me, tracks, albums, emptyList(), rejected = setOf(com.ikko.aura.reco.TrackIdentity.titleKey("Now 100")))
        assertEquals(emptyList<Long>(), found.map { it.id })
    }

    @Test fun musicBrainzKeepsWhatTheTitlesWouldNotAndDates() {
        val albums = listOf(album(10, "Grand Theft Auto VI: The Album", "Various Artists", 9))
        val tracks = listOf(track(10, "TRDWFE", "Rina Sawayama", me))
        val mb = listOf(MusicBrainzAppearance("rg", "Grand Theft Auto VI: The Album", "Various Artists", "Album", listOf("Soundtrack"), 2026))
        val found = localAppearances("Rina Sawayama", me, tracks, albums, mb)
        assertEquals(listOf(10L), found.map { it.id })
        assertEquals(2026, found.single().year)
    }
}
