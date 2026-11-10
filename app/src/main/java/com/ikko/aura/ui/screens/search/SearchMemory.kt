package com.ikko.aura.ui.screens.search

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Whether the search was shut for a page one of its results opened, and is to be put back when that page is left.
 *
 * Its panel is not rebuilt for that: it stays composed, parked out of sight, with its words, its results and its scroll, and is shown again as it was.
 * Rebuilt, it played its opening again (a blink) and composed every result anew.
 */
@Stable
class SearchMemory {
    /** The id of the navigation entry the search was left from: the search comes back when that page is the one on show again. */
    var originEntryId: String? by mutableStateOf(null)
        private set

    private var resumeNext = false

    /** The search is parked: shut for a page it opened, but still composed. */
    val parked: Boolean get() = originEntryId != null

    fun leaveFor(entryId: String?) { originEntryId = entryId }

    /** The panel is about to be shown again as it was: it is not to play its opening, nor to ask for the keyboard. */
    fun markResume() { resumeNext = true }

    /** True once after [markResume]. */
    fun consumeResume(): Boolean {
        val r = resumeNext
        resumeNext = false
        return r
    }

    /** The search is shown again, or is not wanted any more: nothing is parked. */
    fun release() { originEntryId = null }
}

val LocalSearchMemory = compositionLocalOf { SearchMemory() }
