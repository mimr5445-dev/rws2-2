package com.aistudio.rakanstudio.engine

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Systems 20 & 21: Multi-Emotion Blending & Eye Tracking Solver.
 *  - EmotionBlender mixes weighted emotions simultaneously into facial expression channels
 *    (brows, mouth, jaw, eye wideness) AND body posture deltas (spine pitch, shoulders, head tilt, breath rate).
 *  - EyeTrackingSolver directs eye yaw/pitch + partial head follow toward any world target entity
 *    (or the live camera), with natural periodic blinking and subtle micro-saccades.
 */

data class EmotionComboPreset(
    val id: String,
    val labelAr: String,
    val weights: Map<EmotionType, Float>,
)

data class EmotionPoseOutput(
    // Facial channels
    val browLift: Float,        // -1 (furrowed) .. +1 (raised)
    val browTiltInner: Float,   // -1 (sad inner up) .. +1 (angry inner down)
    val mouthCurve: Float,      // -1 (frown) .. +1 (smile/resolve)
    val mouthOpen: Float,       // 0 .. 1
    val eyeWide: Float,         // 0.6 .. 1.4
    // Body posture offsets
    val spinePitchDeg: Float,
    val shoulderDropDeg: Float,
    val headTiltDeg: Float,
    val breathRateHz: Float,
    val tension01: Float,
    val dominantEmotion: EmotionType,
)

data class EyeTrackingOutput(
    val eyeYawDeg: Float,
    val eyePitchDeg: Float,
    val headYawDeg: Float,
    val headPitchDeg: Float,
    val blinkClose01: Float,     // 0 = open, 1 = closed
    val gazeWorldTarget: Vec3Data?,
    val focusDistanceCm: Float,
)

object EmotionAndEyeSolver {

    val comboPresets: List<EmotionComboPreset> = listOf(
        EmotionComboPreset(
            id = "fear_sadness",
            labelAr = "خوف + حزن",
            weights = mapOf(EmotionType.FEAR to 0.72f, EmotionType.SADNESS to 0.68f),
        ),
        EmotionComboPreset(
            id = "anger_surprise",
            labelAr = "غضب + دهشة",
            weights = mapOf(EmotionType.ANGER to 0.76f, EmotionType.SURPRISE to 0.62f),
        ),
        EmotionComboPreset(
            id = "calm_resolve",
            labelAr = "عزيمة هادئة",
            weights = mapOf(EmotionType.CALM to 0.65f, EmotionType.RESOLVE to 0.80f),
        ),
        EmotionComboPreset(
            id = "shock_fear",
            labelAr = "صدمة وذهول",
            weights = mapOf(EmotionType.SURPRISE to 0.90f, EmotionType.FEAR to 0.55f),
        ),
        EmotionComboPreset(
            id = "grief_resolve",
            labelAr = "حزن مع صمود",
            weights = mapOf(EmotionType.SADNESS to 0.75f, EmotionType.RESOLVE to 0.58f),
        ),
        EmotionComboPreset(
            id = "deep_calm",
            labelAr = "سكون وتنفس",
            weights = mapOf(EmotionType.CALM to 0.95f),
        ),
    )

    fun evaluateEmotion(profile: EmotionProfileComponent, timeSec: Float): EmotionPoseOutput {
        val fear = profile.weightOf(EmotionType.FEAR)
        val sad = profile.weightOf(EmotionType.SADNESS)
        val anger = profile.weightOf(EmotionType.ANGER)
        val surprise = profile.weightOf(EmotionType.SURPRISE)
        val calm = profile.weightOf(EmotionType.CALM)
        val resolve = profile.weightOf(EmotionType.RESOLVE)

        val sum = (fear + sad + anger + surprise + calm + resolve).coerceAtLeast(0.001f)
        val faceInf = profile.facialExpressionInfluence.coerceIn(0f, 1.5f)
        val bodyInf = profile.bodyPostureInfluence.coerceIn(0f, 1.5f)

        val browLift = ((surprise * 0.95f + fear * 0.60f - anger * 0.85f - resolve * 0.25f) / sum * 1.4f * faceInf).coerceIn(-1f, 1f)
        val browTiltInner = ((anger * 0.9f + resolve * 0.35f - sad * 0.95f - fear * 0.55f) / sum * 1.3f * faceInf).coerceIn(-1f, 1f)
        val mouthCurve = ((calm * 0.28f + resolve * 0.20f - sad * 0.90f - anger * 0.55f - fear * 0.40f) / sum * 1.2f * faceInf).coerceIn(-1f, 1f)
        val mouthOpen = ((surprise * 0.85f + fear * 0.55f + anger * 0.40f) / sum * faceInf).coerceIn(0f, 1f)
        val eyeWide = (1.0f + ((surprise * 0.35f + fear * 0.28f - sad * 0.20f - calm * 0.08f) / sum) * faceInf).coerceIn(0.65f, 1.42f)

        val tension = ((fear * 0.9f + anger * 0.95f + surprise * 0.7f + resolve * 0.5f) / sum).coerceIn(0f, 1f)
        val breathRateHz = 0.28f + tension * 0.55f
        val tremor = if (fear > 0.35f) sin(timeSec * 14f) * fear * 1.6f else 0f

        val spinePitchDeg = ((fear * 14f + sad * 18f + anger * 10f - resolve * 6f - surprise * 7f) / sum * bodyInf + tremor).coerceIn(-20f, 26f)
        val shoulderDropDeg = ((sad * 12f + fear * 8f - anger * 10f - resolve * 6f) / sum * bodyInf).coerceIn(-14f, 18f)
        val headTiltDeg = ((sad * 12f + fear * -6f + resolve * 3f + surprise * -4f) / sum * bodyInf).coerceIn(-18f, 18f)

        val dominant = EmotionType.entries.maxByOrNull { profile.weightOf(it) } ?: EmotionType.CALM

        return EmotionPoseOutput(
            browLift = browLift,
            browTiltInner = browTiltInner,
            mouthCurve = mouthCurve,
            mouthOpen = mouthOpen,
            eyeWide = eyeWide,
            spinePitchDeg = spinePitchDeg,
            shoulderDropDeg = shoulderDropDeg,
            headTiltDeg = headTiltDeg,
            breathRateHz = breathRateHz,
            tension01 = tension,
            dominantEmotion = dominant,
        )
    }

