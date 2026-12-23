package com.bruce.ennatkal.audio

/** Minimal AAC-ADTS header walker (pure logic, unit-tested). */
object AdtsInfo {
    private val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

    /** Duration in ms of the complete frames in [data]; a truncated last frame is ignored. */
    fun durationMs(data: ByteArray): Long {
        var pos = 0
        var frames = 0L
        var rate = 0
        while (pos + 7 <= data.size) {
            val b0 = data[pos].toInt() and 0xFF
            val b1 = data[pos + 1].toInt() and 0xFF
            if (b0 != 0xFF || (b1 and 0xF0) != 0xF0) { pos++; continue } // resync
            val b2 = data[pos + 2].toInt() and 0xFF
            val b3 = data[pos + 3].toInt() and 0xFF
            val b4 = data[pos + 4].toInt() and 0xFF
            val b5 = data[pos + 5].toInt() and 0xFF
            val b6 = data[pos + 6].toInt() and 0xFF
            val rateIdx = (b2 shr 2) and 0x0F
            val len = ((b3 and 0x03) shl 11) or (b4 shl 3) or (b5 shr 5)
            val blocks = (b6 and 0x03) + 1
            if (rateIdx >= RATES.size || len < 7) { pos++; continue }
            if (pos + len > data.size) break
            rate = RATES[rateIdx]
            frames += blocks
            pos += len
        }
        return if (rate == 0) 0 else frames * 1024 * 1000 / rate
    }
}
