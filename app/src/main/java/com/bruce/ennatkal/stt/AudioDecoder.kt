package com.bruce.ennatkal.stt

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import java.nio.ByteOrder

/**
 * Decodes an (encrypted-on-disk) voice clip to 16 kHz mono float PCM, entirely in memory,
 * and hands it over in chunks of about [chunkSeconds] seconds, split at the quietest moment
 * near the end of each chunk so words aren't cut in half.
 */
class AudioDecoder(private val chunkSeconds: Int = 300) {

    fun decode(source: MediaDataSource, onChunk: (samples: FloatArray, offsetMs: Long) -> Unit) {
        val extractor = MediaExtractor()
        extractor.setDataSource(source)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: run { extractor.release(); error("No audio track") }
        extractor.selectTrack(track)
        val inFormat = extractor.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(inFormat, null, null, 0)
        codec.start()

        var sampleRate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var floatPcm = false
        val chunker = Chunker(SR * chunkSeconds, onChunk)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIdx >= 0 -> {
                        if (info.size > 0) {
                            val buf = codec.getOutputBuffer(outIdx)!!.order(ByteOrder.nativeOrder())
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val mono = if (floatPcm) {
                                val fb = buf.asFloatBuffer()
                                val frames = fb.remaining() / channels
                                FloatArray(frames) { i -> var s = 0f; for (c in 0 until channels) s += fb.get(i * channels + c); s / channels }
                            } else {
                                val sb = buf.asShortBuffer()
                                val frames = sb.remaining() / channels
                                FloatArray(frames) { i -> var s = 0f; for (c in 0 until channels) s += sb.get(i * channels + c); s / channels / 32768f }
                            }
                            chunker.add(resample(mono, sampleRate))
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            chunker.flush()
        } finally {
            codec.stop()
            codec.release()
            extractor.release()
        }
    }

    companion object {
        const val SR = 16_000

        /** Linear-interpolation resampler (only used if a decoder outputs a rate other than 16 kHz). */
        fun resample(input: FloatArray, fromRate: Int): FloatArray {
            if (fromRate == SR || input.isEmpty()) return input
            val outLen = (input.size.toLong() * SR / fromRate).toInt()
            val ratio = fromRate.toDouble() / SR
            return FloatArray(outLen) { i ->
                val pos = i * ratio
                val j = pos.toInt()
                val frac = (pos - j).toFloat()
                val a = input[j.coerceAtMost(input.size - 1)]
                val b = input[(j + 1).coerceAtMost(input.size - 1)]
                a + (b - a) * frac
            }
        }
    }
}

/** Collects samples and emits chunks split at a quiet point (pure logic, unit-tested). */
class Chunker(
    private val chunkSamples: Int,
    private val onChunk: (FloatArray, Long) -> Unit,
) {
    private var buf = FloatArray(chunkSamples + AudioDecoder.SR * 4)
    private var len = 0
    private var emittedSamples = 0L

    fun add(samples: FloatArray) {
        var i = 0
        while (i < samples.size) {
            if (len == buf.size) buf = buf.copyOf(buf.size * 2)
            val n = minOf(samples.size - i, buf.size - len)
            System.arraycopy(samples, i, buf, len, n)
            len += n
            i += n
            while (len >= chunkSamples) emit(splitPoint())
        }
    }

    fun flush() {
        if (len > AudioDecoder.SR / 4) emit(len) // ignore < 0.25 s of trailing audio
        len = 0
    }

    /** Quietest 100 ms window in the last 3 s of the chunk. */
    private fun splitPoint(): Int {
        val win = AudioDecoder.SR / 10
        val from = (chunkSamples - AudioDecoder.SR * 3).coerceAtLeast(win)
        var best = chunkSamples
        var bestEnergy = Double.MAX_VALUE
        var start = from
        while (start + win <= chunkSamples) {
            var e = 0.0
            for (k in start until start + win) e += buf[k] * buf[k]
            if (e < bestEnergy) { bestEnergy = e; best = start + win / 2 }
            start += win
        }
        return best
    }

    private fun emit(n: Int) {
        val out = buf.copyOfRange(0, n)
        onChunk(out, emittedSamples * 1000 / AudioDecoder.SR)
        emittedSamples += n
        System.arraycopy(buf, n, buf, 0, len - n)
        len -= n
    }
}
