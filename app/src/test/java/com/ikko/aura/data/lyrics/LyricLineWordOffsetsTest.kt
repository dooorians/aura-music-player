package com.ikko.aura.data.lyrics

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Where each word sits in its line is worked out once per line, not on every frame of the sweep; the sweep reads the same as it did.
 */
class LyricLineWordOffsetsTest {

    private fun line(text: String, vararg words: Pair<String, LongRange>) =
        LyricLine(timeMs = 0L, text = text, words = words.map { (w, r) -> LyricWord(r.first, r.last, w) })

    /** The sweep as it was written before the offsets were kept: the reference the kept offsets must match. */
    private fun reference(l: LyricLine, positionMs: Long): Float {
        val words = l.words; val text = l.text
        if (words.isEmpty()) return if (positionMs >= l.timeMs) text.length.toFloat() else 0f
        var offset = 0
        words.forEachIndexed { index, word ->
            val start = text.indexOf(word.text, offset).takeIf { it >= 0 } ?: offset
            val end = start + word.text.length
            if (positionMs < word.startMs) return start.toFloat()
            if (positionMs < word.endMs) {
                val span = (word.endMs - word.startMs).coerceAtLeast(1L)
                return start + (positionMs - word.startMs).toFloat() / span * word.text.length
            }
            val next = words.getOrNull(index + 1)
            if (next != null && positionMs < next.startMs) {
                val gapStart = text.indexOf(next.text, end).takeIf { it >= 0 } ?: end
                val pause = (next.startMs - word.endMs).coerceAtLeast(1L)
                return end + (positionMs - word.endMs).toFloat() / pause * (gapStart - end)
            }
            offset = end
        }
        return text.length.toFloat()
    }

    private val lines = listOf(
        line("hello world", "hello" to 100L..400L, "world" to 600L..900L),
        line("la la la, oh la", "la" to 0L..100L, "la" to 150L..250L, "la," to 300L..400L, "oh" to 500L..600L, "la" to 700L..1200L),
        line("Ça déchire, l'été — encore!", "Ça" to 10L..90L, "déchire," to 120L..500L, "l'été" to 520L..800L, "—" to 800L..800L, "encore!" to 900L..1500L),
        line("日本語 の 歌", "日本語" to 0L..300L, "の" to 300L..310L, "歌" to 400L..2000L),
        line("missing word here", "missing" to 0L..200L, "absent" to 250L..400L, "here" to 500L..700L),
        line("instrumental"),
    )

    @Test
    fun `word starts are where the walk puts them, repeated words included`() {
        assertArrayEquals(intArrayOf(0, 3, 6, 10, 13), lines[1].wordStarts)
        assertArrayEquals(intArrayOf(0, 6), lines[0].wordStarts)
    }

    @Test
    fun `a word not found in the text sits where the last one ended`() {
        assertArrayEquals(intArrayOf(0, 7, 13), lines[4].wordStarts)
    }

    @Test
    fun `the sweep reads exactly as before at every millisecond`() {
        for (l in lines) for (p in -50L..2100L) {
            assertEquals("${l.text} @ $p", reference(l, p), l.revealedChars(p), 0f)
        }
    }
}
