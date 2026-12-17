package com.bedinmanfredi.opensticker.sticker

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

object WhatsApp {

    private val PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")

    private fun installed(context: Context): List<String> = PACKAGES.filter {
        try {
            context.packageManager.getPackageInfo(it, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** Intent that adds (or updates) the pack in WhatsApp, or null when WhatsApp is not installed. */
    fun addPackIntent(context: Context, pack: StickerPack): Intent? {
        val apps = installed(context)
        if (apps.isEmpty()) return null
        return Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").apply {
            putExtra("sticker_pack_id", pack.id)
            putExtra("sticker_pack_authority", StickerContentProvider.AUTHORITY)
            putExtra("sticker_pack_name", pack.name)
            if (apps.size == 1) setPackage(apps.first())
        }
    }

    /** The reason WhatsApp gave for rejecting the pack, or null (added, already added or cancelled). */
    fun validationError(resultCode: Int, data: Intent?): String? =
        if (resultCode == Activity.RESULT_OK) null else data?.getStringExtra("validation_error")
}
