package com.bruce.ennatkal

import com.bruce.ennatkal.data.Entry
import com.bruce.ennatkal.data.TimelineLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

class TimelineLogicTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun entry(id: Long, y: Int, m: Int, d: Int, title: String = "", body: String = "") =
        Entry(
            id = id,
            createdAt = LocalDateTime.of(y, m, d, 21, 0).atZone(zone).toInstant().toEpochMilli(),
            updatedAt = 0, title = title, body = body,
        )

    @Test fun groupsByMonthNewestFirst() {
        val groups = TimelineLogic.groupByMonth(
            listOf(entry(1, 2026, 11, 3), entry(2, 2026, 12, 6), entry(3, 2026, 12, 1)), zone
        )
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)), groups.map { it.first })
        assertEquals(listOf(2L, 3L), groups[0].second.map { it.id })
    }

    @Test fun displayTitleFallsBackToFirstLine() {
        assertEquals("Ran 5K today", TimelineLogic.displayTitle(entry(1, 2026, 12, 7, body = "\n Ran 5K today \nfelt good")))
        assertEquals("இன்று", TimelineLogic.displayTitle(entry(1, 2026, 12, 7, title = " இன்று ")))
        assertEquals("Untitled", TimelineLogic.displayTitle(entry(1, 2026, 12, 7)))
    }

    @Test fun moodEmojiRange() {
        assertEquals("😄", TimelineLogic.moodEmoji(5))
        assertNull(TimelineLogic.moodEmoji(null))
        assertNull(TimelineLogic.moodEmoji(9))
    }

    @Test fun previewTruncates() {
        val p = TimelineLogic.preview(entry(1, 2026, 12, 7, body = "a ".repeat(100)), 10)
        assertEquals("a a a a a…", p)
    }

    @Test fun formatsDurations() {
        assertEquals("0:00", TimelineLogic.formatDuration(0))
        assertEquals("1:15", TimelineLogic.formatDuration(75_000))
        assertEquals("1:02:05", TimelineLogic.formatDuration(3_725_000))
    }

    @Test fun voiceOnlyEntryTitle() {
        assertEquals("Voice note", TimelineLogic.displayTitle(entry(1, 2026, 12, 7), hasVoice = true))
    }
}
