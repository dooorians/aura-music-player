package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class HeroTextWidthTest {
    @Test fun `a width given outright is the one used`() =
        assertEquals(500, heroTextWidth(widthPx = 500, rectWidth = 304f, rectHeight = 92f, maxLines = 2, lineHeightPx = 46f))

    @Test fun `a title that has wrapped is laid out in the very width it wrapped in`() {
        // "Chansons tristes" is 304.x px on one line; the card gives it 304 and it takes two lines. One pixel more and the copy kept it on one.
        assertEquals(304, heroTextWidth(widthPx = 0, rectWidth = 304f, rectHeight = 92f, maxLines = 2, lineHeightPx = 46f))
    }

    @Test fun `a title on one line keeps its extra pixel`() {
        // An element that hugs its text measured a fractional width that rounds down: one pixel over keeps the copy on its line.
        assertEquals(305, heroTextWidth(widthPx = 0, rectWidth = 304f, rectHeight = 46f, maxLines = 2, lineHeightPx = 46f))
    }

    @Test fun `a single-line text keeps its extra pixel, whatever its height`() {
        assertEquals(305, heroTextWidth(widthPx = 0, rectWidth = 304f, rectHeight = 92f, maxLines = 1, lineHeightPx = 46f))
    }

    @Test fun `with no known line height the extra pixel is kept`() {
        assertEquals(305, heroTextWidth(widthPx = 0, rectWidth = 304f, rectHeight = 92f, maxLines = 2, lineHeightPx = 0f))
    }

    @Test fun `a fractional width is rounded up`() {
        assertEquals(305, heroTextWidth(widthPx = 0, rectWidth = 304.2f, rectHeight = 92f, maxLines = 2, lineHeightPx = 46f))
    }

    @Test fun `there is always at least a pixel`() {
        assertEquals(2, heroTextWidth(widthPx = 0, rectWidth = 0f, rectHeight = 0f, maxLines = 1, lineHeightPx = 46f))
    }
}
