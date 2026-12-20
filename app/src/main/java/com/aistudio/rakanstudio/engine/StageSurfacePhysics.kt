package com.aistudio.rakanstudio.engine

import com.aistudio.rakanstudio.data.model.CustomSetBlock
import com.aistudio.rakanstudio.data.model.MotionScenario
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Shared transition curve catalog used by both [SceneEvaluator] and the Advanced Timeline Editor
 * so curve previews match runtime blending identically.
 */
data class TransitionCurveSpec(
    val id: String,
    val label: String,
    val description: String,
)

object TransitionCurveCatalog {
    val curves: List<TransitionCurveSpec> = listOf(
        TransitionCurveSpec("easeInOut", "ناعم", "بداية ونهاية سلسة متزنة"),
        TransitionCurveSpec("linear", "خطي", "سرعة ثابتة ومباشرة"),
        TransitionCurveSpec("easeIn", "تسارع", "بداية هادئة ثم اندفاع"),
        TransitionCurveSpec("easeOut", "تباطؤ", "انطلاقة سريعة وتوقف ناعم"),
        TransitionCurveSpec("spring", "ارتداد", "تجاوز خفيف ومرونة حية"),
        TransitionCurveSpec("animeSnap", "أنمي حاد", "انتقال خاطف مع ثبات الذروة"),
    )

    fun evaluate(t: Float, easing: String?): Float {
        val u = t.coerceIn(0f, 1f)
        return when (easing) {
            "easeIn" -> u * u * (1.2f * u - 0.2f * u)
            "easeOut" -> 1f - (1f - u) * (1f - u)
            "easeInOut" -> if (u < 0.5f) 2f * u * u else 1f - (-2f * u + 2f) * (-2f * u + 2f) / 2f
            "spring" -> {
                val c = 1f - cos(u * PI.toFloat() * 1.15f)
                (c * 0.5f * (1f + 0.14f * sin(u * PI.toFloat() * 2f))).coerceIn(0f, 1.12f)
            }
            "animeSnap" -> {
                // Sharp anime S-curve: holds anticipation then snaps across midpoint with subtle settle
                val centered = (u - 0.5f) * 8.5f
                val s = (tanh(centered.toDouble()).toFloat() * 0.5f + 0.5f)
                val norm0 = (tanh((-4.25).toDouble()).toFloat() * 0.5f + 0.5f)
                val norm1 = (tanh(4.25).toFloat() * 0.5f + 0.5f)
                ((s - norm0) / (norm1 - norm0)).coerceIn(0f, 1f)
            }
            else -> u
        }
    }
}

/**
 * Exact surface height & anti-penetration query helper matching the rendered 3D environments
 * and custom modular set blocks so characters stay firmly grounded on floors, steps, and platforms.
 */
object StageSurfacePhysics {

    /**
     * Returns the highest walkable surface Y coordinate beneath world `(x, z)` at or below `maxReachY`.
     * Passing `actorBaseY + 1.1f` lets characters step smoothly onto platforms/stages while avoiding
     * teleporting onto overhead arches or tall skyscraper roofs.
     */
    fun sampleSurfaceHeight(
        scenario: MotionScenario,
        x: Float,
        z: Float,
        actorBaseY: Float = 0f,
    ): Float {
        val maxReachY = actorBaseY + 1.35f
        var bestY = 0f

        when (scenario.environment) {
            "theater_stage" -> {
                // Raised wooden stage deck: center (0, 0, -1.5), size (16, 0.8, 9) => x in [-8, 8], z in [-6, 3]
                if (x in -8.0f..8.0f && z in -6.0f..3.0f && 0.8f <= maxReachY) {
                    bestY = maxOf(bestY, 0.8f)
                }
                // Stage front step: center (0, 0, 3.35), size (3.2, 0.4, 0.7) => x in [-1.6, 1.6], z in [3.0, 3.7]
                if (x in -1.6f..1.6f && z in 3.0f..3.7f && 0.4f <= maxReachY) {
                    bestY = maxOf(bestY, 0.4f)
                }
                // Audience tiered rows: z = 6.2 + row * 1.9, width 14, depth 0.75
                for (row in 0..3) {
                    val rz = 6.2f + row * 1.9f
                    val topY = 0.75f + row * 0.12f
                    if (abs(x) <= 7.0f && abs(z - rz) <= 0.42f && topY <= maxReachY) {
                        bestY = maxOf(bestY, topY)
                    }
                }
            }
            "city_block" -> {
                // Raised sidewalks on both sides: z = ±6.2, width 56, depth 4.2, height 0.26
                if (abs(x) <= 28f && (abs(z - 6.2f) <= 2.15f || abs(z + 6.2f) <= 2.15f) && 0.26f <= maxReachY) {
                    bestY = maxOf(bestY, 0.26f)
                }
            }
        }

        // Custom modular set blocks (stage platforms, fountains, low benches/barriers)
        scenario.customBlocks?.forEach { blk ->
            val topY = walkableTopForBlock(blk, x, z)
            if (topY != null && topY <= maxReachY) {
                bestY = maxOf(bestY, topY)
            }
        }

        return bestY
    }

    private fun walkableTopForBlock(b: CustomSetBlock, wx: Float, wz: Float): Float? {
        // Transform query point into block local XZ space (inverse rotY)
        val dx = wx - b.x
        val dz = wz - b.z
        val rad = Math.toRadians((-b.rotY).toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val lx = dx * c + dz * s
        val lz = -dx * s + dz * c

        return when (b.kind) {
            "stage_platform" -> {
                val hw = 3.0f * b.scaleX
                val hd = 2.0f * b.scaleZ
                if (abs(lx) <= hw && abs(lz) <= hd) b.y + 0.7f * b.scaleY else null
            }
            "fountain" -> {
                val rx = 1.6f * b.scaleX
                val rz = 1.6f * b.scaleZ
                if (abs(lx) <= rx && abs(lz) <= rz) b.y + 0.6f else null
            }
            "building", "wall", "barrier", "bench" -> {
                val hw = 1.2f * b.scaleX
                val hd = 1.2f * b.scaleZ
                if (abs(lx) <= hw && abs(lz) <= hd) b.y + 3.2f * b.scaleY else null
            }
            else -> null
        }
    }
}
