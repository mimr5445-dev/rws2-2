package com.aistudio.rakanstudio.film

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic physics engine for gravity, prop vibration near blasts, animated curtains
 * responding to explosion shockwaves, and ballistic fluttering paper scraps.
 */
class FilmPhysicsSystem(
    private val sceneManager: BedroomSceneManager,
) {
    /** Total blast impulse magnitude [0..1.5] at a given time & optional reference point. */
    fun blastWaveAt(
        explosions: List<ExplosionEvent>,
        timeSec: Float,
        x: Float = 0f,
        z: Float = 0f,
    ): Float {
        var total = 0f
        for (ex in explosions) {
            val dt = timeSec - ex.timeSec
            if (dt < 0f || dt > 2.4f) continue
            val dist = sqrt((x - ex.x) * (x - ex.x) + (z - ex.z) * (z - ex.z))
            val falloff = exp(-dist / 140f)
            val env = exp(-dt * 2.8f) * sin((dt * 14f).coerceAtMost(Math.PI.toFloat() * 0.5f))
            total += ex.intensity * falloff * env.coerceAtLeast(0f)
        }
        return total.coerceIn(0f, 1.5f)
    }

    /** Signed oscillatory vibration for nearby household props when explosions detonate. */
    fun computePropShake(explosions: List<ExplosionEvent>, timeSec: Float): Float {
        var shake = 0f
        for (ex in explosions) {
            val dt = timeSec - ex.timeSec
            if (dt < 0f || dt > 1.8f) continue
            shake += ex.intensity * exp(-dt * 3.8f) * sin(dt * 48f) * 1.1f
        }
        return shake.coerceIn(-1.4f, 1.4f)
    }

    /** Animated bedroom curtain ripple combining gentle window draft + blast shockwaves. */
    fun computeCurtainMotion(explosions: List<ExplosionEvent>, timeSec: Float): Pair<Float, Float> {
        val breeze = sin(timeSec * 1.35f) * 0.65f + sin(timeSec * 2.7f) * 0.25f
        val blast = blastWaveAt(explosions, timeSec, FilmSpecs.WINDOW_X, FilmSpecs.WINDOW_Z)
        return (breeze + blast * sin(timeSec * 11f) * 2.1f) to blast
    }

    /** Stateless ballistic fluttering paper scraps ejected by each explosion event. */
    fun computeFlyingPapers(explosions: List<ExplosionEvent>, timeSec: Float): List<PaperScrapState> {
        val out = ArrayList<PaperScrapState>(48)
        for ((exIdx, ex) in explosions.withIndex()) {
            val dt = timeSec - ex.timeSec
            if (dt < 0f || dt > 6.5f) continue
            val count = (6 + (ex.intensity * 6).toInt()).coerceAtMost(12)
            for (i in 0 until count) {
                val seed = exIdx * 1009 + i * 73 + 19
                val ang = FilmRng.hash(seed) * Math.PI.toFloat() * 2f
                val horizSpeed = FilmRng.range(seed + 1, 14f, 44f) * ex.intensity
                val upSpeed = FilmRng.range(seed + 2, 26f, 62f) * ex.intensity
                // Strong air drag slows paper after launch so it flutters down gently
                val dragFactor = (1f - exp(-dt * 1.8f)) / 1.8f
                val px = ex.x + kotlin.math.cos(ang) * horizSpeed * dragFactor +
                    sin(dt * 3.8f + i) * 3.5f * dt.coerceAtMost(2.5f)
                val pz = ex.z + sin(ang) * horizSpeed * dragFactor +
                    kotlin.math.cos(dt * 3.1f + i) * 2.8f * dt.coerceAtMost(2.5f)
                // Effective reduced paper gravity (18 cm/s^2 flutter descent)
                val rawY = ex.y + 1.5f + upSpeed * dragFactor - 0.5f * 26f * dt * dt * 0.45f
                val floorY = sceneManager.groundHeightAt(px, pz) + 0.35f
                val py = rawY.coerceAtLeast(floorY)
                val settled = py <= floorY + 0.05f
                val rotMul = if (settled) 0f else 1f
                val paperColor = when (i % 3) {
                    0 -> 0xF1ECE0
                    1 -> 0xE5DEC9
                    else -> 0xD8CFC0
                }
                out.add(
                    PaperScrapState(
                        x = px,
                        y = py,
                        z = pz,
                        rotX = if (settled) 0f else (dt * FilmRng.range(seed + 3, 95f, 260f)) * rotMul,
                        rotY = FilmRng.range(seed + 4, 0f, 360f) + dt * 65f * rotMul,
                        rotZ = if (settled) 0f else sin(dt * 6f + i) * 42f,
                        w = FilmRng.range(seed + 5, 3.2f, 5.8f),
                        d = FilmRng.range(seed + 6, 4.2f, 7.2f),
                        colorRgb = paperColor,
                    ),
                )
            }
        }
        return out
    }
}
