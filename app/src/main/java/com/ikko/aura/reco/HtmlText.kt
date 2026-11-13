package com.ikko.aura.reco

/**
 * The HTML entities a source leaves in its text ("I&apos;VE MINE", "High &amp; Dry", sometimes escaped twice: "&amp;amp;"), turned back
 * into their characters. A name that keeps them matches nothing a catalogue gives: the discography check took real songs for strangers.
 */
object HtmlText {
    private val ENTITY = Regex("&(#[0-9]{1,6}|#[xX][0-9a-fA-F]{1,5}|[a-zA-Z]{2,6});")
    private val NAMED = mapOf("amp" to "&", "quot" to "\"", "apos" to "'", "lt" to "<", "gt" to ">", "nbsp" to " ")

    fun decode(text: String): String {
        if ('&' !in text) return text
        var s = text
        // Twice at most: "&amp;apos;" is "&apos;" escaped once more.
        repeat(2) {
            if ('&' !in s) return s
            s = ENTITY.replace(s) { m ->
                val body = m.groupValues[1]
                when {
                    body.startsWith("#x") || body.startsWith("#X") -> body.drop(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
                    body.startsWith("#") -> body.drop(1).toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
                    else -> NAMED[body.lowercase()]
                } ?: m.value
            }
        }
        return s
    }
}
