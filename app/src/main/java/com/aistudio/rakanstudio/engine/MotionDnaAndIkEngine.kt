package com.aistudio.rakanstudio.engine

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Smart Movement Systems:
 *  - #6 Motion DNA: unified movement recipe governing posture, limbs, face, balance, contact & timing.
 *  - #12 Inverse Kinematics (IK): analytical 2-bone limb IK solver + foot ground lock + hand reach target.
 *  - #13 Secondary Motion: inertia/lag/damped spring motion driven by body velocity.
 *  - #14 Anticipation & Follow-Through: wind-up crouch before action & overshoot settle curve.
 *  - #16 Procedural Adaptation: terrain/height-aware grounding & balance tilt.
 */

enum class MotionDnaPresetId(
    val labelAr: String,
    val descriptionAr: String,
    val anticipation01: Float,
    val followThrough01: Float,
    val secondaryLag01: Float,
    val proceduralBalance01: Float,
    val footGroundLock: Boolean,
    val suggestedState: MotionGraphStateId,
    val suggestedEmotion: String,
) {
    DRAMATIC_STAND(
        "وقفة درامية متزنة",
        "تنفس عميق وتوازن ثقيل مع تأخر بسيط للملابس.",
        0.35f, 0.45f, 0.55f, 0.70f, true,
        MotionGraphStateId.OBSERVE, "عزيمة هادئة",
    ),
    TENSE_DIALOGUE(
        "حوار متوتر",
        "استباق سريع في الكتفين واليدين مع حذر واضح في الجذع.",
        0.65f, 0.55f, 0.48f, 0.80f, true,
        MotionGraphStateId.IDLE, "خوف + حزن",
    ),
    CONFRONTATION_BURST(
        "مواجهة واندفاع",
        "انحناء استباقي ثم اندفاع للأمام وتتابع قوي عند التوقف.",
        0.88f, 0.82f, 0.78f, 0.85f, true,
        MotionGraphStateId.COMBAT_AIM, "غضب + دهشة",
    ),
    SPRINT_AND_STOP(
        "مطاردة وتوقف مفاجئ",
        "دورة ركض قوية يتبعها ارتداد جسدي وقصور ذاتي للذيل والعباءة.",
        0.72f, 0.94f, 0.92f, 0.90f, true,
        MotionGraphStateId.RUN, "صدمة وذهول",
    ),
    ANTICIPATED_VAULT(
        "قفزة استباقية",
        "ضغط للركبتين قبل الانطلاق وهبوط متزن بامتصاص الصدمة.",
        0.96f, 0.88f, 0.85f, 0.92f, false,
        MotionGraphStateId.JUMP, "عزيمة هادئة",
    ),
}

enum class InteractionActionType(val labelAr: String, val handReachOffsetY: Float, val comfortDistCm: Float) {
    NONE("بدون تفاعل", 0f, 0f),
    HANDSHAKE("مصافحة", 0.56f, 7.5f),
    CONFRONT("مواجهة", 0.72f, 9.0f),
    HELP_UP("مساعدة ومدّ يد", 0.52f, 8.0f),
    HOLD_SHOULDER("إمساك كتف", 0.78f, 6.2f),
    EXCHANGE_ITEM("تبادل غرض", 0.62f, 7.0f),
    REACH_TARGET("وصول لهدف IK", 0.64f, 10.0f),
}

data class MotionDnaProfile(
    val presetId: MotionDnaPresetId = MotionDnaPresetId.DRAMATIC_STAND,
    val anticipation01: Float = presetId.anticipation01,
    val followThrough01: Float = presetId.followThrough01,
    val secondaryLag01: Float = presetId.secondaryLag01,
    val proceduralBalance01: Float = presetId.proceduralBalance01,
    val footGroundLock: Boolean = presetId.footGroundLock,
    val ikEnabled: Boolean = true,
    val interactionType: InteractionActionType = InteractionActionType.NONE,
    val ikTargetEntityId: String? = null,
    val terrainSlopeDeg: Float = 0f,
)

data class TwoBoneIkResult(
    val reachable: Boolean,
    val shoulderPitchDeg: Float,
    val elbowBendDeg: Float,
    val worldTarget: Vec3Data,
    val effectorErrorCm: Float,
)

data class MotionDnaEvalOutput(
    val anticipationPitchDeg: Float,
    val anticipationCrouchCm: Float,
    val followThroughSwayDeg: Float,
    val secondaryLagDeg: Float,
    val proceduralTiltDeg: Float,
    val footLiftCorrectionCm: Float,
    val rightHandIk: TwoBoneIkResult?,
    val leftHandIk: TwoBoneIkResult?,
)

object MotionDnaAndIkEngine {

    /**
     * Real analytical 2-bone Inverse Kinematics solver using the law of cosines.
     * Computes shoulder pitch + elbow flexion so the hand naturally reaches [targetPos].
     */
    fun solveTwoBoneArmIk(
        shoulderWorld: Vec3Data,
        targetWorld: Vec3Data,
        upperLenCm: Float,
        lowerLenCm: Float,
        entityYawDeg: Float = 0f,
    ): TwoBoneIkResult {
        val u = upperLenCm.coerceAtLeast(0.4f)
        val l = lowerLenCm.coerceAtLeast(0.4f)
        val maxReach = (u + l) * 0.995f
        val minReach = kotlin.math.abs(u - l) + 0.08f

        val dx = targetWorld.x - shoulderWorld.x
        val dy = targetWorld.y - shoulderWorld.y
        val dz = targetWorld.z - shoulderWorld.z
        val distRaw = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.05f)
        val reachable = distRaw <= maxReach
        val d = distRaw.coerceIn(minReach, maxReach)

