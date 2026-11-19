package com.ikko.aura.ui.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Test

class GroundQuickTest {
    @Test fun `the quick picture is a quarter of the screen along each side`() {
        assertEquals(270, GroundQuick.sizeOf(1080))
        assertEquals(310, GroundQuick.sizeOf(1240))
    }

    @Test fun `it is never empty`() {
        assertEquals(1, GroundQuick.sizeOf(0))
        assertEquals(1, GroundQuick.sizeOf(3))
    }
}
