package com.ikko.aura.data.home

import org.junit.Assert.assertEquals
import org.junit.Test

class RankedOnceTest {
    private data class Item(val name: String, val rank: Int, val tie: Long)

    private val items = listOf(
        Item("a", 1, 9), Item("b", 3, 5), Item("c", 3, 2), Item("d", 0, 1), Item("e", 1, 4), Item("f", 3, 7),
    )

    @Test fun `the highest rank comes first, equals by their draw`() {
        val sorted = HomeRotation.rankedOnce(items, { it.rank }, { it.tie })
        assertEquals(listOf("c", "b", "f", "e", "a", "d"), sorted.map { it.name })
    }

    @Test fun `it orders as the sort that ranks at each comparison did`() {
        val before = items.sortedWith(compareByDescending<Item> { it.rank }.thenBy { it.tie })
        assertEquals(before, HomeRotation.rankedOnce(items, { it.rank }, { it.tie }))
    }

    @Test fun `each album is ranked once, not at each comparison of the sort`() {
        var ranked = 0
        var drawn = 0
        val many = List(200) { Item("i$it", it % 7, (it * 31L) % 97) }
        HomeRotation.rankedOnce(many, { ranked++; it.rank }, { drawn++; it.tie })
        assertEquals(200, ranked)
        assertEquals(200, drawn)
    }

    @Test fun `an empty list is an empty list`() = assertEquals(emptyList<Item>(), HomeRotation.rankedOnce(emptyList<Item>(), { 0 }, { 0L }))
}
