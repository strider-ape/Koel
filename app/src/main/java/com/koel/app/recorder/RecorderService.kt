package com.koel.app.recorder

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import com.koel.app.BuildConfig
import com.koel.app.IRecorderService
import com.koel.app.service.Autostart
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * The body of the Shizuku user service. This class is instantiated INSIDE a process
 * that Shizuku starts as the shell user (uid 2000). From here on, the audio system
 * sees us as the shell user, which is what lets us open the call audio source.
 *
 * It must have a constructor taking a Context (Shizuku calls it reflectively).
 */
class RecorderService(context: Context) : IRecorderService.Stub() {

    // Wrap the handed Context so the attribution package matches uid 2000.
    private val shellContext = ShellContext(context.applicationContext ?: context)

    @Volatile private var recorder: AacRecorder? = null

    init {
        endEarlierRecorders()
    }

    /**
     * Ends recorder processes an earlier Shizuku started. When Shizuku itself restarts it loses
     * track of them, so they ran on (one was still recording the call) until the phone was
     * restarted. Only this one is Koel's now. Android only lets it end processes of its own user.
     */
    private fun endEarlierRecorders() {
        val me = Process.myPid()
        val name = processName(me) ?: return
        File("/proc").listFiles()?.forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            if (pid != me && processName(pid) == name) {
                Log.w(TAG, "ending an earlier recorder ($pid)")
                Process.killProcess(pid)
            }
        }
    }

    private fun processName(pid: Int): String? = runCatching {
        File("/proc/$pid/cmdline").readBytes().takeWhile { it != 0.toByte() }.toByteArray().decodeToString()
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    override fun getUid(): Int = Process.myUid()

    override fun start(out: ParcelFileDescriptor, audioSource: Int, enhance: Boolean): String? {
        if (recorder?.isRecording() == true) return "already recording"
        return try {
            // The recorder keeps its own copy of the file: [out] is closed when this call returns.
            val r = AacRecorder(shellContext, audioSource, out.dup(), enhance)
            r.start()
            recorder = r
            Log.i(TAG, "recording started (uid=${Process.myUid()}, source=$audioSource)")
            null
        } catch (t: Throwable) {
            Log.e(TAG, "start failed", t)
            recorder = null
            t.message ?: t.javaClass.simpleName
        } finally {
            runCatching { out.close() }
        }
    }

    override fun stop(): String {
        val r = recorder ?: return "ERR:not recording"
        recorder = null
        return r.stop()
    }

    override fun isRecording(): Boolean = recorder?.isRecording() == true

    /** Reads Koel's Autostart switch: the shell user can read every app's app-ops. */
    override fun autostart(): Int = try {
        val p = ProcessBuilder("/system/bin/cmd", "appops", "get", BuildConfig.APPLICATION_ID)
            .redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().use { it.readText() }
        if (!p.waitFor(5, TimeUnit.SECONDS)) p.destroy()
        Autostart.parse(out).also { Log.i(TAG, "Autostart: $it (1 on, 0 off, -1 can't tell)") }
    } catch (t: Throwable) {
        Log.w(TAG, "can't read Autostart", t)
        Autostart.UNKNOWN
    }

    /**
     * Called by Shizuku when Koel unbinds or its process dies. Shizuku expects this to end
     * the process: without exiting, every Koel restart left one more shell-user process
     * running until the phone rebooted.
     */
    override fun destroy() {
        Log.i(TAG, "destroy: stopping and exiting")
        runCatching { recorder?.stop() }
        recorder = null
        exitProcess(0)
    }

    companion object {
        private const val TAG = "RecorderService"
    }
}
