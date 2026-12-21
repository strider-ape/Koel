package com.koel.app.ui.home

import com.koel.app.service.ShizukuManager.State
import com.koel.app.ui.setup.SetupHelp.Topic

/** What Home shows: one look for the big shape, a title, a line of help, and at most one action. */
object HomeStatus {

    enum class Look { LISTENING, RECORDING, CONNECTING, OFF, ATTENTION }

    enum class Action { ALLOW_ACCESS, GET_SHIZUKU, OPEN_SHIZUKU, ALLOW_SHIZUKU, TRY_AGAIN, TURN_ON, OPEN_AUTOSTART }

    data class Ui(
        val look: Look,
        val title: String,
        val subtitle: String,
        val action: Action? = null,
        val actionLabel: String? = null,
        /** A "how do I…" link under the button. */
        val help: Topic? = null,
        val helpLabel: String? = null,
    )

    /**
     * [hasAccess]: phone, call log and contacts permissions are granted.
     * [recording]: a call is being recorded right now.
     * [autostartOff]: Xiaomi's Autostart is off for Koel, so the phone won't start it again.
     */
    fun of(shizuku: State, autoRecord: Boolean, hasAccess: Boolean, recording: Boolean, autostartOff: Boolean = false): Ui = when {
        recording -> Ui(Look.RECORDING, "Recording", "Saved when the call ends.")
        !hasAccess -> Ui(
            Look.ATTENTION, "Needs access",
            "Allow calls and contacts so Koel knows when a call starts and who it's with.",
            Action.ALLOW_ACCESS, "Allow access",
        )
        shizuku == State.NOT_INSTALLED -> Ui(
            Look.ATTENTION, "Needs Shizuku",
            "Koel records calls through the free Shizuku app.",
            Action.GET_SHIZUKU, "Get Shizuku",
            Topic.WHAT_IS_SHIZUKU, "What's Shizuku?",
        )
        shizuku == State.NOT_RUNNING -> Ui(
            Look.ATTENTION, if (autoRecord) "Paused" else "Start Shizuku",
            "Shizuku isn't running. It needs starting again after every phone restart.",
            Action.OPEN_SHIZUKU, "Open Shizuku",
            Topic.START_SHIZUKU, "How to start it",
        )
        shizuku == State.NEEDS_PERMISSION -> Ui(
            Look.ATTENTION, "Allow Koel",
            "Shizuku has to let Koel record calls.",
            Action.ALLOW_SHIZUKU, "Allow in Shizuku",
            Topic.ALLOW_IN_SHIZUKU, "Shizuku won't allow it?",
        )
        shizuku == State.FAILED -> Ui(
            Look.ATTENTION, "Can't reach Shizuku",
            "Check that Shizuku is running, then try again.",
            Action.TRY_AGAIN, "Try again",
            Topic.START_SHIZUKU, "How to start it",
        )
        shizuku == State.BINDING -> Ui(Look.CONNECTING, "Connecting", "Connecting to Shizuku…")
        !autoRecord -> Ui(Look.OFF, "Off", "Calls aren't being recorded.", Action.TURN_ON, "Turn on")
        autostartOff -> Ui(
            Look.LISTENING, "Listening",
            "Turn on Autostart for Koel, or calls aren't recorded after the phone stops Koel.",
            Action.OPEN_AUTOSTART, "Turn on Autostart",
        )
        else -> Ui(Look.LISTENING, "Listening", "Every call is recorded by itself.")
    }
}
