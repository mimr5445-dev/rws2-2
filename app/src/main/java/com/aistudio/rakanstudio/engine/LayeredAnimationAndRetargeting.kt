package com.aistudio.rakanstudio.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Systems 7 & 10: Layered Animation Architecture & Motion Retargeting.
 *  - MotionRetargeter adapts motion amplitudes & grounding across rigs of different heights,
 *    limb ratios, and bone counts without breaking foot contact or balance.
 *  - LayeredAnimationBlender composes all 7 non-destructive layers:
 *    BODY -> LOCOMOTION -> HANDS -> HEAD -> EYES -> FACE -> SECONDARY_CLOTH.
 */

data class RetargetMappingReport(
    val sourceEntityId: String,
    val sourceName: String,
    val targetName: String,
    val heightRatio: Float,
    val limbScaleFactor: Float,
    val boneCountDelta: Int,
    val matchedSemanticRoles: Int,
    val totalTargetRoles: Int,
    val footGroundOffsetCm: Float,
)

data class ResolvedPose(
    // Root / Body layer
    val pelvisOffsetYCm: Float = 0f,
    val bodyPitchDeg: Float = 0f,
    val bodyRollDeg: Float = 0f,
    // Locomotion layer
    val legSwingDeg: Float = 0f,
    val armSwingDeg: Float = 0f,
    val crouchCm: Float = 0f,
    // Hands / Arms layer
    val leftArmRaiseDeg: Float = 0f,
    val rightArmRaiseDeg: Float = 0f,
    val handGrip01: Float = 0.2f,
    // Head / Neck layer
    val headPitchDeg: Float = 0f,
    val headYawDeg: Float = 0f,
    val headTiltDeg: Float = 0f,
    // Eyes layer
    val eyeYawDeg: Float = 0f,
    val eyePitchDeg: Float = 0f,
    val blinkClose01: Float = 0f,
    val gazeWorldTarget: Vec3Data? = null,
    // Face layer (emotion blended)
    val emotionOutput: EmotionPoseOutput,
    // Secondary cloth/tail/wing layer
    val secondarySwayDeg: Float = 0f,
    val wingFlapDeg: Float = 0f,
    // Motion & retarget diagnostics
    val matchResult: MotionMatchResult,
    val retargetScale: Float = 1f,
)

object MotionRetargeter {

    fun buildReport(source: EntityNode, target: EntityNode): RetargetMappingReport {
        val srcH = (source.rig?.targetHeightCm ?: source.render.sizeCm.y).coerceAtLeast(1f)
        val tgtH = (target.rig?.targetHeightCm ?: target.render.sizeCm.y).coerceAtLeast(1f)
        val ratio = (tgtH / srcH).coerceIn(0.35f, 3.2f)

        val srcLimb = source.rig?.limbRatioScale ?: 1f
        val tgtLimb = target.rig?.limbRatioScale ?: 1f
        val limbScale = (tgtLimb / srcLimb).coerceIn(0.45f, 2.4f)

        val srcRoles = source.rig?.bones?.map { it.role }?.toSet().orEmpty()
        val tgtRoles = target.rig?.bones?.map { it.role }?.toSet().orEmpty()
        val matched = (srcRoles intersect tgtRoles).size

        val boneDelta = (target.rig?.boneCount ?: 0) - (source.rig?.boneCount ?: 0)
        val groundOffset = if (target.physics?.groundLock == true) 0f else (ratio - 1f) * 0.25f

        return RetargetMappingReport(
            sourceEntityId = source.id,
            sourceName = source.name,
            targetName = target.name,
            heightRatio = ratio,
            limbScaleFactor = limbScale,
            boneCountDelta = boneDelta,
            matchedSemanticRoles = matched,
            totalTargetRoles = tgtRoles.size.coerceAtLeast(1),
            footGroundOffsetCm = groundOffset,
        )
    }

    /** Normalized stride compensation so taller/smaller rigs keep natural foot contact. */
    fun computeStrideScale(source: EntityNode?, target: EntityNode): Float {
        if (source == null) return 1f
        val srcH = (source.rig?.targetHeightCm ?: source.render.sizeCm.y).coerceAtLeast(1f)
        val tgtH = (target.rig?.targetHeightCm ?: target.render.sizeCm.y).coerceAtLeast(1f)
        return (srcH / tgtH).sqrtSafe().coerceIn(0.55f, 1.55f)
    }

