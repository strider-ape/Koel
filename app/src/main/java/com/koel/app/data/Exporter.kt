package com.koel.app.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import java.io.File
import java.io.OutputStream

/**
 * Copies a finished recording out of Koel's own folder, so it stays when Koel is
 * uninstalled and shows up in Files and music players. By default it goes to
 * Download/Koel (through MediaStore, no permission needed); the user can choose another
 * folder instead, which Koel then keeps access to.
 */
object Exporter {

    private const val TAG = "Exporter"
    private const val SUBDIR = "Koel"
    const val DEFAULT_LABEL = "Download/Koel"

    /** The type Android gives .m4a files, so a folder keeps the name exactly as it is. */
    private val MIME: String
        get() = MimeTypeMap.getSingleton().getMimeTypeFromExtension(RecordingName.EXT) ?: "audio/mp4"

    /**
     * Copies [file] out, if copies are on. If it can't, the call is remembered and tried again
     * by [retry]; until its copy is saved, "Delete old calls" keeps it.
     */
    fun copy(context: Context, file: File) {
        val prefs = Prefs(context)
        if (!prefs.exportToDownloads) return
        val ok = export(context, file)
        Log.i(TAG, "copy saved: $ok")
        if (!ok) synchronized(this) { prefs.uncopied += file.name }
    }

    /**
     * Tries again to copy the calls whose copy couldn't be saved. Returns how many still have no
     * copy. Reads and writes files, so call it off the main thread.
     */
    fun retry(context: Context): Int = synchronized(this) {
        val prefs = Prefs(context)
        val waiting = prefs.uncopied
        // Copies turned off: there is nothing to save, so nothing to wait for.
        if (!prefs.exportToDownloads) {
            if (waiting.isNotEmpty()) prefs.uncopied = emptySet()
            return 0
        }
        if (waiting.isEmpty()) return 0
        val dir = Recordings.dir(context)
        val left = waiting.filter { name ->
            val file = File(dir, name)
            // A call deleted meanwhile has nothing left to copy.
            file.exists() && !export(context, file)
        }.toSet()
        prefs.uncopied = left
        Log.i(TAG, "copies tried again: ${waiting.size - left.size} saved, ${left.size} still waiting")
        left.size
    }

    /** Calls still waiting for their copy: "Delete old calls" keeps them. */
    fun waiting(context: Context): Set<String> =
        Prefs(context).let { if (it.exportToDownloads) it.uncopied else emptySet() }

    /**
     * Saves the copy where the user chose; Download/Koel if that folder can't be written. True
     * only if the whole file was copied.
     */
    fun export(context: Context, file: File): Boolean {
        Prefs(context).copyFolder?.let { folder ->
            val ok = runCatching { writeInto(context, folder.toUri(), file.name, MIME) { out -> copyAll(file, out) } != null }
                .onFailure { Log.e(TAG, "can't save to the chosen folder", it) }
                .getOrDefault(false)
            if (ok) return true
            Log.w(TAG, "saving to $DEFAULT_LABEL instead")
        }
        return runCatching { exportMediaStore(context, file) }
            .onFailure { Log.e(TAG, "export failed", it) }
            .getOrDefault(false)
    }

    private fun exportMediaStore(context: Context, file: File): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, MIME)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$SUBDIR")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return false
        try {
            val out = resolver.openOutputStream(uri) ?: error("no stream")
            out.use { copyAll(file, it) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1) { "the copy couldn't be finished" }
        } catch (t: Throwable) {
            // A half-written copy isn't a copy: it would only be mistaken for one.
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return true
    }

    /** Copies all of [file] into [out]. Throws if any of it is missing: a short copy is no copy. */
    internal fun copyAll(file: File, out: OutputStream) {
        val size = file.length()
        val copied = file.inputStream().use { it.copyTo(out) }
        out.flush()
        check(size > 0 && copied == size) { "copied $copied of $size bytes" }
    }

    /** Creates [name] in the folder [tree] and fills it with [write]. Null if it can't be created. */
    private fun writeInto(context: Context, tree: Uri, name: String, mime: String, write: (OutputStream) -> Unit): Uri? {
        val resolver = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val doc = DocumentsContract.createDocument(resolver, parent, mime, name) ?: return null
        try {
            resolver.openOutputStream(doc)?.use(write) ?: error("no stream")
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, doc) }
            throw t
        }
        return doc
    }

    /**
     * Whether Koel can save into [tree]: writes a small file there, the way a copy is
     * written, and deletes it again.
     */
    fun canWrite(context: Context, tree: Uri): Boolean = runCatching {
        val resolver = context.contentResolver
        val doc = writeInto(context, tree, "koel-write-check.${RecordingName.EXT}", MIME) { it.write(0) }
            ?: return false
        // A folder that renames files (adds its own extension) would keep copies Koel can't bring back.
        val name = resolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        Log.i(TAG, "write check in $tree saved as $name")
        DocumentsContract.deleteDocument(resolver, doc)
    }.onFailure { Log.w(TAG, "can't write to $tree", it) }.getOrDefault(false)

    /** Keeps Koel's access to a chosen folder after restarts. */
    fun keepAccess(context: Context, tree: Uri) = runCatching {
        context.contentResolver.takePersistableUriPermission(tree, ACCESS)
    }.isSuccess

    /** Gives back the access to a folder no longer used. */
    fun releaseAccess(context: Context, tree: String?) {
        if (tree == null) return
        runCatching { context.contentResolver.releasePersistableUriPermission(tree.toUri(), ACCESS) }
    }

    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    /** Where folder pickers open: the chosen folder, or Download/Koel. */
    fun folderUri(tree: String?): Uri {
        if (tree == null) return Importer.DOWNLOAD_KOEL
        val uri = tree.toUri()
        return runCatching { DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)) }
            .getOrDefault(Importer.DOWNLOAD_KOEL)
    }

    /** How Settings names the folder for copies. */
    fun folderLabel(tree: String?): String =
        label(tree?.let { runCatching { DocumentsContract.getTreeDocumentId(it.toUri()) }.getOrNull() ?: "" })

    /**
     * A folder's name from its document id: "primary:Music/Calls" is "Music/Calls" on the
     * phone's own storage; "1A2B-3C4D:Calls" is on an SD card. Null is Download/Koel.
     */
    fun label(documentId: String?): String {
        if (documentId == null) return DEFAULT_LABEL
        val volume = documentId.substringBefore(':', "")
        val path = documentId.substringAfter(':').removePrefix("/storage/emulated/0").trim('/')
        return when {
            volume == "primary" || volume == "raw" -> path.ifEmpty { "Phone storage" }
            volume.matches(Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")) -> if (path.isEmpty()) "SD card" else "$path (SD card)"
            else -> path.ifEmpty { "Chosen folder" }
        }
    }
}
