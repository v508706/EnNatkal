package com.bruce.ennatkal.stt

/** Pure text helpers for transcripts (unit-tested on the JVM). */
object TextFix {

    data class Segment(val startMs: Long, val endMs: Long, val text: String)

    // A "word character" includes Tamil vowel signs (\p{M}), so "கடை" never matches inside "கடைசி".
    private const val W = "[\\p{L}\\p{M}\\p{N}]"

    /** Whole-word, case-insensitive replacement of each wrong → right pair. */
    fun applyDictionary(text: String, rules: List<Pair<String, String>>): String {
        var out = text
        for ((wrong, right) in rules) {
            val w = wrong.trim()
            if (w.isEmpty()) continue
            val re = Regex("(?<!$W)" + Regex.escape(w) + "(?!$W)", setOf(RegexOption.IGNORE_CASE))
            out = re.replace(out) { right.trim() }
        }
        return out
    }

    /**
     * When the user corrects a transcript, find simple one-word fixes to offer as
     * auto-correct rules. Only works when the word count is unchanged (pure substitutions).
     */
    fun suggestRules(machine: String, edited: String, max: Int = 5): List<Pair<String, String>> {
        val a = words(machine)
        val b = words(edited)
        if (a.size != b.size || a.isEmpty()) return emptyList()
        return a.indices
            .filter { !a[it].equals(b[it], ignoreCase = true) }
            .map { a[it] to b[it] }
            .distinctBy { it.first.lowercase() }
            .take(max)
    }

    private fun words(s: String): List<String> =
        s.split(Regex("\\s+")).map { it.trim('.', ',', '!', '?', ';', ':', '"', '\'', '(', ')') }
            .filter { it.isNotEmpty() }

    fun encodeSegments(segments: List<Segment>): String =
        segments.joinToString("\n") { s ->
            "${s.startMs}\t${s.endMs}\t" + s.text.replace('\t', ' ').replace('\n', ' ')
        }

    fun decodeSegments(encoded: String): List<Segment> =
        encoded.lineSequence().mapNotNull { line ->
            val parts = line.split('\t', limit = 3)
            if (parts.size < 3) return@mapNotNull null
            val start = parts[0].toLongOrNull() ?: return@mapNotNull null
            val end = parts[1].toLongOrNull() ?: return@mapNotNull null
            Segment(start, end, parts[2])
        }.toList()

    /** Joins segments into readable text: trims Whisper's leading spaces and drops noise markers. */
    fun joinSegments(segments: List<Segment>): String =
        segments.map { cleanSegment(it.text) }.filter { it.isNotEmpty() }.joinToString(" ")

    /** Whisper emits markers like "[BLANK_AUDIO]" or "(music)" for non-speech. */
    fun cleanSegment(s: String): String =
        s.replace(Regex("\\[[A-Z_ ]+]"), "").replace(Regex("\\((?:music|noise|silence)\\)", RegexOption.IGNORE_CASE), "")
            .trim()

    /** Hint words → Whisper initial prompt. Keeps it short: the prompt shares the 224-token window. */
    fun hintPrompt(hints: String, maxChars: Int = 400): String =
        hints.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .joinToString(", ").take(maxChars)
}
