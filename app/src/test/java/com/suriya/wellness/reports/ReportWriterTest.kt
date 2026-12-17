package com.suriya.wellness.reports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ReportWriterTest {
    private val day = LocalDate.of(2026, 12, 16)

    private val report = DailyReport(
        date = day,
        apps = listOf(
            ReportApp("com.instagram.android", "Instagram", 63 * 60_000L, 12),
            ReportApp("com.google.android.youtube", "YouTube", 2 * 3_600_000L + 14 * 60_000L, 5),
            ReportApp("org.notes", "Notes | Drafts", 30_000L, 1),
            ReportApp("com.idle", "Idle", 0, 0),
        ),
        feeds = listOf(
            ReportFeed("com.instagram.android", "Instagram", "Instagram Reels", FeedMode.BLOCKED, scrolled = 32, blocked = 4),
            ReportFeed("com.google.android.youtube", "YouTube", "YouTube Shorts", FeedMode.COUNTED, scrolled = 15, blocked = 0),
            ReportFeed("com.facebook.katana", "Facebook", "Facebook Reels", FeedMode.BLOCKED, scrolled = 0, blocked = 0),
        ),
        timers = listOf(ReportTimer("com.google.android.youtube", "YouTube", sessionMin = 20, cooldownMin = 60)),
    )

    @Test
    fun `file is named DD-Month-YY inside the vrot folder`() {
        assertEquals("16-December-26", ReportFiles.name(day))
        assertEquals("vrot/16-December-26.md", ReportFiles.path(day))
        assertEquals("01-March-27", ReportFiles.name(LocalDate.of(2027, 3, 1)))
    }

    @Test
    fun `report has totals, restricted apps, reels per app and every app`() {
        val md = ReportWriter.markdown(report)
        assertTrue(md.startsWith("---\ndate: 2026-12-16\nscreen_time_minutes: 197\nreels_scrolled: 47\n---\n"), md)
        assertTrue(md.contains("# Screen time · Wed 16 Dec 2026"), md)
        assertTrue(md.contains("3h 17m on screen across 3 apps · 47 reels scrolled."), md)
        // Restricted: YouTube (timer), Instagram and Facebook (blocked feeds); most used first.
        assertTrue(md.contains("| YouTube | 2h 14m | 5 | 15 | 20 min sessions, 60 min cooldown |"), md)
        assertTrue(md.contains("| Instagram | 1h 3m | 12 | 32 | Instagram Reels blocked |"), md)
        assertTrue(md.contains("| Facebook | 0m | 0 | 0 | Facebook Reels blocked |"), md)
        assertTrue(md.indexOf("| YouTube | 2h 14m") < md.indexOf("| Instagram | 1h 3m"))
        // Reels per feed; feeds with nothing are left out.
        assertTrue(md.contains("| Instagram | Instagram Reels | 32 | 4 |"), md)
        assertTrue(md.contains("| YouTube | YouTube Shorts | 15 | 0 |"), md)
        assertFalse(md.contains("| Facebook | Facebook Reels |"), md)
        // All apps, pipes escaped, unused apps left out.
        assertTrue(md.contains("| Notes \\| Drafts | <1m | 1 |"), md)
        assertFalse(md.contains("| Idle |"), md)
        assertTrue(md.trimEnd().endsWith("#vrot"))
    }

    @Test
    fun `an empty day still makes a readable report`() {
        val md = ReportWriter.markdown(DailyReport(day, emptyList(), emptyList(), emptyList()))
        assertTrue(md.contains("0m on screen across 0 apps · 0 reels scrolled."), md)
        assertTrue(md.contains("No apps had a timer or a blocked feed."))
        assertTrue(md.contains("No reels or shorts scrolled."))
        assertTrue(md.contains("No screen time recorded."))
    }

    @Test
    fun durations() {
        assertEquals("0m", ReportWriter.duration(0))
        assertEquals("<1m", ReportWriter.duration(59_000))
        assertEquals("45m", ReportWriter.duration(45 * 60_000L))
        assertEquals("2h", ReportWriter.duration(2 * 3_600_000L))
        assertEquals("2h 5m", ReportWriter.duration(2 * 3_600_000L + 5 * 60_000L + 59_000))
    }

    @Test
    fun `pending days run from the start day through yesterday`() {
        val today = LocalDate.of(2026, 12, 17)
        // Just turned on: yesterday only.
        assertEquals(listOf(LocalDate.of(2026, 12, 16)), ReportDays.pending(LocalDate.of(2026, 12, 16), null, today))
        // Up to date.
        assertEquals(emptyList<LocalDate>(), ReportDays.pending(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 16), today))
        // Phone was off for three nights.
        assertEquals(
            listOf(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 16)),
            ReportDays.pending(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 13), today),
        )
        // Turned on today: nothing until tonight's day ends... except yesterday, set as the start.
        assertEquals(emptyList<LocalDate>(), ReportDays.pending(LocalDate.of(2026, 12, 17), null, today))
        // Never more than 30 days back.
        val long = ReportDays.pending(LocalDate.of(2026, 1, 1), null, today)
        assertEquals(30, long.size)
        assertEquals(LocalDate.of(2026, 12, 16), long.last())
    }

    @Test
    fun `commit messages`() {
        assertEquals("Vrot: report 2026-12-16", ReportFiles.commitMessage(listOf(day)))
        assertEquals("Vrot: reports 2026-12-14..2026-12-16", ReportFiles.commitMessage(listOf(day.minusDays(2), day.minusDays(1), day)))
    }
}
