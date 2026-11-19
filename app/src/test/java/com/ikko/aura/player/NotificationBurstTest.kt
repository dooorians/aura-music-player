package com.ikko.aura.player

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationBurstTest {
    @Test fun `the first update goes at once`() = assertEquals(0L, NotificationBurst.waitMs(nowMs = 5_000L, lastMs = 0L, gapMs = 600L))

    @Test fun `an update soon after another waits for the rest of the gap`() {
        assertEquals(500L, NotificationBurst.waitMs(nowMs = 5_100L, lastMs = 5_000L, gapMs = 600L))
        assertEquals(1L, NotificationBurst.waitMs(nowMs = 5_599L, lastMs = 5_000L, gapMs = 600L))
    }

    @Test fun `an update after the gap goes at once`() {
        assertEquals(0L, NotificationBurst.waitMs(nowMs = 5_600L, lastMs = 5_000L, gapMs = 600L))
        assertEquals(0L, NotificationBurst.waitMs(nowMs = 9_000L, lastMs = 5_000L, gapMs = 600L))
    }

    @Test fun `a clock that went back does not make it wait longer than the gap`() {
        assertEquals(600L, NotificationBurst.waitMs(nowMs = 4_000L, lastMs = 5_000L, gapMs = 600L))
    }
}
