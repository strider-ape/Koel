package com.koel.app.ui.home

import com.koel.app.service.ShizukuManager.State
import com.koel.app.ui.home.HomeStatus.Action
import com.koel.app.ui.home.HomeStatus.Look
import com.koel.app.ui.setup.SetupHelp.Topic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeStatusTest {

    private fun of(s: State, auto: Boolean = true, access: Boolean = true, rec: Boolean = false) =
        HomeStatus.of(s, auto, access, rec)

    @Test fun normalDayIsListening() {
        val ui = of(State.READY)
        assertEquals(Look.LISTENING, ui.look)
        assertEquals("Listening", ui.title)
        assertNull("nothing to do", ui.action)
    }

    @Test fun autostartOffAsksForIt() {
        val ui = HomeStatus.of(State.READY, autoRecord = true, hasAccess = true, recording = false, autostartOff = true)
        assertEquals(Look.LISTENING, ui.look)
        assertEquals(Action.OPEN_AUTOSTART, ui.action)
        assertEquals("Turn on Autostart", ui.actionLabel)
    }

    @Test fun autostartWaitsForBiggerProblems() {
        fun of(s: State, auto: Boolean = true, access: Boolean = true, rec: Boolean = false) =
            HomeStatus.of(s, auto, access, rec, autostartOff = true)
        assertEquals(Look.RECORDING, of(State.READY, rec = true).look)
        assertEquals(Action.ALLOW_ACCESS, of(State.READY, access = false).action)
        assertEquals(Action.OPEN_SHIZUKU, of(State.NOT_RUNNING).action)
        assertEquals(Action.TURN_ON, of(State.READY, auto = false).action)
    }

    @Test fun recordingBeatsEverything() {
        for (s in State.entries) {
            assertEquals(Look.RECORDING, of(s, rec = true).look)
            assertEquals(Look.RECORDING, of(s, access = false, rec = true).look)
        }
    }

    @Test fun missingAccessComesBeforeShizuku() {
        for (s in State.entries) {
            val ui = of(s, access = false)
            assertEquals(Action.ALLOW_ACCESS, ui.action)
            assertEquals(Look.ATTENTION, ui.look)
        }
    }

    @Test fun eachShizukuProblemHasItsOwnFix() {
        assertEquals(Action.GET_SHIZUKU, of(State.NOT_INSTALLED).action)
        assertEquals(Action.OPEN_SHIZUKU, of(State.NOT_RUNNING).action)
        assertEquals(Action.ALLOW_SHIZUKU, of(State.NEEDS_PERMISSION).action)
        assertEquals(Action.TRY_AGAIN, of(State.FAILED).action)
        assertEquals("Get Shizuku", of(State.NOT_INSTALLED).actionLabel)
    }

    @Test fun afterARestartItSaysPaused() {
        // The reboot case: auto-record was on, Shizuku stopped.
        assertEquals("Paused", of(State.NOT_RUNNING, auto = true).title)
        assertEquals("Start Shizuku", of(State.NOT_RUNNING, auto = false).title)
    }

    @Test fun connectingHasNoButton() {
        val ui = of(State.BINDING)
        assertEquals(Look.CONNECTING, ui.look)
        assertNull(ui.action)
    }

    @Test fun readyButOffOffersToTurnOn() {
        val ui = of(State.READY, auto = false)
        assertEquals(Look.OFF, ui.look)
        assertEquals(Action.TURN_ON, ui.action)
    }

    @Test fun everyStateHasWordsAndActionsHaveLabels() {
        for (s in State.entries) for (auto in listOf(true, false)) for (access in listOf(true, false)) {
            val ui = of(s, auto, access)
            assertTrue(ui.title.isNotBlank() && ui.subtitle.isNotBlank())
            assertEquals("label iff action in $s", ui.action != null, ui.actionLabel != null)
            assertTrue("help text ends like a sentence", ui.subtitle.endsWith(".") || ui.subtitle.endsWith("…"))
            assertEquals("help link iff its label in $s", ui.help != null, ui.helpLabel != null)
        }
    }

    @Test fun shizukuProblemsLinkToHowToFixThem() {
        assertEquals(Topic.START_SHIZUKU, of(State.NOT_RUNNING).help)
        assertEquals(Topic.WHAT_IS_SHIZUKU, of(State.NOT_INSTALLED).help)
        assertEquals(Topic.ALLOW_IN_SHIZUKU, of(State.NEEDS_PERMISSION).help)
        assertNull("nothing to explain while listening", of(State.READY).help)
    }
}
