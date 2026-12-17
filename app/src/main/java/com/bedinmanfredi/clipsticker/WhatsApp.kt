package com.bedinmanfredi.clipsticker

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

object WhatsApp {

    private val PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")

    private fun installed(context: Context): List<String> = PACKAGES.filter {
        try {
            context.packageManager.getPackageInfo(it, 0); true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** Intent per aggiungere (o aggiornare) il pacchetto in WhatsApp, null se WhatsApp non c'è. */
    fun addPackIntent(context: Context, pack: StickerStore.Pack): Intent? {
        val apps = installed(context)
        if (apps.isEmpty()) return null
        return Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").apply {
            putExtra("sticker_pack_id", pack.id)
            putExtra("sticker_pack_authority", StickerContentProvider.AUTHORITY)
            putExtra("sticker_pack_name", pack.name)
            if (apps.size == 1) setPackage(apps.first())
        }
    }

    /** Messaggio da mostrare dopo il ritorno da WhatsApp, null se è andato tutto bene. */
    fun resultMessage(resultCode: Int, data: Intent?): String? = when {
        resultCode == Activity.RESULT_OK -> null
        data?.getStringExtra("validation_error") != null ->
            "WhatsApp ha rifiutato il pacchetto: ${data.getStringExtra("validation_error")}"
        else -> null // annullato dall'utente o già presente
    }
}
