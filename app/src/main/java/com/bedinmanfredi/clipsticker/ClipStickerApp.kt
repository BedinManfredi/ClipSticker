package com.bedinmanfredi.clipsticker

import android.app.Application
import com.bedinmanfredi.clipsticker.data.CrashRepository

class ClipStickerApp : Application() {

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
