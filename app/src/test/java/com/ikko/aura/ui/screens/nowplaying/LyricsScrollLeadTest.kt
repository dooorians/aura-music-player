package com.ikko.aura.ui.screens.nowplaying

import com.ikko.aura.data.lyrics.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsScrollLeadTest {
    private fun line(timeMs: Long, endMs: Long) = LyricLine(timeMs = timeMs, text = "x", sungUntilMs = endMs)

    @Test
    fun `the run-up is the silence between the line sung and the next`() {
        val lines = listOf(line(0, 2_000), line(2_450, 4_000))
        assertEquals(450L, scrollLead(lines, positionMs = 1_000))
    }

    @Test
    fun `a short silence is lengthened and a long one is capped`() {
        val short = listOf(line(0, 2_000), line(2_100, 3_000))
        val long = listOf(line(0, 2_000), line(9_000, 10_000))
        assertEquals(350L, scrollLead(short, positionMs = 1_000))
        assertEquals(500L, scrollLead(long, positionMs = 1_000))
    }

    @Test
    fun `before the first line and after the last the minimum is used`() {
        val lines = listOf(line(1_000, 2_000), line(2_450, 4_000))
        assertEquals(350L, scrollLead(lines, positionMs = 100))
        assertEquals(350L, scrollLead(lines, positionMs = 3_000))
    }
}
