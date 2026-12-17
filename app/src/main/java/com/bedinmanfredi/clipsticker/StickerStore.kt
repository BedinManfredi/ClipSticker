package com.bedinmanfredi.clipsticker

import android.content.Context
import java.io.File

/**
 * Pacchetti sticker su disco: filesDir/stickers/pack<N>/sNNN.webp + tray.png.
 * Un pacchetto WhatsApp contiene da 3 a 30 sticker: al 31° se ne apre uno nuovo.
 */
object StickerStore {

    const val MIN_PER_PACK = 3
    const val MAX_PER_PACK = 30
    const val TRAY_FILE = "tray.png"
    const val PUBLISHER = "ClipSticker"

    data class Pack(val index: Int, val dir: File) {
        val id: String get() = "pack$index"
        val name: String get() = if (index == 1) "ClipSticker" else "ClipSticker $index"
        val tray: File get() = File(dir, TRAY_FILE)
        val stickers: List<File>
            get() = dir.listFiles { f -> f.extension == "webp" }?.sortedBy { it.name } ?: emptyList()
        val canAddToWhatsApp: Boolean get() = stickers.size >= MIN_PER_PACK && tray.exists()
    }

    private fun root(context: Context): File =
        File(context.filesDir, "stickers").apply { mkdirs() }

    fun packs(context: Context): List<Pack> =
        root(context).listFiles { f -> f.isDirectory && f.name.startsWith("pack") }
            ?.mapNotNull { dir -> dir.name.removePrefix("pack").toIntOrNull()?.let { Pack(it, dir) } }
            ?.sortedBy { it.index }
            ?: emptyList()

    fun find(context: Context, id: String): Pack? = packs(context).firstOrNull { it.id == id }

    @Synchronized
    fun addSticker(context: Context, webp: ByteArray, trayPng: ByteArray): Pack {
        val all = packs(context)
        val pack = all.lastOrNull()?.takeIf { it.stickers.size < MAX_PER_PACK }
            ?: Pack((all.lastOrNull()?.index ?: 0) + 1, File(root(context), "pack${(all.lastOrNull()?.index ?: 0) + 1}")).also { it.dir.mkdirs() }
        val next = (pack.stickers.mapNotNull { it.nameWithoutExtension.removePrefix("s").toIntOrNull() }.maxOrNull() ?: 0) + 1
        File(pack.dir, "s%03d.webp".format(next)).writeBytes(webp)
        if (!pack.tray.exists()) pack.tray.writeBytes(trayPng)
        return pack
    }

    fun deleteSticker(file: File) {
        file.delete()
    }
}
