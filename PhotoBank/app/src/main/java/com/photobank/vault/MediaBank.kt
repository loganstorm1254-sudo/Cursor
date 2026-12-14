package com.photobank.vault

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore

class MediaBank(private val context: Context) {
    fun open(name: String, mime: String): PendingFile {
        val kind = kind(name, mime)
        val video = kind.startsWith("video/")
        val collection = if (video) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relative = if (video) {
            Environment.DIRECTORY_MOVIES + "/" + BankProtocol.FOLDER
        } else {
            Environment.DIRECTORY_PICTURES + "/" + BankProtocol.FOLDER
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, kind)
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: error("Could not create $name")
        val output = resolver.openOutputStream(uri) ?: run {
            resolver.delete(uri, null, null)
            error("Could not write $name")
        }
        return PendingFile(resolver, uri, output)
    }

    class PendingFile(
        private val resolver: android.content.ContentResolver,
        private val uri: Uri,
        val output: java.io.OutputStream,
    ) {
        fun finish() {
            output.flush()
            output.close()
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
        }

        fun abort() {
            try {
                output.close()
            } catch (_: Exception) {
            }
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
        }
    }

    private fun kind(name: String, mime: String): String {
        val clean = mime.ifBlank { "application/octet-stream" }
        if (clean.startsWith("image/") || clean.startsWith("video/")) return clean
        return when (name.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heif"
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            else -> clean
        }
    }

    fun recent(limit: Int = 30): List<String> {
        val names = mutableListOf<Pair<Long, String>>()
        names += query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_PICTURES)
        names += query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_MOVIES)
        return names.sortedByDescending { it.first }.take(limit).map { it.second }
    }

    private fun query(collection: Uri, parent: String): List<Pair<Long, String>> {
        val path = "$parent/${BankProtocol.FOLDER}"
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val selection = if (Build.VERSION.SDK_INT >= 29) "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?" else null
        val args = if (Build.VERSION.SDK_INT >= 29) arrayOf("%${BankProtocol.FOLDER}%") else null
        val out = mutableListOf<Pair<Long, String>>()
        context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val pathCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            while (cursor.moveToNext()) {
                val relative = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else path
                if (Build.VERSION.SDK_INT >= 29 && !relative.contains(BankProtocol.FOLDER)) continue
                val name = cursor.getString(nameCol) ?: continue
                out += cursor.getLong(dateCol) to name
            }
        }
        return out
    }
}
