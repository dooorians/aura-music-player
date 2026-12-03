package com.ikko.aura.viewmodel

import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ListenEntity
import com.ikko.aura.reco.Outcome
import com.ikko.aura.reco.TrackStatsEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningStatsCalculatorTest {

    private val zone = ZoneId.of("UTC")
    private val anchorDate = LocalDate.of(2026, 12, 3)
    private val nowMs = anchorDate.atTime(21, 30).atZone(zone).toInstant().toEpochMilli()

    private fun msAt(daysAgo: Long, hour: Int): Long =
        anchorDate.minusDays(daysAgo).atTime(hour, 15).atZone(zone).toInstant().toEpochMilli()

    private fun track(id: String, title: String, artist: String, albumId: Long, album: String) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = 200_000L,
        contentUri = android.net.TestUri.INSTANCE,
        artworkUri = null,
        albumId = albumId,
        artistId = 1L,
    )

    private fun listen(
        id: String,
        title: String,
        artist: String,
        album: String,
        playedMs: Long,
        endedAtMs: Long,
        outcome: Outcome = Outcome.COMPLETED,
    ) = ListenEntity(
        trackId = id,
        title = title,
        artist = artist,
        album = album,
        year = 2024,
        durationMs = 200_000L,
        playedMs = playedMs,
        outcome = outcome.name,
        endedAtMs = endedAtMs,
        context = null,
        extra = "",
    )

    @Test
    fun `computes 7J buckets, delta vs previous week, streak, peak hour, completion and top rankings`() {
        val t1 = track("1", "Parasite", "Rachel Chinouriri", 10L, "I think I spoke too soon")
        val t2 = track("2", "instant", "Khalid", 20L, "Sincere")
        val albums = listOf(
            Album(10L, "I think I spoke too soon", "Rachel Chinouriri", 100L, null, 12, 2024),
            Album(20L, "Sincere", "Khalid", 200L, null, 16, 2024),
        )
        val artists = listOf(
            Artist(100L, "Rachel Chinouriri", 12, 1),
            Artist(200L, "Khalid", 16, 1),
        )
        val listens = listOf(
            // Current week (3 consecutive days: today, yesterday, 2 days ago)
            listen("1", "Parasite", "Rachel Chinouriri", "I think I spoke too soon", 180_000L, msAt(0, 21), Outcome.COMPLETED),
            listen("1", "Parasite", "Rachel Chinouriri", "I think I spoke too soon", 180_000L, msAt(1, 21), Outcome.COMPLETED),
            listen("2", "instant", "Khalid", "Sincere", 120_000L, msAt(2, 14), Outcome.SKIPPED),
            // Ignored micro-glance (< 10s)
            listen("2", "instant", "Khalid", "Sincere", 3_000L, msAt(0, 10), Outcome.SKIPPED_EARLY),
            // Previous week baseline: 240_000 ms (4 min) -> current week 480_000 ms = +100%
            listen("2", "instant", "Khalid", "Sincere", 240_000L, msAt(9, 20), Outcome.COMPLETED),
        )
        val stats = listOf(
            TrackStatsEntity(trackId = "1", playCount = 2, genres = "indie pop, alt pop"),
            TrackStatsEntity(trackId = "2", playCount = 2, genres = "r&b"),
        )

        val result = ListeningStatsCalculator.compute(
            listens = listens,
            trackStats = stats,
            localTracks = listOf(t1, t2),
            knownStreamedTracks = emptyList(),
            localAlbums = albums,
            localArtists = artists,
            nowMs = nowMs,
            zone = zone,
        )

        assertTrue(result.loaded)
        val week = result.week
        assertEquals(7, week.buckets.size)
        assertEquals(480_000L, week.totalMs)
        assertEquals(3, week.listenCount)
        assertEquals(2, week.uniqueTracks)
        assertEquals(100, week.deltaPercent)
        assertEquals(3, week.streakDays)
        assertEquals("Soir", week.peakSlotLabel)
        assertEquals("21h", week.peakHourLabel)
        // 2 completed out of 4 judged listens in current week (2 completed + 1 skipped + 1 skipped_early) = 50%
        assertEquals(50, week.completionPercent)

        assertEquals("Rachel Chinouriri", week.topArtists.first().name)
        assertEquals(100L, week.topArtists.first().localArtistId)
        assertEquals("1", week.topTracks.first().track.id)
        assertEquals(10L, week.topAlbums.first().album.id)
        assertTrue(week.topGenres.isNotEmpty())

        assertEquals(30, result.month.buckets.size)
        assertTrue(result.all.buckets.size >= 6)
        assertNull(result.all.deltaPercent)
    }

    @Test
    fun `empty listening history returns safe zeroed state`() {
        val result = ListeningStatsCalculator.compute(
            listens = emptyList(),
            trackStats = emptyList(),
            localTracks = emptyList(),
            knownStreamedTracks = emptyList(),
            localAlbums = emptyList(),
            localArtists = emptyList(),
            nowMs = nowMs,
            zone = zone,
        )

        assertEquals(0L, result.week.totalMs)
        assertEquals(0, result.week.streakDays)
        assertEquals("—", result.week.peakSlotLabel)
        assertNull(result.week.completionPercent)
        assertNull(result.week.deltaPercent)
        assertEquals(7, result.week.buckets.size)
    }

    @Test
    fun `formatListeningTime formats hours and minutes cleanly`() {
        assertEquals("0 min", ListeningStatsCalculator.formatListeningTime(0L))
        assertEquals("< 1 min", ListeningStatsCalculator.formatListeningTime(35_000L))
        assertEquals("42 min", ListeningStatsCalculator.formatListeningTime(42 * 60_000L))
        assertEquals("2h", ListeningStatsCalculator.formatListeningTime(120 * 60_000L))
        assertEquals("14h 05", ListeningStatsCalculator.formatListeningTime((14 * 60 + 5) * 60_000L))
    }
}
