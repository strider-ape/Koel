package com.koel.app.ui.setup

/**
 * The short "how do I…" help Koel shows in a sheet, during setup and on Home. It follows
 * SETUP.md, which has the full version.
 */
object SetupHelp {

    const val GUIDE_URL = "https://github.com/strider-ape/Koel/blob/main/SETUP.md"

    enum class Topic { WHAT_IS_SHIZUKU, START_SHIZUKU, ALLOW_IN_SHIZUKU }

    /** [numbered]: the lines are steps to follow in order, not just paragraphs. */
    data class Text(val title: String, val lines: List<String>, val numbered: Boolean, val note: String? = null)

    fun text(topic: Topic): Text = when (topic) {
        Topic.WHAT_IS_SHIZUKU -> Text(
            "What's Shizuku?",
            listOf(
                "Android blocks apps from recording calls, but allows it for the debugging tools a computer uses over USB.",
                "Shizuku runs a small helper with that same access, without a computer, and Koel records through it.",
                "It changes nothing on your phone, and it stops when the phone restarts.",
            ),
            numbered = false,
        )
        Topic.START_SHIZUKU -> Text(
            "Start Shizuku",
            listOf(
                "Turn on Developer options: in Settings, open About phone and tap Build number seven times (OS version on Xiaomi phones).",
                "In Developer options, turn on Wireless debugging. Your phone needs to be on Wi-Fi.",
                "Open Shizuku and tap Pairing. In Wireless debugging, tap Pair device with pairing code, then type the code into Shizuku's notification.",
                "Back in Shizuku, tap Start.",
            ),
            numbered = true,
            note = "Pairing is needed only once. After a restart, turn on Wireless debugging and tap Start.",
        )
        Topic.ALLOW_IN_SHIZUKU -> Text(
            "If Shizuku won't allow Koel",
            listOf(
                "On Xiaomi, Redmi and POCO phones, open Developer options and turn on USB debugging (Security settings). It's a separate switch from USB debugging.",
                "Xiaomi may ask you to sign in to a Mi account with a SIM inserted. Accept its warning.",
                "Restart Shizuku, then come back and tap Allow Koel.",
            ),
            numbered = true,
            note = "Without that switch, Shizuku says your device manufacturer has limited it.",
        )
    }
}
