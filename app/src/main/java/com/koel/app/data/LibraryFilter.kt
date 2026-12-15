package com.koel.app.data

import java.text.Normalizer
import java.util.Locale

/** The Library's filter chips. */
enum class CallFilter(val label: String) {
    ALL("All"),
    STARRED("Starred"),
    INCOMING("Incoming"),
    OUTGOING("Outgoing"),
    /** Callers not in the phone's contacts, or who hid their number. */
    UNKNOWN("Unknown"),
}

/** Search and filters for the Library. */
object LibraryFilter {

    fun apply(list: List<Recording>, query: String, filter: CallFilter): List<Recording> =
        list.filter { passes(it, filter) && matches(it, query) }

    fun passes(r: Recording, filter: CallFilter): Boolean = when (filter) {
        CallFilter.ALL -> true
        CallFilter.STARRED -> r.starred
        CallFilter.INCOMING -> r.incoming
        CallFilter.OUTGOING -> !r.incoming
        CallFilter.UNKNOWN -> r.name == null
    }

    /**
     * A name matches anywhere, ignoring case. A number matches by its digits, so
     * "98765 43210", "+91 98765" and Persian or Devanagari digits all find +919876543210.
     */
    fun matches(r: Recording, query: String): Boolean {
        val q = normalize(query.trim())
        if (q.isEmpty()) return true
        if (normalize(r.displayName).contains(q)) return true
        val digits = digitsOf(q)
        val numberLike = digits.isNotEmpty() && q.all { it.isDigit() || it in " +-()." }
        return numberLike && r.number != null && digitsOf(r.number).contains(digits)
    }

    private fun normalize(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC).lowercase(Locale.ROOT)

    /** Every digit, in any script, as 0-9. */
    private fun digitsOf(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            val d = Character.digit(cp, 10)
            if (d >= 0) append('0' + d)
        }
    }
}
