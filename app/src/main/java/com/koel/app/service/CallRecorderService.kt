package com.koel.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.koel.app.IRecorderService
import com.koel.app.R
import com.koel.app.data.CallInfo
import com.koel.app.data.CallLogLookup
import com.koel.app.data.Exporter
import com.koel.app.data.Prefs
import com.koel.app.data.Recordings
import com.koel.app.data.Retention
import com.koel.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.Collections
import java.util.concurrent.Executors

/**
 * Foreground service that stays alive to watch call state. When a call is connected it asks
 * the Shizuku-backed [IRecorderService] to record the call audio, and saves the recording when
 * the call ends.
 *
 * A call is recorded in parts: normally one. If the recorder goes away mid-call (Shizuku or its
 * process restarted), what it recorded is kept and the rest of the call goes into a new part as
 * soon as the recorder is back. Parts are working files ([Recordings.PART_EXT]) that the Library
 * doesn't list until the call is saved. Parts left by a Koel that was stopped mid-call are saved
 * the next time the phone is idle.
 *
 * The call state is kept on the main thread, but every request to the recorder goes through
 * [control], in order: starting can take half a second and stopping a few, and neither may
 * hold up the screen.
 */
class CallRecorderService : Service() {

    private lateinit var tm: TelephonyManager
    private var callback: TelephonyCallback? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // The call, as the main thread sees it.
    /** The phone is in a call (off the hook). */
    private var inCall = false
    /** The phone was idle at least once since Koel started watching. */
    private var sawIdle = false
    /** When the current call began: started ringing, or was dialled. 0 between calls. */
    private var callBeganAt = 0L
    /** Whether Koel saw the current call begin, rather than finding it already going. */
    private var sawCallBegin = true
    /** When the first part of the current call started recording; 0 until one has. */
    private var callStartedAt = 0L

    /** The part being recorded now, and the recorder recording it. */
    private var current: File? = null
    private var currentRecorder: IRecorderService? = null
    /** Parts of the current call that already ended: their recorder went away mid-call. */
    private val endedParts = mutableListOf<File>()
    /** Parts that aren't leftovers: being recorded, or waiting to be saved. Any thread. */
    private val inUse: MutableSet<File> = Collections.synchronizedSet(mutableSetOf())

    /** Starts and stops the recorder, one request at a time and in order, off the main thread. */
    private val control = Executors.newSingleThreadExecutor()
    /** Names, copies and tidies each finished call, one at a time, off the main thread. */
    private val finisher = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    /** Set in [onDestroy]: a recorder start failing after that has no notification to update. */
    private var destroyed = false

