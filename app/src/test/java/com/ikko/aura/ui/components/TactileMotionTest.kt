package com.ikko.aura.ui.components

import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.screens.library.LibraryFolderLayerKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TactileMotionTest {

    @Test
    fun `PressScaleElement equality and hashCode match for identical params and differ on enabled or scale`() {
        val a = PressScaleElement(
            pressedScale = 0.96f,
            enabled = true,
            highlightAlpha = 0f,
            highlightRadius = 18.dp,
            highlightOutset = 0.dp,
            highlightInsetY = 0.dp,
        )
        val b = PressScaleElement(
            pressedScale = 0.96f,
            enabled = true,
            highlightAlpha = 0f,
            highlightRadius = 18.dp,
            highlightOutset = 0.dp,
            highlightInsetY = 0.dp,
        )
        val diffEnabled = PressScaleElement(
            pressedScale = 0.96f,
            enabled = false,
            highlightAlpha = 0f,
            highlightRadius = 18.dp,
            highlightOutset = 0.dp,
            highlightInsetY = 0.dp,
        )
        val diffScale = PressScaleElement(
            pressedScale = 0.94f,
            enabled = true,
            highlightAlpha = 0f,
            highlightRadius = 18.dp,
            highlightOutset = 0.dp,
            highlightInsetY = 0.dp,
        )
        val diffHighlight = PressScaleElement(
            pressedScale = 0.96f,
            enabled = true,
            highlightAlpha = 0.12f,
            highlightRadius = 18.dp,
            highlightOutset = 0.dp,
            highlightInsetY = 0.dp,
        )

        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, diffEnabled)
        assertNotEquals(a, diffScale)
        assertNotEquals(a, diffHighlight)
    }

    @Test
    fun `PressScaleNode stays lazily unallocated while idle and computes target down scale`() {
        val element = PressScaleElement(
            pressedScale = 0.95f,
            enabled = true,
            highlightAlpha = 0.1f,
            highlightRadius = 18.dp,
            highlightOutset = 0.dp,
            highlightInsetY = 0.dp,
        )
        val node = element.create()

        assertEquals(1f, node.currentScale, 0.0001f)
        assertFalse(node.hasAllocatedScaleAnimatable)
        assertFalse(node.hasAllocatedGlowAnimatable)
        assertEquals(0.95f, pressScaleTargetDown(0.95f, reduceMotion = false), 0.0001f)
        assertEquals(0.985f, pressScaleTargetDown(0.95f, reduceMotion = true), 0.0001f)
    }

    @Test
    fun `PressScale allows normal thumb roll within touchSlop and finishes dip on 45-100ms clean taps`() {
        val slop = 20f
        // Thumb roll of 12px is inside touchSlop (clickable fires) so depth pulse must NOT be cancelled.
        assertFalse(isPressTapCanceledByDrag(12f, slop))
        assertFalse(isPressTapCanceledByDrag(20f, slop))
        // Actual scroll/drag past touchSlop cancels depth pulse.
        assertEquals(true, isPressTapCanceledByDrag(20.5f, slop))
        // Stationary hold drift threshold suppresses premature dip as a scroll begins (>35% touchSlop).
        assertFalse(isHoldDrifted(5f, slop))
        assertEquals(true, isHoldDrifted(8f, slop))

        // Clean lift at 55ms when scale has barely moved (0.994 vs 0.965) must finish the dip bounce.
        assertEquals(true, shouldFinishTapBounceOnRelease(liftedCleanly = true, currentScale = 0.994f, targetDown = 0.965f))
        // Once already deeply dipped (0.968), normal release springs back directly without re-dipping.
        assertFalse(shouldFinishTapBounceOnRelease(liftedCleanly = true, currentScale = 0.968f, targetDown = 0.965f))
        // Drag/scroll cancellation never triggers a bounce.
        assertFalse(shouldFinishTapBounceOnRelease(liftedCleanly = false, currentScale = 0.994f, targetDown = 0.965f))
    }

    @Test
    fun `LibraryFolderLayerKey stays equal when unchanged and detects size, cover identity, dirty version or out progress changes`() {
        val coverA = Any()
        val coverB = Any()
        val coverC = Any()
        val sig1 = LibraryFolderLayerKey.coverSignatureOf(coverA, coverB)
        val sig1Same = LibraryFolderLayerKey.coverSignatureOf(coverA, coverB)
        val sig2 = LibraryFolderLayerKey.coverSignatureOf(coverA, coverC)

        val base = LibraryFolderLayerKey(
            width = 480,
            height = 256,
            outProgress = 0f,
            coverSignature = sig1,
            dirtyVersion = 1,
        )
        val identical = LibraryFolderLayerKey(
            width = 480,
            height = 256,
            outProgress = 0f,
            coverSignature = sig1Same,
            dirtyVersion = 1,
        )

        assertEquals(base, identical)
        assertEquals(base.hashCode(), identical.hashCode())
        assertNotEquals(base, base.copy(width = 500))
        assertNotEquals(base, base.copy(height = 300))
        assertNotEquals(base, base.copy(outProgress = 0.25f))
        assertNotEquals(base, base.copy(coverSignature = sig2))
        assertNotEquals(base, base.copy(dirtyVersion = 2))
    }

    @Test
    fun `BlurEffectCache quantizes radius cleanly and reuses cached BlurEffect instances`() {
        val cache = BlurEffectCache(stepPx = 0.5f, minRadiusPx = 1f)

        assertEquals(0f, cache.quantize(0f), 0.0001f)
        assertEquals(0f, cache.quantize(0.99f), 0.0001f)
        assertNull(cache.get(0.99f))
        assertNull(cache.get(Float.NaN))

        assertEquals(12.5f, cache.quantize(12.4f), 0.0001f)
        assertEquals(12.5f, cache.quantize(12.6f), 0.0001f)
        assertEquals(13.0f, cache.quantize(12.8f), 0.0001f)

        val first = cache.get(12.4f)
        val second = cache.get(12.6f)
        val different = cache.get(13.0f)

        assertNotNull(first)
        assertSame(first, second)
        assertNotNull(different)
        assertNotSame(first, different)
    }
}
