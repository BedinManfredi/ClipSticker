package com.bedinmanfredi.clipsticker.data

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Details of the last crash, kept in a file inside the app. Nothing is sent anywhere: the user
 * decides whether to copy them and pass them on.
 */
class CrashRepository(context: Context) {

    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "last_crash.txt")

    fun save(thread: Thread, error: Throwable) {
        try {
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            val version = appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            file.writeText(
                "ClipSticker $version, Android ${Build.VERSION.RELEASE} (${Build.MODEL})\n" +
                    "$time, thread ${thread.name}\n\n" +
                    trace.take(MAX_LENGTH)
            )
        } catch (_: Throwable) {
            // Nothing more can be done while the app is going down.
        }
    }

    /** The saved details, or null when the app did not crash since they were last cleared. */
    fun read(): String? = try {
        if (file.exists()) file.readText() else null
    } catch (_: Exception) {
        null
    }

    fun clear() {
        file.delete()
    }

    private companion object {
        const val MAX_LENGTH = 6_000
    }
}
