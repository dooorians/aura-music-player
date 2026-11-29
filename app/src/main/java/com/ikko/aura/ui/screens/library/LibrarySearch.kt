package com.ikko.aura.ui.screens.library

import java.text.Normalizer

private val COMBINING_MARKS = Regex("""\p{Mn}+""")

/** A text as the page search compares it: trimmed, in lower case, its accents gone ("Hélène" and "helene" are the same). */
internal fun searchKey(text: String): String =
    COMBINING_MARKS.replace(Normalizer.normalize(text.trim(), Normalizer.Form.NFD), "").lowercase()

/** Whether an item of a library page answers [query]: one of its [fields] holds it. An empty query (or only spaces) keeps everything. */
internal fun matchesLibraryQuery(query: String, vararg fields: String): Boolean {
    val key = searchKey(query)
    if (key.isEmpty()) return true
    return fields.any { searchKey(it).contains(key) }
}
