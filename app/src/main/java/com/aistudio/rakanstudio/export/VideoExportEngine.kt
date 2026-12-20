package com.aistudio.rakanstudio.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import com.aistudio.rakanstudio.data.MotionCatalogRepository
import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.data.model.StageLightingRig
import com.aistudio.rakanstudio.engine.SceneEvaluator
import com.aistudio.rakanstudio.gl.GlSceneSnapshot
import com.aistudio.rakanstudio.gl.RakanGlRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class VideoExportScope(val label: String, val description: String) {
    FULL_SCENE("المشهد الكامل", "تصدير كل اللقطات بالترتيب"),
    ACTIVE_SHOT("اللقطة الحالية", "تصدير اللقطة المحددة فقط"),
}

enum class VideoResolutionPreset(
    val label: String,
    val badge: String,
    val longSide: Int,
    val shortSide: Int,
) {
    HD_720("720p HD", "سريع وخفيف", 1280, 720),
    FHD_1080("1080p Full HD", "موصى به", 1920, 1080),
    QHD_2K("2K QHD", "دقة فائقة", 2560, 1440),
    UHD_4K("4K Cinema", "أعلى جودة", 3840, 2160),
}

enum class VideoAspectPreset(val label: String) {
    WIDE_16_9("16:9"),
    VERTICAL_9_16("9:16"),
    SQUARE_1_1("1:1"),
}

enum class VideoQualityTier(val label: String, val bitrateMul: Float) {
    BALANCED("متوازن", 0.72f),
    HIGH("عالي", 1.15f),
    CINEMA("سينمائي", 1.85f),
}

data class VideoExportConfig(
    val scope: VideoExportScope = VideoExportScope.FULL_SCENE,
    val resolution: VideoResolutionPreset = VideoResolutionPreset.FHD_1080,
    val aspect: VideoAspectPreset = VideoAspectPreset.WIDE_16_9,
    val fps: Int = 30,
    val quality: VideoQualityTier = VideoQualityTier.HIGH,
    val includeVfx: Boolean = true,
    val includeFire: Boolean = true,
    val includeGrid: Boolean = false,
) {
    fun targetSize(): Pair<Int, Int> {
        val raw = when (aspect) {
            VideoAspectPreset.WIDE_16_9 -> resolution.longSide to resolution.shortSide
            VideoAspectPreset.VERTICAL_9_16 -> resolution.shortSide to resolution.longSide
            VideoAspectPreset.SQUARE_1_1 -> resolution.shortSide to resolution.shortSide
        }
        // Align to multiples of 16 for universal H.264 encoder compatibility
        val w = ((raw.first / 16) * 16).coerceAtLeast(320)
        val h = ((raw.second / 16) * 16).coerceAtLeast(320)
        return w to h
    }

    fun targetBitrate(width: Int, height: Int): Int {
        val pixels = width.toLong() * height.toLong()
        val fpsScale = (fps / 30f).coerceIn(0.8f, 1.8f)
        // Roughly 8 Mbps for 1080p30 High, scaling sensibly across resolutions/quality tiers
        val base = (pixels * 3.8f * fpsScale * quality.bitrateMul).toLong()
        return base.coerceIn(2_500_000L, 48_000_000L).toInt()
    }
}

