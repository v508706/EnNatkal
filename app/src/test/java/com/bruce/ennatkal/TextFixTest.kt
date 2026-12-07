package com.bruce.ennatkal

import com.bruce.ennatkal.stt.TextFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFixTest {

    @Test fun dictionaryReplacesWholeWordsOnly() {
        val rules = listOf("pera valur" to "Peravallur", "run" to "ran")
        assertEquals(
            "Went to Peravallur and ran 5K, running is fun",
            TextFix.applyDictionary("Went to pera valur and Run 5K, running is fun", rules),
        )
    }

    @Test fun dictionaryRespectsTamilWordBoundaries() {
        val rules = listOf("கடை" to "கடைக்கு")
        // "கடைசி" (last) must not be touched; vowel signs count as part of the word.
        assertEquals("கடைக்கு போனேன், கடைசி நாள்", TextFix.applyDictionary("கடை போனேன், கடைசி நாள்", rules))
    }

    @Test fun suggestsSingleWordFixes() {
        val s = TextFix.suggestRules("I met Lakshmi at Kolatur today", "I met Lakshmi at Kolathur today")
        assertEquals(listOf("Kolatur" to "Kolathur"), s)
    }

    @Test fun noSuggestionsWhenWordCountChanges() {
        assertTrue(TextFix.suggestRules("a b c", "a b c d").isEmpty())
    }

    @Test fun segmentsRoundTrip() {
        val segs = listOf(TextFix.Segment(0, 2500, " Hello there"), TextFix.Segment(2500, 5000, " இன்று நல்ல நாள்"))
        assertEquals(segs, TextFix.decodeSegments(TextFix.encodeSegments(segs)))
        assertEquals("Hello there இன்று நல்ல நாள்", TextFix.joinSegments(segs))
    }

    @Test fun cleansNoiseMarkers() {
        assertEquals("", TextFix.cleanSegment(" [BLANK_AUDIO]"))
        assertEquals("ok", TextFix.cleanSegment(" (Music) ok"))
    }

    @Test fun hintPromptDedupes() {
        assertEquals("Bruce, Peravallur, Kolathur", TextFix.hintPrompt("Bruce, Peravallur\nKolathur, Bruce"))
    }
}
