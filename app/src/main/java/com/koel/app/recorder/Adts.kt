package com.koel.app.recorder

/**
 * ADTS: the small header in front of each AAC frame that makes the frames a stream any player
 * (and Android's MediaExtractor) can read. Each frame stands on its own, so a stream cut off
 * mid-call is still playable up to its last whole frame.
 */
object Adts {

    const val HEADER_SIZE = 7

    /** The longest frame an ADTS header can describe, header included. */
    const val MAX_FRAME = 0x1FFF

    private val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

    /** The header for one AAC-LC frame of [frameLength] bytes, header included. */
    fun header(frameLength: Int, sampleRate: Int, channels: Int): ByteArray {
        val rate = RATES.indexOf(sampleRate)
        require(rate >= 0) { "no ADTS rate index for $sampleRate Hz" }
        require(channels in 1..7) { "ADTS can't say $channels channels" }
        require(frameLength in HEADER_SIZE..MAX_FRAME) { "frame of $frameLength bytes" }
        val profile = 1 // AAC LC: audio object type 2, written minus one
        return byteArrayOf(
            0xFF.toByte(), // sync word...
            0xF1.toByte(), // ...MPEG-4, no CRC
            ((profile shl 6) or (rate shl 2) or (channels shr 2)).toByte(),
            (((channels and 3) shl 6) or (frameLength shr 11)).toByte(),
            ((frameLength shr 3) and 0xFF).toByte(),
            (((frameLength and 7) shl 5) or 0x1F).toByte(), // buffer fullness 0x7FF: variable rate
            0xFC.toByte(), // one AAC frame in this ADTS frame
        )
    }
}
