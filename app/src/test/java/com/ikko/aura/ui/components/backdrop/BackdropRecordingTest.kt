package com.ikko.aura.ui.components.backdrop

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropRecordingTest {
    private val size = IntSize(1020, 160)

    private fun needs(
        hasRecorded: Boolean = true,
        version: Int = 7,
        lastVersion: Int = 7,
        recordSize: IntSize = size,
        lastSize: IntSize = size,
        dirty: Boolean = false,
        alwaysRecord: Boolean = false,
    ) = BackdropRecording.needsRecord(hasRecorded, version, lastVersion, recordSize, lastSize, dirty, alwaysRecord)

    @Test fun `a surface that has never recorded records`() = assertTrue(needs(hasRecorded = false))

    @Test fun `a backdrop that has not changed is not recorded again`() = assertFalse(needs())

    @Test fun `a backdrop that has changed is recorded again`() = assertTrue(needs(version = 8))

    @Test fun `a backdrop that cannot say whether it changed is recorded every time`() {
        assertTrue(needs(version = BackdropRecording.UNKNOWN, lastVersion = BackdropRecording.UNKNOWN))
    }

    @Test fun `a surface that changed size is recorded again`() = assertTrue(needs(recordSize = IntSize(1020, 200)))

    @Test fun `a surface that moved or changed its effects is recorded again`() = assertTrue(needs(dirty = true))

    @Test fun `what depends on more than the backdrop is recorded every time`() = assertTrue(needs(alwaysRecord = true))

    @Test fun `the versions of several backdrops make one that changes when any of them does`() {
        assertEquals(12, BackdropRecording.combine(5, 7))
        assertTrue(BackdropRecording.combine(5, 7) != BackdropRecording.combine(6, 7))
        assertTrue(BackdropRecording.combine(5, 7) != BackdropRecording.combine(5, 8))
    }

    @Test fun `several backdrops of which one cannot say are unknown`() {
        assertEquals(BackdropRecording.UNKNOWN, BackdropRecording.combine(5, BackdropRecording.UNKNOWN))
        assertEquals(BackdropRecording.UNKNOWN, BackdropRecording.combine(BackdropRecording.UNKNOWN, 5))
    }
}
