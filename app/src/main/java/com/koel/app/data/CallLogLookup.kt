package com.koel.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlin.math.abs

/** What we learned about a call from the system call log. */
data class CallInfo(
    val number: String?,
    val name: String?,
    val incoming: Boolean,
)

/**
 * One call-log row, as much of it as Koel needs. [written] is when the row was last written
 * (its LAST_MODIFIED), 0 when the phone doesn't say.
 */
data class LogRow(val date: Long, val type: Int, val number: String?, val cachedName: String?, val written: Long = 0)

/**
 * Finds the call-log row of a call Koel recorded, to name the recording.
 *
 * Two things to know about the call log: it dates a call from when it started ringing or was
 * dialled (not from when it was answered), and its row is written as the call ends, sometimes
 * a moment after Koel hears that it did. So the row is matched to when the call began, and
 * Koel waits for it a little. Calls can follow each other within a second (a cancelled dial,
 * then a redial), so a row only counts as found once it was written as this call ended.
 */
object CallLogLookup {

    /** A row dated this far from when the call began can still be that call. */
    const val WINDOW_MS = 10_000L

    /** A row this close, written as the call ended, is surely the call: no need to wait for a better one. */
    const val CLOSE_MS = 3_000L

    /** How long before Koel heard that the call ended its row can have been written. */
    const val WRITTEN_MS = 5_000L

    /** Rows that can't be a call Koel recorded: Koel only records calls that were answered here. */
    private val NOT_ANSWERED = setOf(
        CallLog.Calls.MISSED_TYPE,
        CallLog.Calls.VOICEMAIL_TYPE,
        CallLog.Calls.REJECTED_TYPE,
        CallLog.Calls.BLOCKED_TYPE,
        CallLog.Calls.ANSWERED_EXTERNALLY_TYPE,
    )

    /** How long a call can have been going on before Koel noticed it. */
    private const val LONGEST_CALL_MS = 12 * 60 * 60 * 1000L

    /**
     * The row for the call that began (rang, or was dialled) at [began] and ended at [ended]: the
     * closest one within [WINDOW_MS], preferring rows written as this call ended (an earlier call's
     * row was written before this one began), then plain incoming and outgoing rows over types
     * only some phones write. Missed, rejected and blocked rows never count, so a call that rang
     * in during the recorded one (call waiting) can't take its name.
     *
     * [sawBegin] false: Koel only noticed the call at [began], already going (it was started
     * during the call). Then it is the call that began before that and ended at [ended].
     */
    fun pick(rows: List<LogRow>, began: Long, ended: Long, sawBegin: Boolean = true): LogRow? =
        if (!sawBegin) {
            rows.filter { it.type !in NOT_ANSWERED && it.date <= began && writtenAsItEnded(it, ended) }
                .maxByOrNull { it.date }
        } else {
            rows.filter { it.type !in NOT_ANSWERED && abs(it.date - began) <= WINDOW_MS }
                .minWithOrNull(
                    compareBy<LogRow>(
                        { !writtenAsItEnded(it, ended) },
                        { it.type != CallLog.Calls.INCOMING_TYPE && it.type != CallLog.Calls.OUTGOING_TYPE },
                        { abs(it.date - began) },
                    ),
                )
        }

    /** Whether [row] is surely the call that began at [began] and ended at [ended]. */
    fun isSure(row: LogRow, began: Long, ended: Long, sawBegin: Boolean = true): Boolean =
        writtenAsItEnded(row, ended) && (!sawBegin || abs(row.date - began) <= CLOSE_MS)

    /**
     * The row for a call that was going on at [at]: it began before then (the recording can start
     * up to a moment before the call log's time) and wasn't over yet. For recordings left over
     * from a Koel that was stopped mid-call, which only know when they started.
     */
    fun spanning(rows: List<LogRow>, at: Long): LogRow? =
        rows.filter { it.type !in NOT_ANSWERED && it.date <= at + EARLY_MS && it.written >= at }
            .maxByOrNull { it.date }

