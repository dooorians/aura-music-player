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
        }.settledLatest(2_000L, sinceTouchMs = { Long.MAX_VALUE }) { v -> computed += v to currentTime; v }.toList()
        assertEquals(listOf(1, 6), out)
        // La première tout de suite ; la dernière 2 s après la fin de la rafale, et rien entre les deux.
        assertEquals(listOf(1 to 0L, 6 to 500L + 4 * 150L + 2_000L), computed)
    }

    @Test fun aComputeWaitsForTheFingerToLeaveTheScreen() = runTest {
        val computed = mutableListOf<Pair<Int, Long>>()
        // L'écran est touché jusqu'à 3 000 ms (temps virtuel du test), puis laissé tranquille.
        val releasedAt = 3_000L
        val out = flow {
            emit(1)
            delay(100)
            emit(2)
        }.settledLatest(2_000L, sinceTouchMs = { if (currentTime < releasedAt) 0L else currentTime - releasedAt }) { v ->
            computed += v to currentTime; v
        }.toList()
        assertEquals(listOf(1, 2), out)
        // La deuxième attend le silence (100 + 2 000 = 2 100 ms), puis la seconde sans toucher : la première vérification après 4 000 ms.
        assertEquals(1 to 0L, computed[0])
        val at = computed[1].second
        assertEquals(2, computed[1].first)
        assert(at >= releasedAt + 1_000L) { "calculé à $at, sous le doigt" }
        assert(at < releasedAt + 1_000L + 200L + 1L) { "calculé à $at, trop tard" }
    }
}
