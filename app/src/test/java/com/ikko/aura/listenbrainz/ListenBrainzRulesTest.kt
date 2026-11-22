package com.ikko.aura.listenbrainz

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenBrainzRulesTest {
    @Test
    fun `a listen names the artist, the track and the player`() {
        val m = ListenBrainzRules.metadata("Reol", "Σ", "Σ", 210_000L)
        assertEquals("Reol", m.getString("artist_name"))
        assertEquals("Σ", m.getString("track_name"))
        assertEquals("Σ", m.getString("release_name"))
        assertEquals("Wisp", m.getJSONObject("additional_info").getString("submission_client"))
        assertEquals(210_000L, m.getJSONObject("additional_info").getLong("duration_ms"))
    }

    @Test
    fun `a missing album or duration is left out and not sent empty`() {
        val m = ListenBrainzRules.metadata("Reol", "Σ", "", 0L)
        assertFalse(m.has("release_name"))
        assertFalse(m.getJSONObject("additional_info").has("duration_ms"))
    }

    @Test
    fun `playing now carries no time of listening`() {
        val body = ListenBrainzRules.playingNow("Reol", "Σ", "Σ", 210_000L)
        assertEquals("playing_now", body.getString("listen_type"))
        val listen = body.getJSONArray("payload").getJSONObject(0)
        assertFalse(listen.has("listened_at"))
        assertTrue(listen.has("track_metadata"))
    }

    @Test
    fun `kept listens go together as an import, each with its own time`() {
        val kept = listOf(
            JSONObject().put("artist", "A").put("track", "one").put("album", "").put("duration", 100_000L).put("timestamp", 1_700_000_000L),
            JSONObject().put("artist", "B").put("track", "two").put("album", "X").put("duration", 200_000L).put("timestamp", 1_700_000_300L),
        )
        val body = ListenBrainzRules.importBody(kept)
        assertEquals("import", body.getString("listen_type"))
        val payload = body.getJSONArray("payload")
        assertEquals(2, payload.length())
        assertEquals(1_700_000_000L, payload.getJSONObject(0).getLong("listened_at"))
        assertEquals("two", payload.getJSONObject(1).getJSONObject("track_metadata").getString("track_name"))
        assertFalse(payload.getJSONObject(0).getJSONObject("track_metadata").has("release_name"))
    }
}
