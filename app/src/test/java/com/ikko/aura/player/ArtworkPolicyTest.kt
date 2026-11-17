package com.ikko.aura.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkPolicyTest {
    @Test
    fun `every cover but the playing one is taken out`() {
        assertEquals(listOf(3, 0), artworkIndicesToStrip(listOf(true, false, true, true), keep = 2))
    }

    @Test
    fun `nothing to do when only the playing song carries its cover`() {
        assertEquals(emptyList<Int>(), artworkIndicesToStrip(listOf(false, true, false), keep = 1))
    }

    @Test
    fun `an index out of the queue keeps nothing`() {
        assertEquals(listOf(0), artworkIndicesToStrip(listOf(true), keep = -1))
    }
}
