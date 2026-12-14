package com.koel.app

import android.app.Application
import com.koel.app.data.Recordings
import com.koel.app.service.ShizukuManager
import kotlin.concurrent.thread

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ShizukuManager.init(this)
        // Calls deleted just before Koel was closed, whose Undo can no longer be offered.
        thread(name = "empty-trash") { Recordings.emptyTrash(Recordings.dir(this)) }
    }
}
