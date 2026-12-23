package com.aistudio.rakanstudio.studio3d

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * وحدة العرض المشتركة لكل شاشات المحرك الأصلي: GLSurfaceView + الإيماءات + التقاط الإطارات.
 *
 * كل شاشات التطبيق ثلاثية الأبعاد (الاستوديو، الأفلام، غرفة النوم، الجندي) تستخدم
 * هذا العرض وحده — لا مُصيّرات موازية.
 */
class NativeStageController(val handle: Long) {

    internal var glView: GLSurfaceView? = null
    private var pendingCapture: AtomicReference<ByteArray?> = AtomicReference(null)
    private var captureResult: AtomicReference<Bitmap?> = AtomicReference(null)
    private var captureLatch: CountDownLatch? = null

    fun call(json: String): String =
        if (handle != 0L) runCatching { RakanNativeEngine.nativeCall(handle, json) }
            .getOrDefault("{}") else "{}"

    /**
     * تحميل GLB → معرف الممثل. يُنفَّذ على خيط GL (queueEvent) حتى تكون رفعات GPU صحيحة؛
     * من خيط GL مباشرة يُنفَّذ فوراً (تجنّب حجب نفس الخيط).
     */
    fun loadGlb(path: String, name: String, bytes: ByteArray): Int {
        if (handle == 0L) return -1
        val direct = {
            runCatching { RakanNativeEngine.nativeLoadAsset(handle, path, name, bytes) }
                .getOrDefault(-1)
        }
        val view = glView ?: return direct()
        if (Thread.currentThread().name.startsWith("GLThread")) return direct()
        val result = java.util.concurrent.atomic.AtomicInteger(-1)
        val latch = CountDownLatch(1)
        view.queueEvent {
            result.set(direct())
            latch.countDown()
        }
        view.requestRender()
        latch.await(4000, java.util.concurrent.TimeUnit.MILLISECONDS)
        return result.get()
    }

    /**
     * التقاط الإطار الحالي كصورة (على خيط GL ثم Bitmap).
     * يحجب حتى يكتمل الإطار — لا تُستدعِ من الخيط الرئيسي مباشرة.
     */
    fun captureFrameBlocking(timeoutMs: Long = 1500): Bitmap? {
        val view = glView ?: return null
        val w = view.width.coerceAtLeast(1)
        val h = view.height.coerceAtLeast(1)
        val latch = CountDownLatch(1)
        captureLatch = latch
        captureResult.set(null)
        pendingCapture.set(ByteArray(w * h * 4))
        view.requestRender()
        latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        pendingCapture.set(null)
        return captureResult.get()
    }

    /** يُستدعى من onDrawFrame على خيط GL. */
    internal fun onFrameTick(dt: Float) {
        val cap = pendingCapture.get()
        RakanNativeEngine.nativeFrame(handle, dt, cap)
        if (cap != null) {
            val view = glView
            val w = view?.width ?: 0
            val h = view?.height ?: 0
            if (w > 0 && h > 0 && cap.size == w * h * 4) {
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val pixels = IntArray(w * h)
                for (i in 0 until w * h) {
                    val o = i * 4
                    pixels[i] = (cap[o + 3].toInt() shl 24) or
                        (cap[o].toInt() shl 16) or
                        (cap[o + 1].toInt() shl 8) or
                        cap[o + 2].toInt()
                }
                bmp.setPixels(pixels, 0, w, 0, 0, w, h)
                captureResult.set(bmp)
            }
            captureLatch?.countDown()
            captureLatch = null
        }
    }
}

/**
 * عرض المسرح الأصلي: مدار/سحب/تكبير/نقر → أوامر المحرك.
 */
@Composable
fun NativeStageView(
    controller: NativeStageController,
    modifier: Modifier = Modifier,
    onFrame: ((dt: Float) -> Unit)? = null,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            NativeGLSurfaceView(ctx, controller, onFrame).also {
                controller.glView = it
                it.start()
            }
        },
        update = { it.onFrame = onFrame },
    )
}

internal class NativeGLSurfaceView(
    context: Context,
    private val controller: NativeStageController,
    var onFrame: ((dt: Float) -> Unit)?,
) : GLSurfaceView(context) {

    private var lastX = 0f
    private var lastY = 0f
    private var lastDist = 0f
    private var downTime = 0L
    private var moved = false

    fun start() {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        preserveEGLContextOnPause = true
        setRenderer(StageRenderer(controller) { onFrame?.invoke(it) })
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                downTime = System.currentTimeMillis()
                moved = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount == 2) {
                    val dx = event.getX(0) - event.getX(1)
                    val dy = event.getY(0) - event.getY(1)
                    lastDist = sqrt(dx * dx + dy * dy)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    if (abs(dx) + abs(dy) > 2f) moved = true
                    RakanNativeEngine.nativeTouch(controller.handle, 0, 0f, 0f, dx, dy, 0f)
                    lastX = event.x
                    lastY = event.y
                } else if (event.pointerCount == 2) {
                    val cx = (event.getX(0) + event.getX(1)) / 2f
                    val cy = (event.getY(0) + event.getY(1)) / 2f
                    val dx = cx - lastX
                    val dy = cy - lastY
                    if (abs(dx) + abs(dy) > 1f) {
                        RakanNativeEngine.nativeTouch(controller.handle, 1, 0f, 0f, dx, dy, 0f)
                        moved = true
                    }
                    lastX = cx
                    lastY = cy
                    val ax = event.getX(0) - event.getX(1)
                    val ay = event.getY(0) - event.getY(1)
                    val dist = sqrt(ax * ax + ay * ay)
                    if (lastDist > 0f && abs(dist - lastDist) > 2f) {
                        RakanNativeEngine.nativeTouch(controller.handle, 2, 0f, 0f, 0f, 0f, (dist - lastDist) * 2f)
                        moved = true
                    }
                    lastDist = dist
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!moved && System.currentTimeMillis() - downTime < 300) {
                    RakanNativeEngine.nativeTouch(
                        controller.handle, 3,
                        event.x / width.coerceAtLeast(1),
                        event.y / height.coerceAtLeast(1),
                        0f, 0f, 0f,
                    )
                    performClick()
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

private class StageRenderer(
    private val controller: NativeStageController,
    private val onFrame: (Float) -> Unit,
) : GLSurfaceView.Renderer {

    private var lastNanos = 0L

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        RakanNativeEngine.nativeOnSurfaceCreated(controller.handle)
        lastNanos = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        RakanNativeEngine.nativeSurfaceChanged(controller.handle, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (lastNanos == 0L) 1f / 60f
        else ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceIn(0.0005f, 0.1f)
        lastNanos = now
        onFrame(dt)
        controller.onFrameTick(dt)
    }
}
