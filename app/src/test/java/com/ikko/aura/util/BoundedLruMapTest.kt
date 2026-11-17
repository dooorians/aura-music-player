package com.ikko.aura.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BoundedLruMapTest {
    @Test
    fun `the 65th entry evicts the least recently used one`() {
        val cache = BoundedLruMap<Int, String>(64)
        for (i in 1..64) {
            cache[i] = "v$i"
        }
        // Touch 1 so 2 becomes the eldest.
        assertEquals("v1", cache[1])
        cache[65] = "v65"
        assertEquals(64, cache.size)
        assertNotNull(cache[1])
        assertNull(cache[2])
        assertEquals("v65", cache[65])
    }
}