sealed class VideoExportStatus {
    data object Idle : VideoExportStatus()
    data class Preparing(val message: String) : VideoExportStatus()
    data class Exporting(
        val currentFrame: Int,
        val totalFrames: Int,
        val width: Int,
        val height: Int,
        val fps: Int,
        val etaSeconds: Int,
    ) : VideoExportStatus() {
        val progress: Float get() = if (totalFrames <= 0) 0f else (currentFrame.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
    }
    data class Completed(
        val uri: Uri,
        val fileName: String,
        val width: Int,
        val height: Int,
        val fps: Int,
        val durationSec: Float,
        val sizeBytes: Long,
        val clampedWarning: String? = null,
    ) : VideoExportStatus()
    data class Failed(val message: String) : VideoExportStatus()
    data object Cancelled : VideoExportStatus()
}

/**
 * Hardware-accelerated offscreen EGL -> OpenGL ES 2.0 -> MediaCodec (H.264/AVC) -> MediaMuxer
 * MP4 video exporter that renders the exact 3D stage (lighting rig, volumetric shafts, sun glare,
 * dynamic weather, cloth physics, and post-processing) directly into an MP4 file saved in MediaStore.
 */
class VideoExportEngine(
    private val context: Context,
    private val catalogRepo: MotionCatalogRepository,
) {
    @Volatile
    private var cancelFlag = false

    fun requestCancel() {
        cancelFlag = true
    }

    suspend fun export(
        scenario: MotionScenario,
        config: VideoExportConfig,
        activeShotId: String?,
        showRigOverlay: Boolean,
        sunElevation: Float,
        sunAzimuth: Float,
        stageRig: StageLightingRig?,
        orbitYaw: Float,
        orbitPitch: Float,
        orbitDist: Float,
        panX: Float,
        panZ: Float,
        onStatus: (VideoExportStatus) -> Unit,
    ): VideoExportStatus = withContext(Dispatchers.Default) {
        cancelFlag = false
        onStatus(VideoExportStatus.Preparing("جارٍ تهيئة مشفّر الفيديو H.264..."))

        // Determine time range from scope
        val targetShot = scenario.shots?.find { it.id == activeShotId } ?: scenario.shots?.firstOrNull()
        val startT = if (config.scope == VideoExportScope.ACTIVE_SHOT && targetShot != null) {
            targetShot.start.coerceAtLeast(0f)
        } else 0f
        val rawDur = if (config.scope == VideoExportScope.ACTIVE_SHOT && targetShot != null) {
            targetShot.duration.coerceAtLeast(0.5f)
        } else scenario.duration.coerceAtLeast(1f)
        val endT = (startT + rawDur).coerceAtMost(scenario.duration.coerceAtLeast(startT + 0.5f))
        val durationSec = (endT - startT).coerceAtLeast(0.5f)

        val fps = config.fps.coerceIn(15, 60)
        val totalFrames = (durationSec * fps).toInt().coerceAtLeast(fps / 2)
        val (requestedW, requestedH) = config.targetSize()

        var encoder: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        var tempFile: File? = null
        var muxerStarted = false

        try {
            // Find supported H.264 encoder & verify/clamp resolution if device codec tops out below 4K
            val (codecName, finalW, finalH, clampWarn) = resolveEncoderAndSize(requestedW, requestedH, fps)
            val bitrate = config.targetBitrate(finalW, finalH)

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, finalW, finalH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val activeEncoder = if (codecName != null) {
                MediaCodec.createByCodecName(codecName)
            } else {
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            }
            encoder = activeEncoder
            activeEncoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = activeEncoder.createInputSurface()
            activeEncoder.start()

            // Create temporary MP4 file in app cache then copy cleanly into MediaStore gallery
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safeTitle = scenario.title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").trim('_').take(24).ifEmpty { "scene" }
            val fileName = "RakanStudio_${safeTitle}_${finalW}x${finalH}_${fps}fps_$timestamp.mp4"
            val outTemp = File(context.cacheDir, "export_$timestamp.mp4")
            tempFile = outTemp
            if (outTemp.exists()) outTemp.delete()

            val activeMuxer = MediaMuxer(outTemp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = activeMuxer

            // Setup dedicated offscreen EGL14 context bound to encoder's InputSurface
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) throw IllegalStateException("تعذّر فتح محرك الرسوم EGL")
            val versions = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, versions, 0, versions, 1)) {
                throw IllegalStateException("تعذّر تهيئة EGL")
            }

            val configAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
            val eglConfig = configs[0] ?: throw IllegalStateException("تعذّر اختيار إعداد EGL مناسب للتسجيل")

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, inputSurface, surfaceAttribs, 0)
            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                throw IllegalStateException("تعذّر ربط سطح التشفير بمحرك العرض")
            }

            // Fresh isolated GL renderer using exact same shaders, physics, weather, volumetric rays & post-processing
            val renderer = RakanGlRenderer(catalogRepo)
            val fixedDt = 1f / fps.toFloat()
            renderer.fixedFrameDtOverride = fixedDt
            renderer.onSurfaceCreated(null, null)
            renderer.onSurfaceChanged(null, finalW, finalH)

            val bufferInfo = MediaCodec.BufferInfo()
            var trackIndex = -1
            val exportStartMs = System.currentTimeMillis()

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) activeEncoder.signalEndOfInputStream()
                var loops = 0
                while (loops < 240) {
                    loops++
                    val outIdx = activeEncoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 15_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) return
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("تغيّر تنسيق الفيديو بعد بدء الحفظ")
                            trackIndex = activeMuxer.addTrack(activeEncoder.outputFormat)
                            activeMuxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val encoded = activeEncoder.getOutputBuffer(outIdx)
                            if (encoded != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                                encoded.position(bufferInfo.offset)
                                encoded.limit(bufferInfo.offset + bufferInfo.size)
                                activeMuxer.writeSampleData(trackIndex, encoded, bufferInfo)
                            }
                            activeEncoder.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                        }
                    }
                }
            }

            for (frameIdx in 0 until totalFrames) {
                if (cancelFlag) {
                    return@withContext VideoExportStatus.Cancelled
                }
                val t = (startT + frameIdx * fixedDt).coerceAtMost(endT)
                val evalFrame = SceneEvaluator.evaluate(scenario, t)
                val shotRig = stageRig ?: evalFrame.activeShot?.lighting?.stageRig
                renderer.snapshot = GlSceneSnapshot(
                    scenario = scenario,
                    frame = evalFrame,
                    selectedCastId = null, // keep exported cinema frame free of selection rings!
                    showGrid = config.includeGrid,
                    showVfxOverlay = config.includeVfx,
                    showFireOverlay = config.includeFire,
                    showRigOverlay = showRigOverlay,
                    sunElevation = sunElevation,
                    sunAzimuth = sunAzimuth,
                    stageRig = shotRig,
                    orbitYaw = orbitYaw,
                    orbitPitch = orbitPitch,
                    orbitDist = orbitDist,
                    panX = panX,
                    panZ = panZ,
                )

                renderer.onDrawFrame(null)
                val ptsNs = ((frameIdx.toLong() * 1_000_000_000L) / fps.toLong())
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                drainEncoder(endOfStream = false)

                if (frameIdx == 0 || frameIdx == totalFrames - 1 || frameIdx % 3 == 0) {
                    val elapsedMs = (System.currentTimeMillis() - exportStartMs).coerceAtLeast(1L)
                    val perFrameMs = elapsedMs.toFloat() / (frameIdx + 1)
                    val etaSec = ((totalFrames - frameIdx - 1) * perFrameMs / 1000f).toInt().coerceAtLeast(0)
                    onStatus(
                        VideoExportStatus.Exporting(
                            currentFrame = frameIdx + 1,
                            totalFrames = totalFrames,
                            width = finalW,
                            height = finalH,
                            fps = fps,
                            etaSeconds = etaSec,
                        ),
                    )
                }
            }

            drainEncoder(endOfStream = true)
            activeMuxer.stop()
            muxerStarted = false

            val savedUri = publishToMediaStore(outTemp, fileName)
            val sizeBytes = outTemp.length()
            VideoExportStatus.Completed(
                uri = savedUri,
                fileName = fileName,
                width = finalW,
                height = finalH,
                fps = fps,
                durationSec = durationSec,
                sizeBytes = sizeBytes,
                clampedWarning = clampWarn,
            )
        } catch (e: Throwable) {
            VideoExportStatus.Failed(e.message ?: "تعذّر تصدير الفيديو")
        } finally {
            try {
                if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                    EGL14.eglTerminate(eglDisplay)
                }
            } catch (_: Throwable) {}
            try { inputSurface?.release() } catch (_: Throwable) {}
            try { encoder?.stop() } catch (_: Throwable) {}
            try { encoder?.release() } catch (_: Throwable) {}
            try {
                if (muxerStarted) muxer?.stop()
                muxer?.release()
            } catch (_: Throwable) {}
            try { tempFile?.delete() } catch (_: Throwable) {}
        }
    }

    private data class EncoderChoice(
        val name: String?,
        val width: Int,
        val height: Int,
        val warning: String?,
    )

    private fun resolveEncoderAndSize(reqW: Int, reqH: Int, fps: Int): EncoderChoice {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var bestName: String? = null
        var bestCaps: MediaCodecInfo.VideoCapabilities? = null
        for (info in list.codecInfos) {
            if (!info.isEncoder) continue
            if (!info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) continue
            val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities ?: continue
            if (caps.isSizeSupported(reqW, reqH)) {
                return EncoderChoice(info.name, reqW, reqH, null)
            }
            if (bestCaps == null || caps.supportedWidths.upper > bestCaps.supportedWidths.upper) {
                bestName = info.name
                bestCaps = caps
            }
        }
        // Gracefully fall back to highest supported multiple-of-16 size if device limits 4K/2K
        if (bestCaps != null) {
            val maxW = bestCaps.supportedWidths.upper
            val maxH = bestCaps.supportedHeights.upper
            val scale = minOf(maxW.toFloat() / reqW, maxH.toFloat() / reqH, 1f)
            val safeW = (((reqW * scale).toInt() / 16) * 16).coerceAtLeast(640)
            val safeH = (((reqH * scale).toInt() / 16) * 16).coerceAtLeast(360)
            val warn = "تم ضبط الدقة تلقائيًا إلى ${safeW}×${safeH} لتوافق معالج الفيديو في هذا الجهاز (معدل ${fps} FPS)."
            return EncoderChoice(bestName, safeW, safeH, warn)
        }
        return EncoderChoice(null, reqW.coerceAtMost(1280), reqH.coerceAtMost(720), null)
    }

    private fun publishToMediaStore(sourceFile: File, displayName: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/RakanStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("تعذّر حفظ الفيديو في معرض الجهاز")
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("تعذّر الكتابة إلى ملف الفيديو")
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "RakanStudio")
            dir.mkdirs()
            val outFile = File(dir, displayName)
            sourceFile.copyTo(outFile, overwrite = true)
            return Uri.fromFile(outFile)
        }
    }
}
