package com.aistudio.rakanstudio.audio

import android.media.MediaPlayer
import com.aistudio.rakanstudio.data.model.AudioClipSpec
import java.io.File

/**
 * Plays imported external audio clips synced to the timeline playhead and slow-motion speed rate.
 */
class MultiClipAudioPlayer {
    private val activePlayers = mutableMapOf<String, MediaPlayer>()

    fun update(
        clips: List<AudioClipSpec>,
        currentTime: Float,
        playing: Boolean,
        muted: Boolean,
        speedRate: Float,
    ) {
        val activeIds = if (muted || !playing) emptySet() else clips.mapNotNull { c ->
            if (!c.filePath.isNullOrBlank() && File(c.filePath).exists()) c.id else null
        }.toSet()

        // Release clips that are no longer active
        val toRemove = activePlayers.keys.filterNot { it in activeIds }
        for (id in toRemove) {
            releaseClip(id)
        }

        if (muted || !playing) return

        for (clip in clips) {
            val path = clip.filePath ?: continue
            if (!File(path).exists()) continue
            val vol = clip.volume.coerceIn(0f, 1f)
            val offsetMs = ((currentTime - clip.t).coerceAtLeast(0f) * 1000f).toInt()
            val existing = activePlayers[clip.id]
            if (existing == null) {
                try {
                    val mp = MediaPlayer().apply {
                        setDataSource(path)
                        prepare()
                        if (offsetMs in 0 until duration) seekTo(offsetMs)
                        setVolume(vol, vol)
                        playbackParams = playbackParams.setSpeed(speedRate.coerceIn(0.25f, 2f))
                        start()
                    }
                    activePlayers[clip.id] = mp
                } catch (_: Exception) {
                    releaseClip(clip.id)
                }
            } else {
                try {
                    existing.setVolume(vol, vol)
                    val targetSpeed = speedRate.coerceIn(0.25f, 2f)
                    if (kotlin.math.abs(existing.playbackParams.speed - targetSpeed) > 0.08f) {
                        existing.playbackParams = existing.playbackParams.setSpeed(targetSpeed)
                    }
                    if (!existing.isPlaying) {
                        existing.start()
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun releaseClip(id: String) {
        val mp = activePlayers.remove(id) ?: return
        try {
            if (mp.isPlaying) mp.stop()
            mp.release()
        } catch (_: Exception) {
        }
    }

    fun releaseAll() {
        val ids = activePlayers.keys.toList()
        for (id in ids) releaseClip(id)
    }
}
