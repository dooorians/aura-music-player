package com.ikko.aura.ui.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroundPaceTest {
    private val never = Long.MIN_VALUE / 2

    @Test fun thePicturesAheadWaitForTheOpeningToBeOver() {
        // L'ouverture dure ~620 ms : rien d'avance pendant elle.
        assertTrue(GROUND_OPEN_SETTLE_MS >= 620L)
        assertEquals(GROUND_OPEN_SETTLE_MS - 60L, GroundPace.waitLeft(now = 10_060L, openedAt = 10_000L, closedAt = never))
        assertEquals(0L, GroundPace.waitLeft(now = 10_000L + GROUND_OPEN_SETTLE_MS, openedAt = 10_000L, closedAt = never))
    }

    @Test fun andForTheCloseToBeOver() {
        // La fermeture dure ~400 ms : rien d'avance pendant elle non plus.
        assertTrue(GROUND_CLOSE_SETTLE_MS >= 400L)
        assertEquals(GROUND_CLOSE_SETTLE_MS - 100L, GroundPace.waitLeft(now = 20_100L, openedAt = 10_000L, closedAt = 20_000L))
        assertEquals(0L, GroundPace.waitLeft(now = 20_000L + GROUND_CLOSE_SETTLE_MS, openedAt = 10_000L, closedAt = 20_000L))
    }

    @Test fun aPictureAheadBegunBeforeTheCloseIsGivenUp() {
        assertTrue(GroundPace.closedSince(time = 19_950L, closedAt = 20_000L))
        // Commencée après le début de la fermeture (elle a attendu), elle va au bout.
        assertFalse(GroundPace.closedSince(time = 20_600L, closedAt = 20_000L))
    }

    @Test fun neverOpenedNeverWaits() {
        assertEquals(0L, GroundPace.waitLeft(now = 5_000L, openedAt = never, closedAt = never))
    }
}
