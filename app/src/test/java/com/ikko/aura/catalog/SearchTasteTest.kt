package com.ikko.aura.catalog

import android.net.TestUri
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.Eligibility
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmArtistRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTasteTest {

    private val taste = SearchTaste(
        affinity = mapOf("angele" to 0.6, "clara luciani" to 0.3, "the weeknd" to 0.5, "once heard" to 0.02),
        names = mapOf("angele" to "Angèle", "the weeknd" to "The Weeknd"),
        blocked = setOf("blocked one"),
    )

    private fun track(id: String, title: String, artist: String) = Track(
        id = id, title = title, artist = artist, album = "", artistId = 0, albumId = 0,
        artworkUri = null, contentUri = TestUri.INSTANCE, durationMs = 200_000,
    )

    private fun names(hits: SearchTaste.Artists) = hits.matching to hits.close

    @Test fun `a listened artist typed in full leads, and close artists replace the namesakes`() {
        val online = listOf("Angèle Dubeau", "Angele Random", "Angèle")
        val intent = taste.intentOf("angele", online)!!
        assertTrue(intent.exact)
        val got = taste.arrangeArtists("angele", intent, online, listOf("Pomme", "Blocked One", "Clara Luciani", "Angèle"))
        assertEquals(listOf("Angèle") to listOf("Clara Luciani", "Pomme"), names(got))
    }

    @Test fun `the listened artist is there before the sources answer, without the namesakes meanwhile`() {
        val intent = taste.intentOf("Angèle", emptyList())!!
        assertEquals(listOf("Angèle") to emptyList<String>(), names(taste.arrangeArtists("Angèle", intent, emptyList(), null)))
        assertEquals(listOf("Angèle") to emptyList<String>(), names(taste.arrangeArtists("Angèle", intent, listOf("Angèle Dubeau"), null)))
    }

    @Test fun `with no close artist known the other results stay, after the listened one`() {
        val online = listOf("Angèle Dubeau", "Angèle")
        val intent = taste.intentOf("angele", online)!!
        assertEquals(listOf("Angèle", "Angèle Dubeau"), taste.arrangeArtists("angele", intent, online, emptyList()).matching)
    }

    @Test fun `a typo or an unfinished name finds the listened artist the sources also found`() {
        val online = listOf("Angel", "Angèle", "Unrelated")
        for (q in listOf("angel", "angelle")) {
            val intent = taste.intentOf(q, online)!!
            assertEquals("angele", intent.key)
            assertFalse(intent.exact)
        }
        val got = taste.arrangeArtists("angel", taste.intentOf("angel", online)!!, online, listOf("Pomme"))
        assertEquals(listOf("Angèle", "Angel") to listOf("Pomme"), names(got))
        // Not among the results: the words typed were something else.
        assertNull(taste.intentOf("angels", listOf("Robbie Williams")))
    }

    @Test fun `the beginning of a listened artist's name is enough, whatever the sources found`() {
        val online = listOf("Angel", "Angel Olsen")
        val intent = taste.intentOf("angel", online)!!
        assertEquals("Angèle", intent.name)
        assertEquals(listOf("Angèle", "Angel", "Angel Olsen") to listOf("Pomme"), names(taste.arrangeArtists("angel", intent, online, listOf("Pomme"))))
        // A guess does not push the songs: "Angel" may be the song that is looked for.
        val songs = listOf(track("1", "Angel", "Stranger"), track("2", "Démons", "Angèle"))
        assertEquals(songs, taste.arrangeSongs("angel", intent, songs))
        assertNull(taste.intentOf("ang", emptyList()))
    }

    @Test fun `the article may be left out`() = assertEquals("the weeknd", taste.intentOf("weeknd", emptyList())!!.key)

    @Test fun `an artist never listened to, typed in full and found first, gets close artists in the place of the namesakes`() {
        val online = listOf("Damso", "Damso Mutsotso", "Kim Damso")
        val intent = taste.intentOf("damso", online)!!
        assertFalse(intent.known)
        assertTrue(intent.exact)
        assertEquals(listOf("Damso") to listOf("Pomme"), names(taste.arrangeArtists("damso", intent, online, listOf("Pomme"))))
        // Their songs are not pushed forward: the words may be a song's title ("halo").
        val songs = listOf(track("1", "Damso", "Stranger"), track("2", "Macarena", "Damso"))
        assertEquals(songs, taste.arrangeSongs("damso", intent, songs))
    }

    @Test fun `a namesake the sources rank lower keeps the others`() {
        val online = listOf("Stromae Band", "Stromae")
        val intent = taste.intentOf("stromae", online)!!
        assertFalse(intent.exact)
        assertEquals(listOf("Stromae", "Stromae Band") to listOf("Pomme"), names(taste.arrangeArtists("stromae", intent, online, listOf("Pomme"))))
    }

    @Test fun `a song title is no artist`() {
        assertNull(taste.intentOf("balance ton quoi", listOf("Angèle")))
        assertNull(taste.intentOf("once heard", emptyList()))
    }

    @Test fun `the listened artist's songs and albums lead, strangers stay only when their title was typed`() {
        val intent = taste.intentOf("angèle", emptyList())
        val merged = OnlineSearchRanker.mergeSongs(
            "angèle",
            ytmSongs = listOf(track("title", "Angèle", "Stranger"), track("random", "Something", "Angèle Random"), track("feat", "Démons", "Angèle & Damso"), track("own", "Balance ton quoi", "Angèle")),
            jioSaavnSongs = emptyList(), remoteSongs = emptyList(), taste = taste, intent = intent,
        )
        assertEquals(setOf("feat", "own"), merged.take(2).mapTo(HashSet()) { it.id })
        assertEquals(listOf("title"), merged.drop(2).map { it.id })

        val albums = listOf(YtmAlbumRef("1", "Other", "Angèle Random", null), YtmAlbumRef("2", "Brol", "Angèle", null))
        assertEquals(listOf("2"), taste.arrangeAlbums("angèle", intent, albums).map { it.id })
        assertEquals(albums, taste.arrangeAlbums("angèle", null, albums))
    }

    @Test fun `a listened artist wins over a stranger for the same title`() {
        val merged = OnlineSearchRanker.mergeSongs(
            "oui ou non",
            ytmSongs = listOf(track("stranger", "Oui ou non", "Stranger"), track("own", "Oui ou non", "Angèle")),
            jioSaavnSongs = emptyList(), remoteSongs = emptyList(), taste = taste,
        )
        assertEquals(listOf("own", "stranger"), merged.map { it.id })
    }

    @Test fun `real artists named like a placeholder are artists`() {
        assertFalse(Eligibility.isJunkArtist("Topic"))
        assertFalse(Eligibility.isJunkArtist("Release"))
        assertTrue(Eligibility.isJunkArtist("Various Artists"))
        val songs = OnlineSearchRanker.mergeSongs("breaking me", listOf(track("t", "Breaking Me", "Topic")), emptyList(), emptyList())
        assertEquals(listOf("t"), songs.map { it.id })
        assertEquals(listOf("Topic"), OnlineSearchRanker.filterArtists("breaking me", listOf(YtmArtistRef("Topic", null, 900_000, true)), emptyList()))
    }
}
