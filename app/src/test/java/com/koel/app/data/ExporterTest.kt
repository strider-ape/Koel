package com.koel.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** How Settings names the folder for copies. */
class ExporterTest {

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
