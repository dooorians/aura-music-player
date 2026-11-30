package com.ikko.aura.ui.screens.queue

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueSectionsTest {
    @Test fun opensAtZeroWhenNoHistory() {
        assertEquals(0, scrollTargetForNowPlaying(currentIndex = 0, queueSize = 6))
        assertEquals(0, nowPlayingHeaderIndex(0))
        assertEquals(1, nowPlayingCardIndex(0))
        // [0] EN LECTURE, [1] card(0), [2] À SUIVRE, [3] entry(1), [4] entry(2)
        assertEquals(1, listIndexOfEntry(queueIndex = 0, currentIndex = 0, autoplayFrom = null))
        assertEquals(3, listIndexOfEntry(queueIndex = 1, currentIndex = 0, autoplayFrom = null))
        assertEquals(4, listIndexOfEntry(queueIndex = 2, currentIndex = 0, autoplayFrom = null))
    }

    @Test fun opensDirectlyOnNowPlayingWhenHistoryExists() {
        // 2 played tracks (0, 1), current = 2, upcoming = 3, 4
        // [0] DÉJÀ ÉCOUTÉS, [1] entry(0), [2] entry(1), [3] EN LECTURE, [4] card(2), [5] À SUIVRE, [6] entry(3), [7] entry(4)
        assertEquals(3, scrollTargetForNowPlaying(currentIndex = 2, queueSize = 5))
        assertEquals(1, listIndexOfEntry(queueIndex = 0, currentIndex = 2, autoplayFrom = null))
        assertEquals(2, listIndexOfEntry(queueIndex = 1, currentIndex = 2, autoplayFrom = null))
        assertEquals(4, listIndexOfEntry(queueIndex = 2, currentIndex = 2, autoplayFrom = null))
        assertEquals(6, listIndexOfEntry(queueIndex = 3, currentIndex = 2, autoplayFrom = null))
        assertEquals(7, listIndexOfEntry(queueIndex = 4, currentIndex = 2, autoplayFrom = null))
    }

    @Test fun accountsForAutoplayDividerInsideUpNext() {
        // current = 1, autoplayFrom = 3:
        // [0] DÉJÀ ÉCOUTÉS, [1] entry(0), [2] EN LECTURE, [3] card(1), [4] À SUIVRE, [5] entry(2), [6] autoplay-heading, [7] entry(3), [8] entry(4)
        assertEquals(5, listIndexOfEntry(queueIndex = 2, currentIndex = 1, autoplayFrom = 3))
        assertEquals(7, listIndexOfEntry(queueIndex = 3, currentIndex = 1, autoplayFrom = 3))
        assertEquals(8, listIndexOfEntry(queueIndex = 4, currentIndex = 1, autoplayFrom = 3))
    }
}
