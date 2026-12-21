package com.koel.app.service

import com.koel.app.IRecorderService

/**
 * Xiaomi's Autostart switch (HyperOS, MIUI). While it is off, the phone doesn't start Koel again
 * if it is stopped, so calls go unrecorded until Koel is opened. Read through the recorder,
 * which can see the switch: Koel itself can't.
 */
object Autostart {

    const val ON = 1
    const val OFF = 0
    /** Not a Xiaomi phone, or the switch couldn't be read. */
    const val UNKNOWN = -1

    /** Xiaomi's app-op for Autostart, as `cmd appops get` lists it: "MIUIOP(10008): ignore". */
    private val LINE = Regex("""MIUIOP\(10008\):\s*([a-z_]+)""")

    /** The switch from `cmd appops get <package>`'s output. */
    fun parse(appOps: String): Int = when (LINE.find(appOps)?.groupValues?.get(1)) {
        null -> UNKNOWN
        "allow" -> ON
        "ignore", "deny", "errored" -> OFF
        else -> UNKNOWN
    }

    /** Asks the [recorder]; it runs a command, so not on the main thread. */
    fun read(recorder: IRecorderService?): Int =
        recorder?.let { runCatching { it.autostart() }.getOrNull() } ?: UNKNOWN
}