    override fun onCreate() {
        super.onCreate()
        tm = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification("Watching for calls"), FOREGROUND_TYPE,
        )
        registerCallback()
        // The recorder can be ready only after the call started (Koel was restarted mid-call),
        // or come back during it (Shizuku restarted).
        scope.launch {
            ShizukuManager.state.collect { if (it == ShizukuManager.State.READY) recorderReady() }
        }
    }

    private fun registerCallback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) = handleState(state)
            }
            callback = cb
            try {
                tm.registerTelephonyCallback(mainExecutor, cb)
            } catch (e: SecurityException) {
                // Phone permission was taken away: nothing to watch until Koel gets it back.
                Log.w(TAG, "no phone permission; stopping", e)
                callback = null
                stopSelf()
            }
        }
    }

    private fun handleState(state: Int) {
        if (state == TelephonyManager.CALL_STATE_IDLE) {
            callEnded()
            return
        }
        // The call log dates a call from its first ring (or from dialling), so that is what
        // the recording is matched to, however long the phone rang before it was answered.
        if (callBeganAt == 0L) {
            callBeganAt = System.currentTimeMillis()
            sawCallBegin = sawIdle
        }
        if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
            inCall = true
            if (current == null) startPart()
        }
        // RINGING: we wait for OFFHOOK (call actually connected) before recording.
    }

    /** The phone is idle: saves the call that just ended, if any, and any leftovers. */
    private fun callEnded() {
        inCall = false
        sawIdle = true
        endPart()
        RecorderStatus.stopped()
        val parts = endedParts.toList()
        endedParts.clear()
        val began = callBeganAt.takeIf { it > 0 } ?: callStartedAt
        val ended = System.currentTimeMillis()
        val sawBegin = sawCallBegin
        callBeganAt = 0L
        callStartedAt = 0L
        sawCallBegin = true
        notify("Watching for calls")
        // Once the recorder has stopped. Waits for the call log, so not on the main thread, and
        // a next call can start meanwhile.
        control.execute { finisher.execute { finishCall(parts, began, ended, sawBegin) } }
    }

    private fun startPart() {
        val svc = ShizukuManager.service
        if (svc == null) {
            // Recorded as soon as the recorder is ready: see recorderReady().
            Log.w(TAG, "no recorder yet; recording this call once there is")
            notify("Waiting for Shizuku to record this call")
            return
        }
        val file = Recordings.newPart(this, incoming = true) // the call log tells the direction later
        val enhance = Prefs(this).enhanceAudio
        // Taken as started straight away, so a call that ends before the recorder answers still
        // stops it: the stop is queued after the start.
        current = file
        currentRecorder = svc
        inUse += file
        if (callStartedAt == 0L) callStartedAt = System.currentTimeMillis()
        RecorderStatus.started(callStartedAt)
        notify("Recording call", since = callStartedAt)
        control.execute {
            var err = startInto(svc, file, enhance)
            if (err == "already recording") {
                // A recorder left running by an earlier Koel: end its recording (it is saved with
                // the leftovers) and start this one.
                Log.w(TAG, "the recorder was still recording; stopping it: ${runCatching { svc.stop() }.getOrNull()}")
                err = startInto(svc, file, enhance)
            }
            if (err != null) {
                Log.e(TAG, "recorder start error: $err")
                main.post { startFailed(file, err) }
            }
        }
    }

    /**
     * The recorder couldn't record into [file]. If the call is still on, nothing is recording it
     * now; if it ended meanwhile, the empty part is dropped when the call is saved.
     */
    private fun startFailed(file: File, err: String) {
        if (current != file) return
        current = null
        currentRecorder = null
        inUse -= file
        file.delete()
        RecorderStatus.stopped()
        if (!destroyed) notify("Recording failed: $err")
    }

    /** Has [svc] record into [file]. Null if it started, else what went wrong. */
    private fun startInto(svc: IRecorderService, file: File, enhance: Boolean): String? = try {
        ParcelFileDescriptor.open(
            file,
            ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE,
        ).use { pfd -> svc.start(pfd, VOICE_CALL_SOURCE, enhance) }
    } catch (t: Throwable) {
        Log.e(TAG, "starting the recorder failed", t)
        t.message ?: t.javaClass.simpleName
    }

    /** Ends the part being recorded, if any. It is saved with the rest of the call when the call ends. */
    private fun endPart() {
        val f = current ?: return
        // Only the recorder that has the part can end it. If that recorder went away, so did its
        // recording: what it wrote until then is in the file, and stays playable.
        val svc = currentRecorder?.takeIf { it === ShizukuManager.service }
        current = null
        currentRecorder = null
        endedParts += f
        control.execute {
            val result = if (svc != null) {
                runCatching { svc.stop() }.getOrElse { "ERR:${it.message ?: it.javaClass.simpleName}" }
            } else {
                "ERR:the recorder went away"
            }
            Log.i(TAG, "stop result: $result")
        }
    }

    /** The recorder is (back) up: records the rest of the call, if one is going on. */
    private fun recorderReady() {
        val svc = ShizukuManager.service ?: return
        if (current != null && currentRecorder !== svc) {
            Log.w(TAG, "the recorder came back during the call; recording the rest as a new part")
            endPart()
        }
        if (inCall && current == null) startPart()
    }

    /**
     * Saves the [parts] of the call from [began] to [ended], then any leftovers, then applies
     * "Delete old calls". On the finisher thread.
     */
    private fun finishCall(parts: List<File>, began: Long, ended: Long, sawBegin: Boolean) {
        var changed = false
        try {
            if (parts.isNotEmpty()) {
                val info = CallLogLookup.forCall(this, began, ended, sawBegin)
                if (info == null) Log.w(TAG, "call not found in the call log; saved without a name")
                for (part in parts) changed = save(part, info) || changed
            }
            // Left by a Koel that was stopped mid-call, or not saved before. A part still being
            // written by a recorder Koel lost track of keeps changing, so it is left alone.
            val now = System.currentTimeMillis()
            Recordings.partsIn(Recordings.dir(this))
                .filter { it !in inUse && now - it.lastModified() > LEFTOVER_MS }
                .forEach { part ->
                    Log.i(TAG, "saving a recording left over from an earlier call")
                    changed = save(part, CallLogLookup.forLeftover(this, Recordings.startedAt(part))) || changed
                }
            // Copies that couldn't be saved before: before "Delete old calls", which keeps
            // a call until its copy is saved.
            CopyProblems.show(this, Exporter.retry(this))
            // "Delete old calls": done here too, so it happens even if Koel isn't opened.
            val gone = Retention.apply(this)
            if (gone.isNotEmpty()) {
                Log.i(TAG, "deleted ${gone.size} old calls")
                changed = true
            }
        } catch (t: Throwable) {
            Log.e(TAG, "finishing the call failed", t)
        } finally {
            inUse.removeAll(parts.toSet())
            if (changed) RecorderStatus.saved()
        }
    }

    /** Saves [part] as a recording named after [info], and copies it out. False if nothing was saved. */
    private fun save(part: File, info: CallInfo?): Boolean {
        val f = Recordings.finalize(part, info)
        if (f == null) {
            if (part.exists()) Log.w(TAG, "couldn't save ${part.name}; kept to try again later")
            return false
        }
        Log.i(TAG, "saved ${f.name}")
        Exporter.copy(this, f)
        return true
    }

    /** [since]: the call being recorded started then; the notification counts up from it. */
    private fun buildNotification(text: String, since: Long? = null): Notification {
        val mgr = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            mgr.createNotificationChannel(
                NotificationChannel(CHANNEL, "Call recording", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("Koel")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_koel)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setOngoing(true)
            .setShowWhen(since != null)
            .apply { if (since != null) setWhen(since).setUsesChronometer(true) }
            .build()
    }

    private fun notify(text: String, since: Long? = null) =
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(text, since))

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        destroyed = true
        callback?.let { tm.unregisterTelephonyCallback(it) }
        scope.cancel()
        // Turned off during a call: what was recorded until now is saved.
        endPart()
        val parts = endedParts.toList()
        endedParts.clear()
        if (parts.isNotEmpty()) RecorderStatus.stopped()
        val began = callBeganAt.takeIf { it > 0 } ?: callStartedAt
        val sawBegin = sawCallBegin
        val ended = System.currentTimeMillis()
        // Once the recorder has stopped; a call that is being finished completes too.
        control.execute {
            if (parts.isNotEmpty()) finisher.execute { finishCall(parts, began, ended, sawBegin) }
            finisher.shutdown()
        }
        control.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "CallRecorderService"
        private const val CHANNEL = "koel.watch"
        private const val NOTIF_ID = 1
        /** A working file untouched this long isn't being recorded into any more. */
        private const val LEFTOVER_MS = 5_000L
        // MediaRecorder.AudioSource.VOICE_CALL == 4. Proven to carry both sides on this device.
        const val VOICE_CALL_SOURCE = MediaRecorder.AudioSource.VOICE_CALL

        /** Matches the manifest. The type only exists from Android 14; before that, 0 (none). */
        private val FOREGROUND_TYPE =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            else 0

        fun start(context: Context) {
            val i = Intent(context, CallRecorderService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
            else context.startService(i)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallRecorderService::class.java))
        }
    }
}
