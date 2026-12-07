package com.bruce.ennatkal.data

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** Pure helpers (unit-tested on the JVM). */
object TimelineLogic {
    val MOODS = listOf("😞", "🙁", "😐", "🙂", "😄")

    fun moodEmoji(mood: Int?): String? = mood?.takeIf { it in 1..5 }?.let { MOODS[it - 1] }

    /** Entries newest-first, grouped by month, months newest-first. */
    fun groupByMonth(entries: List<Entry>, zone: ZoneId): List<Pair<YearMonth, List<Entry>>> =
        entries.sortedByDescending { it.createdAt }
            .groupBy { YearMonth.from(Instant.ofEpochMilli(it.createdAt).atZone(zone)) }
            .toList()
            .sortedByDescending { it.first }

    /** Title shown in lists: explicit title, else first line of the body, else a placeholder. */
    fun displayTitle(entry: Entry, hasVoice: Boolean = false, transcript: String = ""): String =
        entry.title.trim().ifEmpty {
            (entry.body.lineSequence() + transcript.lineSequence()).map { it.trim() }.firstOrNull { it.isNotEmpty() }
                ?.let { if (it.length > 60) it.take(60).trimEnd() + "…" else it }
                ?: if (hasVoice) "Voice note" else "Untitled"
        }

    /** 75_000 -> "1:15", 3_725_000 -> "1:02:05". */
    fun formatDuration(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun preview(entry: Entry, maxChars: Int = 120, transcript: String = ""): String {
        val text = entry.body.ifBlank { transcript }.replace(Regex("\\s+"), " ").trim()
        return if (text.length <= maxChars) text else text.take(maxChars).trimEnd() + "…"
    }
}
