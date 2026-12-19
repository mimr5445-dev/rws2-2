package com.aistudio.rakanstudio.audio

import android.content.Context
import android.media.MediaPlayer

/**
 * Plays real bundled WAV ambient loops from assets/sound/ mapped to catalog MUSIC_TRACKS.
 */
class AmbientAudioPlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var currentFile: String? = null

    private fun mapTrackToAsset(trackId: String): String? = when (trackId) {
        "silence" -> null
        "war_drums", "heartbeat" -> "sound/drums.wav"
        "city_rain" -> "sound/rain.wav"
        "market_ambience" -> "sound/crowd.wav"
        "desert_wind", "mystery_drone" -> "sound/wind.wav"
        "night_crickets", "sad_strings" -> "sound/night.wav"
        else -> "sound/score.wav"
    }

    fun update(trackId: String, volume: Float, playing: Boolean, muted: Boolean) {
        val assetPath = if (muted || !playing || volume <= 0.01f) null else mapTrackToAsset(trackId)
        if (assetPath == null) {
            pause()
            return
        }
        if (assetPath != currentFile || player == null) {
            release()
            try {
                val afd = context.assets.openFd(assetPath)
                val mp = MediaPlayer().apply {
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    isLooping = true
                    val v = volume.coerceIn(0f, 1f)
                    setVolume(v, v)
                    prepare()
                    start()
                }
                afd.close()
                player = mp
                currentFile = assetPath
            } catch (_: Exception) {
                release()
            }
        } else {
            val v = volume.coerceIn(0f, 1f)
            player?.let { mp ->
                mp.setVolume(v, v)
                if (!mp.isPlaying) {
                    try { mp.start() } catch (_: Exception) {}
                }
            }
        }
    }

    fun pause() {
        try {
            if (player?.isPlaying == true) player?.pause()
        } catch (_: Exception) {}
    }

    fun release() {
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {}
        player = null
        currentFile = null
    }
}
