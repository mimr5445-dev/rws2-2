package com.aistudio.rakanstudio.studio3d

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * مُصدِّر فيديو MP4 من المحرك الأصلي: يلتقط إطارات rakan3d الحقيقية
 * (H.264 عبر MediaCodec) ويحفظها في «الفيديو/RakanStudio».
 */
object NativeVideoExporter {

    data class Progress(val frame: Int, val total: Int, val etaSec: Int)

    suspend fun export(
        context: Context,
        controller: NativeStageController,
        width: Int,
        height: Int,
        fps: Int,
        durationSec: Float,
        seekTo: (Float) -> Unit,
        onProgress: (Progress) -> Unit,
    ): String? = withContext(Dispatchers.Default) {
        val w = (width / 2) * 2
        val h = (height / 2) * 2
        if (w <= 0 || h <= 0) return@withContext null
        val totalFrames = ((durationSec * fps).toInt()).coerceAtLeast(1)

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "rakan-film-${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/RakanStudio")
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null
        val outFd = resolver.openFileDescriptor(uri, "w") ?: return@withContext null

        val muxer = MediaMuxer(outFd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var codec: MediaCodec? = null
        try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = enc
            var configured = false
            for (colorFmt in intArrayOf(
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            )) {
                try {
                    format.setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFmt)
                    enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    configured = true
                    break
                } catch (_: Exception) {
                }
            }
            if (!configured) return@withContext null
            enc.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var trackIndex = -1
            var muxerStarted = false
            val startTime = System.currentTimeMillis()

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    val eosIdx = enc.dequeueInputBuffer(10_000)
                    if (eosIdx >= 0) {
                        enc.queueInputBuffer(eosIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    }
                }
                while (true) {
                    val outIdx = enc.dequeueOutputBuffer(bufferInfo, 10_000)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream) break
                    } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        trackIndex = muxer.addTrack(enc.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    } else if (outIdx >= 0) {
                        val outBuf = enc.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        enc.releaseOutputBuffer(outIdx, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            }

            for (frameIdx in 0 until totalFrames) {
                if (!coroutineContext.isActive) break
                seekTo(frameIdx.toFloat() / fps)

                val bmp: Bitmap = controller.captureFrameBlocking()
                    ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val scaled = if (bmp.width != w || bmp.height != h) {
                    Bitmap.createScaledBitmap(bmp, w, h, true)
                } else bmp

                val yuv = argbToNv12(scaled, w, h)
                if (scaled !== bmp) scaled.recycle()
                bmp.recycle()

                val inIdx = enc.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val inBuf = enc.getInputBuffer(inIdx)!!
                    inBuf.clear()
                    inBuf.put(yuv)
                    enc.queueInputBuffer(inIdx, 0, yuv.size, frameIdx * 1_000_000L / fps, 0)
                }
                drainEncoder(false)

                val elapsed = System.currentTimeMillis() - startTime
                val per = elapsed / (frameIdx + 1)
                onProgress(Progress(frameIdx + 1, totalFrames, ((totalFrames - frameIdx - 1) * per / 1000).toInt()))
            }
            drainEncoder(true)
            enc.stop()
            muxer.stop()
            return@withContext uri.toString()
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            return@withContext null
        } finally {
            runCatching { codec?.release() }
            runCatching { muxer?.release() }
            runCatching { outFd.close() }
        }
    }

    /** ARGB → NV12 (YUV420 semiplanar) — توافق BT.601 محدود المدى. */
    private fun argbToNv12(bitmap: Bitmap, w: Int, h: Int): ByteArray {
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        val out = ByteArray(w * h * 3 / 2)
        var yIdx = 0
        var uvIdx = w * h
        for (row in 0 until h) {
            for (col in 0 until w) {
                val p = argb[row * w + col]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                out[yIdx++] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255).toByte()
                if (row % 2 == 0 && col % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    out[uvIdx++] = u.coerceIn(0, 255).toByte()
                    out[uvIdx++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return out
    }
}
