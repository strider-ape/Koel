package com.koel.app.recorder

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** The frame headers that keep a recording playable if the recorder is killed mid-call. */
class AdtsTest {

    private fun Byte.u() = toInt() and 0xFF

    @Test fun headerForKoelsFormat() {
        // AAC-LC, 48 kHz, mono, a frame of 0x123 bytes.
        val expected = byteArrayOf(0xFF.toByte(), 0xF1.toByte(), 0x4C, 0x40, 0x24, 0x7F, 0xFC.toByte())
        assertArrayEquals(expected, Adts.header(0x123, 48_000, 1))
    }

    @Test fun everyFrameLengthReadsBack() {
        for (len in listOf(Adts.HEADER_SIZE, 100, 263, 768, 2048, Adts.MAX_FRAME)) {
            val h = Adts.header(len, 48_000, 1)
            val back = ((h[3].u() and 3) shl 11) or (h[4].u() shl 3) or (h[5].u() shr 5)
            assertEquals(len, back)
            assertEquals("sync word", 0xFFF, (h[0].u() shl 4) or (h[1].u() shr 4))
        }
    }

    @Test fun rateAndChannelsAreWhereReadersLook() {
        val h = Adts.header(300, 44_100, 2)
        assertEquals("LC", 1, h[2].u() shr 6)
        assertEquals("44.1 kHz", 4, (h[2].u() shr 2) and 0xF)
        assertEquals("stereo", 2, ((h[2].u() and 1) shl 2) or (h[3].u() shr 6))
    }

    @Test(expected = IllegalArgumentException::class)
    fun aFrameTooLongIsRefused() {
        Adts.header(Adts.MAX_FRAME + 1, 48_000, 1)
    }
}
