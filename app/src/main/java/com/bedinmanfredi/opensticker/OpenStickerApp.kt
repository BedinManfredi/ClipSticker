package com.bedinmanfredi.opensticker

import android.app.Application
import com.bedinmanfredi.opensticker.data.CrashRepository

class OpenStickerApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Keep the details of a crash, so the next start can offer them to whoever maintains the app.
        val crashes = CrashRepository(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            crashes.save(thread, error)
            previous?.uncaughtException(thread, error)
        }
    }
}
