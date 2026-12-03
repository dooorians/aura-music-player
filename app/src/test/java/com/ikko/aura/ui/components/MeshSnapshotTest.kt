package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshSnapshotTest {
    @Test fun `the first picture is taken at once`() = assertTrue(MeshSnapshot.due(nowMs = 5_000L, lastMs = 0L, coloursChanged = false))

    @Test fun `a picture is not taken again within a second when nothing changed`() {
        assertFalse(MeshSnapshot.due(nowMs = 5_900L, lastMs = 5_000L, coloursChanged = false))
        assertTrue(MeshSnapshot.due(nowMs = 6_000L, lastMs = 5_000L, coloursChanged = false))
    }

    @Test fun `a change of colours is taken up within a tenth of a second`() {
        assertFalse(MeshSnapshot.due(nowMs = 5_050L, lastMs = 5_000L, coloursChanged = true))
        assertTrue(MeshSnapshot.due(nowMs = 5_100L, lastMs = 5_000L, coloursChanged = true))
    }

    @Test fun `the picture matches MESH_DOWN scale, as the background is drawn`() {
        assertEquals(1080 / MESH_DOWN, MeshSnapshot.sizeOf(1080))
        assertEquals(1240 / MESH_DOWN, MeshSnapshot.sizeOf(1240))
        assertEquals(1, MeshSnapshot.sizeOf(2))
    }
}
