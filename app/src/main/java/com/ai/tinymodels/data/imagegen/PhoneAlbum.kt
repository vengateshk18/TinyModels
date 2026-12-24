package com.ai.tinymodels.data.imagegen

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

/**
 * Writes into the shared Pictures/TinyModels album through MediaStore. Apps may add their own
 * images there without any storage permission on Android 10 and later (the app's minimum).
 */
internal class PhoneAlbum(private val context: Context) {
    fun publish(png: File, displayName: String) {
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val details = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, details) ?: throw IOException("The photo library refused the image")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("The photo library is not writable")
            output.use { sink -> png.inputStream().use { it.copyTo(sink) } }
            // Only now does the image appear in Photos and other gallery apps.
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (failure: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw failure
        }
    }

    companion object {
        const val ALBUM = "TinyModels"
    }
}
