package com.koel.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Real files on disk: the same steps CallRecorderService takes for a call. */
class RecordingsFileTest {

    @get:Rule val tmp = TemporaryFolder()

    /** Stands in for the AAC-to-m4a step, which needs Android's media classes. */
    private val copy: (File, File) -> Boolean = { src, dst -> src.copyTo(dst, overwrite = true); true }

    /** Start of a call: working file, audio written, then saved and named from the call log. */
    private fun recordCall(dir: File, info: CallInfo?): File {
        val part = Recordings.newPartIn(dir, incoming = true)
        part.writeBytes(ByteArray(2048) { 1 })
        return Recordings.finalize(part, info, copy)!!
    }

    @Test fun issue1PersianContactIsSavedAndListedCorrectly() {
        val dir = tmp.newFolder("recordings")
        val saved = recordCall(dir, CallInfo("+98 912 345 6789", "علی رضایی", incoming = true))

        assertTrue(saved.exists())
        assertTrue("file name: ${saved.name}", saved.name.contains("علی رضایی"))
        assertEquals(2048, saved.length())

        val listed = Recordings.listIn(dir).single()
        assertEquals("علی رضایی", listed.displayName)
        assertEquals("+989123456789", listed.number)
        assertTrue(listed.incoming)
    }

    @Test fun everyScriptSurvivesTheDisk() {
        val names = listOf(
            "علی رضایی", "مهدی‌زاده", "محمد عبدالله", "દીપ ગિરિ", "ક્ષિતિજ", "राजेश कुमार",
            "王小明", "김민수", "Дмитрий", "שרה כהן", "Mom ❤️", "John Smith",
        )
        for ((i, name) in names.withIndex()) {
            val dir = tmp.newFolder("d$i")
            recordCall(dir, CallInfo("12345", name, incoming = false))
            val r = Recordings.listIn(dir).single()
            assertEquals(name, r.displayName)
            assertFalse(r.incoming)
        }
    }

    @Test fun longestNamesCanBeCreatedOnDisk() {
        val dir = tmp.newFolder("long")
        val huge = listOf(
            "ગિરિરાજ ".repeat(80), "مهدی‌زاده ".repeat(80), "𝔸".repeat(300),
            "👨‍👩‍👧".repeat(80),
        )
        for ((i, name) in huge.withIndex()) {
            val sub = File(dir, "$i").apply { mkdirs() }
            val saved = recordCall(sub, CallInfo("+" + "9".repeat(60), name, incoming = true))
            assertTrue("renamed: ${saved.name}", saved.name.contains("__in__") && !saved.name.contains("unknown"))
            assertTrue(RecordingName.utf8Length(saved.name) <= 255)
            val r = Recordings.listIn(sub).single()
            assertTrue(name.trim().startsWith(r.displayName))
        }
    }

    @Test fun unknownCallerKeepsNumber() {
        val dir = tmp.newFolder("rec")
        recordCall(dir, CallInfo("+91 98765 43210", null, incoming = true))
        val r = Recordings.listIn(dir).single()
        assertNull(r.name)
        assertEquals("+919876543210", r.displayName)
    }

    @Test fun noCallLogStillSavesTheCall() {
        val dir = tmp.newFolder("rec")
        val saved = recordCall(dir, null)
        assertTrue(saved.name.endsWith("__in__unknown.m4a"))
        assertEquals("Unknown", Recordings.listIn(dir).single().displayName)
        assertTrue(Recordings.partsIn(dir).isEmpty())
    }

    @Test fun aCallBeingRecordedIsNotListed() {
        // It showed as an "Unknown" call that couldn't be played, and deleting it lost the recording.
        val dir = tmp.newFolder("rec")
        val part = Recordings.newPartIn(dir, incoming = true).apply { writeBytes(ByteArray(100) { 1 }) }
        assertTrue(Recordings.listIn(dir).isEmpty())
        assertEquals(listOf(part), Recordings.partsIn(dir))
        assertFalse(Recordings.isRecordingName(part.name))
    }

