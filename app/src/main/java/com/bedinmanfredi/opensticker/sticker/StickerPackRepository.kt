package com.bedinmanfredi.opensticker.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import org.json.JSONObject

/**
 * One sticker pack on disk: filesDir/stickers/pack<N>/ with sNNN.webp files (and sNNN.opus for those
 * with a sound), tray.png and pack.json.
 * [version] grows on every change, so WhatsApp knows it has to reload the pack.
 *
 * WhatsApp does not accept packs that mix animated and still stickers: [animated] is decided by
 * the first sticker added, and is null while the pack is empty.
 */
data class StickerPack(val index: Int, val dir: File, val name: String, val version: Int, val animated: Boolean?) {
    val id: String get() = "pack$index"
    val tray: File get() = File(dir, StickerPackRepository.TRAY_FILE)
    val stickers: List<File>
        get() = dir.listFiles { f -> f.extension == "webp" }?.sortedBy { it.name } ?: emptyList()
    val isFull: Boolean get() = stickers.size >= StickerPackRepository.MAX_PER_PACK

    /** Sound played when the sticker is tapped in a chat, or null for a silent sticker. */
    fun soundOf(sticker: File): File? =
        File(dir, "${sticker.nameWithoutExtension}.${StickerSound.EXTENSION}").takeIf { it.exists() }

    val hasSounds: Boolean get() = stickers.any { soundOf(it) != null }

    /** True when a sticker of that kind can go into this pack. */
    fun accepts(animatedSticker: Boolean): Boolean = !isFull && (animated == null || animated == animatedSticker)

    val canAddToWhatsApp: Boolean
        get() = stickers.size >= StickerPackRepository.MIN_PER_PACK && tray.exists()
}

/**
 * Sticker packs stored in the app's private storage. The user names them and chooses where each
 * sticker goes. WhatsApp requires 3 to 30 stickers per pack.
 */
class StickerPackRepository(context: Context) {

    companion object {
        const val MIN_PER_PACK = 3
        const val MAX_PER_PACK = 30
        const val MAX_NAME_LENGTH = 40
        const val TRAY_FILE = "tray.png"
        const val PUBLISHER = "OpenSticker"
        private const val META_FILE = "pack.json"
        private const val DEFAULT_NAME = "OpenSticker"
        private val LOCK = Any()
    }

    private val appContext = context.applicationContext

    private fun root(): File = File(appContext.filesDir, "stickers").apply { mkdirs() }

    /** All packs, oldest first. There is always at least one: a default pack is created if needed. */
    fun packs(): List<StickerPack> = synchronized(LOCK) {
        val existing = readPacks()
        if (existing.isNotEmpty()) existing else listOf(createLocked(DEFAULT_NAME))
    }

    fun find(id: String): StickerPack? = synchronized(LOCK) { readPacks().firstOrNull { it.id == id } }

    fun create(name: String): StickerPack = synchronized(LOCK) { createLocked(cleanName(name)) }

    fun rename(id: String, name: String) = synchronized(LOCK) {
        val pack = readPacks().firstOrNull { it.id == id } ?: return@synchronized
        writeMeta(pack.dir, cleanName(name), pack.version + 1, pack.animated)
    }

    fun delete(id: String) = synchronized(LOCK) {
        readPacks().firstOrNull { it.id == id }?.dir?.deleteRecursively()
        Unit
    }

    fun deleteSticker(id: String, sticker: File) = synchronized(LOCK) {
        val pack = readPacks().firstOrNull { it.id == id } ?: return@synchronized
        val sound = pack.soundOf(sticker)
        if (sticker.parentFile != pack.dir || !sticker.delete()) return@synchronized
        sound?.delete()
        // An emptied pack can take either kind again; its icon belonged to the old stickers.
        val empty = pack.stickers.isEmpty()
        if (empty) pack.tray.delete()
        writeMeta(pack.dir, pack.name, pack.version + 1, if (empty) null else pack.animated)
    }

    /**
     * Adds a sticker to the pack. Returns the updated pack, or null if the pack is missing, full
     * or holds stickers of the other kind. [sound] is an ".opus" file, or null for a silent sticker.
     */
    fun addSticker(
        id: String,
        webp: ByteArray,
        trayPng: ByteArray,
        animated: Boolean,
        sound: ByteArray? = null
    ): StickerPack? = synchronized(LOCK) {
        val pack = readPacks().firstOrNull { it.id == id } ?: return@synchronized null
        if (!pack.accepts(animated)) return@synchronized null
        val lastNumber = pack.stickers
            .mapNotNull { it.nameWithoutExtension.removePrefix("s").toIntOrNull() }
            .maxOrNull() ?: 0
        val name = "s%03d".format(lastNumber + 1)
        // The sound goes first: the sticker file is what makes the pair visible.
        if (sound != null) File(pack.dir, "$name.${StickerSound.EXTENSION}").writeBytes(sound)
        File(pack.dir, "$name.webp").writeBytes(webp)
        if (!pack.tray.exists()) pack.tray.writeBytes(trayPng)
        writeMeta(pack.dir, pack.name, pack.version + 1, animated)
        pack.copy(version = pack.version + 1, animated = animated)
    }

    /** Small still image of a sticker (first frame), or null when the file can't be read. */
    fun thumbnail(sticker: File): Bitmap? =
        BitmapFactory.decodeFile(sticker.path, BitmapFactory.Options().apply { inSampleSize = 3 })

    private fun readPacks(): List<StickerPack> = root().listFiles { f -> f.isDirectory && f.name.startsWith("pack") }
        ?.mapNotNull { dir -> dir.name.removePrefix("pack").toIntOrNull()?.let { readPack(it, dir) } }
        ?.sortedBy { it.index }
        ?: emptyList()

    private fun readPack(index: Int, dir: File): StickerPack {
        val meta = try {
            JSONObject(File(dir, META_FILE).readText())
        } catch (_: Exception) {
            null
        }
        // Packs created before names existed have no pack.json: keep the name they had.
        val fallbackName = if (index == 1) DEFAULT_NAME else "$DEFAULT_NAME $index"
        val name = meta?.optString("name").orEmpty().ifBlank { fallbackName }
        // Old packs used their sticker count as version: start above any count so it only grows.
        val version = meta?.optInt("version", 0)?.takeIf { it > 0 } ?: MAX_PER_PACK + 1
        // Packs created before still stickers existed hold animated ones.
        val hasStickers = dir.listFiles { f -> f.extension == "webp" }?.isNotEmpty() == true
        val animated = when {
            meta != null && meta.has("animated") -> meta.optBoolean("animated")
            hasStickers -> true
            else -> null
        }
        return StickerPack(index, dir, name, version, animated)
    }

    private fun createLocked(name: String): StickerPack {
        val index = (readPacks().maxOfOrNull { it.index } ?: 0) + 1
        val dir = File(root(), "pack$index").apply { mkdirs() }
        writeMeta(dir, name, MAX_PER_PACK + 1, null)
        return StickerPack(index, dir, name, MAX_PER_PACK + 1, null)
    }

    private fun writeMeta(dir: File, name: String, version: Int, animated: Boolean?) {
        val meta = JSONObject().put("name", name).put("version", version)
        if (animated != null) meta.put("animated", animated)
        File(dir, META_FILE).writeText(meta.toString())
    }

    private fun cleanName(name: String): String = name.trim().take(MAX_NAME_LENGTH).ifBlank { DEFAULT_NAME }
}
