package com.bruce.ennatkal
import com.bruce.ennatkal.stt.Chunker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
class ChunkerTest {
    @Test fun splitsAtQuietPointAndKeepsAllSamples() {
        val sr = 16000
        val out = mutableListOf<Pair<Int, Long>>()
        val c = Chunker(sr * 10) { s, off -> out += s.size to off }
        val audio = FloatArray(sr * 25) { i -> if (i in (sr * 85 / 10) until (sr * 87 / 10)) 0f else 0.5f }
        audio.toList().chunked(4096).forEach { c.add(it.toFloatArray()) }
        c.flush()
        assertEquals(sr * 25, out.sumOf { it.first })
        assertTrue(out[0].first in (sr * 85 / 10)..(sr * 87 / 10))
        assertEquals(0L, out[0].second)
        assertEquals(out[0].first * 1000L / sr, out[1].second)
    }
}
