package com.ikko.aura.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AlbumRecordKeyTest {
    private fun key(t: String) = AlbumIdentity.recordKey(t)

    @Test fun editionsShareTheRecord() {
        val standard = key("The Fame Monster")
        assertEquals(standard, key("The Fame Monster (Deluxe Edition)"))
        assertEquals(standard, key("The Fame Monster - Remastered 2011"))
        assertEquals(standard, key("The Fame Monster [Expanded Edition]"))
        assertEquals(standard, key("The Fame Monster Deluxe"))
        assertEquals(standard, key("The Fame Monster (Super Deluxe)"))
        assertEquals(standard, key("The Fame Monster (10th Anniversary Edition)"))
    }

    @Test fun anotherRecordStaysApart() {
        val standard = key("Divide")
        assertNotEquals(standard, key("Divide (Live)"))
        assertNotEquals(standard, key("Divide (Remixes)"))
        assertNotEquals(standard, key("Divide (Acoustic)"))
        assertNotEquals(key("Greatest Hits"), key("Greatest Hits Vol. 2"))
        assertNotEquals(key("Greatest Hits"), key("Greatest Hits (Part 2)"))
    }
}
