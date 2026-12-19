package com.aistudio.rakanstudio.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class ImportedAudioResult(
    val displayName: String,
    val filePath: String,
    val mimeType: String,
    val durationMs: Long,
)

/**
 * Copies user-selected external audio files (MP3/WAV/M4A/OGG) from Android's zero-permission
 * OpenDocument picker into internal app storage so they remain playable across restarts.
 */
object ExternalAudioManager {
    suspend fun importFromUri(context: Context, uri: Uri): ImportedAudioResult? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val rawName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "audio_${System.currentTimeMillis()}.mp3"

            val mime = resolver.getType(uri) ?: "audio/mpeg"
            val ext = rawName.substringAfterLast('.', missingDelimiterValue = "mp3")
                .lowercase()
                .take(5)
                .ifBlank { "mp3" }

            val dir = File(context.filesDir, "audio_imports").apply { mkdirs() }
            val dest = File(dir, "clip_${UUID.randomUUID().toString().take(10)}.$ext")

            resolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext null

            val durationMs = try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(dest.absolutePath)
                val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                retriever.release()
                durStr?.toLongOrNull() ?: 4000L
            } catch (_: Exception) {
                4000L
            }

            ImportedAudioResult(
                displayName = rawName.substringBeforeLast('.').ifBlank { rawName },
                filePath = dest.absolutePath,
                mimeType = mime,
                durationMs = durationMs.coerceAtLeast(500L),
            )
        } catch (_: Exception) {
            null
        }
    }
}
