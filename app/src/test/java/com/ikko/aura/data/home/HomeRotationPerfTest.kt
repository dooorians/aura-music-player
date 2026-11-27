package com.ikko.aura.data.home

import com.ikko.aura.data.deezer.DeezerChartAlbum
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.BlockedArtist
import com.ikko.aura.reco.Reason
import com.ikko.aura.reco.ReasonCode
import com.ikko.aura.reco.RecoItem
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRotationPerfTest {
    private val uri = android.net.TestUri.INSTANCE
    private val now = 2_000L * 86_400_000L
    private val zone = ZoneId.of("UTC")

    private fun album(id: Long, title: String = "Album $id", artist: String = "Artist $id", year: Int = 2020) =
        Album(id = id, title = title, artist = artist, artistId = id, artworkUri = null, trackCount = 10, year = year)

    private fun track(id: String, albumId: Long, year: Int = 0) = Track(
        id = id,
        title = "Track $id",
        artist = "Artist $albumId",
        album = "Album $albumId",
        artistId = albumId,
        albumId = albumId,
        artworkUri = null,
        contentUri = uri,
        durationMs = 180_000L,
        year = year,
    )

    private fun recoItem(id: String, artist: String = "Artist $id") = RecoItem(
        trackId = "ytm:$id",
        title = "Song $id",
        artist = artist,
        album = "Album $id",
        durationMs = 180_000L,
        artworkUrl = "https://img/$id",
        albumRef = "alb_$id",
        sourceId = "ytm",
        sourceName = "YTM",
        reason = Reason(ReasonCode.LISTENED_ARTIST, artist),
        verified = true,
    )

    private val defaultKeptTrack = track("k1", 1L, 2024)

    private fun baseKey(
        seed: Long = 42L,
        recoConsent: Boolean = true,
        recoItems: Map<String, List<RecoItem>> = mapOf("chill" to listOf(recoItem("1"))),
        externalTags: Map<String, Set<String>> = mapOf("artist1" to setOf("rock")),
        chartAlbums: Map<Int, List<DeezerChartAlbum>> = mapOf(152 to listOf(DeezerChartAlbum(1L, "Chart", "Artist", "https://c/1"))),
        blockedArtists: List<BlockedArtist> = emptyList(),
        refusedAlbums: Set<String> = emptySet(),
        chosenArtists: List<String> = listOf("Artist 1"),
        chosenPool: List<DeezerChartAlbum> = listOf(DeezerChartAlbum(2L, "Chosen", "Artist 1", "https://c/2")),
        allAlbums: List<Album> = listOf(album(1L)),
        kept: List<Track> = listOf(defaultKeptTrack),
        aux: Any? = "aux-v1",
        unopenableCount: Int = 0,
    ) = RotationInputsKey(
        seed = seed,
        recoConsent = recoConsent,
        recoItems = recoItems,
        externalTags = externalTags,
        chartAlbums = chartAlbums,
        blockedArtists = blockedArtists,
        refusedAlbums = refusedAlbums,
        chosenArtists = chosenArtists,
        chosenPool = chosenPool,
        allAlbums = allAlbums,
        kept = kept,
        aux = aux,
        unopenableCount = unopenableCount,
    )

    private fun dummyResult(tag: String): CachedRotationResult {
        val ctx = RotationContext(
            base = emptyList(),
            loop = emptyList(),
            listens = emptyList(),
            external = emptyList(),
            artistTags = emptyMap(),
            recoItems = emptyMap(),
            nowMs = now,
            seed = tag.hashCode().toLong(),
            zone = zone,
        )
        val sections = listOf(
            HomeSection(
                id = tag,
                kicker = null,
                title = tag,
                albums = listOf(SectionAlbum("A", "B", ref = "r1")),
            ),
        )
        return CachedRotationResult(sections, ctx)
    }

    @Test
    fun `cache skips recomputation when settled and only playback-volatile inputs change`() {
        val cache = HomeRotationCache()
        var computeCalls = 0
        val key = baseKey()

        // Initial compute before sections settle.
        val first = cache.getOrCompute(sectionsSettled = false, key = key) {
            computeCalls++
            dummyResult("run-$computeCalls")
        }
        assertEquals(1, computeCalls)

        // Once settled, repeated playback updates (same rotation inputs) reuse cached result without invoking compute.
        val second = cache.getOrCompute(sectionsSettled = true, key = key) {
            computeCalls++
            dummyResult("run-$computeCalls")
        }
        val third = cache.getOrCompute(sectionsSettled = true, key = baseKey()) {
            computeCalls++
            dummyResult("run-$computeCalls")
        }
        assertEquals(1, computeCalls)
        assertSame(first, second)
        assertSame(first, third)

        // While unsettled (e.g. before freeze or after reshuffle), compute still runs.
        val unsettled = cache.getOrCompute(sectionsSettled = false, key = key) {
            computeCalls++
            dummyResult("run-$computeCalls")
        }
        assertEquals(2, computeCalls)
        assertNotSame(first, unsettled)
    }

    @Test
    fun `cache invalidates when any rotation-relevant input changes`() {
        val cache = HomeRotationCache()
        var computeCalls = 0
        fun query(k: RotationInputsKey): CachedRotationResult =
            cache.getOrCompute(sectionsSettled = true, key = k) {
                computeCalls++
                dummyResult("run-$computeCalls")
            }

        val initial = baseKey()
        query(initial)
        assertEquals(1, computeCalls)

        val mutations = listOf(
            initial.copy(seed = 99L),
            initial.copy(recoConsent = false),
            initial.copy(recoItems = mapOf("chill" to listOf(recoItem("2")))),
            initial.copy(externalTags = mapOf("artist1" to setOf("pop"))),
            initial.copy(chartAlbums = mapOf(132 to listOf(DeezerChartAlbum(9L, "Pop", "P", "https://c/9")))),
            initial.copy(blockedArtists = listOf(BlockedArtist("artist1", "Artist 1", 100L))),
            initial.copy(refusedAlbums = setOf("ref:alb_1")),
            initial.copy(chosenArtists = listOf("Artist 1", "Artist 2")),
            initial.copy(chosenPool = listOf(DeezerChartAlbum(3L, "Other", "Artist 3", "https://c/3"))),
            initial.copy(allAlbums = listOf(album(1L), album(2L))),
            initial.copy(kept = listOf(track("k1", 1L, 2024), track("k2", 2L, 2025))),
            initial.copy(aux = "aux-v2"),
            initial.copy(unopenableCount = 1),
        )

        var expectedCalls = 1
        for (mutated in mutations) {
            val res1 = query(mutated)
            expectedCalls++
            assertEquals("expected invalidation for $mutated", expectedCalls, computeCalls)

            val res2 = query(mutated)
            assertEquals("expected cache hit on repeat for $mutated", expectedCalls, computeCalls)
            assertSame(res1, res2)

            // Reset back to initial so next mutation tests invalidation cleanly from `initial`.
            query(initial)
            expectedCalls++
            assertEquals("reset to initial after $mutated", expectedCalls, computeCalls)
        }

        cache.clear()
        query(initial)
        expectedCalls++
        assertEquals(expectedCalls, computeCalls)
    }

    @Test
    fun `arrange is deterministic with mixed-case untrimmed tags and deduplicates sameAs spares accurately`() {
        val rockArtists = (1..10).map { "RockBand $it" }
        val albums = rockArtists.flatMapIndexed { i, a ->
            listOf(
                SectionAlbum("Record $i", a, ref = "std$i", artworkUrl = "https://img/std$i"),
                // Deluxe edition shares sameAs with Record $i and must be deduplicated in albums + spares.
                SectionAlbum("Record $i (Deluxe Edition)", a, ref = "dlx$i", artworkUrl = "https://img/dlx$i"),
            )
        } + (1..8).map { i ->
            SectionAlbum("Solo $i", "StarSolo", ref = "solo$i", artworkUrl = "https://img/solo$i")
        } + listOf(
            // Same record under another ref for single-artist row spare deduplication.
            SectionAlbum("Solo 4 (Remastered)", "StarSolo", ref = "solo4rem", artworkUrl = "https://img/solo4rem"),
        )

        val messyTags = rockArtists.associate {
            ArtistNames.key(it) to linkedSetOf("  ", "  ROCK  ", "  Classic Rock ", "", "Indie Rock")
        } + mapOf(
            ArtistNames.key("StarSolo") to linkedSetOf("  POP ", "SynthPop"),
        )
        val cleanTags = rockArtists.associate {
            ArtistNames.key(it) to linkedSetOf("rock", "classic rock", "indie rock")
        } + mapOf(
            ArtistNames.key("StarSolo") to linkedSetOf("pop", "synthpop"),
        )

        val known = setOf(ArtistNames.key("StarSolo"))

        for (seed in 1L..25L) {
            val messyCtx = RotationContext(
                base = emptyList(),
                loop = emptyList(),
                listens = emptyList(),
                external = albums,
                artistTags = messyTags,
                recoItems = emptyMap(),
                nowMs = now,
                seed = seed,
                zone = zone,
                knownArtists = known,
            )
            val cleanCtx = RotationContext(
                base = emptyList(),
                loop = emptyList(),
                listens = emptyList(),
                external = albums,
                artistTags = cleanTags,
                recoItems = emptyMap(),
                nowMs = now,
                seed = seed,
                zone = zone,
                knownArtists = known,
            )

            val messyOut = HomeRotation.arrange(messyCtx)
            val cleanOut = HomeRotation.arrange(cleanCtx)
            assertEquals("seed $seed sections mismatch between messy and clean tags", cleanOut, messyOut)

            for (section in messyOut) {
                val allSameAs = (section.albums + section.spare).map { it.sameAs }
                assertEquals(
                    "seed $seed section ${section.id} had duplicate sameAs in albums+spare",
                    allSameAs.size,
                    allSameAs.toSet().size,
                )
            }
        }
    }

    @Test
    fun `selectNewAlbums matches full-sort reference ordering exactly across edge cases`() {
        val albums = (1L..40L).map { id -> album(id, year = if (id % 5L == 0L) 0 else (2000 + (id % 25).toInt())) }
        val albumsById = albums.associateBy { it.id }
        val tracks = ArrayList<Track>()
        var seq = 0
        for (a in albums) {
            val count = ((a.id % 6) + 1).toInt()
            for (k in 0 until count) {
                seq++
                // Vary track years inside the same album (including 0 and higher/lower years).
                val y = when {
                    a.id % 7L == 0L -> 0
                    k == 0 -> a.year
                    k % 2 == 0 -> a.year + 1
                    else -> 0
                }
                tracks += track("t_${a.id}_${k}_$seq", a.id, year = y)
            }
        }
        // Add an orphan track whose albumId is missing from albumsById.
        tracks += track("orphan", albumId = 9999L, year = 2030)

        fun referenceNewAlbums(allTracks: List<Track>, map: Map<Long, Album>, all: List<Album>, day: Long, limit: Int): List<Album> = (
            allTracks.filter { it.year > 0 }
                .sortedWith(compareByDescending<Track> { it.year }.thenBy { HomeWidgetRules.dailyRank(it.id, day) })
                .mapNotNull { map[it.albumId] } +
                allTracks.sortedBy { HomeWidgetRules.dailyRank(it.id, day) }.mapNotNull { map[it.albumId] }
            )
            .distinctBy { it.id }
            .ifEmpty { all }
            .take(limit)

        for (day in listOf(0L, 1L, 42L, 19_999L)) {
            val expected = referenceNewAlbums(tracks, albumsById, albums, day, 12)
            val actual = HomeSelectionHelpers.selectNewAlbums(tracks, albumsById, albums, day, 12)
            assertEquals("day=$day", expected.map { it.id }, actual.map { it.id })
        }

        // Case where fewer than 12 albums have year > 0, so fallback fills remaining slots.
        val sparseTracks = tracks.map { if (it.albumId > 4L) it.copy(year = 0) else it }
        assertEquals(
            referenceNewAlbums(sparseTracks, albumsById, albums, 7L, 12).map { it.id },
            HomeSelectionHelpers.selectNewAlbums(sparseTracks, albumsById, albums, 7L, 12).map { it.id },
        )

        // Case where allTracks is empty -> falls back to allAlbums.take(limit).
        assertEquals(
            albums.take(12).map { it.id },
            HomeSelectionHelpers.selectNewAlbums(emptyList(), albumsById, albums, 7L, 12).map { it.id },
        )
    }

    @Test
    fun `selectQuickTracks matches full concatenation distinctBy take ordering exactly`() {
        val recent = listOf(track("r1", 1), track("r2", 2), track("r1", 1))
        val fav = listOf(track("r2", 2), track("f1", 3), track("f2", 4), track("f3", 5))
        val top = listOf(track("f2", 4), track("top1", 6), track("top2", 7))
        val all = (1..200).map { track("a$it", it.toLong()) } + listOf(track("r1", 1), track("top1", 6))

        val expected = (recent + fav + top + all).distinctBy { it.id }.take(12)
        val actual = HomeSelectionHelpers.selectQuickTracks(recent, fav, top, all, 12)
        assertEquals(expected.map { it.id }, actual.map { it.id })

        // Verify limit respected when recent alone already fills limit.
        val manyRecent = (1..20).map { track("mr$it", it.toLong()) }
        assertEquals(
            manyRecent.take(12).map { it.id },
            HomeSelectionHelpers.selectQuickTracks(manyRecent, fav, top, all, 12).map { it.id },
        )
    }
}