    fun evaluateEyeTracking(
        entity: EntityNode,
        eyeWorldPos: Vec3Data,
        entityYawDeg: Float,
        worldNodes: List<EvaluatedWorldNode>,
        cameraWorldPos: Vec3Data,
        timeSec: Float,
        emotionTension01: Float,
    ): EyeTrackingOutput {
        val cfg = entity.eyeTracking
        if (!cfg.enabled) {
            return EyeTrackingOutput(0f, 0f, 0f, 0f, 0f, null, cfg.focusDistanceCm)
        }

        val targetNode = cfg.targetEntityId?.let { tid -> worldNodes.find { it.node.id == tid && it.node.id != entity.id } }
        val targetPos: Vec3Data? = when {
            targetNode != null -> {
                val h = targetNode.node.render.sizeCm.y.coerceAtLeast(2f)
                Vec3Data(targetNode.worldPos.x, targetNode.worldPos.y + h * 0.80f, targetNode.worldPos.z)
            }
            cfg.trackCamera -> cameraWorldPos
            else -> null
        }

        var rawYaw = 0f
        var rawPitch = 0f
        var dist = cfg.focusDistanceCm

        if (targetPos != null) {
            val dx = targetPos.x - eyeWorldPos.x
            val dy = targetPos.y - eyeWorldPos.y
            val dz = targetPos.z - eyeWorldPos.z
            val horiz = sqrt(dx * dx + dz * dz).coerceAtLeast(0.05f)
            dist = sqrt(dx * dx + dy * dy + dz * dz)

            val worldYaw = (atan2(dx.toDouble(), dz.toDouble()) * 180.0 / PI).toFloat()
            rawYaw = normalizeAngleDeg(worldYaw - entityYawDeg)
            rawPitch = -(atan2(dy.toDouble(), horiz.toDouble()) * 180.0 / PI).toFloat()
        }

        // Micro-saccades (tiny natural focus darts)
        val seed = (entity.id.hashCode() and 0xFF) * 0.13f
        val saccadeYaw = if (cfg.microSaccades) (sin(timeSec * 2.3f + seed) * 1.4f + sin(timeSec * 5.7f + seed) * 0.7f) else 0f
        val saccadePitch = if (cfg.microSaccades) (sin(timeSec * 1.9f + seed * 1.7f) * 1.1f) else 0f

        val totalYaw = (rawYaw + saccadeYaw).coerceIn(-68f, 68f)
        val totalPitch = (rawPitch + saccadePitch).coerceIn(-42f, 42f)

        val headRatio = cfg.headFollowRatio.coerceIn(0f, 0.8f)
        val headYaw = (totalYaw * headRatio).coerceIn(-42f, 42f)
        val headPitch = (totalPitch * headRatio).coerceIn(-28f, 28f)

        val eyeYaw = (totalYaw - headYaw).coerceIn(-cfg.maxEyeYawDeg, cfg.maxEyeYawDeg)
        val eyePitch = (totalPitch - headPitch).coerceIn(-cfg.maxEyePitchDeg, cfg.maxEyePitchDeg)

        // Periodic natural blink (slightly faster under emotional tension)
        val blinkPeriod = (3.8f - emotionTension01 * 1.3f).coerceAtLeast(1.8f)
        val phase = ((timeSec + seed) % blinkPeriod)
        val blinkClose = if (cfg.autoBlink && phase < 0.18f) {
            val u = phase / 0.18f
            sin(u * PI).toFloat().coerceIn(0f, 1f)
        } else 0f

        return EyeTrackingOutput(
            eyeYawDeg = eyeYaw,
            eyePitchDeg = eyePitch,
            headYawDeg = headYaw,
            headPitchDeg = headPitch,
            blinkClose01 = blinkClose,
            gazeWorldTarget = targetPos,
            focusDistanceCm = dist,
        )
    }

    private fun normalizeAngleDeg(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }
}