    private fun Float.sqrtSafe(): Float = kotlin.math.sqrt(this.coerceAtLeast(0.01f))
}

object LayeredAnimationBlender {

    fun evaluate(
        entity: EntityNode,
        eyeWorldPos: Vec3Data,
        worldNodes: List<EvaluatedWorldNode>,
        cameraWorldPos: Vec3Data,
        timeSec: Float,
    ): ResolvedPose {
        val retargetSource = entity.rig?.retargetSourceId?.let { sid ->
            worldNodes.find { it.node.id == sid && it.node.id != entity.id }?.node
        }
        val retargetScale = MotionRetargeter.computeStrideScale(retargetSource, entity)

        // Drive Motion Graph & Matching from retarget source if linked, otherwise from this entity
        val activeMotionCfg = retargetSource?.motionGraph ?: entity.motionGraph
        val activeEmotionCfg = retargetSource?.emotions ?: entity.emotions
        val match = MotionGraphAndMatching.matchBestMotion(activeMotionCfg)
        val node = MotionGraphAndMatching.nodeFor(match.selectedState)

        val layers = entity.animationLayers
        val emoOut = EmotionAndEyeSolver.evaluateEmotion(activeEmotionCfg, timeSec)
        val eyeOut = EmotionAndEyeSolver.evaluateEyeTracking(
            entity = entity,
            eyeWorldPos = eyeWorldPos,
            entityYawDeg = entity.transform.rotationDeg.y,
            worldNodes = worldNodes,
            cameraWorldPos = cameraWorldPos,
            timeSec = timeSec,
            emotionTension01 = emoOut.tension01,
        )

        val ph = (timeSec * node.cycleHz * match.effectiveSpeedScale + entity.behavior.phaseOffset) * 2f * PI.toFloat()

        // Helper for Override vs Additive blending across layers
        fun applyLayer(base: Float, delta: Float, state: AnimationLayerState): Float {
            if (!state.enabled || state.weight <= 0.001f) return base
            val w = state.weight.coerceIn(0f, 1f)
            return when (state.blendMode) {
                LayerBlendMode.OVERRIDE -> base * (1f - w) + delta * w
                LayerBlendMode.ADDITIVE -> base + delta * w
            }
        }

        // Layer 1: BODY (breathing, posture, emotion spine tilt)
        val bodyL = layers.layerFor(AnimationLayerType.BODY)
        val breath = sin(timeSec * emoOut.breathRateHz * 2f * PI.toFloat()) * (0.28f + emoOut.tension01 * 0.2f)
        val bodyPitch = applyLayer(0f, node.bodyLeanDeg + emoOut.spinePitchDeg, bodyL)
        val bodyRoll = applyLayer(0f, emoOut.headTiltDeg * 0.25f + (if (match.selectedState == MotionGraphStateId.WALK) sin(ph) * 2.5f else 0f), bodyL)
        val pelvisY = applyLayer(0f, breath, bodyL)

        // Layer 2: LOCOMOTION (legs, stride bounce, jump arc, retarget scale)
        val locoL = layers.layerFor(AnimationLayerType.LOCOMOTION)
        val rawLegSwing = sin(ph) * node.strideDeg * match.matchedClip.legSwingScale * retargetScale
        val rawHop = when (match.selectedState) {
            MotionGraphStateId.JUMP -> abs(sin(ph * 0.5f)) * 4.8f
            MotionGraphStateId.RUN, MotionGraphStateId.WALK -> abs(sin(ph)) * match.matchedClip.bounceCm * retargetScale
            else -> 0f
        }
        val legSwing = applyLayer(0f, rawLegSwing, locoL)
        val crouch = applyLayer(0f, node.crouchCm * retargetScale, locoL)
        val finalPelvisY = pelvisY + applyLayer(0f, rawHop, locoL)

        // Layer 3: HANDS / ARMS (counter-swing, aim, interact, grip)
        val handsL = layers.layerFor(AnimationLayerType.HANDS)
        val baseArmSwing = sin(ph) * node.strideDeg * 0.8f * match.matchedClip.armSwingScale * retargetScale
        val leftRaiseTarget = when (match.selectedState) {
            MotionGraphStateId.INTERACT -> -64f
            MotionGraphStateId.COMBAT_AIM -> -48f
            else -> if (entity.behavior.mode == BehaviorMode.INTERACT) -62f else 0f
        }
        val rightRaiseTarget = when (match.selectedState) {
            MotionGraphStateId.COMBAT_AIM -> -72f
            MotionGraphStateId.INTERACT -> -38f
            else -> if (entity.behavior.mode == BehaviorMode.COMBAT || entity.behavior.mode == BehaviorMode.USE_TOOL) -58f else 0f
        }
        val armSwing = applyLayer(0f, baseArmSwing, handsL)
        val leftRaise = applyLayer(0f, leftRaiseTarget, handsL)
        val rightRaise = applyLayer(0f, rightRaiseTarget, handsL)
        val grip = if (handsL.enabled) (0.25f + (if (match.selectedState == MotionGraphStateId.COMBAT_AIM) 0.7f else 0f)) * handsL.weight else 0f

        // Layer 4: HEAD / NECK (gaze follow + emotion tilt + subtle idle/speak nod)
        val headL = layers.layerFor(AnimationLayerType.HEAD)
        val speakNod = if (entity.behavior.mode == BehaviorMode.SPEAK) sin(timeSec * 6.4f) * 9f else sin(timeSec * 1.6f) * 2.2f
        val headPitch = applyLayer(0f, eyeOut.headPitchDeg + speakNod, headL)
        val headYaw = applyLayer(0f, eyeOut.headYawDeg, headL)
        val headTilt = applyLayer(0f, emoOut.headTiltDeg, headL)

        // Layer 5: EYES (tracking + micro-saccades + blinking)
        val eyesL = layers.layerFor(AnimationLayerType.EYES)
        val eyeYaw = applyLayer(0f, eyeOut.eyeYawDeg, eyesL)
        val eyePitch = applyLayer(0f, eyeOut.eyePitchDeg, eyesL)
        val blink = if (eyesL.enabled) (eyeOut.blinkClose01 * eyesL.weight).coerceIn(0f, 1f) else 0f

        // Layer 6: FACE (emotion blending scaled by layer weight)
        val faceL = layers.layerFor(AnimationLayerType.FACE)
        val fw = if (faceL.enabled) faceL.weight.coerceIn(0f, 1f) else 0f
        val maskedEmotion = emoOut.copy(
            browLift = emoOut.browLift * fw,
            browTiltInner = emoOut.browTiltInner * fw,
            mouthCurve = emoOut.mouthCurve * fw,
            mouthOpen = emoOut.mouthOpen * fw,
            eyeWide = 1f + (emoOut.eyeWide - 1f) * fw,
        )

        // Layer 7: SECONDARY / CLOTH / TAIL / WINGS
        val secL = layers.layerFor(AnimationLayerType.SECONDARY_CLOTH)
        val wind = entity.springChain?.windWeight ?: 0.35f
        val speedBoost = 1f + activeMotionCfg.targetSpeed01 * 2.2f
        val secondarySway = applyLayer(0f, sin(timeSec * 3.1f * speedBoost + entity.behavior.phaseOffset) * (10f + speedBoost * 8f) * wind, secL)
        val wingFlap = applyLayer(0f, sin(timeSec * 4.5f + entity.behavior.phaseOffset) * (16f + activeMotionCfg.targetSpeed01 * 22f), secL)

        return ResolvedPose(
            pelvisOffsetYCm = finalPelvisY,
            bodyPitchDeg = bodyPitch,
            bodyRollDeg = bodyRoll,
            legSwingDeg = legSwing,
            armSwingDeg = armSwing,
            crouchCm = crouch,
            leftArmRaiseDeg = leftRaise,
            rightArmRaiseDeg = rightRaise,
            handGrip01 = grip,
            headPitchDeg = headPitch,
            headYawDeg = headYaw,
            headTiltDeg = headTilt,
            eyeYawDeg = eyeYaw,
            eyePitchDeg = eyePitch,
            blinkClose01 = blink,
            gazeWorldTarget = if (eyesL.enabled) eyeOut.gazeWorldTarget else null,
            emotionOutput = maskedEmotion,
            secondarySwayDeg = secondarySway,
            wingFlapDeg = wingFlap,
            matchResult = match,
            retargetScale = retargetScale,
        )
    }
}
