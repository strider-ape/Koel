package com.koel.app.recorder

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.util.Log
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Reads PCM from an AudioRecord and encodes it to AAC-LC, written to [out] as an ADTS stream.
 * Every frame is written as soon as it is encoded and carries its own header, so if this
 * process is killed mid-call, what was recorded until then is still there and playable.
 * Koel saves the stream as an .m4a when the call ends. One instance records one call.
 */
class AacRecorder(
    private val context: Context,
    private val audioSource: Int,
    /** Where the stream goes. The recorder owns it and closes it when recording ends. */
    private val out: ParcelFileDescriptor,
    enhance: Boolean = true,
) {
    private val enhancer: AudioEnhancer? = if (enhance) AudioEnhancer(SAMPLE_RATE) else null
    @Volatile private var running = false
    private var thread: Thread? = null
    @Volatile private var error: String? = null
    private var startedAt = 0L
    @Volatile private var peak = 0

    /** Guards [record] between [stop], which may have to wake a waiting read, and the loop releasing it. */
    private val lock = Any()
    private var record: AudioRecord? = null

    @SuppressLint("MissingPermission", "WrongConstant")
    fun start() {
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_IN, ENCODING)
        val bufSize = if (minBuf > 0) minBuf * 4 else SAMPLE_RATE * 2
        var rec: AudioRecord? = null
        var codec: MediaCodec? = null
        try {
            val r = AudioRecord.Builder()
                .setContext(context)
                .setAudioSource(audioSource)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(CHANNEL_IN)
                        .setEncoding(ENCODING)
                        .build()
                )
                .setBufferSizeInBytes(bufSize)
                .build()
                .also { rec = it }
            check(r.state == AudioRecord.STATE_INITIALIZED) {
                "AudioRecord failed to initialize for source $audioSource"
            }

            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, CHANNELS).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, bufSize)
            }
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also { codec = it }
            c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()

            running = true
            startedAt = SystemClock.elapsedRealtime()
            r.startRecording()
            synchronized(lock) { record = r }
            thread = Thread({ loop(r, c) }, "koel-rec").also { it.start() }
        } catch (t: Throwable) {
            // Nothing is recording: give back the microphone, the encoder and the file.
            running = false
            synchronized(lock) { record = null }
            runCatching { rec?.release() }
            runCatching { codec?.release() }
            runCatching { out.close() }
            throw t
        }
    }

    private fun loop(rec: AudioRecord, codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        val pcm = ByteArray(2048)
        try {
            while (running) {
                val n = rec.read(pcm, 0, pcm.size)
                if (n < 0) {
                    // The audio went away (audioserver restarted, or the call's audio closed).
                    // What was written so far stays, and stop() reports the error.
                    error = "audio read failed ($n)"
                    break
                }
                if (n > 0) {
                    enhancer?.process(pcm, n)
                    trackPeak(pcm, n)
                    feed(codec, pcm, n, false)
                }
                drain(codec, info, endOfStream = false)
            }
            // flush the encoder
            feed(codec, pcm, 0, true)
            drain(codec, info, endOfStream = true)
        } catch (t: Throwable) {
            Log.e(TAG, "recording loop failed", t)
            if (error == null) error = t.message ?: t.javaClass.simpleName
        } finally {
            running = false
            synchronized(lock) {
                record = null
                runCatching { rec.stop() }
                runCatching { rec.release() }
            }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { out.close() }
        }
    }

    private fun feed(codec: MediaCodec, data: ByteArray, len: Int, eos: Boolean) {
        val idx = codec.dequeueInputBuffer(10_000)
        if (idx < 0) return
        val buf = codec.getInputBuffer(idx) ?: return
        buf.clear()
        if (len > 0) buf.put(data, 0, len)
        val pts = (SystemClock.elapsedRealtime() - startedAt) * 1000
        val flags = if (eos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
        codec.queueInputBuffer(idx, 0, len, pts, flags)
    }

    /** Writes out what the encoder has ready; at the end, waits for the last of it. */
    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo, endOfStream: Boolean) {
        var waits = 0
        while (true) {
            val idx = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
            when {
                idx >= 0 -> {
                    val encoded = codec.getOutputBuffer(idx)
                    if (encoded != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        writeFrame(encoded, info)
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                !endOfStream || ++waits > 100 -> return
            }
        }
    }

    /** One encoded frame, with its ADTS header, straight to the file: nothing waits in a buffer. */
    private fun writeFrame(encoded: ByteBuffer, info: MediaCodec.BufferInfo) {
        val frame = ByteArray(Adts.HEADER_SIZE + info.size)
        Adts.header(frame.size, SAMPLE_RATE, CHANNELS).copyInto(frame)
        encoded.position(info.offset)
        encoded.limit(info.offset + info.size)
        encoded.get(frame, Adts.HEADER_SIZE, info.size)
        var done = 0
        while (done < frame.size) done += Os.write(out.fileDescriptor, frame, done, frame.size - done)
    }

    private fun trackPeak(data: ByteArray, len: Int) {
        var i = 0
        var local = peak
        while (i + 1 < len) {
            val sample = (data[i].toInt() and 0xff) or (data[i + 1].toInt() shl 8)
            val a = abs(sample)
            if (a > local) local = a
            i += 32 // sparse sampling is enough for a level meter
        }
        peak = local
    }

    /**
     * Ends the recording. Returns "durationMs;peak" if it went well, or "ERR:<message>" if it
     * didn't: what was recorded until then is in the file either way.
     */
    fun stop(): String {
        running = false
        val t = thread
        if (t != null) {
            t.join(1_500)
            if (t.isAlive) {
                // A read waiting for audio that no longer comes doesn't see [running]:
                // stopping the AudioRecord wakes it.
                synchronized(lock) { runCatching { record?.stop() } }
                t.join(3_000)
            }
            if (t.isAlive) return "ERR:the recorder didn't stop"
        }
        error?.let { return "ERR:$it" }
        val duration = SystemClock.elapsedRealtime() - startedAt
        return "$duration;$peak"
    }

    fun isRecording(): Boolean = running

    companion object {
        private const val TAG = "AacRecorder"
        const val SAMPLE_RATE = 48_000
        private const val CHANNELS = 1
        private const val CHANNEL_IN = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val BIT_RATE = 96_000
    }
}
