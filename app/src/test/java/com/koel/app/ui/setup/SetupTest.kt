package com.koel.app.ui.setup

import com.koel.app.service.ShizukuManager.State
import com.koel.app.ui.setup.Setup.Action
import com.koel.app.ui.setup.Setup.Need
import com.koel.app.ui.setup.Setup.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupTest {

    @Test fun stepsComeInOrder() {
        for (s in State.entries) {
            assertEquals(Step.ACCESS, Setup.current(hasAccess = false, shizuku = s, autoRecord = true))
        }
        for (s in State.entries - State.READY) {
            assertEquals(Step.SHIZUKU, Setup.current(hasAccess = true, shizuku = s, autoRecord = true))
        }
        assertEquals(Step.RECORD, Setup.current(hasAccess = true, shizuku = State.READY, autoRecord = false))
    }

    @Test fun doneOnceRecording() {
        assertNull(Setup.current(hasAccess = true, shizuku = State.READY, autoRecord = true))
    }

    @Test fun numberedOneToThree() {
        assertEquals(3, Setup.COUNT)
        assertEquals(listOf(1, 2, 3), Step.entries.map { Setup.of(it, State.READY, accessBlocked = false).number })
    }

    @Test fun peopleUpdatingSkipSetup() {
        assertFalse("a new install", Setup.alreadySetUp(autoRecord = false, anyAccessGranted = false))
        assertTrue(Setup.alreadySetUp(autoRecord = true, anyAccessGranted = false))
        assertTrue(Setup.alreadySetUp(autoRecord = false, anyAccessGranted = true))
    }

    @Test fun accessExplainsFirstAndOpensSettingsOnceBlocked() {
        val ask = Setup.of(Step.ACCESS, State.READY, accessBlocked = false)
        assertEquals(Action.ALLOW_ACCESS, ask.action)
        assertTrue("lists what each permission is for", ask.explainsNeeds)

        val blocked = Setup.of(Step.ACCESS, State.READY, accessBlocked = true)
        assertEquals(Action.ALLOW_ACCESS, blocked.action)
        assertEquals("Open settings", blocked.actionLabel)
        assertFalse(blocked.explainsNeeds)
    }

    @Test fun eachShizukuStateHasItsOwnFixAndHelp() {
        fun ui(s: State) = Setup.of(Step.SHIZUKU, s, accessBlocked = false)
        assertEquals(Action.GET_SHIZUKU, ui(State.NOT_INSTALLED).action)
        assertEquals(SetupHelp.Topic.WHAT_IS_SHIZUKU, ui(State.NOT_INSTALLED).help)
        assertEquals(Action.OPEN_SHIZUKU, ui(State.NOT_RUNNING).action)
        assertEquals(SetupHelp.Topic.START_SHIZUKU, ui(State.NOT_RUNNING).help)
        assertEquals(Action.ALLOW_SHIZUKU, ui(State.NEEDS_PERMISSION).action)
        assertEquals(SetupHelp.Topic.ALLOW_IN_SHIZUKU, ui(State.NEEDS_PERMISSION).help)
        assertEquals(Action.TRY_AGAIN, ui(State.FAILED).action)
    }

    @Test fun waitsWithoutAButtonWhileConnecting() {
        val ui = Setup.of(Step.SHIZUKU, State.BINDING, accessBlocked = false)
        assertNull(ui.action)
        assertNull(ui.actionLabel)
    }

    @Test fun failureShowsShizukusOwnMessage() {
        val ui = Setup.of(Step.SHIZUKU, State.FAILED, accessBlocked = false, shizukuMessage = "Shizuku is too old; please update it")
        assertEquals("Shizuku is too old; please update it", ui.body)
    }

    @Test fun everyButtonHasALabelAndEveryHelpLinkToo() {
        for (step in Step.entries) for (s in State.entries) for (blocked in listOf(false, true)) {
            val ui = Setup.of(step, s, blocked)
            assertEquals("button and label go together", ui.action == null, ui.actionLabel == null)
            assertEquals("help and its link go together", ui.help == null, ui.helpLabel == null)
            assertTrue(ui.title.isNotBlank() && ui.body.isNotBlank())
        }
    }

    @Test fun lastStepTurnsRecordingOnAndMentionsConsent() {
        val ui = Setup.of(Step.RECORD, State.READY, accessBlocked = false)
        assertEquals(Action.TURN_ON, ui.action)
        assertNotNull(ui.note)
    }

    @Test fun notificationsAreExplainedOnlyWhereAndroidAsks() {
        assertEquals(listOf(Need.PHONE, Need.CALL_LOG, Need.CONTACTS), Setup.reasons(notifications = false).map { it.need })
        assertEquals(Need.NOTIFICATIONS, Setup.reasons(notifications = true).last().need)
    }

    @Test fun helpTopicsAllHaveText() {
        for (t in SetupHelp.Topic.entries) {
            val text = SetupHelp.text(t)
            assertTrue(text.title.isNotBlank())
            assertTrue(text.lines.isNotEmpty() && text.lines.all { it.isNotBlank() })
        }
        assertTrue(SetupHelp.text(SetupHelp.Topic.START_SHIZUKU).numbered)
        assertTrue(SetupHelp.GUIDE_URL.startsWith("https://"))
    }
}
