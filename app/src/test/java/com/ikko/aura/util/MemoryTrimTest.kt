package com.ikko.aura.util

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryTrimTest {
    @Test
    fun `each level reaches the right callbacks and no other`() {
        var hidden = 0
        var pressure = 0
        MemoryTrim.register(onHidden = { hidden++ }, onPressure = { pressure++ })
        MemoryTrim.dispatch(20)
        assertEquals(1 to 0, hidden to pressure)
        MemoryTrim.dispatch(10)
        MemoryTrim.dispatch(15)
        MemoryTrim.dispatch(40)
        MemoryTrim.dispatch(80)
        assertEquals(1 to 4, hidden to pressure)
        MemoryTrim.dispatch(5)
        assertEquals(1 to 4, hidden to pressure)
    }
}
