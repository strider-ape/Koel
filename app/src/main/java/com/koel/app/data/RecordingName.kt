package com.koel.app.data

import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale

/**
 * How a recording's file name is built from a call, and read back for the list.
 *
 * New format (contact name known):  `<stamp>__<in|out>__<name>__<number|unknown>.m4a`
 * New format (no contact name):     `<stamp>__<in|out>__<number|unknown>.m4a`
 * Old format (v0.5 and earlier):    `<stamp>__<in|out>__<who>.m4a`, where every character
 * outside A-Z a-z 0-9 + . _ - had been turned into `_`.
 *
 * Names keep every script (Persian, Arabic, Gujarati, Hindi, CJK, emoji, ...). Only what a
 * file name cannot hold, or what could disguise it, is removed: path and Windows-reserved
 * characters, control and bidi-override characters. ZWNJ and ZWJ stay, because Persian
 * and the Indic scripts need them to spell words correctly.
 */
object RecordingName {

    const val SEP = "__"
    const val EXT = "m4a"
    const val UNKNOWN = "unknown"

    /** UTF-8 bytes allowed for the name part. ext4/f2fs/FUSE allow 255 bytes per file name. */
    const val MAX_NAME_BYTES = 150

    /** Characters kept for a phone number part. */
    const val MAX_NUMBER_CHARS = 32

    /** Longest possible file name this object builds, in UTF-8 bytes (must stay under 255). */
    const val MAX_FILE_NAME_BYTES =
        19 + SEP.length + 3 + SEP.length + MAX_NAME_BYTES + SEP.length + MAX_NUMBER_CHARS + 1 + 3

    private const val ZWNJ = 0x200C
    private const val ZWJ = 0x200D

    /** Not allowed in file names on Android, FAT/exFAT SD cards or Windows PCs. */
    private const val RESERVED = "/\\:*?\"<>|"

    private val phoneLike = Regex("""^\+?[0-9]{3,}$""")
    private val spaces = Regex(" {2,}")
    private val underscores = Regex("_{2,}")

    /** What a file name says about its call. Null [name] / [number] means not known. */
    data class Parts(
        val timestamp: String,
        val incoming: Boolean,
        val name: String?,
        val number: String?,
    )

    /** File name (with extension) for a call. [timestamp] is `yyyy-MM-dd_HH-mm-ss`. */
    fun build(timestamp: String, incoming: Boolean, name: String?, number: String?): String {
        val dir = if (incoming) "in" else "out"
        val cleanName = cleanName(name)
        val cleanNumber = cleanNumber(number)
        val tail = if (cleanName != null) {
            // Always four parts when a name is known, so the reader can tell this
            // from an old-format file whose name part had spaces turned into `_`.
            "$cleanName$SEP${cleanNumber ?: UNKNOWN}"
        } else {
            cleanNumber ?: UNKNOWN
        }
        return "$timestamp$SEP$dir$SEP$tail.$EXT"
    }

    /** Reads a file name without its extension. */
    fun parse(baseName: String): Parts {
        val parts = baseName.split(SEP)
        val timestamp = parts[0]
        val incoming = parts.getOrNull(1) == "in"
        val newFormat = parts.size == 4 && parts[2].isNotBlank() &&
            (parts[3] == UNKNOWN || parts[3].matches(phoneLike))
        return when {
            newFormat -> Parts(
                timestamp, incoming,
                name = parts[2],
                number = parts[3].takeIf { it.matches(phoneLike) },
            )
            parts.size >= 3 -> {
                // Old format. Its name part may itself contain "__" (e.g. "Mr._&_Mrs." was
                // saved as "Mr.___Mrs."), so take everything after the direction.
                val who = parts.drop(2).joinToString(SEP)
                when {
                    who.matches(phoneLike) -> Parts(timestamp, incoming, null, who)
                    who.isBlank() || who == UNKNOWN -> Parts(timestamp, incoming, null, null)
                    // Old files never contained spaces: `_` stood for a space or for a
                    // character the old code could not keep. A name that was entirely
                    // non-Latin is all `_` and cannot be recovered.
                    ' ' !in who -> Parts(
                        timestamp, incoming,
                        name = who.replace('_', ' ').trim().replace(spaces, " ").ifBlank { null },
                        number = null,
                    )
                    else -> Parts(timestamp, incoming, who, null)
                }
            }
            else -> Parts(timestamp, incoming, null, null)
        }
    }

    /**
     * A contact name made safe for a file name, or null if nothing usable is left.
     * Never longer than [MAX_NAME_BYTES] UTF-8 bytes, cut only between whole characters
     * (a letter is never separated from its vowel sign or accent, nor an emoji split).
     */
    fun cleanName(raw: String?): String? {
        if (raw == null) return null
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val out = StringBuilder(nfc.length)
        var i = 0
        while (i < nfc.length) {
            val cp = nfc.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp == ZWNJ || cp == ZWJ -> out.appendCodePoint(cp)
                Character.isWhitespace(cp) || Character.isSpaceChar(cp) -> out.append(' ')
                cp < 0x80 && RESERVED.indexOf(cp.toChar()) >= 0 -> out.append(' ')
                else -> when (Character.getType(cp).toByte()) {
                    // Control codes, bidi overrides / marks, BOM, soft hyphen, private use,
                    // lone surrogates, unassigned: invisible or unsafe in a file name.
                    Character.CONTROL, Character.FORMAT, Character.PRIVATE_USE,
                    Character.SURROGATE, Character.UNASSIGNED -> Unit
                    else -> out.appendCodePoint(cp)
                }
            }
        }
        val tidy = out.toString()
            .replace(spaces, " ")
            .replace(underscores, "_")
            .trimEdges()
        return truncateUtf8(tidy, MAX_NAME_BYTES).trimEdges().ifEmpty { null }
    }

    /** Digits (any script, stored as 0-9) with an optional leading `+`, or null. */
    fun cleanNumber(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        val out = StringBuilder()
        if (trimmed.startsWith("+")) out.append('+')
        var i = 0
        while (i < trimmed.length) {
            val cp = trimmed.codePointAt(i)
            i += Character.charCount(cp)
            val d = Character.digit(cp, 10)
            if (d >= 0) out.append('0' + d)
        }
        val s = out.toString().take(MAX_NUMBER_CHARS)
        return s.takeIf { it.matches(phoneLike) }
    }

    /** Longest prefix of [s] that fits in [maxBytes] UTF-8 bytes, cut between whole characters. */
    internal fun truncateUtf8(s: String, maxBytes: Int): String {
        if (utf8Length(s) <= maxBytes) return s
        val it = BreakIterator.getCharacterInstance(Locale.ROOT)
        it.setText(s)
        var end = 0
        var bytes = 0
        var start = it.first()
        var next = it.next()
        while (next != BreakIterator.DONE) {
            val cluster = utf8Length(s.substring(start, next))
            if (bytes + cluster > maxBytes) break
            bytes += cluster
            end = next
            start = next
            next = it.next()
        }
        return s.substring(0, end)
    }

    internal fun utf8Length(s: String): Int = s.toByteArray(Charsets.UTF_8).size

    /**
     * No leading dot (hidden file), no trailing dot or space (Windows drops them), no `_`
     * at either end (it would touch the `__` separator), no stray joiner at either end.
     */
    private fun String.trimEdges(): String =
        trim { it == ' ' || it == '.' || it == '_' || it.code == ZWNJ || it.code == ZWJ }
}
