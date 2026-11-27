package com.ikko.aura.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import com.ikko.aura.ui.components.backdrop.Backdrop
import com.ikko.aura.ui.components.backdrop.backdrops.Combined2Backdrops
import com.ikko.aura.ui.components.backdrop.backdrops.Combined3Backdrops
import com.ikko.aura.ui.components.backdrop.backdrops.CombinedBackdrops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackdropStabilityTest {

    private class FakeBackdrop(private val tag: String) : Backdrop {
        override val isCoordinatesDependent: Boolean = false
        override fun DrawScope.drawBackdrop(
            density: Density,
            coordinates: LayoutCoordinates?,
            layerBlock: (GraphicsLayerScope.() -> Unit)?,
        ) = Unit

        override fun toString(): String = "FakeBackdrop($tag)"
    }

    @Test
    fun `CombinedBackdrops structural equals and hashCode match for same references`() {
        val b1 = FakeBackdrop("one")
        val b2 = FakeBackdrop("two")
        val b3 = FakeBackdrop("three")

        val first = CombinedBackdrops(b1, b2)
        val second = CombinedBackdrops(b1, b2)
        val reversed = CombinedBackdrops(b2, b1)
        val different = CombinedBackdrops(b1, b3)
        val longer = CombinedBackdrops(b1, b2, b3)

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertNotEquals(first, reversed)
        assertNotEquals(first, different)
        assertNotEquals(first, longer)
    }

    @Test
    fun `Combined2Backdrops structural equals and hashCode match for same references`() {
        val b1 = FakeBackdrop("one")
        val b2 = FakeBackdrop("two")
        val b3 = FakeBackdrop("three")

        val first = Combined2Backdrops(b1, b2)
        val second = Combined2Backdrops(b1, b2)
        val reversed = Combined2Backdrops(b2, b1)
        val different = Combined2Backdrops(b1, b3)

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertNotEquals(first, reversed)
        assertNotEquals(first, different)
    }

    @Test
    fun `Combined3Backdrops structural equals and hashCode match for same references`() {
        val b1 = FakeBackdrop("one")
        val b2 = FakeBackdrop("two")
        val b3 = FakeBackdrop("three")
        val b4 = FakeBackdrop("four")

        val first = Combined3Backdrops(b1, b2, b3)
        val second = Combined3Backdrops(b1, b2, b3)
        val reordered = Combined3Backdrops(b1, b3, b2)
        val different = Combined3Backdrops(b1, b2, b4)

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertNotEquals(first, reordered)
        assertNotEquals(first, different)
    }

    @Test
    fun `PressTracker computes window press offset without snapshot state and clears to null`() {
        val tracker = PressTracker()
        assertNull(tracker.press)

        tracker.updateRoot(Offset(12f, 48f))
        tracker.updatePress(Offset(100f, 250f))
        assertEquals(Offset(112f, 298f), tracker.press)

        tracker.updatePress(Offset(20f, 30f))
        assertEquals(Offset(32f, 78f), tracker.press)

        tracker.updateRoot(Offset(5f, 10f))
        tracker.updatePress(Offset(15f, 25f))
        assertEquals(Offset(20f, 35f), tracker.press)

        tracker.clear()
        assertNull(tracker.press)
    }
}
