package com.aistudio.rakanstudio.film3d

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * The only native services the film studio page may call: speech synthesis, saving the
 * exported film to the gallery, and keeping the screen on while it renders.
 */
class FilmStudioBridge(
    private val activity: Activity,
    private val webView: WebView,
    private val onExit: () -> Unit,
) {
    private class Export(
        val uri: Uri,
        val channel: FileChannel,
        val closeAll: () -> Unit,
        val file: File?,
    )

    private val exports = ConcurrentHashMap<String, Export>()
    private val counter = AtomicInteger()
    private val context: Context get() = activity.applicationContext

    @JavascriptInterface
    fun exit() = activity.runOnUiThread(onExit)

    @JavascriptInterface
    fun keepAwake(on: Boolean) = activity.runOnUiThread {
        if (on) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // ------------------------------------------------------------------ film export

    /** Returns an id for [exportWrite], or null when the file cannot be created. */
    @JavascriptInterface
    fun exportBegin(name: String, mime: String): String? = runCatching {
        val id = "e${counter.incrementAndGet()}"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Rakan")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            val fd: ParcelFileDescriptor = resolver.openFileDescriptor(uri, "rw") ?: return null
            val out = FileOutputStream(fd.fileDescriptor)
            exports[id] = Export(uri, out.channel, { out.close(); fd.close() }, null)
        } else {
            // Android 8 and 9: the app's own movie folder needs no storage permission.
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "updates/films").apply { mkdirs() }
            val file = File(dir, name)
            val out = RandomAccessFile(file, "rw").apply { setLength(0) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            exports[id] = Export(uri, out.channel, { out.close() }, file)
        }
        id
    }.getOrNull()

    /** Writes at an absolute position; an MP4 header is patched after the frames. */
    @JavascriptInterface
    fun exportWrite(id: String, position: String, base64: String): Boolean = runCatching {
        val export = exports[id] ?: return false
        val buffer = ByteBuffer.wrap(Base64.decode(base64, Base64.DEFAULT))
        var at = position.toLong()
        while (buffer.hasRemaining()) at += export.channel.write(buffer, at)
        true
    }.getOrDefault(false)

    @JavascriptInterface
    fun exportEnd(id: String): String? = runCatching {
        val export = exports.remove(id) ?: return null
        export.closeAll()
        if (export.file == null) {
            val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            context.contentResolver.update(export.uri, done, null, null)
        }
        export.uri.toString()
    }.getOrNull()

    @JavascriptInterface
    fun exportAbort(id: String) {
        val export = exports.remove(id) ?: return
        runCatching { export.closeAll() }
        runCatching { export.file?.delete() ?: context.contentResolver.delete(export.uri, null, null) }
    }

    @JavascriptInterface
    fun openVideo(uri: String) = launch(
        Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), "video/mp4"),
        uri,
    )

    @JavascriptInterface
    fun shareVideo(uri: String) = launch(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("video/mp4")
                .putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            null,
        ),
        uri,
    )

    private fun launch(intent: Intent, uri: String) = activity.runOnUiThread {
        // Only films this studio saved may leave through here.
        if (!uri.startsWith("content://")) return@runOnUiThread
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { activity.startActivity(intent) }
            .onFailure { Toast.makeText(activity, "لا يوجد تطبيق لفتح الفيديو", Toast.LENGTH_LONG).show() }
    }

    // ------------------------------------------------------------------ spoken lines

    private var speech: TextToSpeech? = null
    private var speechReady: Boolean? = null
    private val waiting = mutableListOf<() -> Unit>()

    /** Speaks [text] into a WAV file and answers window.__native(id, ok, base64OrMessage). */
    @JavascriptInterface
    fun tts(text: String, pitch: Float, rate: Float, id: String) = activity.runOnUiThread {
        val job = { synthesize(text, pitch, rate, id) }
        when (speechReady) {
            true -> job()
            false -> answer(id, false, NO_VOICE)
            null -> {
                waiting += job
                if (speech == null) {
                    speech = TextToSpeech(context) { status ->
                        activity.runOnUiThread {
                            speechReady = status == TextToSpeech.SUCCESS
                            val jobs = waiting.toList()
                            waiting.clear()
                            jobs.forEach { it() }
                        }
                    }
                }
            }
        }
    }

    private fun synthesize(text: String, pitch: Float, rate: Float, id: String) {
        val engine = speech
        if (engine == null || speechReady != true) return answer(id, false, NO_VOICE)
        val locale = if (text.any { it in '\u0600'..'\u06FF' }) Locale.forLanguageTag("ar") else Locale.ENGLISH
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
            return answer(id, false, "الصوت العربي غير مثبت. ثبّته من إعدادات الجهاز: تحويل النص إلى كلام.")
        }
        engine.setPitch(pitch.coerceIn(0.4f, 2f))
        engine.setSpeechRate(rate.coerceIn(0.4f, 2f))
        val file = File(context.cacheDir, "line_$id.wav")
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                val target = File(context.cacheDir, "line_$utteranceId.wav")
                val data = runCatching { Base64.encodeToString(target.readBytes(), Base64.NO_WRAP) }.getOrNull()
                target.delete()
                answer(utteranceId.orEmpty(), !data.isNullOrEmpty(), data ?: NO_VOICE)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = answer(utteranceId.orEmpty(), false, NO_VOICE)

            override fun onError(utteranceId: String?, errorCode: Int) =
                answer(utteranceId.orEmpty(), false, NO_VOICE)
        })
        if (engine.synthesizeToFile(text, Bundle(), file, id) != TextToSpeech.SUCCESS) answer(id, false, NO_VOICE)
    }

    private fun answer(id: String, ok: Boolean, data: String) {
        val quoted = org.json.JSONObject.quote(data)
        webView.post { webView.evaluateJavascript("window.__native(${org.json.JSONObject.quote(id)},$ok,$quoted)", null) }
    }

    fun release() {
        exports.keys.toList().forEach(::exportAbort)
        speech?.shutdown()
        speech = null
        keepAwake(false)
    }

    private companion object {
        const val NO_VOICE = "النطق الآلي غير متاح على هذا الجهاز. سجّل الجملة بصوتك بدلا من ذلك."
    }
}
