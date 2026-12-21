package com.koel.app.service

import org.junit.Assert.assertEquals
import org.junit.Test

/** Xiaomi's Autostart switch, read from `cmd appops get`. */
class AutostartTest {

    @Test fun offAsOnThePoco() {
        val out = """
            START_FOREGROUND: allow; time=+1m4s876ms ago (running)
            MIUIOP(10008): ignore; rejectTime=+2d20h23m50s611ms ago
        """.trimIndent()
        assertEquals(Autostart.OFF, Autostart.parse(out))
    }

    @Test fun on() {
        assertEquals(Autostart.ON, Autostart.parse("MIUIOP(10008): allow; time=+3s ago"))
        assertEquals(Autostart.ON, Autostart.parse("MIUIOP(10008): allow"))
    }

    @Test fun otherPhonesCantTell() {
        assertEquals(Autostart.UNKNOWN, Autostart.parse("START_FOREGROUND: allow; time=+1m ago\nCAMERA: ignore"))
        assertEquals(Autostart.UNKNOWN, Autostart.parse(""))
    }

    @Test fun otherXiaomiSwitchesAreNotAutostart() {
        assertEquals(Autostart.UNKNOWN, Autostart.parse("MIUIOP(10021): ignore\nMIUIOP(100080): allow"))
        assertEquals(Autostart.UNKNOWN, Autostart.parse("MIUIOP(10008): default"))
    }

    @Test fun noRecorderCantTell() {
        assertEquals(Autostart.UNKNOWN, Autostart.read(null))
    }
}
