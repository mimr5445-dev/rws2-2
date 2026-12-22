package com.aistudio.rakanstudio.ui.screens

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import java.io.File
import java.io.FileOutputStream
import java.util.Base64

/**
 * استوديو ركان ثلاثي الأبعاد — متصفح WebGL مدمج (Three.js) داخل التطبيق:
 * مكتبة شخصيات عظمية (Rigged) وأماكن ومدن، مختبر حركة وعظام ذكية (IK) وفيزياء
 * ديناميكية، وغرفة إخراج لبناء الأفلام وتسجيلها (WebM).
 *
 * يُحمَّل كل شيء محلياً من assets/studio3d عبر WebViewAssetLoader (بدون إنترنت)،
 * مع دعم استيراد ملفات GLB/FBX/OBJ/VRM من الجهاز وحفظ التسجيلات في «التنزيلات».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Studio3dScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val fileChooserCallback = remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    // عند موت مُصيِّر WebView (GPU/ذاكرة) نعيد إنشاءه بدلاً من إخراج المستخدم من التطبيق
    val webEngineGeneration = remember { mutableIntStateOf(0) }
    val webCrashed = remember { mutableStateOf(false) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data: Intent? = result.data
        var uris: Array<Uri>? = WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
        if (uris == null && result.resultCode == Activity.RESULT_OK) {
            val single = data?.data
            val extra = data?.clipData
            uris = when {
                extra != null -> (0 until extra.itemCount).map { extra.getItemAt(it).uri }.toTypedArray()
                single != null -> arrayOf(single)
                else -> null
            }
        }
        fileChooserCallback.value?.onReceiveValue(uris)
        fileChooserCallback.value = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "استوديو ركان ثلاثي الأبعاد",
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("studio3d_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "رجوع",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF10141B),
                    titleContentColor = Color(0xFFF0B429),
                    navigationIconContentColor = Color(0xFFF0B429),
                ),
            )
        },
        containerColor = Color(0xFF0A0C10),
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFF0A0C10)),
        ) {
            if (webCrashed.value) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "توقّف محرّك العرض ثلاثي الأبعاد مؤقتاً",
                        color = Color(0xFFF0B429),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "لا تقلق — بياناتك محفوظة. أعد المحاولة للمتابعة.",
                        color = Color(0xFFB8C7D9),
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = {
                            webCrashed.value = false
                            webEngineGeneration.intValue++
                        },
                    ) {
                        Text("إعادة التشغيل")
                    }
                }
            } else {
                key(webEngineGeneration.intValue) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("studio3d_webview"),
                    factory = { ctx ->
                        runCatching {
                            WebView(ctx).apply {
                                setBackgroundColor(0xFF0A0C10.toInt())
                                setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)

                                val assetLoader = WebViewAssetLoader.Builder()
                                    .addPathHandler("assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
                                    .build()

                                webViewClient = object : WebViewClientCompat() {
                                    override fun shouldInterceptRequest(
                                        view: WebView,
                                        url: String,
                                    ) = assetLoader.shouldInterceptRequest(Uri.parse(url))

                                    @androidx.annotation.RequiresApi(26)
                                    override fun onRenderProcessGone(
                                        view: WebView,
                                        detail: android.webkit.WebViewClient.RenderProcessGoneDetail,
                                    ): Boolean {
                                        // موت مُصيِّر WebView: لا ندع النظام يقتل التطبيق
                                        (view.parent as? android.view.ViewGroup)?.removeView(view)
                                        view.destroy()
                                        webCrashed.value = true
                                        return true
                                    }
                                }

                        webChromeClient = object : WebChromeClient() {
                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?,
                            ): Boolean {
                                fileChooserCallback.value?.onReceiveValue(null)
                                fileChooserCallback.value = filePathCallback
                                val intent = fileChooserParams?.createIntent()
                                    ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                        type = "*/*"
                                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                    }
                                return try {
                                    fileChooserLauncher.launch(intent)
                                    true
                                } catch (e: Exception) {
                                    fileChooserCallback.value = null
                                    false
                                }
                            }
                        }

                        @Suppress("SetJavaScriptEnabled")
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = false
                            allowContentAccess = false
                            mediaPlaybackRequiresUserGesture = false
                            cacheMode = WebSettings.LOAD_DEFAULT
                            textZoom = 100
                        }

                        addJavascriptInterface(
                            Studio3dBridge(ctx),
                            "RakanBridge",
                        )

                        loadUrl("https://appassets.androidplatform.net/assets/studio3d/index.html")
                    }
                        }.getOrElse {
                            // فشل إنشاء WebView على هذا الجهاز — نعرض شاشة احتياطية
                            webCrashed.value = true
                            android.view.View(ctx)
                        }
                    },
                )
                }
            }
        }
    }
}

/**
 * جسر JS ← Android: يحفظ ملفات المشروع/الفيديو/الصور من الويب إلى «التنزيلات».
 * المنصة تعرض الملفات أولاً عبر هذا الجسر إن وُجد، وإلا تستخدم تنزيل المتصفح.
 */
class Studio3dBridge(private val context: Context) {

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun saveBase64(fileName: String, base64Data: String) {
        try {
            val bytes = Base64.getDecoder().decode(base64Data)
            val safeName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val saved = saveToDownloads(safeName, bytes)
            mainHandler.post {
                Toast.makeText(
                    context,
                    if (saved != null) "تم الحفظ: $saved" else "تعذر حفظ الملف",
                    Toast.LENGTH_LONG,
                ).show()
            }
        } catch (e: Exception) {
            mainHandler.post {
                Toast.makeText(context, "خطأ في الحفظ: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun saveToDownloads(name: String, bytes: ByteArray): String? {
        return if (android.os.Build.VERSION.SDK_INT >= 29) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, guessMime(name))
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/RakanStudio")
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            "Downloads/RakanStudio/$name"
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: return null
            val file = File(dir, name)
            FileOutputStream(file).use { it.write(bytes) }
            file.absolutePath
        }
    }

    private fun guessMime(name: String): String = when {
        name.endsWith(".webm") -> "video/webm"
        name.endsWith(".mp4") -> "video/mp4"
        name.endsWith(".png") -> "image/png"
        name.endsWith(".jpg") || name.endsWith(".jpeg") -> "image/jpeg"
        name.endsWith(".json") -> "application/json"
        name.endsWith(".glb") -> "model/gltf-binary"
        else -> "application/octet-stream"
    }
}
