package com.valkyrie.companion

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Saves files pulled off the Flipper into the phone's PUBLIC Downloads/Valkyrie folder so they show up
 * in the Files/Downloads app and in any file browser (unlike the app-private sd_pull/ dir).
 *
 * API 29+ (scoped storage): MediaStore.Downloads, no permission needed.
 * API 26-28 (legacy): Environment public Downloads dir, needs WRITE_EXTERNAL_STORAGE (maxSdkVersion 28).
 */
object Downloads {
    data class Saved(val displayPath: String, val uri: Uri?)

    fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "sub", "txt", "log", "nfc", "rfid", "ir", "u2f", "keys", "fmf" -> "text/plain"
            "json" -> "application/json"
            "png" -> "image/png"
            "bmp" -> "image/bmp"
            "tgz", "gz" -> "application/gzip"
            "tar" -> "application/x-tar"
            else -> "application/octet-stream"
        }
    }

    /** Write [bytes] to Download/Valkyrie/[name]. Returns where it landed, or null on failure. */
    fun save(ctx: Context, name: String, bytes: ByteArray): Saved? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = ctx.contentResolver
            val relPath = Environment.DIRECTORY_DOWNLOADS
            // Replace an existing same-named entry so re-pulls don't pile up "name (1).sub".
            val existing = findExisting(ctx, name, relPath)
            if (existing != null) resolver.delete(existing, null, null)
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mimeFor(name))
                put(MediaStore.Downloads.RELATIVE_PATH, relPath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: run {
                resolver.delete(uri, null, null); return null
            }
            values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            Saved("Download/$name", uri)
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                .apply { mkdirs() }
            val f = File(dir, name)
            f.writeBytes(bytes)
            Saved("Download/$name", Uri.fromFile(f))
        }
    }.getOrNull()

    private fun findExisting(ctx: Context, name: String, relPath: String): Uri? = runCatching {
        val proj = arrayOf(MediaStore.Downloads._ID)
        // Match the Downloads root exactly (RELATIVE_PATH is stored as "Download/"), not subfolders.
        val sel = "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH} IN (?,?)"
        ctx.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, sel, arrayOf(name, "$relPath/", relPath), null
        )?.use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(c.getColumnIndexOrThrow(MediaStore.Downloads._ID))
                return@runCatching Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString())
            }
        }
        null
    }.getOrNull()
}
