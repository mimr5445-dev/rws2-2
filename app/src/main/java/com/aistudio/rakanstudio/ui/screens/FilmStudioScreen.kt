package com.aistudio.rakanstudio.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContextWrapper
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.aistudio.rakanstudio.film3d.FilmStudioBridge
import com.aistudio.rakanstudio.ui.theme.PaperSoft
import com.aistudio.rakanstudio.ui.theme.PaperText
import java.io.ByteArrayInputStream

private val StudioBackground = Color(0xFF101114)

/** A private https origin, answered from the APK. Nothing is requested from the network. */
private const val HOST = "appassets.androidplatform.net"
private const val START = "https://$HOST/assets/studio3d/index.html"

/**
 * The 3D film studio: rigged characters, places, motion capture, cameras and MP4 export.
 * The studio itself is the web bundle in assets/studio3d (source in /studio3d).
 */
@Composable
fun FilmStudioScreen(onBack: () -> Unit) {
    var session by remember { mutableIntStateOf(0) }
    var crashed by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(StudioBackground).safeDrawingPadding().imePadding()) {
        if (crashed) {
            BackHandler(onBack = onBack)
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    "توقف الاستوديو لأن ذاكرة الجهاز امتلأت. فيلمك محفوظ.",
                    color = PaperText,
                    textAlign = TextAlign.Center,
                )
                Text("أغلق التطبيقات الأخرى أو استخدم مكانا أخف من «المدينة».", color = PaperSoft, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { session++; crashed = false }) { Text("افتح من جديد") }
                    OutlinedButton(onClick = onBack) { Text("رجوع") }
                }
            }
        } else {
            key(session) { StudioWebView(onBack = onBack, onCrash = { crashed = true }) }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun StudioWebView(onBack: () -> Unit, onCrash: () -> Unit) {
    val context = LocalContext.current
    val currentOnBack by rememberUpdatedState(onBack)
    val currentOnCrash by rememberUpdatedState(onCrash)
    val pending = remember { PendingRequests() }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        pending.files?.onReceiveValue(uris.toTypedArray())
        pending.files = null
    }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pending.microphone?.let { if (granted) it.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) else it.deny() }
        pending.microphone = null
    }

    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(0xFF101114.toInt())
            overScrollMode = WebView.OVER_SCROLL_NEVER
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = false
                textZoom = 100
                setSupportZoom(false)
            }
            webViewClient = StudioClient(context.applicationContext) { currentOnCrash() }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    view: WebView?,
                    callback: ValueCallback<Array<Uri>>,
                    params: FileChooserParams?,
                ): Boolean {
                    pending.files?.onReceiveValue(null)
                    pending.files = callback
                    val types = params?.acceptTypes.orEmpty().filter { it.contains('/') }.ifEmpty { listOf("*/*") }
                    return runCatching { filePicker.launch(types.toTypedArray()) }
                        .onFailure { pending.files = null }.isSuccess
                }

                override fun onPermissionRequest(request: PermissionRequest) {
                    val wantsMicrophone = request.origin.host == HOST &&
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources
                    when {
                        !wantsMicrophone -> request.deny()
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED ->
                            request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                        else -> {
                            pending.microphone = request
                            microphone.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }

                override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                    if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        android.util.Log.w("FilmStudio", "${message.message()} (${message.lineNumber()})")
                    }
                    return true
                }
            }
        }
    }

    DisposableEffect(webView) {
        val bridge = context.findActivity()?.let { FilmStudioBridge(it, webView) { currentOnBack() } }
        if (bridge != null) webView.addJavascriptInterface(bridge, "RakanNative")
        webView.loadUrl(START)
        onDispose {
            bridge?.release()
            webView.removeJavascriptInterface("RakanNative")
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
    }

    LifecycleResumeEffect(webView) {
        webView.onResume()
        onPauseOrDispose { webView.onPause() }
    }

    // Back closes a dialog, a selection or the open film first, then leaves the studio.
    BackHandler {
        webView.evaluateJavascript("window.__back ? window.__back() : 'false'") { handled ->
            if (handled?.contains("true") != true) currentOnBack()
        }
    }

    AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize().testTag("film_studio_web"))
}

private class PendingRequests {
    var files: ValueCallback<Array<Uri>>? = null
    var microphone: PermissionRequest? = null
}

private class StudioClient(
    private val context: Context,
    private val onCrash: () -> Unit,
) : WebViewClient() {

    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (url.scheme != "https" && url.scheme != "http") return null // blob: and data: stay inside the page
        val path = url.path.orEmpty().removePrefix("/assets/")
        val stream = if (url.host == HOST && ".." !in path) runCatching { context.assets.open(path) }.getOrNull() else null
        if (stream == null) {
            return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
        val mime = mimeOf(path)
        val encoding = if (mime.startsWith("text/") || mime == "application/json") "utf-8" else null
        return WebResourceResponse(mime, encoding, 200, "OK", mapOf("Cache-Control" to "no-cache"), stream)
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean = request.url.host != HOST

    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
        onCrash()
        return true
    }

    private fun mimeOf(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "html" -> "text/html"
        "js", "mjs" -> "text/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "wasm" -> "application/wasm"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "wav" -> "audio/wav"
        "glb" -> "model/gltf-binary"
        else -> "application/octet-stream"
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
