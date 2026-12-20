package com.aistudio.rakanstudio.film

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Deterministic VFX particle & decal generator. Computes bounded smoke plumes, sparks,
 * active explosion rings, tracers, and persistent scorch decals directly from timeSec.
 */
class BattleVfxSystem(
    private val sceneManager: BedroomSceneManager,
) {
    fun evaluateActiveTracers(allTracers: List<TracerEvent>, timeSec: Float): List<TracerEvent> {
        val out = ArrayList<TracerEvent>(12)
        for (tr in allTracers) {
            if (timeSec >= tr.startTime && timeSec <= tr.endTime + 0.08f) {
                out.add(tr)
            }
        }
        return out
    }

    fun evaluateActiveExplosions(allExplosions: List<ExplosionEvent>, timeSec: Float): List<ExplosionEvent> {
        val out = ArrayList<ExplosionEvent>(4)
        for (ex in allExplosions) {
            if (timeSec >= ex.timeSec && timeSec <= ex.timeSec + ex.durationSec) {
                out.add(ex)
            }
        }
        return out
    }

    fun evaluateSmoke(allExplosions: List<ExplosionEvent>, timeSec: Float): List<SmokePuffState> {
        val out = ArrayList<SmokePuffState>(56)
        for ((idx, ex) in allExplosions.withIndex()) {
            val dt = timeSec - ex.timeSec
            if (dt < 0f || dt > 12f) continue
            val count = (5 + (ex.intensity * 4).toInt()).coerceAtMost(8)
            for (i in 0 until count) {
                val seed = idx * 719 + i * 53 + 7
                val ang = FilmRng.hash(seed) * Math.PI.toFloat() * 2f
                val driftR = FilmRng.range(seed + 1, 2f, ex.radiusCm * 0.7f) * (dt * 0.45f).coerceIn(0.15f, 1.8f)
                val rise = dt * FilmRng.range(seed + 2, 4.5f, 11f) * ex.intensity
                val rad = (FilmRng.range(seed + 3, 4f, 8.5f) + dt * 2.2f) * ex.intensity
                val alpha = (exp(-dt * 0.28f) * 0.52f * ex.intensity).coerceIn(0f, 0.58f)
                if (alpha > 0.03f) {
                    out.add(
                        SmokePuffState(
                            x = ex.x + cos(ang) * driftR,
                            y = (ex.y + 1.5f + rise).coerceAtMost(120f),
                            z = ex.z + sin(ang) * driftR,
                            radius = rad.coerceAtMost(28f),
                            alpha = alpha,
                            shade = if (dt < 1.2f && i % 2 == 0) 0.22f else FilmRng.range(seed + 4, 0.28f, 0.56f),
                        ),
                    )
                }
            }
        }
        return out
    }

    fun evaluateSparks(
        allExplosions: List<ExplosionEvent>,
        activeTracers: List<TracerEvent>,
        timeSec: Float,
    ): List<SparkState> {
        val out = ArrayList<SparkState>(64)
        for ((idx, ex) in allExplosions.withIndex()) {
            val dt = timeSec - ex.timeSec
            if (dt < 0f || dt > 1.6f) continue
            val life01 = (dt / 1.6f).coerceIn(0f, 1f)
            val count = (10 + (ex.intensity * 8).toInt()).coerceAtMost(16)
            for (i in 0 until count) {
                val seed = idx * 1217 + i * 29 + 11
                val ang = FilmRng.hash(seed) * Math.PI.toFloat() * 2f
                val sp = FilmRng.range(seed + 1, 22f, 74f) * ex.intensity
                val vy = FilmRng.range(seed + 2, 24f, 88f) * ex.intensity
                val px = ex.x + cos(ang) * sp * dt
                val pz = ex.z + sin(ang) * sp * dt
                val py = (ex.y + 1.5f + vy * dt - 0.5f * 130f * dt * dt).coerceAtLeast(sceneManager.groundHeightAt(px, pz) + 0.4f)
                out.add(
                    SparkState(
                        x = px, y = py, z = pz,
                        vx = cos(ang) * sp, vy = vy - 130f * dt, vz = sin(ang) * sp,
                        life01 = life01,
                        warm = true,
                    ),
                )
            }
        }
        // Impact sparks at the end of recent tracers
        for ((idx, tr) in activeTracers.withIndex()) {
            val dt = timeSec - tr.endTime
            if (dt < -0.05f || dt > 0.25f) continue
            val life = ((dt + 0.05f) / 0.3f).coerceIn(0f, 1f)
            for (i in 0 until 3) {
                val seed = idx * 431 + i * 17
                out.add(
                    SparkState(
                        x = tr.endX + FilmRng.signed(seed) * (1.2f + life * 4f),
                        y = tr.endY + FilmRng.range(seed + 1, 0f, 3.5f) * life,
                        z = tr.endZ + FilmRng.signed(seed + 2) * (1.2f + life * 4f),
                        vx = 0f, vy = 4f, vz = 0f,
                        life01 = life,
                        warm = tr.faction == Faction.RED,
                    ),
                )
            }
        }
        return out
    }

    /** Persistent scorch decals left on the rug and floor after each explosion detonates. */
    fun evaluateScorchMarks(allExplosions: List<ExplosionEvent>, timeSec: Float): List<ScorchDecalState> {
        val out = ArrayList<ScorchDecalState>(12)
        for (ex in allExplosions) {
            if (!ex.leavesScorch || timeSec < ex.timeSec + 0.12f) continue
            val age = timeSec - ex.timeSec
            val grow = (age / 0.5f).coerceIn(0.35f, 1f)
            val floorY = sceneManager.groundHeightAt(ex.x, ex.z) + 0.18f
            out.add(
                ScorchDecalState(
                    x = ex.x,
                    y = floorY,
                    z = ex.z,
                    radius = ex.radiusCm * 0.52f * grow,
                    alpha = (0.48f + ex.intensity * 0.16f).coerceIn(0.35f, 0.72f),
                ),
            )
        }
        return out
    }
}
