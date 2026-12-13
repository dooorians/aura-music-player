package com.ikko.aura.source.ytm

/** Song and album titles compared as a person reads them, so a song of a re-released album finds its namesake there. */
object AlbumTitles {
    private val BRACKETS = Regex("""[(\[][^)\]]*[)\]]""")
    private val NOT_ALNUM = Regex("""[^\p{L}\p{N}]+""")

    /** The [key] of what comes before the title's subtitle (after a colon, an opening bracket or a spaced dash). */
    fun head(title: String): String = key(title.substringBefore(':').substringBefore('(').substringBefore('[').substringBefore(" - "))

    /** [title] lower-cased, without what is in brackets ("(Victorious Theme)", "[Remastered]") nor punctuation or spaces. */
    fun key(title: String): String {
        val bare = BRACKETS.replace(title, "").lowercase().replace(NOT_ALNUM, "")
        return bare.ifEmpty { title.lowercase().replace(NOT_ALNUM, "") }
    }
}
