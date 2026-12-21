package com.koel.app.data

import android.content.Context
import androidx.core.content.edit

/** Tiny SharedPreferences wrapper for Koel's settings. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("koel", Context.MODE_PRIVATE)

    var enhanceAudio: Boolean
        get() = sp.getBoolean(KEY_ENHANCE, true)
        set(v) = sp.edit { putBoolean(KEY_ENHANCE, v) }

    var autoRecord: Boolean
        get() = sp.getBoolean(KEY_AUTO, false)
        set(v) = sp.edit { putBoolean(KEY_AUTO, v) }

    var exportToDownloads: Boolean
        get() = sp.getBoolean(KEY_EXPORT, true)
        set(v) = sp.edit { putBoolean(KEY_EXPORT, v) }

    /** The folder chosen for copies (a document tree), or null for Download/Koel. */
    var copyFolder: String?
        get() = sp.getString(KEY_FOLDER, null)
        set(v) = sp.edit { if (v == null) remove(KEY_FOLDER) else putString(KEY_FOLDER, v) }

    /** Whether Koel has asked for call and contacts access before (to spot "don't ask again"). */
    var askedAccess: Boolean
        get() = sp.getBoolean(KEY_ASKED, false)
        set(v) = sp.edit { putBoolean(KEY_ASKED, v) }

    /** Whether first-run setup was finished or skipped. */
    var setupDone: Boolean
        get() = sp.getBoolean(KEY_SETUP, false)
        set(v) = sp.edit { putBoolean(KEY_SETUP, v) }

    /** False until [setupDone] has been decided once, on the first launch of this version. */
    val setupDecided: Boolean get() = sp.contains(KEY_SETUP)

    /** File names of the starred calls. */
    var starred: Set<String>
        get() = sp.getStringSet(KEY_STARRED, null)?.toSet().orEmpty()
        set(v) = sp.edit { putStringSet(KEY_STARRED, HashSet(v)) }

    /** Delete calls older than this many days (starred ones are kept); 0 keeps every call. */
    var keepDays: Int
        get() = sp.getInt(KEY_KEEP, 0)
        set(v) = sp.edit { putInt(KEY_KEEP, v) }

    /**
     * Calls whose copy couldn't be saved yet (file names). Koel tries again after each call and
     * whenever it is opened, and "Delete old calls" leaves them alone until then.
     */
    var uncopied: Set<String>
        get() = sp.getStringSet(KEY_UNCOPIED, null)?.toSet().orEmpty()
        set(v) = sp.edit { putStringSet(KEY_UNCOPIED, HashSet(v)) }

    /** Playback speed, kept from one call to the next. */
    var playbackSpeed: Float
        get() = sp.getFloat(KEY_SPEED, 1f)
        set(v) = sp.edit { putFloat(KEY_SPEED, v) }

    companion object {
        private const val KEY_SPEED = "playback_speed"
        private const val KEY_UNCOPIED = "uncopied"
        private const val KEY_SETUP = "setup_done"
        private const val KEY_STARRED = "starred"
        private const val KEY_KEEP = "keep_days"
        private const val KEY_ASKED = "asked_access"
        private const val KEY_ENHANCE = "enhance_audio"
        private const val KEY_AUTO = "auto_record"
        private const val KEY_EXPORT = "export_downloads"
        private const val KEY_FOLDER = "copy_folder"
    }
}
