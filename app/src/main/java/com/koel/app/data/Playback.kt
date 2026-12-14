package com.koel.app.data

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.koel.app.service.PlaybackService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Koel's side of playback. The playing itself happens in [PlaybackService], so a call
 * keeps playing with the screen off and has controls in the notification. While Koel is
 * on screen this holds a controller to it and mirrors what it is doing.
 */
object Playback {

    /** What is loaded, and what it is doing. [path] stays set when paused or finished. */
    data class Now(
        val path: String? = null,
        val playing: Boolean = false,
        val ended: Boolean = false,
        val speed: Float = 1f,
        /** Where it was at the last change (play, pause, seek); [positionMs] has it live. */
        val positionAtChange: Long = 0,
    )

    private val _now = MutableStateFlow(Now())
    val now: StateFlow<Now> = _now

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val waiting = mutableListOf<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)
    }

    /** Connects to the player. Call when Koel comes on screen. */
    fun connect(context: Context) {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            if (future !== f) return@addListener // disconnected meanwhile
            val c = runCatching { f.get() }.getOrNull()
            if (c == null) {
                future = null
                return@addListener
            }
            controller = c
            c.addListener(listener)
            publish(c)
            waiting.forEach { it(c) }
            waiting.clear()
        }, ContextCompat.getMainExecutor(context))
    }

    /** Lets go of the player (it carries on playing). Call when Koel leaves the screen. */
    fun disconnect() {
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        waiting.clear()
    }

    private fun withPlayer(action: (MediaController) -> Unit) {
        val c = controller
        if (c != null) action(c) else waiting += action
    }

    private fun publish(p: Player) {
        _now.value = Now(
            path = p.currentMediaItem?.mediaId,
            playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE,
            ended = p.playbackState == Player.STATE_ENDED,
            speed = p.playbackParameters.speed,
            positionAtChange = p.currentPosition,
        )
    }

    /**
     * Plays [r]. If it is already loaded it carries on where it was (from the start if
     * it had finished). [subtitle] is shown under the name in the notification.
     */
    fun play(r: Recording, subtitle: String) = withPlayer { c ->
        if (c.currentMediaItem?.mediaId != r.file.path) {
            c.setMediaItem(item(r, subtitle))
            c.prepare()
        } else when (c.playbackState) {
            Player.STATE_ENDED -> c.seekTo(0)
            Player.STATE_IDLE -> c.prepare()
            else -> Unit // ready or loading: just play
        }
        c.play()
    }

    fun pause() = withPlayer { it.pause() }

    /** Play or pause [r]. */
    fun toggle(r: Recording, subtitle: String) {
        val now = _now.value
        if (now.path == r.file.path && now.playing) pause() else play(r, subtitle)
    }

    fun seekTo(ms: Long) = withPlayer { it.seekTo(ms.coerceAtLeast(0)) }

    fun skipBack() = withPlayer { it.seekBack() }

    fun skipForward() = withPlayer { it.seekForward() }

    fun setSpeed(speed: Float) = withPlayer { it.setPlaybackSpeed(speed) }

    /** Stops and unloads [path] if it is the one loaded (before it is deleted). */
    fun forget(path: String) = withPlayer {
        if (it.currentMediaItem?.mediaId == path) {
            it.stop()
            it.clearMediaItems()
        }
    }

    /** Where the loaded call is now, in ms. */
    fun positionMs(): Long = controller?.currentPosition ?: _now.value.positionAtChange

    /** The loaded call's length as the player reads it, or null before it knows. */
    fun durationMs(): Long? = controller?.duration?.takeIf { it != C.TIME_UNSET && it > 0 }

    private fun item(r: Recording, subtitle: String) = MediaItem.Builder()
        .setMediaId(r.file.path)
        .setUri(Uri.fromFile(r.file))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(r.displayName)
                .setArtist(subtitle)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()
}
