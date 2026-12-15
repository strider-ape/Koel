package com.koel.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import java.io.File
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** A finished recording on disk. [name] / [number] are null when not known. */
data class Recording(
    val file: File,
    val name: String?,
    val number: String?,
    val incoming: Boolean,
    val startedAt: Long,
    /** The audio's length, or null when it can't be read (a damaged or unfinished file). */
    val durationMs: Long?,
    /** Starred calls are kept by [Retention] and listed under the Starred filter. */
    val starred: Boolean = false,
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

    private val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).apply { isLenient = false }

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

    /** Newest first. Reads each file's length, so call it off the main thread. */
    fun list(context: Context): List<Recording> = listIn(dir(context), ::mediaDuration)

    /** [durationOf] gives a file's length in ms, or null when it can't be read. */
    fun listIn(dir: File, durationOf: (File) -> Long? = { null }): List<Recording> =
        dir.listFiles { f -> f.extension == RecordingName.EXT }
            ?.map { it.toRecording(durationOf) }
            ?.sortedByDescending { it.startedAt }
            ?: emptyList()

    /** When the call started: the time in the file name, else the file's own time. */
    fun startedAt(file: File): Long = stampOf(file.nameWithoutExtension) ?: file.lastModified()

    /** The time at the start of a recording's name, or null if it doesn't start with one. */
    private fun stampOf(baseName: String): Long? {
        val text = baseName.substringBefore(RecordingName.SEP)
        val pos = ParsePosition(0)
        val date = synchronized(stamp) { stamp.parse(text, pos) }
        return if (date != null && pos.index == text.length) date.time else null
    }

    /**
     * Whether [name] is a file Koel made: its own extension, the call's time first, and
     * nothing that could step out of the folder.
     */
    fun isRecordingName(name: String): Boolean =
        name.endsWith(".${RecordingName.EXT}") && !name.startsWith(".") && '/' !in name && '\u0000' !in name &&
            stampOf(name.removeSuffix(".${RecordingName.EXT}")) != null

    /** Folder inside the recordings folder for deleted calls, until Undo is no longer offered. */
    const val TRASH = ".trash"

    /** Takes a recording out of the list. Returns where it went, for [restore]; null on failure. */
    fun trash(file: File): File? {
        val bin = File(file.parentFile, TRASH).apply { mkdirs() }
        val target = File(bin, file.name)
        if (target.exists()) target.delete()
        return if (file.renameTo(target)) target else null
    }

    /** Puts a trashed recording back. Null if it can't (one of the same name came back meanwhile). */
    fun restore(trashed: File): File? {
        val target = File(trashed.parentFile?.parentFile, trashed.name)
        if (target.exists()) return null
        return if (trashed.renameTo(target)) target else null
    }

    /** Deletes for good whatever is still in the bin (Undo is only offered for a few seconds). */
    fun emptyTrash(dir: File) {
        File(dir, TRASH).listFiles()?.forEach { it.delete() }
    }

    /** Whether [file] is a recording directly in [dir] (not elsewhere via "..", or in the bin). */
    fun isInside(file: File, dir: File): Boolean =
        runCatching { file.canonicalFile.parentFile == dir.canonicalFile }.getOrDefault(false)

    private val durations = ConcurrentHashMap<String, Long>()

    /** The audio's own length, read once per file version and then remembered. */
    fun mediaDuration(file: File): Long? {
        val key = "${file.path}|${file.lastModified()}|${file.length()}"
        durations[key]?.let { return it }
        val ms = runCatching {
            MediaMetadataRetriever().use {
                it.setDataSource(file.path)
                it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            }
        }.getOrNull() ?: return null
        durations[key] = ms
        return ms
    }

    private fun File.toRecording(durationOf: (File) -> Long?): Recording {
        val parts = RecordingName.parse(nameWithoutExtension)
        val start = startedAt(this)
        return Recording(
            file = this,
            name = parts.name,
            number = parts.number,
            incoming = parts.incoming,
            startedAt = start,
            durationMs = durationOf(this),
        )
    }
}
