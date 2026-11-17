package com.ikko.aura.player.beat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatGridsTest {
    @Test
    fun `the detector is wanted only while someone holds it`() {
        while (BeatGrids.wanted) BeatGrids.release()
        assertFalse(BeatGrids.wanted)
        BeatGrids.retain()
        BeatGrids.retain()
        BeatGrids.release()
        assertTrue(BeatGrids.wanted)
        BeatGrids.release()
        assertFalse(BeatGrids.wanted)
        BeatGrids.release()
        assertFalse(BeatGrids.wanted)
    }
}
