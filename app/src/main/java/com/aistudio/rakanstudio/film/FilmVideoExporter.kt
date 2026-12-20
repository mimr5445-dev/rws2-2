package com.aistudio.rakanstudio.film

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FilmExportScope(val label: String, val subtitle: String, val startFrame: Int, val endFrame: Int) {
    FULL_FILM("الفيلم الكامل (05:00)", "7,200 إطار · 24 FPS · مع صوت", 0, FilmSpecs.TOTAL_FRAMES - 1),
    ACT_1("المرحلة 1 فقط (01:00)", "اكتشاف الغرفة · 1,440 إطار", 0, 1439),
    ACT_2("المرحلة 2 فقط (01:00)", "بداية الاشتباك · 1,440 إطار", 1440, 2879),
    ACT_3("المرحلة 3 فقط (01:00)", "تحت السرير والأوراق · 1,440 إطار", 2880, 4319),
    ACT_4("المرحلة 4 فقط (01:00)", "التحول والإخلاء · 1,440 إطار", 4320, 5759),
    ACT_5("المرحلة 5 فقط (01:00)", "المواجهة والذروة · 1,440 إطار", 5760, 7199);

    val totalFrames: Int get() = endFrame - startFrame + 1
}

sealed class FilmExportStatus {
    data object Idle : FilmExportStatus()
    data class Preparing(val message: String) : FilmExportStatus()
    data class Exporting(
        val currentFrame: Int,
        val totalFrames: Int,
        val width: Int,
        val height: Int,
        val actTitle: String,
        val etaSeconds: Int,
    ) : FilmExportStatus() {
        val progress: Float get() = if (totalFrames <= 0) 0f else (currentFrame.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
    }
    data class Completed(
        val uri: Uri,
        val fileName: String,
        val width: Int,
        val height: Int,
        val fps: Int,
        val frameCount: Int,
        val durationSec: Float,
        val trackCount: Int,
        val hasAudio: Boolean,
        val sizeBytes: Long,
        val clampedWarning: String? = null,
    ) : FilmExportStatus()
    data class Failed(val message: String) : FilmExportStatus()
    data object Cancelled : FilmExportStatus()
}

data class FilmKeyframePreview(
    val title: String,
    val frameIndex: Int,
    val bitmap: Bitmap,
)

/**
 * Hardware-accelerated MP4 exporter (H.264 video + synchronized procedural AAC audio -> MediaMuxer)
 * for the 5-minute Giant Bedroom Miniature War Film. Includes post-export MediaExtractor verification
 * and real offscreen GL keyframe preview capture for the in-app delivery report.
 */
class FilmVideoExporter(
    private val context: Context,
    private val controller: FilmTimelineController,
) {
    @Volatile private var cancelFlag = false

    fun requestCancel() {
        cancelFlag = true
    }

    suspend fun export(
        scope: FilmExportScope,
        includeAudio: Boolean = true,
        onStatus: (FilmExportStatus) -> Unit,
    ): FilmExportStatus = withContext(Dispatchers.Default) {
        cancelFlag = false
        onStatus(FilmExportStatus.Preparing("جارٍ تهيئة محرك التصيير H.264 + AAC..."))

        val fps = FilmSpecs.FPS
        val startFrame = scope.startFrame
        val totalFrames = scope.totalFrames
        val durationSec = totalFrames.toFloat() / fps.toFloat()

        var videoEncoder: MediaCodec? = null
        var audioEncoder: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        var tempFile: File? = null
        var muxerStarted = false

        try {
            val (codecName, finalW, finalH, clampWarn) = resolveAvcEncoder(FilmSpecs.EXPORT_WIDTH, FilmSpecs.EXPORT_HEIGHT)
            val bitrate = if (finalW >= 1920) 10_000_000 else 6_000_000

            val vFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, finalW, finalH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            val activeVideoEnc = if (codecName != null) MediaCodec.createByCodecName(codecName)
            else MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            videoEncoder = activeVideoEnc
            activeVideoEnc.configure(vFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = activeVideoEnc.createInputSurface()
            activeVideoEnc.start()

            // Optional synchronized AAC audio encoder
            val sr = BattleAudioSynth.SAMPLE_RATE
            val activeAudioEnc: MediaCodec? = if (includeAudio) {
                runCatching {
                    val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, 1).apply {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                        setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
                    }
                    MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                        configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        start()
                    }
                }.getOrNull()
            } else null
            audioEncoder = activeAudioEnc

            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "BedroomWarFilm_${scope.name}_${finalW}x${finalH}_24fps_$ts.mp4"
            val outTemp = File(context.cacheDir, "bedroom_film_$ts.mp4")
            tempFile = outTemp
            if (outTemp.exists()) outTemp.delete()

            val activeMuxer = MediaMuxer(outTemp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = activeMuxer

            // Dedicated EGL14 context bound to encoder's InputSurface
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) throw IllegalStateException("تعذّر فتح محرك الرسوم EGL")
            val ver = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, ver, 0, ver, 1)) throw IllegalStateException("تعذّر تهيئة EGL")

