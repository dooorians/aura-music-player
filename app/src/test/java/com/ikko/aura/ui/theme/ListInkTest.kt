package com.ikko.aura.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListInkTest {
    /** A colour is kept in 8 bits per channel: two values within one step of 1/255 (a little more, with the rounding) are the same colour. */
    private val EIGHT_BIT = 0.005f

    private val dark = Color(0.10f, 0.20f, 0.30f)

    @Test fun `a small print is the ground plus 27 percent of white, on each channel`() {
        val c = ListInk.over(dark).meta
        assertEquals(0.37f, c.red, EIGHT_BIT); assertEquals(0.47f, c.green, EIGHT_BIT); assertEquals(0.57f, c.blue, EIGHT_BIT)
    }

    @Test fun `a sub-line is the ground plus 47 percent of white, on each channel`() {
        val c = ListInk.over(dark).secondary
        assertEquals(0.57f, c.red, EIGHT_BIT); assertEquals(0.67f, c.green, EIGHT_BIT); assertEquals(0.77f, c.blue, EIGHT_BIT)
    }

    @Test fun `the same amount is added to every channel, so the type keeps the hue of its ground`() {
        val ink = ListInk.over(dark).secondary
        val steps = listOf(ink.red - dark.red, ink.green - dark.green, ink.blue - dark.blue)
        assertTrue(steps.all { kotlin.math.abs(it - steps[0]) < EIGHT_BIT })
    }

    @Test fun `a title on a dark ground is white`() {
        val t = ListInk.over(dark).title
        assertEquals(Color(1f, 1f, 1f), t)
    }

    @Test fun `no channel goes past white`() {
        val light = Color(0.9f, 0.8f, 0.7f)
        val ink = ListInk.over(light)
        listOf(ink.title, ink.secondary, ink.meta).forEach {
            assertTrue(it.red <= 1f && it.green <= 1f && it.blue <= 1f)
        }
        assertEquals(1f, ink.secondary.red, EIGHT_BIT)
    }

    @Test fun `the strengths go from the title down to the small print`() {
        val ink = ListInk.over(dark)
        assertTrue(ink.title.green > ink.secondary.green)
        assertTrue(ink.secondary.green > ink.meta.green)
    }

    @Test fun `the ground behind a page is the mean of the ground and the colours of the mesh`() {
        val g = ListInk.groundOf(Color(0.0f, 0.0f, 0.0f), listOf(Color(0.6f, 0.0f, 0.0f), Color(0.0f, 0.3f, 0.0f)))
        assertEquals(0.2f, g.red, EIGHT_BIT); assertEquals(0.1f, g.green, EIGHT_BIT); assertEquals(0f, g.blue, EIGHT_BIT)
    }

    @Test fun `with no mesh the ground is the ground`() {
        assertEquals(dark, ListInk.groundOf(dark, emptyList()))
    }
}
