package com.ikko.aura.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState

/**
 * How far a lazy list has scrolled from its top, in pixels, without jumps. The lists' own `firstVisibleItemScrollOffset` is only how far into the first
 * visible item they are: it starts again from nought at the next item, and reading `1000` for "past the first item" made whatever follows the scroll
 * (a page's title going up with it) jump away when the first item left, long before the scroll had carried it off.
 *
 * It remembers where the first lines begin (each line's start from the first's, learned from the lines that are visible together, the list's spacing
 * and the lines' differing heights included), and gives that start plus the offset into the first visible line. Past the lines it knows it says a
 * great distance: the page's first screenful is long gone.
 */
class ScrollFromTop {
    private val starts = FloatArray(LINES) { Float.NaN }.also { it[0] = 0f }

    fun of(state: LazyListState): Float {
        val infos = state.layoutInfo.visibleItemsInfo
        var previousIndex = -1
        var previousOffset = 0
        for (info in infos) {
            val index = info.index
            if (index in 1 until LINES && previousIndex == index - 1 && !starts[previousIndex].isNaN()) {
                starts[index] = starts[previousIndex] + (info.offset - previousOffset)
            }
            previousIndex = index
            previousOffset = info.offset
        }
        return reading(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
    }

    fun of(state: LazyGridState): Float {
        val infos = state.layoutInfo.visibleItemsInfo
        var previousRow = -1
        var previousOffset = 0
        for (info in infos) {
            val row = info.row
            if (row == previousRow) continue
            if (row in 1 until LINES && previousRow == row - 1 && !starts[previousRow].isNaN()) {
                starts[row] = starts[previousRow] + (info.offset.y - previousOffset)
            }
            previousRow = row
            previousOffset = info.offset.y
        }
        // The first visible line is the one the grid's own offset counts from: lines already past the content's start but still drawn in its padding
        // come before it in the list of visible items.
        val firstIndex = state.firstVisibleItemIndex
        var firstRow = infos.firstOrNull()?.row ?: 0
        for (info in infos) if (info.index == firstIndex) { firstRow = info.row; break }
        return reading(firstRow, state.firstVisibleItemScrollOffset)
    }

    private fun reading(line: Int, offset: Int): Float {
        val start = if (line in 0 until LINES) starts[line] else Float.NaN
        return if (start.isNaN()) FAR else start + offset
    }

    private companion object {
        const val LINES = 16
        const val FAR = 4000f
    }
}
