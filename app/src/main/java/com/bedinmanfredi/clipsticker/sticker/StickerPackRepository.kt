package com.bedinmanfredi.clipsticker.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** One sticker pack on disk: filesDir/stickers/pack<N>/sNNN.webp plus tray.png. */
data class StickerPack(val index: Int, val dir: File) {
    val id: String get() = "pack$index"
    val name: String get() = if (index == 1) "ClipSticker" else "ClipSticker $index"
    val tray: File get() = File(dir, StickerPackRepository.TRAY_FILE)
    val stickers: List<File>
        get() = dir.listFiles { f -> f.extension == "webp" }?.sortedBy { it.name } ?: emptyList()
    val canAddToWhatsApp: Boolean
        get() = stickers.size >= StickerPackRepository.MIN_PER_PACK && tray.exists()
}

/**
 * Sticker packs stored in the app's private storage.
 * WhatsApp requires 3 to 30 stickers per pack, so a new pack is opened at the 31st sticker.
 */
class StickerPackRepository(context: Context) {

    companion object {
        const val MIN_PER_PACK = 3
        const val MAX_PER_PACK = 30
        const val TRAY_FILE = "tray.png"
        const val PUBLISHER = "ClipSticker"
        private val LOCK = Any()
    }

    private val appContext = context.applicationContext

    private fun root(): File = File(appContext.filesDir, "stickers").apply { mkdirs() }

    fun packs(): List<StickerPack> =
        root().listFiles { f -> f.isDirectory && f.name.startsWith("pack") }
            ?.mapNotNull { dir -> dir.name.removePrefix("pack").toIntOrNull()?.let { StickerPack(it, dir) } }
            ?.sortedBy { it.index }
            ?: emptyList()

    fun find(id: String): StickerPack? = packs().firstOrNull { it.id == id }

    /** Small still image of a sticker (first frame), or null when the file can't be read. */
    fun thumbnail(sticker: File): Bitmap? =
        BitmapFactory.decodeFile(sticker.path, BitmapFactory.Options().apply { inSampleSize = 3 })

    fun addSticker(webp: ByteArray, trayPng: ByteArray): StickerPack = synchronized(LOCK) {
        val last = packs().lastOrNull()
        val pack = if (last != null && last.stickers.size < MAX_PER_PACK) {
            last
        } else {
            val index = (last?.index ?: 0) + 1
            StickerPack(index, File(root(), "pack$index").apply { mkdirs() })
        }
        val lastNumber = pack.stickers
            .mapNotNull { it.nameWithoutExtension.removePrefix("s").toIntOrNull() }
            .maxOrNull() ?: 0
        File(pack.dir, "s%03d.webp".format(lastNumber + 1)).writeBytes(webp)
        if (!pack.tray.exists()) pack.tray.writeBytes(trayPng)
        pack
    }
}
