package com.ikko.aura.ui.screens.queue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueSectionsTest {
    private val keys = (0L..9L).toList()

    @Test fun `no recommended song, no section`() {
        assertNull(autoplayRunStart(keys, emptySet(), 2))
    }

    @Test fun `the run begins at its first song`() {
        assertEquals(6, autoplayRunStart(keys, setOf(6L, 7L, 8L, 9L), 2))
    }

    @Test fun `while the listener is inside the run its start does not move`() {
        val auto = setOf(6L, 7L, 8L, 9L)
        assertEquals(6, autoplayRunStart(keys, auto, 6))
        assertEquals(6, autoplayRunStart(keys, auto, 8))
    }

    @Test fun `recommendations already behind a song that is not one are not shown`() {
        // 2 and 3 were recommended and have been played; the playing song (5) is the listener's own, and nothing recommended is to come.
        assertNull(autoplayRunStart(keys, setOf(2L, 3L), 5))
    }

    @Test fun `the nearest run to come is the one`() {
        assertEquals(7, autoplayRunStart(keys, setOf(2L, 3L, 7L, 8L), 5))
    }

    @Test fun `entries from the heading on sit one place lower in the list`() {
        assertEquals(5, listIndexOfEntry(5, null))
        assertEquals(5, listIndexOfEntry(5, 6))
        assertEquals(7, listIndexOfEntry(6, 6))
        assertEquals(9, listIndexOfEntry(8, 6))
    }

    @Test fun `the first recommended entry is scrolled to by its heading`() {
        assertEquals(6, scrollTargetOfEntry(6, 6))
        assertEquals(5, scrollTargetOfEntry(5, 6))
        assertEquals(8, scrollTargetOfEntry(7, 6))
        assertEquals(4, scrollTargetOfEntry(4, null))
    }
}
