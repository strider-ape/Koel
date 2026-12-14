package com.koel.app.ui.setup

import com.koel.app.service.ShizukuManager.State

/**
 * First-run setup, one step per screen. The steps follow what is actually done, not which
 * buttons were tapped: coming back from Shizuku with it running moves on by itself, and a
 * step that is already done is never shown.
 */
object Setup {

    enum class Step { ACCESS, SHIZUKU, RECORD }

    val COUNT = Step.entries.size

    enum class Action { ALLOW_ACCESS, GET_SHIZUKU, OPEN_SHIZUKU, ALLOW_SHIZUKU, TRY_AGAIN, TURN_ON }

    data class Ui(
        val step: Step,
        val title: String,
        val body: String,
        /** The main button; null while Koel waits (connecting to Shizuku). */
        val action: Action?,
        val actionLabel: String?,
        /** A "how do I…" link under the button, opening [SetupHelp.Topic]'s steps. */
        val help: SetupHelp.Topic? = null,
        val helpLabel: String? = null,
        /** Under everything, in small print. */
        val note: String? = null,
        /** List what each permission is for ([reasons]) before Android asks. */
        val explainsNeeds: Boolean = false,
    ) {
        /** 1-based, for "Step 2 of 3". */
        val number: Int get() = step.ordinal + 1
    }

    /** The first step still to do, or null once Koel is recording calls. */
    fun current(hasAccess: Boolean, shizuku: State, autoRecord: Boolean): Step? = when {
        !hasAccess -> Step.ACCESS
        shizuku != State.READY -> Step.SHIZUKU
        !autoRecord -> Step.RECORD
        else -> null
    }

    /**
     * Whether to skip setup for someone updating from an older Koel: they turned recording
     * on, or gave Koel any of its permissions, so they have been through it before.
     */
    fun alreadySetUp(autoRecord: Boolean, anyAccessGranted: Boolean): Boolean = autoRecord || anyAccessGranted

    /**
     * What [step] says. [accessBlocked]: Android won't show its permission dialog again
     * (refused twice), so only Koel's settings page can grant them.
     */
    fun of(step: Step, shizuku: State, accessBlocked: Boolean, shizukuMessage: String? = null): Ui = when (step) {
        Step.ACCESS -> if (accessBlocked) Ui(
            step, "Allow calls and contacts",
            "Android won't ask again. In Koel's settings, open Permissions and allow them.",
            Action.ALLOW_ACCESS, "Open settings",
        ) else Ui(
            step, "Calls and contacts",
            "Koel needs to know when a call starts and who it's with. Android will ask about each.",
            Action.ALLOW_ACCESS, "Continue",
            explainsNeeds = true,
        )
        Step.SHIZUKU -> when (shizuku) {
            State.NOT_INSTALLED -> Ui(
                step, "Get Shizuku",
                "Android lets only its own tools record calls. Koel records through Shizuku, a free app that lends it that access.",
                Action.GET_SHIZUKU, "Get Shizuku",
                SetupHelp.Topic.WHAT_IS_SHIZUKU, "What's Shizuku?",
            )
            State.NOT_RUNNING -> Ui(
                step, "Start Shizuku",
                "Koel records through Shizuku. It's installed, but it needs starting once after every phone restart.",
                Action.OPEN_SHIZUKU, "Open Shizuku",
                SetupHelp.Topic.START_SHIZUKU, "How to start it",
            )
            State.NEEDS_PERMISSION -> Ui(
                step, "Allow Koel",
                "Shizuku is running. It will ask whether Koel may use it.",
                Action.ALLOW_SHIZUKU, "Allow Koel",
                SetupHelp.Topic.ALLOW_IN_SHIZUKU, "Shizuku won't allow it?",
            )
            State.BINDING, State.READY -> Ui(step, "Connecting", "Connecting to Shizuku…", null, null)
            State.FAILED -> Ui(
                step, "Can't reach Shizuku",
                shizukuMessage ?: "Check that Shizuku is running, then try again.",
                Action.TRY_AGAIN, "Try again",
                SetupHelp.Topic.START_SHIZUKU, "How to start it",
            )
        }
        Step.RECORD -> Ui(
            step, "Record every call",
            "Koel will record calls by itself and save each one when it ends. You'll find them in the Library.",
            Action.TURN_ON, "Turn on",
            note = "In some places the law says the other person must be told a call is recorded.",
        )
    }

    /** What each permission on the first step is for. */
    enum class Need { PHONE, CALL_LOG, CONTACTS, NOTIFICATIONS }

    data class Reason(val need: Need, val title: String, val why: String)

    /** [notifications]: Android 13 and later ask for notifications separately. */
    fun reasons(notifications: Boolean): List<Reason> = listOfNotNull(
        Reason(Need.PHONE, "Phone", "To know when a call starts and ends."),
        Reason(Need.CALL_LOG, "Call log", "To get the number of each call."),
        Reason(Need.CONTACTS, "Contacts", "To name recordings after people."),
        if (notifications) Reason(Need.NOTIFICATIONS, "Notifications", "To show when Koel is recording.") else null,
    )
}