    @Test fun finalizeNeverOverwritesAnotherRecording() {
        val dir = tmp.newFolder("rec")
        val info = CallInfo("123", "علی", incoming = true)
        val first = Recordings.finalize(File(dir, "2026-12-14_10-00-00__in__unknown.recording").apply { writeText("first") }, info, copy)!!
        val second = Recordings.finalize(File(dir, "2026-12-14_10-00-00__in__unknown.recording").apply { writeText("second") }, info, copy)!!
        assertEquals("first", first.readText())
        assertEquals("second", second.readText())
        assertEquals("2026-12-14_10-00-00", first.name.substringBefore("__"))
        assertEquals("a second later", "2026-12-14_10-00-01", second.name.substringBefore("__"))
        assertEquals(2, Recordings.listIn(dir).size)
        assertTrue(Recordings.partsIn(dir).isEmpty())
    }

    @Test fun aPartThatCantBeConvertedIsKeptForLater() {
        val dir = tmp.newFolder("rec")
        val part = File(dir, "2026-12-14_10-00-00__in__unknown.recording").apply { writeText("audio") }
        assertNull(Recordings.finalize(part, null) { _, dst -> dst.writeText("half"); false })
        assertTrue(part.exists())
        assertEquals(listOf(part), dir.listFiles()!!.toList())
    }

