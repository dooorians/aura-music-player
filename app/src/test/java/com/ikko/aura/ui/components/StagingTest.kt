package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StagingTest {
    @Test fun `every row is there well before the first shows`() {
        var built = 0
        var frames = 0
        while (built != Int.MAX_VALUE) {
            val next = Staging.next(built)
            assertTrue(next > built)
            built = next
            frames++
        }
        assertEquals(Int.MAX_VALUE, built)
        // 170 ms into the trip, at 96 frames a second, with as many again for frames that are late.
        assertTrue(frames * 10.4 * 2 < 170)
    }
}
