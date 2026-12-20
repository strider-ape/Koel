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
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.koel.app.R
import com.koel.app.data.Recordings
import com.koel.app.ui.MainActivity
import java.io.File
import java.util.concurrent.Executors

/**
 * Foreground service that stays alive to watch call state. When a call is connected
 * it asks the Shizuku-backed [com.koel.app.IRecorderService] to record the call
 * audio, and finalizes the file when the call ends.
 */
class CallRecorderService : Service() {

    private lateinit var tm: TelephonyManager
    private var callback: TelephonyCallback? = null
    private var currentFile: File? = null
    @Volatile private var recording = false
    private var lastNumber: String? = null
    private var callStartedAt = 0L
    /** When the current call began: started ringing, or was dialled. 0 between calls. */
    private var callBeganAt = 0L
    /** Names, copies and tidies each finished call, one at a time, off the main thread. */
    private val finisher = Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()
        tm = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification("Watching for calls"), FOREGROUND_TYPE,
        )
        registerCallback()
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
        // The call log dates a call from its first ring (or from dialling), so that is what
        // the recording is matched to, however long the phone rang before it was answered.
        if (state != TelephonyManager.CALL_STATE_IDLE && callBeganAt == 0L) callBeganAt = System.currentTimeMillis()
        when (state) {
            TelephonyManager.CALL_STATE_OFFHOOK -> if (!recording) startRecording()
            TelephonyManager.CALL_STATE_IDLE -> {
                if (recording) stopRecording()
                callBeganAt = 0L
            }
            // RINGING: we wait for OFFHOOK (call actually connected) before recording.
        }
    }

    private fun startRecording() {
        val svc = ShizukuManager.service
        if (svc == null) {
            Log.w(TAG, "no recorder service bound; cannot record this call")
            notify("Call not recorded - Shizuku not ready")
            return
        }
        val incoming = true // refined later via call log; OFFHOOK alone can't tell direction
        val file = Recordings.newFile(this, lastNumber, null, incoming)
        currentFile = file
        try {
            val pfd = ParcelFileDescriptor.open(
                file, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_WRITE_ONLY
            )
            val enhance = com.koel.app.data.Prefs(this).enhanceAudio
            val err = svc.start(pfd, VOICE_CALL_SOURCE, enhance)
            if (err != null) {
                Log.e(TAG, "recorder start error: $err")
                notify("Recording failed: $err")
                file.delete()
                currentFile = null
            } else {
                recording = true
                callStartedAt = System.currentTimeMillis()
                RecorderStatus.started(callStartedAt)
                notify("Recording call", since = callStartedAt)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "startRecording failed", t)
            currentFile = null
        }
    }

    private fun stopRecording() {
        val svc = ShizukuManager.service
        recording = false
        RecorderStatus.stopped()
        val result = runCatching { svc?.stop() }.getOrNull()
        Log.i(TAG, "stop result: $result")
        val began = callBeganAt.takeIf { it > 0 } ?: callStartedAt
        val ended = System.currentTimeMillis()
        currentFile?.let { f ->
            if (!f.exists() || f.length() == 0L) {
                f.delete()
            } else {
                // Waits for the call log, so not on the main thread; a next call can start meanwhile.
                finisher.execute { finish(f, began, ended) }
            }
        }
        currentFile = null
        notify("Watching for calls")
    }

    /** Names the recording [f] of the call from [began] to [ended], copies it out and tidies up. */
    private fun finish(f: File, began: Long, ended: Long) {
        try {
            val info = com.koel.app.data.CallLogLookup.forCall(this, began, ended)
            if (info == null) Log.w(TAG, "call not found in the call log; saved without a name")
            val finalFile = com.koel.app.data.Recordings.finalize(f, info)
            Log.i(TAG, "saved ${finalFile.name}")
            if (com.koel.app.data.Prefs(this).exportToDownloads) {
                val ok = com.koel.app.data.Exporter.export(this, finalFile)
                Log.i(TAG, "export to Downloads/Koel: $ok")
            }
            // "Delete old calls": done here too, so it happens even if Koel isn't opened.
            val gone = com.koel.app.data.Retention.apply(this)
            if (gone.isNotEmpty()) Log.i(TAG, "deleted ${gone.size} old calls")
        } catch (t: Throwable) {
            Log.e(TAG, "finishing the recording failed", t)
        } finally {
            RecorderStatus.saved()
        }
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
        callback?.let { tm.unregisterTelephonyCallback(it) }
        if (recording) stopRecording()
        finisher.shutdown() // lets a call that is being finished complete
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "CallRecorderService"
        private const val CHANNEL = "koel.watch"
        private const val NOTIF_ID = 1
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
