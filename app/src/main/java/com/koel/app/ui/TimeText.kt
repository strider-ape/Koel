package com.koel.app.ui

import com.koel.app.data.Importer
import com.koel.app.data.KeepFor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** How times and lengths read in Koel: "Today 18:04", "4:12", "3 h 12 m". */
object TimeText {

    /** A call's length: "0:12", "4:12", "1:02:03". */
    fun duration(ms: Long, locale: Locale = Locale.getDefault()): String {
        val total = (ms.coerceAtLeast(0) + 500) / 1000
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) String.format(locale, "%d:%02d:%02d", h, m, s)
        else String.format(locale, "%d:%02d", m, s)
    }

    /** A total of many calls: "45 s", "48 m", "3 h 12 m". */
    fun total(ms: Long, locale: Locale = Locale.getDefault()): String {
        val minutes = ms.coerceAtLeast(0) / 60_000
        return when {
            minutes == 0L -> String.format(locale, "%d s", ms.coerceAtLeast(0) / 1000)
            minutes < 60 -> String.format(locale, "%d m", minutes)
            else -> String.format(locale, "%d h %d m", minutes / 60, minutes % 60)
        }
    }

    /** "1 call", "27 calls". */
    fun calls(count: Int, locale: Locale = Locale.getDefault()): String =
        if (count == 1) "1 call" else String.format(locale, "%d calls", count)

    /** What bringing calls back from a folder did: "Added 5 calls", with what was left out. */
    fun imported(r: Importer.Result, keep: KeepFor, locale: Locale = Locale.getDefault()): String {
        if (r.added == 0 && r.skipped == 0 && r.failed == 0) return "No new calls in that folder"
        return buildList {
            add(if (r.added > 0) "Added ${calls(r.added, locale)}" else "No calls added")
            if (r.skipped > 0) add("${calls(r.skipped, locale)} older than ${keep.age} left out")
            if (r.failed > 0) add("${calls(r.failed, locale)} couldn't be copied")
        }.joinToString(". ")
    }

    /** "1 call", "27 calls · 3 h 12 m". */
    fun summary(count: Int, totalMs: Long, locale: Locale = Locale.getDefault()): String =
        if (count == 0) calls(0, locale) else "${calls(count, locale)} · ${total(totalMs, locale)}"

    /**
     * When a call happened, relative to [now]: "Today 18:04", "Yesterday 19:02",
     * "Sun 21:15" within the last week, then "12 Dec", and "12 Dec 2025" in other years.
     */
    fun whenLabel(
        at: Long,
        now: Long,
        use24h: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val then = Instant.ofEpochMilli(at).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val time = DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a", locale).format(then)
        val days = ChronoUnit.DAYS.between(then.toLocalDate(), today)
        return when {
            days == 0L -> "Today $time"
            days == 1L -> "Yesterday $time"
            days in 2..6 -> DateTimeFormatter.ofPattern("EEE", locale).format(then) + " $time"
            then.year == today.year -> DateTimeFormatter.ofPattern("d MMM", locale).format(then)
            else -> DateTimeFormatter.ofPattern("d MMM yyyy", locale).format(then)
        }
    }
}

/** Labels used around the Library and the player. */
object CallText {

    /** A day heading in the Library: "Today", "Yesterday", "Monday", "12 December", "12 December 2025". */
    fun day(
        at: Long,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val then = Instant.ofEpochMilli(at).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(then.toLocalDate(), today)
        return when {
            days == 0L -> "Today"
            days == 1L -> "Yesterday"
            days in 2..6 -> DateTimeFormatter.ofPattern("EEEE", locale).format(then)
            then.year == today.year -> DateTimeFormatter.ofPattern("d MMMM", locale).format(then)
            else -> DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(then)
        }
    }

    /** The calendar day of [at], for grouping calls under one heading. */
    fun dayOf(at: Long, zone: ZoneId = ZoneId.systemDefault()): java.time.LocalDate =
        Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    /** Time of day: "18:04" or "6:04 pm". */
    fun clock(
        at: Long,
        use24h: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String = DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a", locale)
        .format(Instant.ofEpochMilli(at).atZone(zone))

    /** "1×", "1.25×", "0.75×". */
    fun speed(speed: Float): String =
        java.math.BigDecimal(speed.toString()).stripTrailingZeros().toPlainString() + "×"

    /** The first letter of a name as it is written (a whole syllable or emoji), or null. */
    fun initial(name: String?, locale: Locale = Locale.getDefault()): String? {
        val s = name?.trim().orEmpty()
        if (s.isEmpty()) return null
        val it = java.text.BreakIterator.getCharacterInstance(locale)
        it.setText(s)
        return s.substring(0, it.next()).uppercase(locale)
    }
}

/**
 * Wraps a name or number in a first-strong isolate, so a right-to-left name (Persian,
 * Arabic, Urdu) keeps its own order and doesn't pull the text around it along.
 */
fun isolate(text: String): String = buildString {
    append(Char(0x2068)) // FIRST STRONG ISOLATE
    append(text)
    append(Char(0x2069)) // POP DIRECTIONAL ISOLATE
}
