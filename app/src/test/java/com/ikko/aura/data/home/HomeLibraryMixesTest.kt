package com.ikko.aura.data.home

import com.ikko.aura.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The library's own mixes, when the recommendations have not made them: on what is known of the songs, never filled at random. */
class HomeLibraryMixesTest {
    private val uri = android.net.TestUri.INSTANCE

    private fun song(id: String, year: Int = 0, added: Long = 0L, ms: Long = 200_000) =
        Track(id = id, title = id, artist = "a", album = "al", artistId = 0, albumId = 0, artworkUri = null, contentUri = uri, durationMs = ms, year = year, addedAtSec = added)

    @Test
    fun ambiancesAreChosenOnTheMeasuredTempoNotTheLength() {
        val songs = (0 until 30).map { song("s$it", ms = if (it % 2 == 0) 150_000 else 300_000) }
        // Ten fast, ten mid, ten slow; the length says nothing of it.
        val bpm = songs.mapIndexed { i, t -> t.id to (if (i < 10) 128.0 else if (i < 20) 96.0 else 72.0) }.toMap()
        val d = HomeSourceData(allTracks = songs, bpm = bpm, day = 3)
        assertEquals((0 until 10).map { "s$it" }.toSet(), HomeWidgetRules.byTempo(d, HomeWidgetRules.Tempo.ENERGY).map { it.id }.toSet())
        assertEquals((10 until 20).map { "s$it" }.toSet(), HomeWidgetRules.byTempo(d, HomeWidgetRules.Tempo.CHILL).map { it.id }.toSet())
        assertEquals((20 until 30).map { "s$it" }.toSet(), HomeWidgetRules.byTempo(d, HomeWidgetRules.Tempo.NIGHT).map { it.id }.toSet())
    }

    @Test
    fun tooFewMeasuredSongsLeaveTheAmbianceOut() {
        val songs = (0 until 40).map { song("s$it") }
        val d = HomeSourceData(allTracks = songs, bpm = mapOf("s1" to 70.0, "s2" to 75.0))
        assertTrue(HomeWidgetRules.byTempo(d, HomeWidgetRules.Tempo.NIGHT).isEmpty())
        // Songs not measured are in no ambiance at all.
        assertTrue(HomeWidgetRules.byTempo(HomeSourceData(allTracks = songs), HomeWidgetRules.Tempo.CHILL).isEmpty())
    }

    @Test
    fun newSongsAreRecentReleasesThenRecentAdditions() {
        val old = song("old", year = 2014, added = 100)
        val lastYear = song("lastYear", year = 2025, added = 50)
        val thisYear = song("thisYear", year = 2026, added = 10)
        val addedLately = song("addedLately", year = 2009, added = 900)
        val neverDated = song("neverDated")
        val picked = HomeWidgetRules.newOfLibrary(HomeSourceData(allTracks = listOf(old, lastYear, thisYear, addedLately, neverDated)), 2026).map { it.id }
        assertEquals(listOf("thisYear", "lastYear", "addedLately", "old"), picked)
    }
}
