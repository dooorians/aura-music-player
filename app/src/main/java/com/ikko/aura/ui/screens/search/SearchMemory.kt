package com.ikko.aura.ui.screens.search

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import com.ikko.aura.viewmodel.SearchScope

/**
 * What the search keeps while the listener is on a page it opened (an artist, an album, the player): the words typed and the scope chosen,
 * and that the search is to be put back, as it was, when that page is left. The search is composed only while it is up, so what it held
 * went with it; going back from a result used to land on the page under the search, not on the search.
 */
@Stable
class SearchMemory {
    private var query: String = ""
    private var scope: SearchScope = SearchScope.ALL

    /** The id of the navigation entry the search was left from: the search comes back when that page is the one on show again. */
    var originEntryId: String? = null
        private set

    /** The search was left for a page and not put back yet. */
    val pending: Boolean get() = originEntryId != null

    fun leaveFor(entryId: String?, query: String, scope: SearchScope) {
        this.query = query
        this.scope = scope
        originEntryId = entryId
    }

    /** Hands over what the search held (once), or null when it opens afresh. */
    fun takeRestore(): Pair<String, SearchScope>? {
        if (originEntryId == null) return null
        val held = query to scope
        originEntryId = null
        return held
    }

    fun forget() { originEntryId = null }
}

val LocalSearchMemory = compositionLocalOf { SearchMemory() }
