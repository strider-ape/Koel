package com.koel.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.pow

class WaveformTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun db(d: Float) = 10f.pow(d / 20f)

    @Test fun levelsFollowLoudnessNotRawSamples() {
        assertEquals(0, Waveform.level(0f))
        assertEquals(255, Waveform.level(1f))
        assertEquals(255, Waveform.level(1.5f)) // clipped audio is still the top
        assertEquals(0, Waveform.level(db(-60f))) // below the floor: silence
        assertEquals(128f, Waveform.level(db(-24f)).toFloat(), 1f) // halfway in dB is halfway up
        // A quiet voice at a tenth of full scale (-20 dB) still draws more than halfway up.
        assertTrue(Waveform.level(0.1f) in 140..160)
    }

    @Test fun meterGivesOneLevelPerBucketAndKeepsTheTail() {
        val meter = Waveform.Meter(samplesPerBucket = 4)
        listOf(0.1f, -1f, 0.2f, 0f, 0f, 0f, 0f, 0f, 0.5f, -0.5f).forEach(meter::add)
        val levels = meter.finish()
        assertEquals(3, levels.size) // 4 + 4 + 2 samples
        assertEquals(255, levels[0].toInt() and 0xFF) // a negative peak counts as loud
        assertEquals(0, levels[1].toInt() and 0xFF)
        assertEquals(Waveform.level(0.5f), levels[2].toInt() and 0xFF)
    }

    @Test fun barsAverageEachStretchAndScaleToTheHighest() {
        val levels = byteArrayOf(10, 50, 20, 100, 0, 0)
        assertArrayEquals(floatArrayOf(0.5f, 1f, 0f), Waveform.bars(levels, 3), 0.0001f)
    }

    @Test fun pausesInALongCallStillShow() {
        // Talk, then a long pause with one click in it: the pause must not look like talk.
        val levels = ByteArray(20) { 200.toByte() } + ByteArray(20).also { it[5] = 200.toByte() }
        val bars = Waveform.bars(levels, 2)
        assertEquals(1f, bars[0], 0f)
        assertTrue(bars[1] < 0.1f)
    }

    @Test fun moreBarsThanLevelsRepeatsLevels() {
        val bars = Waveform.bars(byteArrayOf(0, 100), 4)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 1f), bars, 0.0001f)
    }

    @Test fun silenceAndEmptyGiveFlatBars() {
        assertArrayEquals(FloatArray(5), Waveform.bars(ByteArray(40), 5), 0f)
        assertArrayEquals(FloatArray(3), Waveform.bars(ByteArray(0), 3), 0f)
        assertEquals(0, Waveform.bars(byteArrayOf(1, 2), 0).size)
    }

    @Test fun levelsAbove127SurviveTheByteArray() {
        val loud = byteArrayOf(Waveform.level(1f).toByte(), Waveform.level(0.01f).toByte())
        val bars = Waveform.bars(loud, 2)
        assertEquals(1f, bars[0], 0f)
        assertTrue(bars[1] < 1f)
    }

    @Test fun savedLevelsReadBackAndForeignFilesDoNot() {
        val f = File(tmp.root, "waveforms/a.wave")
        val levels = ByteArray(1000) { (it % 256).toByte() }
        assertTrue(Waveform.write(f, levels))
        assertArrayEquals(levels, Waveform.read(f))
        assertNull(Waveform.read(File(tmp.root, "missing.wave")))
        assertNull(Waveform.read(File(tmp.root, "junk.wave").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }))
        assertNull(Waveform.read(File(tmp.root, "short.wave").apply { writeBytes(byteArrayOf(1)) }))
    }

    @Test fun keyChangesWhenTheRecordingChanges() {
        val f = tmp.newFile("2026-12-14_09-00-00__in__A__unknown.m4a").apply { writeText("x") }
        val before = Waveform.key(f)
        assertEquals(before, Waveform.key(f))
        f.appendText("more")
        assertNotEquals(before, Waveform.key(f))
    }

    @Test fun pruneKeepsOnlyWaveformsOfListedRecordings() {
        val dir = tmp.newFolder("waveforms")
        Waveform.write(File(dir, "keep.wave"), byteArrayOf(1))
        Waveform.write(File(dir, "gone.wave"), byteArrayOf(1))
        Waveform.prune(dir, setOf("keep"))
        assertEquals(listOf("keep.wave"), dir.list()!!.toList())
    }

    @Test fun undecodableFileHasNoWaveform() {
        // MediaExtractor isn't there in unit tests either way: what matters is null, not a crash.
        val f = tmp.newFile("broken.m4a").apply { writeText("not audio") }
        assertNull(runCatching { Waveform.measure(f) }.getOrNull())
    }

    @Test fun aCacheThatCantBeWrittenIsNotACrash() {
        // Storage full, or the cache folder can't be made: opening the Library crashed.
        val notAFolder = tmp.newFile("waveforms")
        assertFalse(Waveform.write(File(notAFolder, "abc.wave"), byteArrayOf(1, 2, 3)))
        assertTrue(notAFolder.isFile)
    }
}
