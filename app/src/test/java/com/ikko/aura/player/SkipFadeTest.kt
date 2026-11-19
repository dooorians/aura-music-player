package com.ikko.aura.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipFadeTest {
    @Test fun `the descent before a change of song lasts 60 ms from full volume`() = assertEquals(60L, SkipFade.descentMs(1f))

    @Test fun `from a lower volume it is shorter in proportion`() = assertEquals(30L, SkipFade.descentMs(0.5f))

    @Test fun `from silence there is none`() = assertEquals(0L, SkipFade.descentMs(0f))

    @Test fun `a volume out of range is brought into it`() {
        assertEquals(60L, SkipFade.descentMs(1.7f))
        assertEquals(0L, SkipFade.descentMs(-0.3f))
    }

    @Test fun `it is short enough to be taken for no wait, and not a step`() {
        assertTrue(SkipFade.DOWN_MS in 30L..100L)
    }
}
