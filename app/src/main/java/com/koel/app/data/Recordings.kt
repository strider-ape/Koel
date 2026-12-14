package com.koel.app.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A finished recording on disk. [name] / [number] are null when not known. */
data class Recording(
    val file: File,
    val name: String?,
    val number: String?,
    val incoming: Boolean,
    val startedAt: Long,
    val durationMs: Long,
) {
    val sizeBytes: Long get() = file.length()

    /** What the list shows: the contact name, else the number, else "Unknown". */
    val displayName: String get() = name ?: number ?: "Unknown"
}

/**
 * Where recordings live and how they are named. Files are kept in the app's own
 * external files dir (no storage permission needed, removed on uninstall).
 * The file-name format itself is in [RecordingName].
 */
object Recordings {

    private val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)

    fun dir(context: Context): File =
        File(context.getExternalFilesDir(null), "recordings").apply { mkdirs() }

    /**
     * Builds a pending file for a call. [contactName] may be null (unknown number).
     * The final name is set by [finalize] once the call log says who it was.
     */
    fun newFile(context: Context, number: String?, contactName: String?, incoming: Boolean): File =
        newFileIn(dir(context), number, contactName, incoming)

    fun newFileIn(dir: File, number: String?, contactName: String?, incoming: Boolean): File {
        val time = synchronized(stamp) { stamp.format(Date()) }
        return File(dir, RecordingName.build(time, incoming, contactName, number))
    }

    /**
     * Renames a provisional recording to its final name once the call is known.
     * Keeps the original timestamp prefix; returns the new file (or the old one on failure).
     * Never overwrites another recording.
     */
    fun finalize(file: File, info: CallInfo?): File {
        if (info == null) return file
        val timePart = file.nameWithoutExtension.substringBefore(RecordingName.SEP)
            .ifBlank { synchronized(stamp) { stamp.format(Date(file.lastModified())) } }
        val target = File(file.parentFile, RecordingName.build(timePart, info.incoming, info.name, info.number))
        if (target == file) return file
        if (target.exists()) return file
        return if (file.renameTo(target)) target else file
    }

    fun list(context: Context): List<Recording> = listIn(dir(context))

    fun listIn(dir: File): List<Recording> =
        dir.listFiles { f -> f.extension == RecordingName.EXT }
            ?.sortedByDescending { it.lastModified() }
            ?.map { it.toRecording() }
            ?: emptyList()

    private fun File.toRecording(): Recording {
        val parts = RecordingName.parse(nameWithoutExtension)
        return Recording(
            file = this,
            name = parts.name,
            number = parts.number,
            incoming = parts.incoming,
            startedAt = lastModified(),
            durationMs = 0,
        )
    }
}
