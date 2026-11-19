package com.ikko.aura.util

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoalescedTest {
    @Test fun `the first value goes at once and a burst after it is one value, the last`() = runTest {
        val seen = ArrayList<Pair<Int, Long>>()
        flow {
            emit(1)
            delay(100); emit(2)
            delay(100); emit(3)
            delay(100); emit(4)
            delay(5_000)
        }.coalesced(1_000).collect { seen += it to currentTime }
        assertEquals(listOf(1, 4), seen.map { it.first })
        assertEquals(0L, seen[0].second)
    }

    @Test fun `a value after a quiet gap goes at once too`() = runTest {
        val seen = flow {
            emit(1)
            delay(3_000)
            emit(2)
        }.coalesced(1_000).toList()
        assertEquals(listOf(1, 2), seen)
    }

    @Test fun `what is asked of a flow with a single value is that value`() = runTest {
        assertEquals(listOf(7), flow { emit(7) }.coalesced(1_000).toList())
    }

    @Test fun `the last value is never lost`() = runTest {
        val seen = flow { for (i in 1..50) { emit(i); delay(10) } }.coalesced(1_000).toList()
        assertEquals(50, seen.last())
        assertTrue(seen.size < 10)
    }
}
