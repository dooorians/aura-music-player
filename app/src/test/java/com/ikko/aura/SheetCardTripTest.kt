package com.ikko.aura

import org.junit.Assert.assertEquals
import org.junit.Test

/** Verifies SheetCard state transitions across claim, drag, and release. */
class SheetCardTripTest {
    @Test fun claimingTheCardEndsAStaleLanding() {
        val card = SheetCard()
        card.landing = 0.6f
        card.claim(Any(), edge = 0.86f)
        assertEquals(0f, card.landing, 0f)
    }

    @Test fun aFingerPullingTheCardShowsItWholeAndClearsLanding() {
        val card = SheetCard()
        card.claim(Any(), edge = 0.86f)
        card.fade = 0f
        card.landing = 0.4f
        card.dragTo(0.5f)
        assertEquals(1f, card.fade, 0f)
        assertEquals(0f, card.landing, 0f)
        assertEquals(0.5f, card.edge, 0f)
    }

    @Test fun releasingTheCardRestoresRestState() {
        val card = SheetCard()
        val token = Any()
        card.claim(token, edge = 0.2f)
        card.fade = 0.4f
        card.landing = 0.3f
        card.release(token)
        assertEquals(1f, card.fade, 0f)
        assertEquals(0f, card.landing, 0f)
        assertEquals(1f, card.edge, 0f)
    }
}
