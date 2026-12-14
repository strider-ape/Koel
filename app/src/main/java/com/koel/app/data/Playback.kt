package com.koel.app.data

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Plays one recording at a time, through the media volume. */
object Playback {
    private var player: MediaPlayer? = null
    private val _playing = MutableStateFlow<File?>(null)

    /** The file playing now, or null. */
    val playing: StateFlow<File?> = _playing

    fun toggle(file: File) = if (_playing.value == file) stop() else play(file)

    fun play(file: File) {
        stop()
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            mp.setDataSource(file.path)
            mp.setOnCompletionListener { stop() }
            mp.prepare()
            mp.start()
            player = mp
            _playing.value = file
        } catch (t: Throwable) {
            Log.w("Playback", "can't play ${file.name}", t)
            mp.release()
        }
    }

    fun stop() {
        player?.release()
        player = null
        _playing.value = null
    }
}
