package com.ikko.aura.viewmodel

import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistIdentityEntity
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.ListenEntity
import com.ikko.aura.reco.Outcome
import com.ikko.aura.reco.SongFeaturesEntity
import com.ikko.aura.reco.TrackIdentity
import com.ikko.aura.reco.TrackStatsEntity
import com.ikko.aura.reco.TrackTagsEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningStatsCalculatorTest {

    private val zone = ZoneId.of("UTC")
    private val anchorDate = LocalDate.of(2026, 12, 3)
    private val nowMs = anchorDate.atTime(21, 30).atZone(zone).toInstant().toEpochMilli()

    private fun msAt(daysAgo: Long, hour: Int): Long =
        anchorDate.minusDays(daysAgo).atTime(hour, 15).atZone(zone).toInstant().toEpochMilli()

    private fun track(id: String, title: String, artist: String, albumId: Long, album: String, year: Int = 2024) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = 200_000L,
        contentUri = android.net.TestUri.INSTANCE,
        artworkUri = null,
        albumId = albumId,
        artistId = 1L,
        year = year,
    )

    private fun listen(
        id: String,
        title: String,
        artist: String,
        album: String,
        playedMs: Long,
        endedAtMs: Long,
        outcome: Outcome = Outcome.COMPLETED,
        year: Int = 2024,
    ) = ListenEntity(
        trackId = id,
        title = title,
        artist = artist,
        album = album,
        year = year,
        durationMs = 200_000L,
        playedMs = playedMs,
        outcome = outcome.name,
        endedAtMs = endedAtMs,
        context = null,
        extra = "",
    )

    @Test
    fun `computes activity, 24h clock, discovery, obsession, streaks, decades, countries and sound profile`() {
        val t1 = track("1", "Parasite", "Rachel Chinouriri", 10L, "I think I spoke too soon", year = 2024)
        val t2 = track("2", "instant", "Khalid", 20L, "Sincere", year = 2016)
        val albums = listOf(
            Album(10L, "I think I spoke too soon", "Rachel Chinouriri", 100L, null, 12, 2024),
            Album(20L, "Sincere", "Khalid", 200L, null, 16, 2016),
        )
        val artists = listOf(
            Artist(100L, "Rachel Chinouriri", 12, 1),
            Artist(200L, "Khalid", 16, 1),
        )
        val listens = listOf(
            // Current week: 3 consecutive days (today, yesterday, 2 days ago)
            listen("1", "Parasite", "Rachel Chinouriri", "I think I spoke too soon", 180_000L, msAt(0, 21), Outcome.COMPLETED, 2024),
            listen("1", "Parasite", "Rachel Chinouriri", "I think I spoke too soon", 180_000L, msAt(1, 21), Outcome.COMPLETED, 2024),
            listen("2", "instant", "Khalid", "Sincere", 120_000L, msAt(2, 14), Outcome.SKIPPED, 2016),
            // Micro-glance ignored
            listen("2", "instant", "Khalid", "Sincere", 3_000L, msAt(0, 10), Outcome.SKIPPED_EARLY, 2016),
            // Prior week: older 4-day streak (days 10..13 ago) for Khalid -> makes Rachel a new discovery this week!
            listen("2", "instant", "Khalid", "Sincere", 180_000L, msAt(10, 20), Outcome.COMPLETED, 2016),
            listen("2", "instant", "Khalid", "Sincere", 180_000L, msAt(11, 20), Outcome.COMPLETED, 2016),
            listen("2", "instant", "Khalid", "Sincere", 180_000L, msAt(12, 20), Outcome.COMPLETED, 2016),
            listen("2", "instant", "Khalid", "Sincere", 180_000L, msAt(13, 20), Outcome.COMPLETED, 2016),
        )
        val stats = listOf(
            TrackStatsEntity(trackId = "1", playCount = 2, replayCount = 3, genres = "indie pop, alt pop"),
            TrackStatsEntity(trackId = "2", playCount = 5, replayCount = 0, genres = "r&b"),
        )
        val tags = listOf(
            TrackTagsEntity("1", 2, "", "", null, 124.0, "Indie Pop", 2024),
            TrackTagsEntity("2", 2, "", "", null, 96.0, "R&B", 2016),
        )
        val identities = listOf(
            ArtistIdentityEntity(ArtistNames.primaryKey("Rachel Chinouriri"), "Rachel Chinouriri", null, null, "GB", "indie pop", null, 0L),
            ArtistIdentityEntity(ArtistNames.primaryKey("Khalid"), "Khalid", null, null, "US", "r&b", null, 0L),
        )
        val features = listOf(
            SongFeaturesEntity(
                identity = TrackIdentity.canonicalKey("Rachel Chinouriri", "Parasite"),
                bpm = 124.0, gainDb = null, trackTags = "", found = true, fetchedAt = 0L,
                feelEnergy = 0.72, feelValence = 0.65, felt = 1,
            ),
        )

        val result = ListeningStatsCalculator.compute(
            listens = listens,
            trackStats = stats,
            localTracks = listOf(t1, t2),
            knownStreamedTracks = emptyList(),
            localAlbums = albums,
            localArtists = artists,
            trackTags = tags,
            artistIdentities = identities,
            songFeatures = features,
            nowMs = nowMs,
            zone = zone,
        )

        assertTrue(result.loaded)
        val week = result.week
        assertEquals(7, week.buckets.size)
        assertEquals(24, week.hourlyBuckets.size)
        assertEquals(480_000L, week.totalMs)
        assertEquals(3, week.listenCount)
        assertEquals(2, week.uniqueTracks)
        assertEquals(2, week.uniqueArtists)
        assertEquals(3, week.streakDays)
        assertEquals(4, week.longestStreakDays)
        assertEquals("21h", week.peakHourLabel)
        assertEquals(50, week.completionPercent)

        // Discovery: 2 out of 3 listens this week belong to track "1" (first heard this week) = 67%, 1 new artist
        assertNotNull(week.discovery)
        assertEquals(67, week.discovery!!.discoveryPercent)
        assertEquals(1, week.discovery!!.newArtists)
        assertEquals(1, week.discovery!!.newTracks)

        // Obsession: Parasite (3 replays)
        assertEquals("1", week.obsession?.track?.id)
        assertEquals(3, week.obsession?.replays)

        // Record day
        assertNotNull(week.recordDay)
        assertEquals(180_000L, week.recordDay!!.playedMs)

        // Decades & average year
        assertEquals(2, week.decades.size)
        assertNotNull(week.averageYear)

        // Countries (GB dominant: 360s vs US 120s)
        assertEquals("GB", week.topCountries.first().code)
        assertEquals(75, week.topCountries.first().percent)

        // Sound profile
        assertNotNull(week.soundProfile)
        assertEquals(117, week.soundProfile!!.avgBpm)
        assertEquals("Lumineux & énergique", week.soundProfile!!.moodLabel)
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
        assertEquals(0, result.week.longestStreakDays)
        assertNull(result.week.completionPercent)
        assertNull(result.week.discovery)
        assertNull(result.week.obsession)
        assertNull(result.week.recordDay)
        assertNull(result.week.soundProfile)
        assertEquals(7, result.week.buckets.size)
        assertEquals(24, result.week.hourlyBuckets.size)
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
