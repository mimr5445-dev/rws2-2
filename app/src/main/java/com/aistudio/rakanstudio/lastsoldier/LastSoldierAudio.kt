package com.aistudio.rakanstudio.lastsoldier

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.aistudio.rakanstudio.film.Faction
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Procedural 48 kHz STEREO (2-channel interleaved) soundtrack & sound effects synthesizer
 * synchronized deterministically to the 90-second THE LAST SOLDIER master timeline.
 */
class LastSoldierAudioSynth(
    private val timeline: LastSoldierTimeline,
    val sampleRate: Int = LastSoldierSpecs.AUDIO_SAMPLE_RATE,
) {
    companion object {
        private const val TWO_PI = 2.0 * PI
    }

    // Emotional harmonic progression: restrained D minor -> warm F major resolution
    private val minorChords = arrayOf(
        doubleArrayOf(146.83, 174.61, 220.00), // Dm
        doubleArrayOf(116.54, 174.61, 233.08), // Bb
        doubleArrayOf(130.81, 196.00, 261.63), // C
        doubleArrayOf(110.00, 164.81, 220.00), // Am
    )
    private val warmChords = arrayOf(
        doubleArrayOf(174.61, 220.00, 261.63, 329.63), // Fmaj7
        doubleArrayOf(146.83, 220.00, 261.63, 349.23), // Dm7
        doubleArrayOf(116.54, 174.61, 233.08, 293.66), // Bbmaj7
        doubleArrayOf(174.61, 220.00, 261.63, 349.23), // F
    )

    private fun noiseAt(sampleIndex: Long): Double {
        var x = (sampleIndex * 1103515245L + 12345L) and 0x7FFFFFFFL
        x = x xor (x ushr 16)
        return (x.toDouble() / 0x3FFFFFFF.toDouble()) - 1.0
    }

    /**
     * Fill [outInterleaved] with [frames] stereo sample pairs (length >= frames * 2).
     * Zero heap allocation inside the sample loop.
     */
    fun renderStereoChunk(startFrame: Long, frames: Int, outInterleaved: ShortArray) {
        val invSr = 1.0 / sampleRate.toDouble()
        val maxFrames = frames.coerceAtMost(outInterleaved.size / 2)
        val tStart = (startFrame * invSr).toFloat()
        val tEnd = ((startFrame + maxFrames) * invSr).toFloat()

        val nearClashes = timeline.clashBeats.filter { cb ->
            cb.timeSec <= tEnd + 0.05f && cb.timeSec + 2.8f >= tStart
        }
        val nearSteps = timeline.footstepTimesSec.filter { st ->
            st <= tEnd + 0.05f && st + 1.5f >= tStart
        }

        var lpNoiseL = 0.0
        var lpNoiseR = 0.0

        for (i in 0 until maxFrames) {
            val sIdx = startFrame + i
            val t = sIdx * invSr
            val tF = t.toFloat()

            val nL = noiseAt(sIdx)
            val nR = noiseAt(sIdx + 7919L)
            lpNoiseL = lpNoiseL * 0.965 + nL * 0.035
            lpNoiseR = lpNoiseR * 0.965 + nR * 0.035

            var mixL = 0.0
            var mixR = 0.0

            // 1) Room ambience & distant opening wind (Shots 01–04, hush in Shot 09)
            val ambGain = when {
                tF < 7f -> 0.16
                tF < 15f -> 0.14
                tF < 25f -> 0.18
                tF < 33f -> 0.09 // sudden silence drop after battle
                tF < 50f -> 0.07
                tF < 66f -> 0.12
                tF < 74f -> 0.05 // sudden hushed reduction at reveal
                else -> 0.04
            }
            mixL += lpNoiseL * ambGain
            mixR += lpNoiseR * ambGain

            // Opening distant low rumble (0..15s)
            if (tF < 16f) {
                val rGain = (1.0 - (t / 16.0)).coerceIn(0.0, 1.0) * 0.18
                val drone = sin(TWO_PI * 41.2 * t) * 0.65 + sin(TWO_PI * 41.6 * t) * 0.35
                mixL += drone * rGain
                mixR += drone * rGain * 0.92
            }

            // 2) Shot 02 running footsteps on carpet fibers (7..15s)
            if (tF in 7.0f..15.0f) {
                val stepPeriod = 0.34
                val phase = (t - 7.0) % stepPeriod
                val env = exp(-phase * 28.0) * 0.14
                val pan = 0.5 + 0.25 * sin(t * 0.6)
                val stepSnd = (lpNoiseL * 0.7 + sin(TWO_PI * 92.0 * phase) * 0.3) * env
                mixL += stepSnd * (1.0 - pan * 0.4)
                mixR += stepSnd * (0.6 + pan * 0.4)
            }

            // 3) Shot 03 controlled battle cracks, tracers & muffled booms (15..25s)
            for (cb in nearClashes) {
                val dt = t - cb.timeSec
                val pan = if (cb.shooterFaction == Faction.RED) 0.28 else 0.72
                if (dt in 0.0..0.24) {
                    val crack = (nL * 0.55 + nR * 0.45) * exp(-dt * 44.0) * 0.36
                    val body = sin(TWO_PI * (160.0 + 260.0 * exp(-dt * 52.0)) * dt) * exp(-dt * 26.0) * 0.24
                    val s = crack + body
                    mixL += s * (1.0 - pan)
                    mixR += s * pan
                }
                if (cb.hasImpactBoom && dt in 0.0..2.4) {
                    val boom = sin(TWO_PI * (36.0 + 95.0 * exp(-dt * 12.0)) * dt) * exp(-dt * 3.4) * 0.56
                    val tail = (lpNoiseL + lpNoiseR) * 0.5 * exp(-dt * 1.4) * 0.45
                    val s = boom + tail
                    mixL += s * (0.85 - pan * 0.25)
                    mixR += s * (0.60 + pan * 0.25)
                }
            }

            // 4) Shots 05–06 emotional sequence: soft breathing + sparse warm piano/pad (33..51s)
            if (tF in 33.0f..51.0f) {
                val u = (t - 33.0) / 18.0
                val chord = minorChords[((t - 33.0) / 4.5).toInt().coerceIn(0, 3)]
                val barT = (t - 33.0) % 4.5
                val env = (barT / 0.65).coerceIn(0.0, 1.0) * exp(-barT * 0.55) * (0.14 + 0.08 * sin(u * PI))
                val cL = (sin(TWO_PI * chord[0] * t) * 0.5 + sin(TWO_PI * chord[1] * t) * 0.35 + sin(TWO_PI * chord[2] * t) * 0.25) * env
                val cR = (sin(TWO_PI * chord[0] * t) * 0.45 + sin(TWO_PI * chord[1] * 1.003 * t) * 0.35 + sin(TWO_PI * chord[2] * t) * 0.30) * env
                mixL += cL
                mixR += cR

                // Soft breathing cycle
                val bPhase = (t % 3.1) / 3.1
                val breathEnv = sin(bPhase * PI).let { it * it } * 0.045
                mixL += lpNoiseL * breathEnv
                mixR += lpNoiseR * breathEnv
            }

            // 5) Shots 07–08 approaching Giant Human footsteps & wooden floor creaks (50..62s)
            for ((idx, st) in nearSteps.withIndex()) {
                val dt = t - st
                if (dt in 0.0..1.45) {
                    val grow = 0.45 + (idx.toDouble() / timeline.footstepTimesSec.size.coerceAtLeast(1)) * 0.65
                    val pan = 0.25 + 0.5 * (idx.toDouble() / timeline.footstepTimesSec.size.coerceAtLeast(1))
                    val thud = sin(TWO_PI * (28.0 + 52.0 * exp(-dt * 14.0)) * dt) * exp(-dt * 4.2) * 0.72 * grow
                    val rumble = lpNoiseL * exp(-dt * 2.8) * 0.42 * grow
                    val creak = sin(TWO_PI * (195.0 - dt * 40.0) * dt) * exp(-dt * 12.0) * 0.07 * grow
                    val s = thud + rumble + creak
                    mixL += s * (1.0 - pan * 0.45)
                    mixR += s * (0.55 + pan * 0.45)
                }
            }

            // 6) Shots 09–10 warm reveal & minimal emotional resolution fading to pure silence (66..90s)
            if (tF >= 66.0f) {
                val rel = t - 66.0
                val chordIdx = (rel / 6.0).toInt().coerceIn(0, warmChords.size - 1)
                val barT = rel % 6.0
                val chord = warmChords[chordIdx]
                val env = (barT / 0.85).coerceIn(0.0, 1.0) * exp(-barT * 0.36) * 0.22
                val shimmer = 0.5 + 0.5 * sin(t * 0.45)
                val wL = (sin(TWO_PI * chord[0] * t) * 0.36 +
                    sin(TWO_PI * chord[1] * t) * 0.28 +
                    sin(TWO_PI * chord[2] * t) * 0.22 +
                    sin(TWO_PI * chord[3] * t) * 0.14 * shimmer) * env
                val wR = (sin(TWO_PI * chord[0] * t) * 0.34 +
                    sin(TWO_PI * chord[1] * 1.002 * t) * 0.28 +
                    sin(TWO_PI * chord[2] * t) * 0.24 +
                    sin(TWO_PI * chord[3] * 1.001 * t) * 0.18 * cos(t * 0.35).let { it * it }) * env
                mixL += wL
                mixR += wR
            }

            // Exact opening fade-in & smooth closing silence
            val fadeIn = (t / 2.2).coerceIn(0.0, 1.0)
            val fadeOut = ((LastSoldierSpecs.DURATION_SEC - t) / 4.2).coerceIn(0.0, 1.0)
            val outL = tanh(mixL * 0.88) * fadeIn * fadeOut
            val outR = tanh(mixR * 0.88) * fadeIn * fadeOut

            outInterleaved[i * 2] = (outL * 32000.0).toInt().coerceIn(-32767, 32767).toShort()
            outInterleaved[i * 2 + 1] = (outR * 32000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
    }
}

/** Real-time 48 kHz Stereo AudioTrack player synchronized to the preview playback clock. */
class LastSoldierAudioPlayer(
    private val synth: LastSoldierAudioSynth,
) {
    private var track: AudioTrack? = null
    @Volatile private var running = false
    @Volatile private var playing = false
    @Volatile private var muted = false
    @Volatile private var sampleCursor: Long = 0L
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        val sr = synth.sampleRate
        val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val bufBytes = maxOf(minBuf * 2, sr / 5 * 4)
        track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build(),
                )
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { it.play() }
        }.getOrNull()

        thread = Thread({
            val chunkFrames = 1024
            val pcm = ShortArray(chunkFrames * 2)
            while (running) {
                val tr = track
                if (tr != null && playing && !muted) {
                    val cur = sampleCursor
                    val totalSamples = LastSoldierSpecs.DURATION_SEC.toLong() * sr.toLong()
                    if (cur < totalSamples) {
                        synth.renderStereoChunk(cur, chunkFrames, pcm)
                        tr.write(pcm, 0, pcm.size)
                        sampleCursor = (cur + chunkFrames) % totalSamples
                    } else {
                        Thread.sleep(20)
                    }
                } else {
                    Thread.sleep(25)
                }
            }
        }, "LastSoldierAudio").apply { isDaemon = true; start() }
    }

    fun sync(frameIndex: Int, isPlaying: Boolean, isMuted: Boolean) {
        playing = isPlaying
        muted = isMuted
        val expected = (frameIndex.toLong() * synth.sampleRate.toLong()) / LastSoldierSpecs.FPS.toLong()
        if (kotlin.math.abs(expected - sampleCursor) > synth.sampleRate / 3L) {
            sampleCursor = expected
        }
    }

    fun release() {
        running = false
        try { thread?.join(250) } catch (_: Throwable) {}
        thread = null
        try {
            track?.stop()
            track?.release()
        } catch (_: Throwable) {}
        track = null
    }
}
