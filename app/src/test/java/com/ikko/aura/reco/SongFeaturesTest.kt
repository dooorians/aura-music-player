package com.ikko.aura.reco

import com.ikko.aura.data.deezer.DeezerClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongFeaturesTest {
    private fun client(requests: MutableList<String> = ArrayList()) = DeezerClient(httpGet = { url ->
        requests += url
        when {
            url.contains("search/track") -> """
                { "data": [
                  { "id": 11, "title": "All Night", "title_short": "All Night", "artist": { "id": 1, "name": "Some Cover Band" } },
                  { "id": 22, "title": "All Night", "title_short": "All Night", "artist": { "id": 2, "name": "IVE" } }
                ] }
            """.trimIndent()
            url.endsWith("/track/22") -> """{ "id": 22, "bpm": 0, "gain": -6.7, "preview": "https://p/22.mp3" }"""
            else -> """{ "data": [] }"""
        }
    }, minIntervalMs = 0L)

    @Test fun `the song is the result with the same title by the same artist, and its page gives the tempo and the loudness`() = runBlocking {
        val f = client().trackFeatures("All Night", "IVE")
        assertNotNull(f)
        assertEquals(-6.7, f!!.gainDb!!, 1e-9)
        assertEquals(0.0, f.bpm, 0.0)
        assertEquals("https://p/22.mp3", f.previewUrl)
    }

    @Test fun `a song nobody has is none, and asked once`() = runBlocking {
        val requests = ArrayList<String>()
        val c = client(requests)
        assertNull(c.trackFeatures("Something Else Entirely", "IVE"))
        val after = requests.size
        assertNull(c.trackFeatures("Something Else Entirely", "IVE"))
        assertEquals(after, requests.size)
    }

    @Test fun `a song is looked up once`() = runBlocking {
        val requests = ArrayList<String>()
        val c = client(requests)
        c.trackFeatures("All Night", "IVE")
        val after = requests.size
        c.trackFeatures("All Night", "IVE")
        assertEquals(after, requests.size)
    }

    @Test fun `a playlist needs ten songs and a new-releases one five, three titles are not a playlist`() {
        RecoKind.entries.forEach { kind ->
            val needed = Ranker.specOf(kind).acceptable
            assertTrue("${kind.key} accepts $needed", needed >= if (kind == RecoKind.NEW) 5 else 10)
        }
    }

    @Test fun `freqblog bulk parses bpm, audio features and mood tags`() = runBlocking {
        var sentBody = ""
        val client = FreqBlogClient(
            apiKey = "test-key",
            post = { body ->
                sentBody = body
                FreqBlogAnswer(
                    200,
                    """
                    {
                      "results": [
                        {
                          "track": "Uptown Funk",
                          "artist": "Mark Ronson",
                          "found": true,
                          "result": {
                            "track_name": "Uptown Funk",
                            "artist_name": "Mark Ronson",
                            "bpm": 116.69,
                            "loudness_db": -5.2,
                            "energy": 0.451,
                            "acousticness": 0.01,
                            "valence": 0.503,
                            "danceability": 0.851,
                            "mood": "energetic",
                            "mood_vector": {"party": 0.91, "sad": 0.05},
                            "genre": "funk"
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                )
            },
        )
        val map = client.bulkFeatures(listOf("Uptown Funk" to "Mark Ronson"))
        assertTrue(sentBody.trim().startsWith("["))
        val f = map[TrackIdentity.key("Uptown Funk", "Mark Ronson")]
        assertNotNull(f)
        assertEquals(116.69, f!!.bpm!!, 1e-6)
        assertEquals(-5.2, f.loudnessDb!!, 1e-6)
        assertEquals(0.451, f.feel!!.energy, 1e-6)
        assertTrue(f.tags.containsAll(listOf("energetic", "funk", "party")))
    }
}
