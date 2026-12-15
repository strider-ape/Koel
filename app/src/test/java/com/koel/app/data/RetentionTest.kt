package com.koel.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RetentionTest {

    @get:Rule val tmp = TemporaryFolder()

    private val day = 24L * 60 * 60 * 1000

    private fun file(dir: File, stamp: String, name: String = "Asha") =
        File(dir, RecordingName.build(stamp, incoming = true, name = name, number = "+919876543210"))
            .apply { writeBytes(ByteArray(64) { 1 }) }

    private fun rec(startedAt: Long, file: String = "$startedAt.m4a") =
        Recording(File(file), "Asha", null, incoming = true, startedAt = startedAt, durationMs = null)

    @Test fun neverDeletesNothing() {
        val old = rec(0)
        assertEquals(emptyList<Recording>(), Retention.expired(listOf(old), KeepFor.FOREVER, now = 1000 * day, starred = emptySet()))
    }

    @Test fun deletesOnlyCallsOlderThanTheChoice() {
        val now = 400 * day
        val week = rec(now - 7 * day)
        val twoMonths = rec(now - 60 * day)
        val twoYears = rec(now - 730 * day)
        val all = listOf(week, twoMonths, twoYears)
        assertEquals(listOf(twoMonths, twoYears), Retention.expired(all, KeepFor.MONTH, now, emptySet()))
        assertEquals(listOf(twoYears), Retention.expired(all, KeepFor.THREE_MONTHS, now, emptySet()))
        assertEquals(listOf(twoYears), Retention.expired(all, KeepFor.YEAR, now, emptySet()))
    }

    @Test fun exactlyAtTheLimitIsKept() {
        val now = 100 * day
        assertTrue(Retention.expired(listOf(rec(now - 30 * day)), KeepFor.MONTH, now, emptySet()).isEmpty())
        assertEquals(1, Retention.expired(listOf(rec(now - 30 * day - 1)), KeepFor.MONTH, now, emptySet()).size)
    }

    @Test fun starredCallsAreAlwaysKept() {
        val now = 1000 * day
        val starred = rec(0, "starred.m4a")
        val plain = rec(0, "plain.m4a")
        assertEquals(listOf(plain), Retention.expired(listOf(starred, plain), KeepFor.MONTH, now, setOf("starred.m4a")))
    }

    @Test fun deletesTheFilesOnDisk() {
        val dir = tmp.newFolder("recordings")
        val old = file(dir, "2025-01-10_09-00-00")
        val kept = file(dir, "2025-01-11_09-00-00", name = "Kept")
        val recent = file(dir, "2025-06-01_09-00-00")
        val now = Recordings.startedAt(recent) + day

        val gone = Retention.deleteIn(dir, KeepFor.MONTH, now, starred = setOf(kept.name))

        assertEquals(listOf(old), gone)
        assertFalse(old.exists())
        assertTrue("starred", kept.exists())
        assertTrue("recent", recent.exists())
    }

    @Test fun unknownSettingKeepsEverything() {
        assertEquals(KeepFor.FOREVER, KeepFor.of(0))
        assertEquals(KeepFor.FOREVER, KeepFor.of(7))
        assertEquals(KeepFor.MONTH, KeepFor.of(30))
        assertEquals(KeepFor.YEAR, KeepFor.of(365))
    }
}
