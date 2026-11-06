package com.ikko.aura.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StationCoherenceTest {
    private val tags = mapOf(
        "rapper" to listOf("hip-hop", "rap"),
        "rapper two" to listOf("rap", "trap"),
        "folk singer" to listOf("folk", "acoustic"),
        "metal band" to listOf("metal", "heavy metal"),
    )

    private fun keep(seed: List<String>, songs: List<String>) =
        StationCoherence.keep(seed, songs, { it }, { tags[it] })

    @Test fun otherStylesAreLeftOut() {
        val songs = listOf("rapper two", "folk singer", "metal band") + (1..9).map { "rapper two" }
        val kept = keep(listOf("hip-hop", "rap"), songs)
        assertTrue(kept.all { it == "rapper two" })
    }

    @Test fun nothingIsJudgedWithoutAStyleForTheSeed() {
        val songs = listOf("folk singer", "metal band")
        assertEquals(songs, keep(emptyList(), songs))
    }

    @Test fun unknownArtistsFillUpOnlyWhenTooFewFit() {
        val songs = listOf("rapper two", "nobody known")
        // Fewer than MIN_KEPT of the style: the unknown one comes after them, the other style stays out.
        assertEquals(listOf("rapper two", "nobody known"), keep(listOf("rap"), songs + "folk singer"))
    }
}
