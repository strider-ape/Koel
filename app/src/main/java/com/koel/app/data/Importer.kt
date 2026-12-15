package com.koel.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import java.io.File

/**
 * Brings calls back from a folder the user picks: Download/Koel, or the folder chosen for
 * copies. Uninstalling Koel empties its own folder, but the copies stay: this copies the
 * ones Koel doesn't have back into its folder, so they are in the Library again. The
 * folder is read once; Koel keeps no access to it for this.
 */
object Importer {

    private const val TAG = "Importer"

    /** Where the folder picker opens: Download/Koel on the phone's own storage. */
    val DOWNLOAD_KOEL: Uri by lazy {
        DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/Koel")
    }

    /** Which of the folder's [names] to copy: Koel's own recordings, each once, that it doesn't [have]. */
    fun toCopy(names: List<String>, have: Set<String>): List<String> =
        names.filter { Recordings.isRecordingName(it) && it !in have }.distinct()

    /**
     * [added] calls copied; [skipped] ones left out because "Delete old calls" would delete
     * them straight away; [failed] ones couldn't be read or written.
     */
    data class Result(val added: Int, val skipped: Int = 0, val failed: Int = 0)

    /**
     * Copies the missing calls from the picked [tree], except those [skip] says not to (by
     * name). Null if the folder can't be read.
     */
    fun copyFrom(context: Context, tree: Uri, skip: (String) -> Boolean = { false }): Result? {
        val resolver = context.contentResolver
        val children = runCatching {
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        }.getOrNull() ?: return null
        val found = mutableMapOf<String, String>() // name to document id
        runCatching {
            resolver.query(
                children,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    found.putIfAbsent(name, id)
                }
            }
        }.onFailure {
            Log.e(TAG, "can't list the folder", it)
            return null
        }

        val dir = Recordings.dir(context)
        val have = dir.list()?.toSet().orEmpty()
        var added = 0
        var skipped = 0
        var failed = 0
        for (name in toCopy(found.keys.toList(), have)) {
            if (skip(name)) {
                skipped++
                continue
            }
            val target = File(dir, name)
            if (!Recordings.isInside(target, dir)) {
                failed++
                continue
            }
            // Written under another name first, so a half-copied call never shows up.
            val part = File(dir, "$name.part")
            val ok = runCatching {
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, found.getValue(name))
                resolver.openInputStream(uri)?.use { input -> part.outputStream().use { input.copyTo(it) } }
                    ?: error("no stream")
                part.length() > 0 && !target.exists() && part.renameTo(target)
            }.onFailure { Log.w(TAG, "couldn't copy $name", it) }.getOrDefault(false)
            if (ok) {
                target.setLastModified(Recordings.startedAt(target))
                added++
            } else {
                part.delete()
                failed++
            }
        }
        return Result(added, skipped, failed)
    }
}
