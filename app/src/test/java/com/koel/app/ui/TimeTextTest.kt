package com.koel.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class TimeTextTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val en = Locale.UK
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2026, 12, 14, 18, 30) // a Monday

    private fun label(t: Long, use24h: Boolean = true) = TimeText.whenLabel(t, now, use24h, zone, en)

    @Test fun durations() {
        assertEquals("0:00", TimeText.duration(0, en))
        assertEquals("0:12", TimeText.duration(12_034, en))
        assertEquals("0:13", TimeText.duration(12_500, en)) // rounds to the nearest second
        assertEquals("4:12", TimeText.duration(252_000, en))
        assertEquals("23:18", TimeText.duration(1_398_000, en))
        assertEquals("1:02:03", TimeText.duration(3_723_000, en))
        assertEquals("0:00", TimeText.duration(-5, en))
    }

    @Test fun totals() {
        assertEquals("45 s", TimeText.total(45_000, en))
        assertEquals("48 m", TimeText.total(48 * 60_000L + 59_000, en))
        assertEquals("3 h 12 m", TimeText.total((3 * 60 + 12) * 60_000L, en))
        assertEquals("1 call · 0 s", TimeText.summary(1, 0, en))
        assertEquals("27 calls · 3 h 12 m", TimeText.summary(27, (3 * 60 + 12) * 60_000L, en))
        assertEquals("0 calls", TimeText.summary(0, 0, en))
    }

    @Test fun todayAndYesterday() {
        assertEquals("Today 18:04", label(at(2026, 12, 14, 18, 4)))
        assertEquals("Today 00:01", label(at(2026, 12, 14, 0, 1)))
        assertEquals("Yesterday 23:59", label(at(2026, 12, 13, 23, 59)))
        val twelve = label(at(2026, 12, 14, 18, 4), use24h = false)
        assertTrue(twelve, twelve.startsWith("Today 6:04 ") && twelve.lowercase(en).endsWith("pm"))
    }

    @Test fun thisWeekShowsTheDay() {
        assertEquals("Sat 21:15", label(at(2026, 12, 12, 21, 15)))
        assertEquals("Tue 09:00", label(at(2026, 12, 8, 9, 0)))
    }

    @Test fun olderShowsTheDate() {
        assertEquals("7 Dec", label(at(2026, 12, 7, 9, 0)))
        assertEquals("12 Oct", label(at(2026, 10, 12, 23, 27)))
        assertEquals("31 Dec 2025", label(at(2025, 12, 31, 10, 0)))
        assertEquals("future clock skew shows a date", "15 Dec", label(at(2026, 12, 15, 9, 0)))
    }

    @Test fun localDigits() {
        val fa = Locale.forLanguageTag("fa")
        // Persian users get Persian digits, the same way the rest of their phone shows them.
        assertEquals("۴:۱۲", TimeText.duration(252_000, fa))
    }

    @Test fun dayHeadings() {
        assertEquals("Today", CallText.day(at(2026, 12, 14, 0, 5), now, zone, en))
        assertEquals("Yesterday", CallText.day(at(2026, 12, 13, 23, 59), now, zone, en))
        assertEquals("Thursday", CallText.day(at(2026, 12, 10, 9, 0), now, zone, en))
        assertEquals("Tuesday", CallText.day(at(2026, 12, 8, 9, 0), now, zone, en)) // 6 days back
        assertEquals("7 December", CallText.day(at(2026, 12, 7, 9, 0), now, zone, en)) // a week back
        assertEquals("31 December 2025", CallText.day(at(2025, 12, 31, 9, 0), now, zone, en))
    }

    @Test fun clockFollowsThePhoneSetting() {
        val t = at(2026, 12, 14, 18, 4)
        assertEquals("18:04", CallText.clock(t, true, zone, en))
        assertEquals("6:04 pm", CallText.clock(t, false, zone, en).lowercase(en))
    }

    @Test fun speedLabels() {
        assertEquals("1×", CallText.speed(1f))
        assertEquals("2×", CallText.speed(2f))
        assertEquals("1.25×", CallText.speed(1.25f))
        assertEquals("0.75×", CallText.speed(0.75f))
    }

    @Test fun initialsKeepWholeLetters() {
        assertEquals("B", CallText.initial("bhavin", en))
        assertEquals("م", CallText.initial("مریم", en))
        assertEquals("ભા", CallText.initial("ભાવિન", en)) // consonant and its vowel sign stay together
        assertEquals("😀", CallText.initial(" 😀 Joe", en))
        assertEquals(null, CallText.initial("  ", en))
        assertEquals(null, CallText.initial(null, en))
    }
}
