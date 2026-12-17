package com.bedinmanfredi.opensticker.data

import android.content.Context
import android.os.Build
import com.bedinmanfredi.opensticker.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Details of the last crash, kept in two files inside the app: a readable text, and the same
 * crash as a report for the error tracker (Sentry). Nothing leaves the phone by itself: the user
 * decides whether to send the report or copy the text.
 */
class CrashRepository(context: Context) {

    private val appContext = context.applicationContext
    private val textFile = File(appContext.filesDir, "last_crash.txt")
    private val reportFile = File(appContext.filesDir, "last_crash.json")

    /** True when this build knows where to send reports. */
    val canSend: Boolean get() = BuildConfig.SENTRY_DSN.isNotBlank()

    fun save(thread: Thread, error: Throwable) {
        try {
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            textFile.writeText(
                "OpenSticker ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE} (${Build.MODEL})\n" +
                    "$time, thread ${thread.name}\n\n" +
                    trace.take(MAX_LENGTH)
            )
            reportFile.writeText(report(thread, error).toString())
        } catch (_: Throwable) {
            // Nothing more can be done while the app is going down.
        }
    }

    /** The saved details as text, or null when the app did not crash since they were last cleared. */
    fun read(): String? = try {
        if (textFile.exists()) textFile.readText() else null
    } catch (_: Exception) {
        null
    }

    fun clear() {
        textFile.delete()
        reportFile.delete()
    }

    /**
     * Sends the saved report to the error tracker. Returns false when it could not be sent (no
     * connection, no report, or a build without a destination).
     */
    fun send(): Boolean = try {
        val event = JSONObject(reportFile.readText())
        val dsn = URL(BuildConfig.SENTRY_DSN)
        val key = dsn.userInfo.substringBefore(':')
        val project = dsn.path.substringAfterLast('/')
        val prefix = dsn.path.substringBeforeLast('/')
        val port = if (dsn.port > 0) ":${dsn.port}" else ""
        val endpoint = URL("${dsn.protocol}://${dsn.host}$port$prefix/api/$project/envelope/")
        // An envelope: a header line, then one line describing the item and one with the item.
        val header = JSONObject().put("event_id", event.getString("event_id"))
        val body = "$header\n${JSONObject().put("type", "event")}\n$event\n".toByteArray()
        val connection = endpoint.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-sentry-envelope")
            connection.setRequestProperty(
                "X-Sentry-Auth",
                "Sentry sentry_version=7, sentry_client=opensticker/${BuildConfig.VERSION_NAME}, sentry_key=$key"
            )
            connection.outputStream.use { it.write(body) }
            connection.responseCode in 200..299
        } finally {
            connection.disconnect()
        }
    } catch (_: Exception) {
        false
    }

    /** The crash in the format of the error tracker: what broke and where, plus app and phone. No personal data. */
    private fun report(thread: Thread, error: Throwable): JSONObject {
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date())
        // Causes go from the deepest to the outermost, frames from the oldest call to the newest.
        val causes = generateSequence(error) { it.cause }.take(MAX_CAUSES).toList().reversed()
        val exceptions = JSONArray()
        for (cause in causes) {
            val frames = JSONArray()
            for (frame in cause.stackTrace.take(MAX_FRAMES).reversed()) {
                frames.put(
                    JSONObject()
                        .put("module", frame.className)
                        .put("function", frame.methodName)
                        .put("filename", frame.fileName ?: JSONObject.NULL)
                        .put("lineno", frame.lineNumber)
                        .put("in_app", frame.className.startsWith(BuildConfig.APPLICATION_ID))
                )
            }
            exceptions.put(
                JSONObject()
                    .put("type", cause.javaClass.simpleName)
                    .put("module", cause.javaClass.name.substringBeforeLast('.', ""))
                    .put("value", cause.message ?: "")
                    .put("stacktrace", JSONObject().put("frames", frames))
            )
        }
        return JSONObject()
            .put("event_id", UUID.randomUUID().toString().replace("-", ""))
            .put("timestamp", timestamp)
            .put("platform", "java")
            .put("level", "fatal")
            .put("release", "${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME}")
            .put("dist", BuildConfig.VERSION_CODE.toString())
            .put("tags", JSONObject().put("thread", thread.name))
            .put(
                "contexts",
                JSONObject()
                    .put("device", JSONObject().put("model", Build.MODEL).put("manufacturer", Build.MANUFACTURER))
                    .put("os", JSONObject().put("name", "Android").put("version", Build.VERSION.RELEASE))
            )
            .put("exception", JSONObject().put("values", exceptions))
    }

    private companion object {
        const val MAX_LENGTH = 6_000
        const val MAX_CAUSES = 5
        const val MAX_FRAMES = 60
        const val TIMEOUT_MS = 10_000
    }
}
