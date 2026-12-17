package com.bedinmanfredi.opensticker.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Shortcuts into the system settings. */
object SystemSettings {

    /**
     * Opens the app's own page in the system settings. It is where the "display over other apps"
     * permission is granted: since Android 11 the dedicated screen ignores the app it is asked
     * for and shows the list of all apps, while this page is about this app only. It is also
     * where the block on apps installed outside a store is lifted.
     */
    fun openAppPage(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
        } catch (_: Exception) {
            openOverlayList(context)
        }
    }

    /** Opens the system list of the apps that may display over the others. */
    fun openOverlayList(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        } catch (_: Exception) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}