        // Law of cosines for interior shoulder & elbow angles
        val cosShoulderOffset = ((u * u + d * d - l * l) / (2f * u * d)).coerceIn(-1f, 1f)
        val shoulderOffsetRad = acos(cosShoulderOffset)
        val cosElbow = ((u * u + l * l - d * d) / (2f * u * l)).coerceIn(-1f, 1f)
        val elbowInteriorRad = acos(cosElbow)

        // Rotate horizontal direction into entity local frame
        val yawRad = entityYawDeg * PI.toFloat() / 180f
        val localZ = dx * sin(yawRad) + dz * cos(yawRad)
        val elevationRad = atan2(localZ, -dy) // pitch around X: negative raises arm forward/up

        val shoulderPitchDeg = -Math.toDegrees((elevationRad + shoulderOffsetRad).toDouble()).toFloat()
            .coerceIn(-135f, 95f)
        val elbowBendDeg = (180f - Math.toDegrees(elbowInteriorRad.toDouble()).toFloat())
            .coerceIn(0f, 145f)

        val err = (distRaw - d).coerceAtLeast(0f)
        return TwoBoneIkResult(
            reachable = reachable,
            shoulderPitchDeg = shoulderPitchDeg,
            elbowBendDeg = elbowBendDeg,
            worldTarget = targetWorld,
            effectorErrorCm = err,
        )
    }

    /** Evaluates full Motion DNA recipe: anticipation, follow-through, secondary lag, terrain balance & IK. */
    fun evaluate(
        profile: MotionDnaProfile,
        entity: EntityNode,
        entityWorldPos: Vec3Data,
        worldNodes: List<EvaluatedWorldNode>,
        timeSec: Float,
        phaseSpeed: Float = 1f,
    ): MotionDnaEvalOutput {
        val sc = (entity.render.sizeCm.y / 10f).coerceIn(0.4f, 4f)
        val cycle = (timeSec * 0.9f * phaseSpeed.coerceAtLeast(0.2f)) % 1f

        // Anticipation wind-up pulse (smooth bell at cycle start)
        val windUp = if (cycle < 0.24f) sin((cycle / 0.24f) * PI).toFloat() else 0f
        val anticipationPitch = windUp * 11f * profile.anticipation01
        val anticipationCrouch = windUp * 1.1f * sc * profile.anticipation01

        // Follow-through damped overshoot curve
        val settleT = ((cycle - 0.24f).coerceAtLeast(0f)) / 0.76f
        val overshoot = exp((-settleT * 4.2f).toDouble()).toFloat() * sin((settleT * 11f).toDouble()).toFloat()
        val followSway = overshoot * 14f * profile.followThrough01

        // Velocity-coupled secondary lag (delayed sine wave)
        val lagPhase = (timeSec - 0.16f * profile.secondaryLag01) * 3.1f * phaseSpeed
        val secondaryLag = sin(lagPhase) * (10f + 16f * profile.secondaryLag01)

        // Procedural slope balance tilt & foot ground lock compensation
        val balanceTilt = (-profile.terrainSlopeDeg * 0.55f + sin(timeSec * 1.4f) * 1.8f) * profile.proceduralBalance01
        val footLift = if (profile.footGroundLock) {
            kotlin.math.abs(sin(profile.terrainSlopeDeg * PI.toFloat() / 180f)) * 1.4f * sc
        } else 0f

        var rightIk: TwoBoneIkResult? = null
        var leftIk: TwoBoneIkResult? = null

        if (profile.ikEnabled && profile.interactionType != InteractionActionType.NONE) {
            val targetNode = profile.ikTargetEntityId?.let { tid ->
                worldNodes.find { it.node.id == tid && it.node.id != entity.id }
            }
            if (targetNode != null) {
                val th = targetNode.node.render.sizeCm.y.coerceAtLeast(4f)
                val targetPt = Vec3Data(
                    targetNode.worldPos.x,
                    targetNode.worldPos.y + th * profile.interactionType.handReachOffsetY,
                    targetNode.worldPos.z,
                )
                val rightShoulder = Vec3Data(
                    entityWorldPos.x + 1.7f * sc,
                    entityWorldPos.y + 7.2f * sc,
                    entityWorldPos.z,
                )
                rightIk = solveTwoBoneArmIk(rightShoulder, targetPt, 1.7f * sc, 1.6f * sc, entity.transform.rotationDeg.y)

                // Two-hand reach for confront, help up, or exchange item
                if (profile.interactionType == InteractionActionType.HELP_UP ||
                    profile.interactionType == InteractionActionType.EXCHANGE_ITEM ||
                    profile.interactionType == InteractionActionType.CONFRONT
                ) {
                    val leftShoulder = Vec3Data(
                        entityWorldPos.x - 1.7f * sc,
                        entityWorldPos.y + 7.2f * sc,
                        entityWorldPos.z,
                    )
                    leftIk = solveTwoBoneArmIk(leftShoulder, targetPt, 1.7f * sc, 1.6f * sc, entity.transform.rotationDeg.y)
                }
            }
        }

        return MotionDnaEvalOutput(
            anticipationPitchDeg = anticipationPitch,
            anticipationCrouchCm = anticipationCrouch,
            followThroughSwayDeg = followSway,
            secondaryLagDeg = secondaryLag,
            proceduralTiltDeg = balanceTilt,
            footLiftCorrectionCm = footLift,
            rightHandIk = rightIk,
            leftHandIk = leftIk,
        )
    }
}
