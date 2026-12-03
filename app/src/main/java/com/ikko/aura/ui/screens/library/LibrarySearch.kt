package com.ikko.aura.ui.screens.library

import java.text.Normalizer

private val COMBINING_MARKS = Regex("""\p{Mn}+""")

/** A text as the page search compares it: trimmed, in lower case, its accents gone ("Hélène" and "helene" are the same). */
internal fun searchKey(text: String): String =
    COMBINING_MARKS.replace(Normalizer.normalize(text.trim(), Normalizer.Form.NFD), "").lowercase()

/**
 * Whether an item of a library page answers [query]: exact substring match first (case & accents aside),
 * then typo-tolerant fuzzy match across [fields]. An empty query (or only spaces) keeps everything.
 */
internal fun matchesLibraryQuery(query: String, vararg fields: String): Boolean {
    val key = searchKey(query)
    if (key.isEmpty()) return true
    if (fields.any { searchKey(it).contains(key) }) return true
    return com.ikko.aura.catalog.LocalSearch.fuzzyMatches(query, *fields)
}
