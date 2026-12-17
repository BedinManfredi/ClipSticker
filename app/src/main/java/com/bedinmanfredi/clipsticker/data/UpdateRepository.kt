package com.bedinmanfredi.clipsticker.data

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** A release newer than the installed app. */
data class AvailableUpdate(val versionName: String, val downloadUrl: String)

/**
 * Looks for a newer release on GitHub. Releases are tagged `build-<N>`, where N is also the
 * versionCode of the APK they carry (both come from the CI run number), so comparing N with the
 * installed versionCode tells whether an update exists.
 *
 * Temporary: this exists only while the app is distributed through GitHub Releases. Once the app is
 * on a public store, remove it together with the INTERNET permission (the store handles updates).
 */
class UpdateRepository(context: Context) {

    private val appContext = context.applicationContext

    /** Returns the newer release, or null when up to date or when the check can't be done. */
    fun check(): AvailableUpdate? {
        val connection = URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val latest = JSONObject(body).optString("tag_name").removePrefix(TAG_PREFIX).toLongOrNull() ?: return null
            if (latest > installedVersionCode()) AvailableUpdate("0.1.$latest", DOWNLOAD_URL) else null
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun installedVersionCode(): Long =
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).longVersionCode

    private companion object {
        const val LATEST_RELEASE_API = "https://api.github.com/repos/BedinManfredi/ClipSticker/releases/latest"
        const val DOWNLOAD_URL = "https://github.com/BedinManfredi/ClipSticker/releases/latest/download/ClipSticker.apk"
        const val TAG_PREFIX = "build-"
        const val TIMEOUT_MS = 8000
    }
}
