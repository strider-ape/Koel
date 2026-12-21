package com.koel.app.data

import android.content.Context
import java.io.File

/** How long Koel keeps a call before deleting it by itself. */
enum class KeepFor(val days: Int, val label: String, val age: String) {
    FOREVER(0, "Never", ""),
    MONTH(30, "After 30 days", "30 days"),
    THREE_MONTHS(90, "After 3 months", "3 months"),
    YEAR(365, "After a year", "a year"),
    ;

    companion object {
        /** The choice saved as [days]; anything unknown keeps every call. */
        fun of(days: Int): KeepFor = entries.firstOrNull { it.days == days } ?: FOREVER
    }
}

/**
 * Deletes old calls when the user asked for it. Starred calls are always kept, and so are
 * the copies in Download/Koel: Koel only deletes from its own folder. A call whose copy
 * couldn't be saved yet is kept too, so it is never lost ([Exporter.waiting]).
 */
object Retention {

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Whether the call in [name], started at [startedAt], should go by [now]: too old and not starred. */
    fun isExpired(name: String, startedAt: Long, keep: KeepFor, now: Long, starred: Set<String>): Boolean =
        keep != KeepFor.FOREVER && startedAt < now - keep.days * DAY_MS && name !in starred

    /** The calls [keep] says should go by [now]. */
    fun expired(list: List<Recording>, keep: KeepFor, now: Long, starred: Set<String>): List<Recording> =
        list.filter { isExpired(it.file.name, it.startedAt, keep, now, starred) }

    /** Deletes the expired calls in [dir] for good. Returns the files it deleted. */
    fun deleteIn(dir: File, keep: KeepFor, now: Long, starred: Set<String>): List<File> =
        expired(Recordings.listIn(dir), keep, now, starred).map { it.file }.filter { it.delete() }

    /** Applies the saved setting to Koel's folder. Reads files, so call it off the main thread. */
    fun apply(context: Context, now: Long = System.currentTimeMillis()): List<File> {
        val prefs = Prefs(context)
        val keep = KeepFor.of(prefs.keepDays)
        if (keep == KeepFor.FOREVER) return emptyList()
        return deleteIn(Recordings.dir(context), keep, now, prefs.starred + Exporter.waiting(context))
    }
}
