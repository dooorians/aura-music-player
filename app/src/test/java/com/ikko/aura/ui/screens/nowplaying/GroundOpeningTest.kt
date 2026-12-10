package com.ikko.aura.ui.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroundOpeningTest {
    @Test fun thePicturesAheadWaitForTheOpeningToBeOver() {
        // L'ouverture dure ~620 ms : rien d'avance pendant elle.
        assertTrue(GROUND_OPEN_SETTLE_MS >= 620L)
        assertEquals(GROUND_OPEN_SETTLE_MS - 60L, GroundOpening.waitLeft(now = 10_060L, openedAt = 10_000L))
        assertEquals(0L, GroundOpening.waitLeft(now = 10_000L + GROUND_OPEN_SETTLE_MS, openedAt = 10_000L))
    }

    @Test fun neverOpenedNeverWaits() {
        assertEquals(0L, GroundOpening.waitLeft(now = 5_000L, openedAt = Long.MIN_VALUE / 2))
    }
}
