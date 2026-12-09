package com.ikko.aura.ui.components

import android.view.HapticFeedbackConstants as C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HapticsTest {
    @Test fun onAndroid14AndUpEachActionHasItsOwnFeel() {
        assertEquals(C.TOGGLE_ON, WispHaptics.constantFor(Haptic.Play, 35))
        assertEquals(C.TOGGLE_OFF, WispHaptics.constantFor(Haptic.Pause, 35))
        assertEquals(C.DRAG_START, WispHaptics.constantFor(Haptic.SeekStart, 35))
        assertEquals(C.GESTURE_END, WispHaptics.constantFor(Haptic.SeekEnd, 35))
        assertEquals(C.CONFIRM, WispHaptics.constantFor(Haptic.Confirm, 35))
        // A song change, play, pause and a plain tap are never the same vibration.
        val feels = listOf(Haptic.Skip, Haptic.Play, Haptic.Pause, Haptic.Tap).map { WispHaptics.constantFor(it, 35) }
        assertEquals(feels.size, feels.toSet().size)
    }

    @Test fun olderAndroidFallsBackToWhatItHas() {
        // TOGGLE_ON / DRAG_START / SEGMENT_TICK exist from 34 only.
        for (h in Haptic.entries) {
            val c = WispHaptics.constantFor(h, 29)
            assertNotEquals("$h on 29", C.TOGGLE_ON, c)
            assertNotEquals("$h on 29", C.DRAG_START, c)
            assertNotEquals("$h on 29", C.CONFIRM, c)
        }
        assertEquals(C.CONFIRM, WispHaptics.constantFor(Haptic.Play, 31))
    }
}
