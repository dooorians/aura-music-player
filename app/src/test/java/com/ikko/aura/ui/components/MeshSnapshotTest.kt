package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshSnapshotTest {
    @Test fun `the first picture is taken at once`() = assertTrue(MeshSnapshot.due(nowMs = 5_000L, lastMs = 0L, coloursChanged = false))

    @Test fun `a picture is not taken again within a quarter of a second when nothing changed`() {
        assertFalse(MeshSnapshot.due(nowMs = 5_200L, lastMs = 5_000L, coloursChanged = false))
        assertTrue(MeshSnapshot.due(nowMs = 5_250L, lastMs = 5_000L, coloursChanged = false))
    }

    @Test fun `a change of colours is taken up within a few frames`() {
        assertFalse(MeshSnapshot.due(nowMs = 5_020L, lastMs = 5_000L, coloursChanged = true))
        assertTrue(MeshSnapshot.due(nowMs = 5_033L, lastMs = 5_000L, coloursChanged = true))
    }

    @Test fun `the picture is a quarter of the screen, as the background is drawn`() {
        assertEquals(270, MeshSnapshot.sizeOf(1080))
        assertEquals(310, MeshSnapshot.sizeOf(1240))
        assertEquals(1, MeshSnapshot.sizeOf(2))
    }
}