            val attribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numCfg = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, numCfg, 0)
            val eglConfig = configs[0] ?: throw IllegalStateException("تعذّر اختيار إعداد EGL للتسجيل")

            eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, inputSurface, intArrayOf(EGL14.EGL_NONE), 0)
            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                throw IllegalStateException("تعذّر ربط سطح التشفير بمحرك العرض")
            }

            val renderer = FilmFrameRenderer(controller.sceneManager.environment)
            renderer.onSurfaceCreated(null, null)
            renderer.onSurfaceChanged(null, finalW, finalH)

            val audioSynth = BattleAudioSynth(controller.combatSystem.explosions, controller.combatSystem.tracers, sr)
            val samplesPerFrame = sr / fps // 1837 samples/frame @ 44.1kHz / 24fps
            val pcmShort = ShortArray(samplesPerFrame)
            val pcmBytes = ByteArray(samplesPerFrame * 2)
            var audioSampleCursor = (startFrame.toLong() * sr.toLong()) / fps.toLong()
            var audioPtsOffset = 0L

            val vInfo = MediaCodec.BufferInfo()
            val aInfo = MediaCodec.BufferInfo()
            var videoTrackIdx = -1
            var audioTrackIdx = -1
            var videoFormatReady = false
            var audioFormatReady = activeAudioEnc == null
            val pendingVideoSamples = ArrayList<Pair<ByteBuffer, MediaCodec.BufferInfo>>(8)
            val pendingAudioSamples = ArrayList<Pair<ByteBuffer, MediaCodec.BufferInfo>>(8)

            fun tryStartMuxer() {
                if (!muxerStarted && videoFormatReady && audioFormatReady) {
                    activeMuxer.start()
                    muxerStarted = true
                    for ((buf, info) in pendingVideoSamples) activeMuxer.writeSampleData(videoTrackIdx, buf, info)
                    pendingVideoSamples.clear()
                    for ((buf, info) in pendingAudioSamples) activeMuxer.writeSampleData(audioTrackIdx, buf, info)
                    pendingAudioSamples.clear()
                }
            }

            fun copyPacket(src: ByteBuffer, info: MediaCodec.BufferInfo): Pair<ByteBuffer, MediaCodec.BufferInfo> {
                val copy = ByteBuffer.allocateDirect(info.size)
                src.position(info.offset)
                src.limit(info.offset + info.size)
                copy.put(src)
                copy.flip()
                val ci = MediaCodec.BufferInfo()
                ci.set(0, info.size, info.presentationTimeUs, info.flags)
                return copy to ci
            }

            fun drainVideo(endOfStream: Boolean) {
                if (endOfStream) activeVideoEnc.signalEndOfInputStream()
                var loops = 0
                while (loops < 200) {
                    loops++
                    val idx = activeVideoEnc.dequeueOutputBuffer(vInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return
                        idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            videoTrackIdx = activeMuxer.addTrack(activeVideoEnc.outputFormat)
                            videoFormatReady = true
                            tryStartMuxer()
                        }
                        idx >= 0 -> {
                            val outBuf = activeVideoEnc.getOutputBuffer(idx)
                            if (outBuf != null && (vInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && vInfo.size > 0) {
                                if (muxerStarted) {
                                    outBuf.position(vInfo.offset)
                                    outBuf.limit(vInfo.offset + vInfo.size)
                                    activeMuxer.writeSampleData(videoTrackIdx, outBuf, vInfo)
                                } else {
                                    pendingVideoSamples.add(copyPacket(outBuf, vInfo))
                                }
                            }
                            activeVideoEnc.releaseOutputBuffer(idx, false)
                            if ((vInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                        }
                    }
                }
            }

            fun feedAndDrainAudio(endOfStream: Boolean) {
                val aEnc = activeAudioEnc ?: return
                if (!endOfStream) {
                    val inIdx = aEnc.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = aEnc.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            audioSynth.renderChunk(audioSampleCursor, samplesPerFrame, pcmShort)
                            ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcmShort)
                            inBuf.clear()
                            inBuf.put(pcmBytes)
                            val ptsUs = (audioPtsOffset * 1_000_000L) / sr.toLong()
                            aEnc.queueInputBuffer(inIdx, 0, pcmBytes.size, ptsUs, 0)
                            audioSampleCursor += samplesPerFrame
                            audioPtsOffset += samplesPerFrame
                        }
                    }
                } else {
                    val inIdx = aEnc.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val ptsUs = (audioPtsOffset * 1_000_000L) / sr.toLong()
                        aEnc.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    }
                }

                var loops = 0
                while (loops < 60) {
                    loops++
                    val idx = aEnc.dequeueOutputBuffer(aInfo, if (endOfStream) 8_000L else 0L)
                    when {
                        idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return
                        idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            audioTrackIdx = activeMuxer.addTrack(aEnc.outputFormat)
                            audioFormatReady = true
                            tryStartMuxer()
                        }
                        idx >= 0 -> {
                            val outBuf = aEnc.getOutputBuffer(idx)
                            if (outBuf != null && (aInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && aInfo.size > 0) {
                                if (muxerStarted) {
                                    outBuf.position(aInfo.offset)
                                    outBuf.limit(aInfo.offset + aInfo.size)
                                    activeMuxer.writeSampleData(audioTrackIdx, outBuf, aInfo)
                                } else {
                                    pendingAudioSamples.add(copyPacket(outBuf, aInfo))
                                }
                            }
                            aEnc.releaseOutputBuffer(idx, false)
                            if ((aInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                        }
                    }
                }
            }

            val tStartMs = System.currentTimeMillis()
            for (localIdx in 0 until totalFrames) {
                if (cancelFlag) return@withContext FilmExportStatus.Cancelled
                val globalFrame = startFrame + localIdx
                val frameState = controller.evaluateFrame(globalFrame)
                renderer.currentFrameState = frameState
                renderer.onDrawFrame(null)

                val ptsNs = (localIdx.toLong() * 1_000_000_000L) / fps.toLong()
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)

                drainVideo(endOfStream = false)
                feedAndDrainAudio(endOfStream = false)

                if (localIdx == 0 || localIdx == totalFrames - 1 || localIdx % 6 == 0) {
                    val elapsedMs = (System.currentTimeMillis() - tStartMs).coerceAtLeast(1L)
                    val perFrame = elapsedMs.toFloat() / (localIdx + 1)
                    val etaSec = ((totalFrames - localIdx - 1) * perFrame / 1000f).toInt().coerceAtLeast(0)
                    onStatus(
                        FilmExportStatus.Exporting(
                            currentFrame = localIdx + 1,
                            totalFrames = totalFrames,
                            width = finalW,
                            height = finalH,
                            actTitle = frameState.act.title,
                            etaSeconds = etaSec,
                        ),
                    )
                }
            }

            drainVideo(endOfStream = true)
            feedAndDrainAudio(endOfStream = true)
            if (muxerStarted) {
                activeMuxer.stop()
                muxerStarted = false
            }

            // Verify exported MP4 integrity using MediaExtractor
            val verify = verifyMp4File(outTemp)
            val savedUri = publishToMediaStore(outTemp, fileName)
            val sizeBytes = outTemp.length()

            FilmExportStatus.Completed(
                uri = savedUri,
                fileName = fileName,
                width = verify.width.takeIf { it > 0 } ?: finalW,
                height = verify.height.takeIf { it > 0 } ?: finalH,
                fps = fps,
                frameCount = totalFrames,
                durationSec = verify.durationSec.takeIf { it > 0f } ?: durationSec,
                trackCount = verify.trackCount,
                hasAudio = verify.hasAudio,
                sizeBytes = sizeBytes,
                clampedWarning = clampWarn,
            )
        } catch (e: Throwable) {
            FilmExportStatus.Failed(e.message ?: "تعذّر تصدير الفيلم")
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
            try { videoEncoder?.stop() } catch (_: Throwable) {}
            try { videoEncoder?.release() } catch (_: Throwable) {}
            try { audioEncoder?.stop() } catch (_: Throwable) {}
            try { audioEncoder?.release() } catch (_: Throwable) {}
            try {
                if (muxerStarted) muxer?.stop()
                muxer?.release()
            } catch (_: Throwable) {}
            try { tempFile?.delete() } catch (_: Throwable) {}
        }
    }

    /** Captures 5 real offscreen GL preview Bitmaps (one per act) for the in-app delivery report. */
    suspend fun captureKeyframePreviews(
        width: Int = 480,
        height: Int = 270,
    ): List<FilmKeyframePreview> = withContext(Dispatchers.Default) {
        val results = ArrayList<FilmKeyframePreview>(5)
        var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var ctx: EGLContext = EGL14.EGL_NO_CONTEXT
        var surf: EGLSurface = EGL14.EGL_NO_SURFACE
        try {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val ver = IntArray(2)
            EGL14.eglInitialize(dpy, ver, 0, ver, 1)
            val cfgs = arrayOfNulls<EGLConfig>(1)
            val nCfg = IntArray(1)
            EGL14.eglChooseConfig(
                dpy,
                intArrayOf(
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_DEPTH_SIZE, 16,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE,
                ),
                0, cfgs, 0, 1, nCfg, 0,
            )
            val cfg = cfgs[0] ?: return@withContext emptyList()
            ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            surf = EGL14.eglCreatePbufferSurface(dpy, cfg, intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, height, EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(dpy, surf, surf, ctx)

            val renderer = FilmFrameRenderer(controller.sceneManager.environment)
            renderer.onSurfaceCreated(null, null)
            renderer.onSurfaceChanged(null, width, height)

            val buf = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.LITTLE_ENDIAN)
            for ((title, frameIdx) in controller.previewKeyframes) {
                renderer.currentFrameState = controller.evaluateFrame(frameIdx)
                renderer.onDrawFrame(null)
                buf.position(0)
                GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
                val rawBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                buf.position(0)
                rawBmp.copyPixelsFromBuffer(buf)
                // Flip vertically from GL bottom-up origin to Android Bitmap top-down origin
                val mat = android.graphics.Matrix().apply { postScale(1f, -1f) }
                val flipped = Bitmap.createBitmap(rawBmp, 0, 0, width, height, mat, false)
                rawBmp.recycle()
                results.add(FilmKeyframePreview(title, frameIdx, flipped))
            }
        } catch (_: Throwable) {
            // Gracefully return whatever previews succeeded
        } finally {
            try {
                if (dpy != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf)
                    if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx)
                    EGL14.eglTerminate(dpy)
                }
            } catch (_: Throwable) {}
        }
        results
    }

    private data class Mp4Verification(val width: Int, val height: Int, val durationSec: Float, val trackCount: Int, val hasAudio: Boolean)

    private fun verifyMp4File(file: File): Mp4Verification {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var w = 0; var h = 0; var durUs = 0L; var hasAudio = false
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    w = if (fmt.containsKey(MediaFormat.KEY_WIDTH)) fmt.getInteger(MediaFormat.KEY_WIDTH) else 0
                    h = if (fmt.containsKey(MediaFormat.KEY_HEIGHT)) fmt.getInteger(MediaFormat.KEY_HEIGHT) else 0
                    durUs = maxOf(durUs, if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L)
                } else if (mime.startsWith("audio/")) {
                    hasAudio = true
                }
            }
            Mp4Verification(w, h, durUs / 1_000_000f, extractor.trackCount, hasAudio)
        } catch (_: Throwable) {
            Mp4Verification(0, 0, 0f, 0, false)
        } finally {
            try { extractor.release() } catch (_: Throwable) {}
        }
    }

    private data class EncoderSpec(val name: String?, val width: Int, val height: Int, val warning: String?)

    private fun resolveAvcEncoder(reqW: Int, reqH: Int): EncoderSpec {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var fallbackName: String? = null
        var fallbackCaps: MediaCodecInfo.VideoCapabilities? = null
        for (info in list.codecInfos) {
            if (!info.isEncoder) continue
            if (!info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) continue
            val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities ?: continue
            if (caps.isSizeSupported(reqW, reqH)) return EncoderSpec(info.name, reqW, reqH, null)
            if (fallbackCaps == null || caps.supportedWidths.upper > fallbackCaps.supportedWidths.upper) {
                fallbackName = info.name
                fallbackCaps = caps
            }
        }
        if (fallbackCaps != null) {
            val scale = minOf(
                fallbackCaps.supportedWidths.upper.toFloat() / reqW,
                fallbackCaps.supportedHeights.upper.toFloat() / reqH,
                1f,
            )
            val safeW = (((reqW * scale).toInt() / 16) * 16).coerceAtLeast(640)
            val safeH = (((reqH * scale).toInt() / 16) * 16).coerceAtLeast(360)
            return EncoderSpec(fallbackName, safeW, safeH, "تم ضبط الدقة تلقائيًا إلى ${safeW}×${safeH} لتوافق معالج الفيديو في هذا الجهاز.")
        }
        return EncoderSpec(null, 1280, 720, "تم التصدير بدقة 1280×720 لتوافق الجهاز.")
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
                ?: throw IllegalStateException("تعذّر حفظ الفيديو في المعرض")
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
