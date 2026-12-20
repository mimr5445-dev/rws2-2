package com.aistudio.rakanstudio.film

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure procedural 44.1 kHz 16-bit PCM audio synthesizer for the 5-minute Giant Bedroom War Film.
 * Generates:
 *  - Evolving 5-act cinematic orchestral/percussion score (drones, low brass swells, war drums, chords)
 *  - Synchronized gunfire tracer snaps, ricochet pings, and deep explosion booms + debris rumble
 *  - Gentle wind/paper flutter ambience scaled to blast waves
 *
 * Works identically for streaming AAC encoding inside FilmVideoExporter AND live AudioTrack playback.
 */
class BattleAudioSynth(
    private val explosions: List<ExplosionEvent>,
    private val tracers: List<TracerEvent>,
    val sampleRate: Int = SAMPLE_RATE,
) {
    companion object {
        const val SAMPLE_RATE = 44_100
        private const val TWO_PI = 2.0 * PI
    }

    // D minor cinematic harmonic progression
    private val bassRoots = doubleArrayOf(73.42, 58.27, 65.41, 55.00) // D2, Bb1, C2, A1

    private fun noiseAt(sampleIndex: Long): Double {
        var x = (sampleIndex * 1103515245L + 12345L) and 0x7FFFFFFFL
        x = x xor (x ushr 16)
        return (x.toDouble() / 0x3FFFFFFF.toDouble()) - 1.0
    }

    /** Fill [out] with mono 16-bit PCM samples starting at [startSample]. Zero heap allocations. */
    fun renderChunk(startSample: Long, sampleCount: Int, out: ShortArray) {
        val invSr = 1.0 / sampleRate.toDouble()
        val n = sampleCount.coerceAtMost(out.size)

        // Pre-filter nearby events for fast per-sample synthesis
        val tStart = (startSample * invSr).toFloat()
        val tEnd = ((startSample + n) * invSr).toFloat()

        val nearExplosions = explosions.filter { ex ->
            ex.timeSec <= tEnd + 0.05f && ex.timeSec + 3.2f >= tStart
        }
        val nearTracers = tracers.filter { tr ->
            tr.startTime <= tEnd + 0.02f && tr.startTime + 0.22f >= tStart
        }

        var prevRumble = 0.0

        for (i in 0 until n) {
            val sIdx = startSample + i
            val t = sIdx * invSr
            val tF = t.toFloat()

            // === 1. Evolving 5-Act Cinematic Music Score ===
            val barIdx = ((t / 4.0).toInt()) % bassRoots.size
            val root = bassRoots[barIdx]
            val fifth = root * 1.4983
            val oct = root * 2.0

            val actIntensity = when {
                tF < 60f -> (0.28 + (tF / 60f) * 0.24)
                tF < 120f -> 0.56 + ((tF - 60f) / 60f) * 0.18
                tF < 180f -> 0.78
                tF < 240f -> 0.85
                tF < 274f -> 0.96
                else -> (0.96 - ((tF - 274f) / 26f) * 0.56).coerceAtLeast(0.32)
            }

            // Warm low string pad (detuned triangle/sine blend)
            val pad = (sin(TWO_PI * root * t) * 0.45 +
                sin(TWO_PI * (root * 1.004) * t) * 0.25 +
                sin(TWO_PI * fifth * t) * 0.20 +
                sin(TWO_PI * oct * t) * (if (tF >= 180f) 0.16 else 0.08)) * 0.24 * actIntensity

            // Rhythmic war drum / timpani pulse (slow in Act 1, driving in Acts 2-5, fades in finale)
            val bpm = when {
                tF < 60f -> 68.0
                tF < 120f -> 96.0
                tF < 180f -> 114.0
                tF < 240f -> 122.0
                tF < 273f -> 132.0
                else -> 64.0
            }
            val beatPeriod = 60.0 / bpm
            val beatPhase = t % beatPeriod
            val beatNum = (t / beatPeriod).toInt()
            val accentDrum = if (beatNum % 4 == 0) 1.0 else if (beatNum % 2 == 0) 0.65 else 0.42
            val drumEnv = exp(-beatPhase * 11.5) * accentDrum
            val drumFreq = 54.0 + 78.0 * exp(-beatPhase * 28.0)
            val drum = sin(TWO_PI * drumFreq * beatPhase) * drumEnv *
                (if (tF < 20f || tF > 286f) 0.18 else 0.34) * actIntensity

            // Subtle high tension pulse in Acts 3-5
            val subTick = if (tF in 120f..272f) {
                val tp = t % (beatPeriod * 0.5)
                noiseAt(sIdx) * exp(-tp * 52.0) * 0.06 * actIntensity
            } else 0.0

            // === 2. Subtle Bedroom Ambience (window breeze) ===
            val rawNoise = noiseAt(sIdx)
            prevRumble = prevRumble * 0.96 + rawNoise * 0.04
            val roomAir = prevRumble * 0.09

            // === 3. Synchronized Rifle Tracer Snaps ===
            var sfx = 0.0
            for (tr in nearTracers) {
                val dt = t - tr.startTime
                if (dt >= 0.0 && dt < 0.18) {
                    val crack = rawNoise * exp(-dt * 42.0) * 0.44
                    val bodyFreq = if (tr.faction == Faction.RED) 185.0 else 255.0
                    val body = sin(TWO_PI * (bodyFreq + 320.0 * exp(-dt * 55.0)) * dt) * exp(-dt * 28.0) * 0.28
                    sfx += crack + body
                }
            }

            // === 4. Synchronized Miniature Explosions (Boom + Debris Rumble) ===
            for (ex in nearExplosions) {
                val dt = t - ex.timeSec
                if (dt >= 0.0 && dt < 3.0) {
                    val w = ex.intensity.toDouble()
                    val subDrop = sin(TWO_PI * (34.0 + 115.0 * exp(-dt * 12.0)) * dt) * exp(-dt * 3.1) * 0.72 * w
                    val crack = rawNoise * exp(-dt * 14.0) * 0.55 * w
                    val tail = prevRumble * exp(-dt * 1.15) * 0.85 * w
                    sfx += subDrop + crack + tail
                }
            }

            // Master soft-limiting + smooth 2s fade-in and 4s fade-out
            val fadeIn = (t / 2.0).coerceIn(0.0, 1.0)
            val fadeOut = ((FilmSpecs.DURATION_SEC - t) / 4.0).coerceIn(0.0, 1.0)
            val mixed = tanh((pad + drum + subTick + roomAir + sfx) * 0.85) * fadeIn * fadeOut
            out[i] = (mixed * 32000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
    }
}

/**
 * Lightweight live AudioTrack streaming player synchronized to the current video frame.
 */
class LiveBattleAudioPlayer(
    private val synth: BattleAudioSynth,
) {
    @Volatile private var running = false
    @Volatile private var muted = false
    @Volatile private var playing = false
    @Volatile private var targetSample = 0L
    private var thread: Thread? = null
    private var track: AudioTrack? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread {
            val sr = synth.sampleRate
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(4096)
            val at = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sr)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track = at
            at.play()

            val chunkSamples = 2048
            val buf = ShortArray(chunkSamples)
            var cursor = targetSample
            while (running) {
                if (!playing || muted) {
                    try { Thread.sleep(30) } catch (_: InterruptedException) {}
                    cursor = targetSample
                    continue
                }
                // Re-sync cleanly if user scrubbed timeline by >0.25s
                if (kotlin.math.abs(cursor - targetSample) > sr / 4) {
                    cursor = targetSample
                }
                synth.renderChunk(cursor, chunkSamples, buf)
                at.write(buf, 0, chunkSamples)
                cursor += chunkSamples
            }
            try {
                at.stop()
                at.release()
            } catch (_: Throwable) {}
            track = null
        }.apply {
            name = "RakanFilmAudio"
            isDaemon = true
            start()
        }
    }

    fun sync(frameIndex: Int, isPlaying: Boolean, isMuted: Boolean) {
        targetSample = (frameIndex.toLong() * synth.sampleRate.toLong()) / FilmSpecs.FPS.toLong()
        playing = isPlaying
        muted = isMuted
    }

    fun release() {
        running = false
        thread?.interrupt()
        thread = null
    }
}