    /** How long before the call log's time a recording can start (seen: half a second). */
    private const val EARLY_MS = 2_000L

    private fun writtenAsItEnded(row: LogRow, ended: Long) = row.written >= ended - WRITTEN_MS

    /**
     * Calls [read] until it gives something [done] accepts or [waitMs] has passed, pausing a
     * little longer each time. Returns the last thing it read, or null if it never read anything.
     */
    internal fun <T : Any> poll(
        waitMs: Long,
        read: () -> T?,
        done: (T) -> Boolean,
        sleep: (Long) -> Unit = Thread::sleep,
        clock: () -> Long = System::currentTimeMillis,
    ): T? {
        val deadline = clock() + waitMs
        var found: T? = null
        var pause = 250L
        while (true) {
            found = read() ?: found
            val f = found
            if (f != null && done(f)) return f
            val left = deadline - clock()
            if (left <= 0) return found
            sleep(minOf(pause, left))
            pause = (pause * 2).coerceAtMost(2_000L)
        }
    }

    /**
     * Who the call that began at [began] and ended at [ended] was with, and its direction. Waits
     * up to [waitMs] for the call log to have it, so call it off the main thread. Null if it isn't
     * found.
     */
    fun forCall(context: Context, began: Long, ended: Long, sawBegin: Boolean = true, waitMs: Long = 8_000L): CallInfo? {
        if (!has(context, Manifest.permission.READ_CALL_LOG)) return null
        val from = if (sawBegin) began - WINDOW_MS else began - LONGEST_CALL_MS
        val row = poll(
            waitMs,
            read = { rows(context, from, began + WINDOW_MS)?.let { pick(it, began, ended, sawBegin) } },
            done = { isSure(it, began, ended, sawBegin) },
        ) ?: return null
        return infoOf(context, row)
    }

    /** Who the call going on at [at] was with: for a recording that started then. Doesn't wait. */
    fun forLeftover(context: Context, at: Long): CallInfo? {
        if (!has(context, Manifest.permission.READ_CALL_LOG)) return null
        val row = rows(context, at - LONGEST_CALL_MS, at + EARLY_MS)?.let { spanning(it, at) } ?: return null
        return infoOf(context, row)
    }

    private fun infoOf(context: Context, row: LogRow) = CallInfo(
        number = row.number,
        name = row.cachedName ?: contactName(context, row.number),
        incoming = row.type != CallLog.Calls.OUTGOING_TYPE,
    )

    private fun has(context: Context, perm: String) =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    /** The rows dated from [from] to [to]; null if the call log can't be read. */
    private fun rows(context: Context, from: Long, to: Long): List<LogRow>? =
        // LAST_MODIFIED is there from Android 11; read without it if a phone's call log lacks it.
        runCatching { query(context, from, to, withWritten = true) }.getOrNull()
            ?: runCatching { query(context, from, to, withWritten = false) }.getOrNull()

    private fun query(context: Context, from: Long, to: Long, withWritten: Boolean): List<LogRow>? {
        val columns = listOfNotNull(
            CallLog.Calls.DATE, CallLog.Calls.TYPE, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME,
            CallLog.Calls.LAST_MODIFIED.takeIf { withWritten },
        )
        return context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            columns.toTypedArray(),
            "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} <= ?",
            arrayOf(from.toString(), to.toString()),
            "${CallLog.Calls.DATE} DESC",
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        LogRow(
                            date = c.getLong(0),
                            type = c.getInt(1),
                            number = c.getString(2)?.takeIf { it.isNotBlank() },
                            cachedName = c.getString(3)?.takeIf { it.isNotBlank() },
                            written = if (withWritten) c.getLong(4) else 0L,
                        ),
                    )
                }
            }
        }
    }

    private fun contactName(context: Context, number: String?): String? {
        if (number == null || !has(context, Manifest.permission.READ_CONTACTS)) return null
        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
        )
        return runCatching {
            context.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )?.use { if (it.moveToFirst()) it.getString(0)?.takeIf { n -> n.isNotBlank() } else null }
        }.getOrNull()
    }
}
