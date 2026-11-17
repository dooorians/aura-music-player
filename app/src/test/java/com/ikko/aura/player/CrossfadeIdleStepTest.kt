package com.ikko.aura.player

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeIdleStepTest {
    @Test
    fun `far from the end the idle loop sleeps longer, close to it it keeps its pace`() {
        assertEquals(2_000L, CrossfadeController.idleStepMs(remainingMs = 180_000L, leadMs = 12_000L))
        assertEquals(1_500L, CrossfadeController.idleStepMs(remainingMs = 15_000L, leadMs = 12_000L))
        assertEquals(250L, CrossfadeController.idleStepMs(remainingMs = 12_100L, leadMs = 12_000L))
        assertEquals(250L, CrossfadeController.idleStepMs(remainingMs = 3_000L, leadMs = 12_000L))
        assertEquals(250L, CrossfadeController.idleStepMs(remainingMs = null, leadMs = 12_000L))
    }
}
