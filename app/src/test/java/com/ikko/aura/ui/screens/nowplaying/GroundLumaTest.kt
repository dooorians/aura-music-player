package com.ikko.aura.ui.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroundLumaTest {
    @Test fun eachCellIsTheMeanOfItsPixels() {
        val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt()
        // 4×2 picture: left half white, right half black; cells of 2.
        val px = intArrayOf(white, white, black, black, white, white, black, black)
        val grid = groundLumaGrid(px, 4, 2, 2)
        assertEquals(2, grid.size)
        assertEquals(1f, grid[0], 1e-4f)
        assertEquals(0f, grid[1], 1e-4f)
    }

    @Test fun aPaleGroundIsPastTheThreshold() {
        val grey177 = 0xFFB1B1B1.toInt()
        assertTrue(groundLumaGrid(intArrayOf(grey177), 1, 1, 1)[0] > CHROME_LIGHT_FROM)
    }
}
