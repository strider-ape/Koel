package com.koel.app.ui

import com.koel.app.service.ShizukuManager.State
import com.koel.app.ui.ShizukuHelp.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuHelpTest {

    @Test fun notInstalledSendsToPlayStore() {
        val card = ShizukuHelp.card(State.NOT_INSTALLED)!!
        assertEquals(Action.GET_SHIZUKU, card.action)
        assertEquals("Get Shizuku", card.button)
        assertTrue(card.body!!.contains("Play Store"))
        assertFalse("must not claim it's merely not running", card.title.contains("isn't running"))
    }

    @Test fun installedButStoppedOpensShizuku() {
        val card = ShizukuHelp.card(State.NOT_RUNNING)!!
        assertEquals(Action.OPEN_SHIZUKU, card.action)
        assertEquals("Open Shizuku", card.button)
    }

    @Test fun needsPermissionAsksForIt() {
        assertEquals(Action.GRANT_PERMISSION, ShizukuHelp.card(State.NEEDS_PERMISSION)!!.action)
    }

    @Test fun nothingToDoMeansNoCard() {
        assertNull(ShizukuHelp.card(State.READY))
        assertNull(ShizukuHelp.card(State.BINDING))
        assertNull(ShizukuHelp.card(State.FAILED)) // the status card shows the error message
    }

    @Test fun statusIsPlainWordsForEveryState() {
        for (s in State.entries) {
            val text = ShizukuHelp.status(s)
            assertTrue(text.startsWith("Shizuku: "))
            assertFalse("raw enum name shown for $s", text.contains(s.name))
        }
        assertEquals("Shizuku: not installed", ShizukuHelp.status(State.NOT_INSTALLED))
    }

    @Test fun playStoreLinksTryPlayStoreThenAnyStoreThenTheWeb() {
        val pkg = "moe.shizuku.privileged.api"
        assertEquals(
            listOf(
                ShizukuHelp.Link("market://details?id=$pkg", "com.android.vending"),
                ShizukuHelp.Link("market://details?id=$pkg", null),
                ShizukuHelp.Link("https://play.google.com/store/apps/details?id=$pkg", null),
            ),
            ShizukuHelp.playStoreLinks(pkg),
        )
    }
}
