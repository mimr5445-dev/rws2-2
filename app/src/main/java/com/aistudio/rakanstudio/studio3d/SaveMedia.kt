package com.aistudio.rakanstudio.studio3d

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore

/** حفظ لقطة PNG في «الصور/RakanStudio». */
fun saveBitmapToMovies(context: Context, bmp: Bitmap, baseName: String): String? {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$baseName-${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/RakanStudio")
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    return try {
        resolver.openOutputStream(uri)?.use { out ->
            if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) return null
        } ?: return null
        uri.toString()
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        null
    }
}
