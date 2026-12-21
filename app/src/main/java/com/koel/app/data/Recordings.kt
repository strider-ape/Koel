package com.koel.app.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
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

    private const val TAG = "Recordings"

    /**
     * The time at the start of a recording's name: the phone's local time when the call started.
     * Always read in the phone's time zone of the moment, so a call recorded after travelling
     * gets the time it was there, not the time where Koel was started.
     */
    private val stamp = DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss", Locale.US)
        .withResolverStyle(ResolverStyle.STRICT)

    /** [at] as the time in a recording's name. */
    fun stampAt(at: Long): String = stamp.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

    fun dir(context: Context): File =
        File(context.getExternalFilesDir(null), "recordings").apply { mkdirs() }

    /**
     * Extension of a call while it is being recorded. The recorder writes a plain AAC stream,
     * which stays playable up to its last frame even if the recorder is killed mid-call;
     * [finalize] turns it into the .m4a the Library lists. Until then the call isn't listed,
     * so it can't be played, starred or deleted half-made.
     */
    const val PART_EXT = "recording"

    /** A new working file for a call that is starting now. [finalize] names it once the call is known. */
    fun newPart(context: Context, incoming: Boolean): File = newPartIn(dir(context), incoming)

    fun newPartIn(dir: File, incoming: Boolean): File {
        val name = RecordingName.build(stampAt(System.currentTimeMillis()), incoming, null, null).removeSuffix(".${RecordingName.EXT}")
        return File(dir, "$name.$PART_EXT")
    }

    /** Working files in [dir]: calls being recorded, or left over when Koel or its recorder was stopped. */
    fun partsIn(dir: File): List<File> =
        dir.listFiles { f -> f.isFile && f.extension == PART_EXT }?.toList() ?: emptyList()

    /**
     * Saves the call recorded in [part] as an .m4a named after [info] (who it was with; null
     * if that isn't known), and deletes [part]. Returns the saved recording, or null if there
     * was nothing to save (the part is deleted) or it couldn't be converted (the part is kept,
     * to try again later). Never overwrites another recording: a call starting in the same
     * second as another is saved a second later.
     */
    fun finalize(part: File, info: CallInfo?, convert: (File, File) -> Boolean = ::toM4a): File? {
        val dir = part.parentFile ?: return null
        if (part.length() == 0L) {
            part.delete()
            return null
        }
        val started = startedAt(part)
        val incoming = info?.incoming ?: RecordingName.parse(part.nameWithoutExtension).incoming
        val target = (0 until 60).asSequence()
            .map { s -> stampAt(started + s * 1000L) }
            .map { time -> File(dir, RecordingName.build(time, incoming, info?.name, info?.number)) }
            .firstOrNull { !it.exists() } ?: return null
        val pending = File(dir, "${target.name}.pending")
        val converted = runCatching { convert(part, pending) }.getOrDefault(false)
        if (!converted || pending.length() == 0L || !pending.renameTo(target)) {
            pending.delete()
            return null
        }
        part.delete()
        return target
    }

    /**
     * Copies the audio of [src] (the recorder's AAC stream) into an .m4a at [dst], as is: no
     * re-encoding. False if [src] has no audio that can be read.
     */
    fun toM4a(src: File, dst: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(src.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return false
            extractor.selectTrack(track)
            val m = MediaMuxer(dst.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            val out = m.addTrack(extractor.getTrackFormat(track))
            m.start()
            val buf = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            var frames = 0
            while (true) {
                val size = extractor.readSampleData(buf, 0)
                if (size < 0) break
                info.set(0, size, extractor.sampleTime, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                m.writeSampleData(out, buf, info)
                frames++
                extractor.advance()
            }
            if (frames == 0) return false
            m.stop()
            return true
        } catch (e: Exception) {
            Log.w(TAG, "can't save ${src.name} as m4a: $e")
            return false
        } finally {
            runCatching { muxer?.release() }
            extractor.release()
        }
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
        return runCatching {
            LocalDateTime.parse(text, stamp).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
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