    @Test fun anEmptyPartIsNotACall() {
        val dir = tmp.newFolder("rec")
        val part = File(dir, "2026-12-14_10-00-00__in__unknown.recording").apply { createNewFile() }
        assertNull(Recordings.finalize(part, null, copy))
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun aSavedCallKeepsTheTimeItStarted() {
        val dir = tmp.newFolder("rec")
        val part = File(dir, "2026-12-14_10-00-00__in__unknown.recording").apply { writeText("audio") }
        val saved = Recordings.finalize(part, CallInfo("+98 912 111 2233", "مریم", incoming = false), copy)!!
        assertEquals("2026-12-14_10-00-00__out__مریم__+989121112233.m4a", saved.name)
    }

    @Test fun oldRecordingsStillList() {
        val dir = tmp.newFolder("rec")
        File(dir, "2026-10-12_09-15-00__in__John_Smith.m4a").writeText("x")
        File(dir, "2026-10-12_09-20-00__out__+919876543210.m4a").writeText("x")
        val byName = Recordings.listIn(dir).associateBy { it.displayName }
        assertEquals(setOf("John Smith", "+919876543210"), byName.keys)
    }

    private fun millis(stamp: String): Long =
        java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", java.util.Locale.US).parse(stamp)!!.time

    /** Runs [block] with the phone set to [zone], as after travelling. */
    private fun inZone(zone: String, block: () -> Unit) {
        val was = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone))
        try { block() } finally { java.util.TimeZone.setDefault(was) }
    }

    @Test fun aCallAfterTravellingHasTheTimeWhereItWasMade() {
        val at = 1_766_300_000_000L // 2025-12-21 06:53:20 UTC
        inZone("Asia/Kolkata") { assertEquals("2025-12-21_12-23-20", Recordings.stampAt(at)) }
        // Koel keeps running; the phone moves to another time zone.
        inZone("Europe/London") {
            assertEquals("2025-12-21_06-53-20", Recordings.stampAt(at))
            val dir = tmp.newFolder("rec")
            val part = Recordings.newPartIn(dir, incoming = true)
            val now = System.currentTimeMillis()
            assertTrue("named in London time: ${part.name}", Recordings.startedAt(part) in now - 2_000..now)
        }
    }

    @Test fun startTimeComesFromTheFileNameNotTheFileTime() {
        // Before 0.7 the list used the file's time, which is when the call ENDED.
        val dir = tmp.newFolder("rec")
        val f = File(dir, "2026-12-14_17-25-35__out__JioHelp__198.m4a").apply { writeText("x") }
        f.setLastModified(millis("2026-12-14_17-30-00"))
        val r = Recordings.listIn(dir).single()
        assertEquals(millis("2026-12-14_17-25-35"), r.startedAt)
    }

    @Test fun realAudioLengthWinsOverTheEstimate() {
        val dir = tmp.newFolder("rec")
        File(dir, "2026-12-14_17-25-35__out__JioHelp__198.m4a").writeText("x")
        assertEquals(12_034L, Recordings.listIn(dir) { 12_034L }.single().durationMs)
    }

    @Test fun legacyNamesAndOddNamesStillGetATime() {
        val dir = tmp.newFolder("rec")
        File(dir, "2026-10-12_23-27-25__out__JioHelp.m4a").writeText("x")
        val odd = File(dir, "call.m4a").apply { writeText("x"); setLastModified(millis("2026-01-02_03-04-05")) }
        val byName = Recordings.listIn(dir).associateBy { it.file.name }
        assertEquals(millis("2026-10-12_23-27-25"), byName.getValue("2026-10-12_23-27-25__out__JioHelp.m4a").startedAt)
        assertEquals(odd.lastModified(), byName.getValue("call.m4a").startedAt)
    }

    @Test fun newestCallFirstByStartTime() {
        val dir = tmp.newFolder("rec")
        val older = File(dir, "2026-12-13_10-00-00__in__A__unknown.m4a").apply { writeText("x") }
        val newer = File(dir, "2026-12-14_09-00-00__in__B__unknown.m4a").apply { writeText("x") }
        // The older call's file was touched last (e.g. copied back): order must not follow that.
        newer.setLastModified(millis("2026-12-14_09-05-00"))
        older.setLastModified(millis("2026-12-14_12-00-00"))
        assertEquals(listOf("B", "A"), Recordings.listIn(dir).map { it.displayName })
    }

    @Test fun unreadableLengthIsUnknownNotGuessed() {
        // A copied file's time says nothing about the call's length: show none rather than a wrong one.
        val dir = tmp.newFolder("rec")
        val f = File(dir, "2026-12-14_09-00-00__in__B__unknown.m4a").apply { writeText("x") }
        f.setLastModified(millis("2026-12-14_11-16-01"))
        assertNull(Recordings.listIn(dir).single().durationMs)
    }

    @Test fun deletedCallLeavesTheListAndUndoBringsItBack() {
        val dir = tmp.newFolder("rec")
        val f = File(dir, "2026-12-14_09-00-00__in__A__unknown.m4a").apply { writeText("audio") }
        val trashed = Recordings.trash(f)!!
        assertFalse(f.exists())
        assertTrue(Recordings.listIn(dir).isEmpty())

        val back = Recordings.restore(trashed)!!
        assertEquals(f, back)
        assertEquals("audio", back.readText())
        assertEquals(listOf("A"), Recordings.listIn(dir).map { it.displayName })
    }

    @Test fun emptyingTheBinDeletesForGoodAndSparesTheRest() {
        val dir = tmp.newFolder("rec")
        val gone = File(dir, "2026-12-14_09-00-00__in__A__unknown.m4a").apply { writeText("x") }
        val kept = File(dir, "2026-12-14_10-00-00__in__B__unknown.m4a").apply { writeText("x") }
        Recordings.trash(gone)!!
        Recordings.emptyTrash(dir)
        assertTrue(File(dir, Recordings.TRASH).list()!!.isEmpty())
        assertTrue(kept.exists())
        assertEquals(listOf("B"), Recordings.listIn(dir).map { it.displayName })
    }

    @Test fun undoNeverOverwritesACallThatCameBack() {
        val dir = tmp.newFolder("rec")
        val f = File(dir, "2026-12-14_09-00-00__in__A__unknown.m4a").apply { writeText("old") }
        val trashed = Recordings.trash(f)!!
        f.writeText("new")
        assertNull(Recordings.restore(trashed))
        assertEquals("new", f.readText())
    }

    @Test fun onlyRecordingsInTheFolderCanBePlayed() {
        val dir = tmp.newFolder("rec")
        val f = File(dir, "a.m4a").apply { writeText("x") }
        assertTrue(Recordings.isInside(f, dir))
        assertTrue(Recordings.isInside(File(dir, "../rec/a.m4a"), dir))
        assertFalse(Recordings.isInside(File(dir, "../elsewhere.m4a"), dir))
        assertFalse(Recordings.isInside(File(dir, "${Recordings.TRASH}/a.m4a"), dir))
        assertFalse(Recordings.isInside(File("/etc/passwd"), dir))
    }
}
