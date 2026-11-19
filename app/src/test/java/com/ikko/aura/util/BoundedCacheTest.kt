package com.ikko.aura.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedCacheTest {
    @Test fun `what is asked is what the function gives`() {
        val cache = BoundedCache<String, Int>(10)
        assertEquals(3, cache.getOrPut("abc") { it.length })
    }

    @Test fun `a key asked again is not worked out again`() {
        val cache = BoundedCache<String, Int>(10)
        var calls = 0
        repeat(5) { cache.getOrPut("abc") { calls++; it.length } }
        assertEquals(1, calls)
    }

    @Test fun `it never holds more than its bound`() {
        val cache = BoundedCache<Int, Int>(50)
        for (i in 0 until 1000) cache.getOrPut(i) { it * 2 }
        assertTrue(cache.size <= 50)
    }

    @Test fun `after it was emptied the same keys give the same values`() {
        val cache = BoundedCache<Int, Int>(5)
        for (i in 0 until 100) assertEquals(i * 2, cache.getOrPut(i) { it * 2 })
        for (i in 0 until 100) assertEquals(i * 2, cache.getOrPut(i) { it * 2 })
    }
}
