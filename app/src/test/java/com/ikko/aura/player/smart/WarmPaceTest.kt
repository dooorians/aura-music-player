package com.ikko.aura.player.smart

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarmPaceTest {
    @Test fun readingAheadWaitsWhileTheScreenIsTouched() {
        assertTrue(WarmPace.busy(now = 10_000, lastTouchAt = 9_000))
        assertFalse(WarmPace.busy(now = 10_000, lastTouchAt = 10_000 - WarmPace.QUIET_MS))
        assertFalse(WarmPace.busy(now = 10_000, lastTouchAt = 0))
    }
}
