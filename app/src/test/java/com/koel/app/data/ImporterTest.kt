package com.koel.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImporterTest {

    private val persian = RecordingName.build("2026-10-14_18-04-05", incoming = true, name = "مریم رضایی", number = "+989123456789")
    private val unknown = RecordingName.build("2026-10-15_09-30-00", incoming = false, name = null, number = null)

    @Test fun koelsOwnNamesAreRecordings() {
        assertTrue(Recordings.isRecordingName(persian))
        assertTrue(Recordings.isRecordingName(unknown))
        assertTrue("saved by Koel 0.5", Recordings.isRecordingName("2025-03-01_10-00-00__out__Bhavin_Bhai.m4a"))
    }

    @Test fun otherFilesAreNot() {
        assertFalse("another app's file", Recordings.isRecordingName("song.m4a"))
        assertFalse("wrong kind", Recordings.isRecordingName(persian.removeSuffix(".m4a") + ".mp3"))
        assertFalse("not a real date", Recordings.isRecordingName("2026-13-45_99-00-00__in__x.m4a"))
        assertFalse("hidden", Recordings.isRecordingName(".2026-10-14_18-04-05__in__x.m4a"))
        assertFalse("half-copied", Recordings.isRecordingName("$persian.part"))
        assertFalse("steps out of the folder", Recordings.isRecordingName("2026-10-14_18-04-05__in__../../x.m4a"))
    }

    @Test fun copiesOnlyWhatKoelLacks() {
        val names = listOf(persian, unknown, "song.m4a", "notes.txt")
        assertEquals(listOf(unknown), Importer.toCopy(names, have = setOf(persian)))
        assertEquals(listOf(persian, unknown), Importer.toCopy(names, have = emptySet()))
        assertEquals(emptyList<String>(), Importer.toCopy(names, have = setOf(persian, unknown)))
    }

    @Test fun eachCallOnce() {
        assertEquals(listOf(persian), Importer.toCopy(listOf(persian, persian), have = emptySet()))
    }
}
