package com.ikko.aura.ui.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineQueueRulesTest {
    @Test fun `a pull up moves the queue in by its share of the travel`() {
        assertEquals(0.25f, queueProgressAfterDrag(0f, pulledPx = 100f, travelPx = 400f), 1e-6f)
    }

    @Test fun `a pull down from an open queue brings it back`() {
        assertEquals(0.5f, queueProgressAfterDrag(1f, pulledPx = -200f, travelPx = 400f), 1e-6f)
    }

    @Test fun `the queue never goes past its two ends`() {
        assertEquals(1f, queueProgressAfterDrag(0.9f, pulledPx = 500f, travelPx = 400f), 0f)
        assertEquals(0f, queueProgressAfterDrag(0.1f, pulledPx = -500f, travelPx = 400f), 0f)
    }

    @Test fun `a player not measured yet does not open on the first pixel`() {
        assertEquals(0f, queueProgressAfterDrag(0f, pulledPx = 3f, travelPx = 0f), 0f)
        assertEquals(1f, queueProgressAfterDrag(1f, pulledPx = -3f, travelPx = 0f), 0f)
    }

    @Test fun `a short slow pull is carried on once it is past the carry mark`() {
        assertTrue(queueSettlesOpen(QUEUE_CARRY, upwardPxPerS = 0f, wasOpen = false))
        assertFalse(queueSettlesOpen(QUEUE_CARRY - 0.01f, upwardPxPerS = 0f, wasOpen = false))
    }

    @Test fun `an open queue needs a real pull down to close`() {
        assertTrue(queueSettlesOpen(0.8f, upwardPxPerS = 0f, wasOpen = true))
        assertFalse(queueSettlesOpen(0.6f, upwardPxPerS = 0f, wasOpen = true))
    }

    @Test fun `a flick decides alone, whatever the distance`() {
        assertTrue(queueSettlesOpen(0.02f, upwardPxPerS = QUEUE_FLICK_PX_S, wasOpen = false))
        assertFalse(queueSettlesOpen(0.98f, upwardPxPerS = -QUEUE_FLICK_PX_S, wasOpen = true))
    }

    @Test fun `a flick just under the threshold goes by the distance`() {
        assertFalse(queueSettlesOpen(0.1f, upwardPxPerS = QUEUE_FLICK_PX_S - 1f, wasOpen = false))
        assertTrue(queueSettlesOpen(0.9f, upwardPxPerS = -QUEUE_FLICK_PX_S + 1f, wasOpen = true))
    }
}
