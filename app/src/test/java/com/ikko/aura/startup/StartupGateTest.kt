package com.ikko.aura.startup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupGateTest {
    @Test fun theLaunchScreenStaysUntilHomeAndTheAnalysesAreReady() {
        assertFalse(StartupGate.shouldRelease(homeLoaded = true, analysesReady = false, heldMs = 500))
        assertFalse(StartupGate.shouldRelease(homeLoaded = false, analysesReady = true, heldMs = 500))
        assertTrue(StartupGate.shouldRelease(homeLoaded = true, analysesReady = true, heldMs = 500))
    }

    @Test fun neverLongerThanTheCap() {
        assertTrue(StartupGate.shouldRelease(homeLoaded = false, analysesReady = false, heldMs = StartupGate.MAX_HOLD_MS))
        assertTrue(StartupGate.MAX_HOLD_MS <= 2_500L)
    }
}
