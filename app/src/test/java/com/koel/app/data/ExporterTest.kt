package com.koel.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** How Settings names the folder for copies, and what counts as a copy. */
class ExporterTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test fun aWholeCopyIsACopy() {
        val call = tmp.newFile("call.m4a").apply { writeBytes(ByteArray(300_000) { it.toByte() }) }
        val out = ByteArrayOutputStream()
        Exporter.copyAll(call, out)
        assertArrayEquals(call.readBytes(), out.toByteArray())
    }

    @Test fun aCopyCutShortIsNot() {
        // A full phone: the copy stops part way.
        val call = tmp.newFile("call.m4a").apply { writeBytes(ByteArray(300_000)) }
        val full = object : OutputStream() {
            var written = 0
            override fun write(b: Int) {
                if (written >= 100_000) throw java.io.IOException("No space left on device")
                written++
            }
        }
        assertThrows(java.io.IOException::class.java) { Exporter.copyAll(call, full) }
    }

    @Test fun anEmptyCallIsNoCopy() {
        val call = tmp.newFile("call.m4a")
        assertThrows(IllegalStateException::class.java) { Exporter.copyAll(call, ByteArrayOutputStream()) }
    }

    @Test fun noChosenFolderIsDownloadKoel() {
        assertEquals("Download/Koel", Exporter.label(null))
    }

    @Test fun phoneStorageShowsThePath() {
        assertEquals("Music/Calls", Exporter.label("primary:Music/Calls"))
        assertEquals("Download/Koel", Exporter.label("primary:Download/Koel"))
        assertEquals("Phone storage", Exporter.label("primary:"))
    }

    @Test fun sdCardSaysSo() {
        assertEquals("Calls (SD card)", Exporter.label("1A2B-3C4D:Calls"))
        assertEquals("SD card", Exporter.label("1A2B-3C4D:"))
    }

    @Test fun downloadsProviderPaths() {
        assertEquals("Download/Calls", Exporter.label("raw:/storage/emulated/0/Download/Calls"))
    }

    @Test fun otherProvidersStillGetAName() {
        assertEquals("Chosen folder", Exporter.label(""))
        assertEquals("Backups", Exporter.label("Backups"))
    }
}
