package com.koel.app.ui

import com.koel.app.service.ShizukuManager.State

/** What the main screen says about Shizuku in each state, and what its button does. */
object ShizukuHelp {

    enum class Action { GET_SHIZUKU, OPEN_SHIZUKU, GRANT_PERMISSION }

    data class Card(val title: String, val body: String?, val button: String, val action: Action)

    const val PLAY_STORE_PACKAGE = "com.android.vending"

    /** A link to open, and the app that should open it (null: let Android choose). */
    data class Link(val uri: String, val openWith: String?)

    /**
     * Where "Get Shizuku" goes, tried in order: the Play Store app itself (no "Open with"
     * picker when other stores are installed), then any store app, then the web page.
     */
    fun playStoreLinks(pkg: String): List<Link> = listOf(
        Link("market://details?id=$pkg", PLAY_STORE_PACKAGE),
        Link("market://details?id=$pkg", null),
        Link("https://play.google.com/store/apps/details?id=$pkg", null),
    )

    /** How the Auto-record switch looks: whether it can be tapped, and the line under it. */
    data class SwitchUi(val enabled: Boolean, val hint: String?)

    /**
     * An ON switch can always be turned off, whatever Shizuku is doing, so it never looks
     * "disabled" while Shizuku connects. An OFF switch can be turned on only once Shizuku is ready.
     */
    fun autoRecordSwitch(state: State, on: Boolean): SwitchUi = when {
        state == State.READY -> SwitchUi(enabled = true, hint = null)
        on && state == State.BINDING -> SwitchUi(enabled = true, hint = "Connecting to Shizuku…")
        on -> SwitchUi(enabled = true, hint = "On, but calls can't be recorded until Shizuku is ready.")
        state == State.BINDING -> SwitchUi(enabled = false, hint = "Connecting to Shizuku…")
        else -> SwitchUi(enabled = false, hint = "Needs Shizuku ready first.")
    }

    /** One line for the status card. */
    fun status(state: State): String = when (state) {
        State.NOT_INSTALLED -> "Shizuku: not installed"
        State.NOT_RUNNING -> "Shizuku: not running"
        State.NEEDS_PERMISSION -> "Shizuku: needs permission"
        State.BINDING -> "Shizuku: connecting…"
        State.READY -> "Shizuku: ready"
        State.FAILED -> "Shizuku: error"
    }

    /** The help card with a button, or null when there is nothing for the user to do. */
    fun card(state: State): Card? = when (state) {
        State.NOT_INSTALLED -> Card(
            title = "Koel needs the free Shizuku app to record calls.",
            body = "Install Shizuku from the Play Store, start it (via wireless debugging), then come back.",
            button = "Get Shizuku",
            action = Action.GET_SHIZUKU,
        )
        State.NOT_RUNNING -> Card(
            title = "Shizuku isn't running. After a reboot it needs to be started once.",
            body = "Open Shizuku → Start (via wireless debugging), then come back.",
            button = "Open Shizuku",
            action = Action.OPEN_SHIZUKU,
        )
        State.NEEDS_PERMISSION -> Card(
            title = "Allow Koel to use Shizuku.",
            body = null,
            button = "Grant Shizuku permission",
            action = Action.GRANT_PERMISSION,
        )
        State.BINDING, State.READY, State.FAILED -> null
    }
}
