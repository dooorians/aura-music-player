package com.ikko.aura.ui.screens.nowplaying

import com.ikko.aura.ui.components.backdrop.BackdropRecording
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The player's ground, as the glass buttons look through it, says when what it draws has changed: the glass records it again then, and only then.
 */
class GroundBackdropVersionTest {

    @Test
    fun `same picture and same blur give the same version`() {
        assertEquals(groundBackdropVersion(serial = 4, blurredReady = true, blur = 0.3f), groundBackdropVersion(serial = 4, blurredReady = true, blur = 0.3f))
    }

    @Test
    fun `another picture gives another version`() {
        assertNotEquals(groundBackdropVersion(serial = 4, blurredReady = false, blur = 0f), groundBackdropVersion(serial = 5, blurredReady = false, blur = 0f))
    }

    @Test
    fun `the blur moving gives another version once it is drawn differently`() {
        assertNotEquals(groundBackdropVersion(4, true, 0.50f), groundBackdropVersion(4, true, 0.51f))
        assertNotEquals(groundBackdropVersion(4, true, 0f), groundBackdropVersion(4, true, 0.01f))
    }

    @Test
    fun `blur steps finer than one alpha level draw the same and keep the version`() {
        assertEquals(groundBackdropVersion(4, true, 0.5f), groundBackdropVersion(4, true, 0.5001f))
    }

    @Test
    fun `the blurred twin arriving gives another version while the blur is up`() {
        assertNotEquals(groundBackdropVersion(4, false, 0.6f), groundBackdropVersion(4, true, 0.6f))
    }

    @Test
    fun `without its blurred twin the blur draws nothing and does not change the version`() {
        assertEquals(groundBackdropVersion(4, false, 0f), groundBackdropVersion(4, false, 0.7f))
        assertEquals(groundBackdropVersion(4, true, 0f), groundBackdropVersion(4, false, 0.7f))
    }

    @Test
    fun `blur past one draws as one`() {
        assertEquals(groundBackdropVersion(4, true, 1f), groundBackdropVersion(4, true, 1.4f))
    }

    @Test
    fun `the version is never the unknown one, even for no picture or a huge serial`() {
        assertNotEquals(BackdropRecording.UNKNOWN, groundBackdropVersion(0, false, 0f))
        assertNotEquals(BackdropRecording.UNKNOWN, groundBackdropVersion(Int.MAX_VALUE, true, 1f))
        assert(groundBackdropVersion(Int.MAX_VALUE, true, 1f) >= 0)
    }

    @Test
    fun `the ground cache holds eight songs on each side, this one and a spare, so a run of skips finds its pictures made`() {
        assertEquals(8, GROUND_AHEAD)
        assertEquals(19, GROUND_KEPT)
    }
}
