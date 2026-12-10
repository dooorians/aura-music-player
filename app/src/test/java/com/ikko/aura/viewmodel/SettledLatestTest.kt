package com.ikko.aura.viewmodel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettledLatestTest {
    @Test fun firstIsAtOnceAndABurstCostsOneComputeAtItsEnd() = runTest {
        val computed = mutableListOf<Pair<Int, Long>>()
        val out = flow {
            emit(1)
            delay(500)
            // Un enchaînement de « suivant » : une valeur toutes les 150 ms.
            for (v in 2..6) { emit(v); delay(150) }
        }.settledLatest(2_000L) { v -> computed += v to currentTime; v }.toList()
        assertEquals(listOf(1, 6), out)
        // La première tout de suite ; la dernière 2 s après la fin de la rafale, et rien entre les deux.
        assertEquals(listOf(1 to 0L, 6 to 500L + 4 * 150L + 2_000L), computed)
    }
}
