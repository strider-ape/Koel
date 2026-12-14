package com.koel.app.data

import android.content.Context

/** Tiny SharedPreferences wrapper for Koel's settings. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("koel", Context.MODE_PRIVATE)

    var enhanceAudio: Boolean
        get() = sp.getBoolean(KEY_ENHANCE, true)
        set(v) = sp.edit().putBoolean(KEY_ENHANCE, v).apply()

    var autoRecord: Boolean
        get() = sp.getBoolean(KEY_AUTO, false)
        set(v) = sp.edit().putBoolean(KEY_AUTO, v).apply()

    var exportToDownloads: Boolean
        get() = sp.getBoolean(KEY_EXPORT, true)
        set(v) = sp.edit().putBoolean(KEY_EXPORT, v).apply()

    /** Whether Koel has asked for call and contacts access before (to spot "don't ask again"). */
    var askedAccess: Boolean
        get() = sp.getBoolean(KEY_ASKED, false)
        set(v) = sp.edit().putBoolean(KEY_ASKED, v).apply()

    /** Whether first-run setup was finished or skipped. */
    var setupDone: Boolean
        get() = sp.getBoolean(KEY_SETUP, false)
        set(v) = sp.edit().putBoolean(KEY_SETUP, v).apply()

    /** False until [setupDone] has been decided once, on the first launch of this version. */
    val setupDecided: Boolean get() = sp.contains(KEY_SETUP)

    /** Playback speed, kept from one call to the next. */
    var playbackSpeed: Float
        get() = sp.getFloat(KEY_SPEED, 1f)
        set(v) = sp.edit().putFloat(KEY_SPEED, v).apply()

    companion object {
        private const val KEY_SPEED = "playback_speed"
        private const val KEY_SETUP = "setup_done"
        private const val KEY_ASKED = "asked_access"
        private const val KEY_ENHANCE = "enhance_audio"
        private const val KEY_AUTO = "auto_record"
        private const val KEY_EXPORT = "export_downloads"
    }
}
