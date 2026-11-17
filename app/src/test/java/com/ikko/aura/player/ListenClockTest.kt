package com.ikko.aura.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ListenClockTest {
    @Test
    fun `only the time spent playing counts`() {
        val clock = ListenClock()
        clock.playing(1_000)
        clock.paused(11_000)
        clock.playing(60_000)
        assertEquals(15_000L, clock.listenedMs(65_000))
    }

    @Test
    fun `a second play without a pause does not start over`() {
        val clock = ListenClock()
        clock.playing(1_000)
        clock.playing(4_000)
        assertEquals(9_000L, clock.listenedMs(10_000))
    }

    @Test
    fun `reset forgets everything`() {
        val clock = ListenClock()
        clock.playing(0)
        clock.reset()
        assertEquals(0L, clock.listenedMs(50_000))
    }
}
