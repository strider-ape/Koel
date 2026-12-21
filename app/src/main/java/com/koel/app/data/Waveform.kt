package com.koel.app.data

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A recording's loudness over time, for drawing its waveform: one level (0-255) for every
 * [BUCKET_MS] of audio. It is worked out once by decoding the file and then kept in the
 * cache folder, so it works for every recording, old ones included.
 */
object Waveform {

    const val BUCKET_MS = 100

    /** Quieter than this many dB below full scale draws as silence. */
    private const val FLOOR_DB = 48f

    private val HEADER = byteArrayOf('K'.code.toByte(), 'W'.code.toByte(), 'V'.code.toByte(), 1)
    private const val TAG = "Waveform"

    /** A peak (0..1 of full scale) on a 0-255 scale that follows the ear, not the raw sample. */
    fun level(peak: Float): Int {
        if (peak <= 0f) return 0
        val db = 20f * log10(peak.coerceAtMost(1f))
        return (((db + FLOOR_DB) / FLOOR_DB).coerceIn(0f, 1f) * 255f).roundToInt()
    }

    /**
     * [count] bars from [levels]: each bar is the average level of its stretch of the call
     * (so the pauses in a long call still show), scaled so the highest bar is 1. A quiet
     * call still shows its shape.
     */
    fun bars(levels: ByteArray, count: Int): FloatArray {
        if (count <= 0) return FloatArray(0)
        val out = FloatArray(count)
        if (levels.isEmpty()) return out
        for (i in 0 until count) {
            val from = (i.toLong() * levels.size / count).toInt()
            val to = max(from + 1, ((i + 1).toLong() * levels.size / count).toInt())
            var sum = 0
            for (j in from until to) sum += levels[j].toInt() and 0xFF
            out[i] = sum.toFloat() / (to - from)
        }
        val top = out.max()
        if (top > 0f) for (i in out.indices) out[i] /= top
        return out
    }

    /** Collects samples (-1..1) into one level per [samplesPerBucket] samples. */
    class Meter(var samplesPerBucket: Int) {
        private val out = ByteArrayOutputStream()
        private var peak = 0f
        private var n = 0

        fun add(sample: Float) {
            val a = abs(sample)
            if (a > peak) peak = a
            if (++n >= samplesPerBucket) flush()
        }

        private fun flush() {
            out.write(level(peak))
            peak = 0f
            n = 0
        }

        fun finish(): ByteArray {
            if (n > 0) flush()
            return out.toByteArray()
        }
    }

    private fun samplesPerBucket(format: MediaFormat): Int {
        val rate = format.getIntOr(MediaFormat.KEY_SAMPLE_RATE, 48_000)
        val channels = format.getIntOr(MediaFormat.KEY_CHANNEL_COUNT, 1)
        return max(1, rate * channels * BUCKET_MS / 1000)
    }

    private fun MediaFormat.getIntOr(key: String, fallback: Int) =
        if (containsKey(key)) getInteger(key) else fallback

    /**
     * Decodes [file] and measures it. Null if it can't be decoded (damaged, or still being
     * recorded). Stops early, returning null, once [keepGoing] says so.
     */
    fun measure(file: File, keepGoing: () -> Boolean = { true }): ByteArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val meter = Meter(samplesPerBucket(format))
            var floatPcm = false
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var idle = 0
            while (keepGoing()) {
                if (!inputDone) {
                    val i = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (i >= 0) {
                        val size = extractor.readSampleData(decoder.getInputBuffer(i)!!, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    o >= 0 -> {
                        idle = 0
                        val buf = decoder.getOutputBuffer(o)
                        if (buf != null && info.size > 0) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            buf.order(ByteOrder.nativeOrder())
                            if (floatPcm) {
                                val fb = buf.asFloatBuffer()
                                while (fb.hasRemaining()) meter.add(fb.get())
                            } else {
                                val sb = buf.asShortBuffer()
                                while (sb.hasRemaining()) meter.add(sb.get() / 32768f)
                            }
                        }
                        decoder.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return meter.finish()
                    }
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = decoder.outputFormat
                        meter.samplesPerBucket = samplesPerBucket(out)
                        floatPcm = out.getIntOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) ==
                            AudioFormat.ENCODING_PCM_FLOAT
                    }
                    // Some decoders never flag the end: once all input is in and nothing comes
                    // out for a second, take what there is.
                    inputDone && ++idle > 100 -> return meter.finish()
                }
            }
            return null
        } catch (e: Exception) {
            Log.w(TAG, "can't measure ${file.name}: $e")
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private const val TIMEOUT_US = 10_000L

    // --- Cache ---

    /** Names a file's waveform after the file's name, size and time, so any change shows. */
    fun key(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("${file.name}|${file.length()}|${file.lastModified()}".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Saves [levels] to [target]. False if it can't (storage full, or the folder can't be made):
     * the waveform is then just measured again the next time it is shown.
     */
    fun write(target: File, levels: ByteArray): Boolean {
        val tmp = File(target.parentFile, target.name + ".tmp")
        return try {
            target.parentFile?.mkdirs()
            tmp.writeBytes(HEADER + levels)
            tmp.renameTo(target) || false.also { tmp.delete() }
        } catch (e: Exception) {
            tmp.delete()
            false
        }
    }

    /** The levels saved in [source], or null if there are none or they aren't Koel's. */
    fun read(source: File): ByteArray? {
        val bytes = runCatching { source.readBytes() }.getOrNull() ?: return null
        if (bytes.size < HEADER.size || !bytes.copyOfRange(0, HEADER.size).contentEquals(HEADER)) return null
        return bytes.copyOfRange(HEADER.size, bytes.size)
    }

    /** Deletes saved waveforms of recordings that are gone or have changed. */
    fun prune(dir: File, keep: Set<String>) {
        dir.listFiles()?.forEach { f ->
            if (f.nameWithoutExtension !in keep) f.delete()
        }
    }

    fun cacheDir(context: Context) = File(context.cacheDir, "waveforms")

    private val memory = object : LinkedHashMap<String, ByteArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?) = size > 300
    }

    /** One file at a time: decoding is heavy, and the tiles on screen ask first. */
    private val worker = Dispatchers.IO.limitedParallelism(1)

    /** The waveform of [file]: from memory, from the cache folder, or measured now. */
    suspend fun load(context: Context, file: File): ByteArray? = withContext(Dispatchers.IO) {
        val key = key(file)
        synchronized(memory) { memory[key] }?.let { return@withContext it }
        withContext(worker) {
            synchronized(memory) { memory[key] }?.let { return@withContext it }
            val saved = File(cacheDir(context), "$key.wave")
            val ctx = currentCoroutineContext()
            val levels = read(saved) ?: measure(file) { ctx.isActive }?.also {
                if (!write(saved, it)) Log.w(TAG, "can't save the waveform of ${file.name}")
            }
            levels?.also { synchronized(memory) { memory[key] = it } }
        }
    }
}
