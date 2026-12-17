package com.bedinmanfredi.clipsticker.sticker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.bedinmanfredi.clipsticker.R
import java.io.File

/** Provider read by WhatsApp, following the contract of the official sticker sample app. */
class StickerContentProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.bedinmanfredi.clipsticker.stickers"

        private const val METADATA = 1
        private const val METADATA_SINGLE = 2
        private const val STICKERS = 3
        private const val ASSET = 4

        private val METADATA_COLUMNS = arrayOf(
            "sticker_pack_identifier",
            "sticker_pack_name",
            "sticker_pack_publisher",
            "sticker_pack_icon",
            "android_play_store_link",
            "ios_app_download_link",
            "sticker_pack_publisher_email",
            "sticker_pack_publisher_website",
            "sticker_pack_privacy_policy_website",
            "sticker_pack_license_agreement_website",
            "image_data_version",
            "whatsapp_will_not_cache_stickers",
            "animated_sticker_pack"
        )
        private val STICKER_COLUMNS = arrayOf(
            "sticker_file_name",
            "sticker_emoji",
            "sticker_accessibility_text"
        )
    }

    private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(AUTHORITY, "metadata", METADATA)
        addURI(AUTHORITY, "metadata/*", METADATA_SINGLE)
        addURI(AUTHORITY, "stickers/*", STICKERS)
        addURI(AUTHORITY, "stickers_asset/*/*", ASSET)
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val ctx = context ?: return null
        val repository = StickerPackRepository(ctx)
        return when (matcher.match(uri)) {
            METADATA -> metadataCursor(repository.packs())
            METADATA_SINGLE -> metadataCursor(listOfNotNull(repository.find(uri.lastPathSegment ?: "")))
            STICKERS -> {
                val pack = repository.find(uri.lastPathSegment ?: "")
                val accessibilityText = ctx.getString(R.string.sticker_accessibility_text)
                MatrixCursor(STICKER_COLUMNS).apply {
                    pack?.stickers?.forEach { addRow(arrayOf<Any>(it.name, "🎬,😂", accessibilityText)) }
                }
            }
            else -> null
        }
    }

    private fun metadataCursor(packs: List<StickerPack>): Cursor = MatrixCursor(METADATA_COLUMNS).apply {
        packs.forEach { pack ->
            addRow(
                arrayOf<Any>(
                    pack.id, pack.name, StickerPackRepository.PUBLISHER, StickerPackRepository.TRAY_FILE,
                    "", "", "", "", "", "",
                    // Grows on every change (add, delete, rename), so WhatsApp reloads the pack.
                    pack.version.toString(),
                    0,
                    // animated_sticker_pack: a pack is all animated or all still.
                    if (pack.animated == false) 0 else 1
                )
            )
        }
    }

    override fun getType(uri: Uri): String? = when (matcher.match(uri)) {
        METADATA -> "vnd.android.cursor.dir/vnd.$AUTHORITY.metadata"
        METADATA_SINGLE -> "vnd.android.cursor.item/vnd.$AUTHORITY.metadata"
        STICKERS -> "vnd.android.cursor.dir/vnd.$AUTHORITY.stickers"
        ASSET -> if (uri.lastPathSegment?.endsWith(".png") == true) "image/png" else "image/webp"
        else -> null
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        if (matcher.match(uri) != ASSET) return null
        val ctx = context ?: return null
        val segments = uri.pathSegments
        if (segments.size != 3) return null
        val pack = StickerPackRepository(ctx).find(segments[1]) ?: return null
        val name = segments[2]
        if (name.contains('/') || name.contains("..")) return null
        val file = File(pack.dir, name)
        if (!file.exists()) return null
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(descriptor, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
