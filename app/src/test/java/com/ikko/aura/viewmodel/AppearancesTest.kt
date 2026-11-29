package com.ikko.aura.viewmodel

import com.ikko.aura.data.musicbrainz.MusicBrainzAppearance
import com.ikko.aura.source.ytm.YtmAlbumRef
import org.junit.Assert.assertEquals
import org.junit.Test

class AppearancesTest {
    private fun ref(id: String, title: String, artist: String) = YtmAlbumRef(id, title, artist, null)
    private fun mb(title: String, artist: String, year: Int, secondary: List<String> = emptyList()) =
        MusicBrainzAppearance("rg-$title", title, artist, "Album", secondary, year)

    @Test fun withoutMusicBrainzDropsVariousArtists() {
        val (kept, _) = sortAppearances(
            verified = listOf(ref("a", "NRJ Hits 2024", "Various Artists"), ref("b", "BRAT", "Charli xcx")),
            mb = null,
            matchOf = { null },
        )
        assertEquals(listOf("b"), kept.map { it.id })
    }

    @Test fun musicBrainzGivesYearsAndCompletes() {
        val (kept, years) = sortAppearances(
            verified = listOf(ref("a", "BRAT", "Charli xcx")),
            mb = listOf(mb("BRAT", "Charli xcx", 2024), mb("John Wick: Chapter 4", "Tyler Bates & Joel J. Richard", 2023, listOf("Soundtrack"))),
            matchOf = { if (it.title.startsWith("John Wick")) ref("w", "John Wick: Chapter 4", "Tyler Bates") else null },
        )
        assertEquals(listOf("a", "w"), kept.map { it.id })
        assertEquals(2024, years["a"])
        assertEquals(2023, years["w"])
    }

    @Test fun musicBrainzOnlyWithoutMatchIsDropped() {
        val (kept, _) = sortAppearances(verified = emptyList(), mb = listOf(mb("Somewhere", "Someone", 2020)), matchOf = { null })
        assertEquals(emptyList<String>(), kept.map { it.id })
    }

    @Test fun verifiedAlbumMusicBrainzDoesNotListFollowsTheTitleRule() {
        val (kept, _) = sortAppearances(
            verified = listOf(ref("a", "Summer Hits", "Charli xcx"), ref("b", "Crash", "Charli xcx")),
            mb = listOf(mb("Something else", "Someone", 2020)),
            matchOf = { null },
        )
        assertEquals(listOf("b"), kept.map { it.id })
    }

    @Test fun noDuplicates() {
        val (kept, _) = sortAppearances(
            verified = listOf(ref("a", "BRAT", "Charli xcx")),
            mb = listOf(mb("BRAT", "Charli xcx", 2024)),
            matchOf = { ref("a", "BRAT", "Charli xcx") },
        )
        assertEquals(listOf("a"), kept.map { it.id })
    }
}
