package com.koel.app.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** What the call watcher is doing, for the screens (same process as [CallRecorderService]). */
object RecorderStatus {
    private val _recordingSince = MutableStateFlow<Long?>(null)

    /** When the call being recorded started, or null when no call is being recorded. */
    val recordingSince: StateFlow<Long?> = _recordingSince

    private val _saved = MutableStateFlow(0)

    /** Goes up each time a recording is saved, so lists reload without a Refresh button. */
    val saved: StateFlow<Int> = _saved

    fun started(at: Long) { _recordingSince.value = at }
    fun stopped() { _recordingSince.value = null }
    fun saved() = _saved.update { it + 1 }
}
