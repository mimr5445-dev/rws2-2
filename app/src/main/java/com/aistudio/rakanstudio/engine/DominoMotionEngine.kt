package com.aistudio.rakanstudio.engine

import com.aistudio.rakanstudio.data.model.SmartRigConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Curated catalog of pre-wired Domino Wave motion programs.
 * Triggering ONE program cascades coordinated motion through 24+ articulated bones,
 * secondary cloth/hair spring chains, and living facial animation.
 */
data class DominoCycleSpec(
    val id: String,
    val label: String,
    val category: String, // "move" | "combat" | "express" | "life"
    val baseFreq: Float = 2.0f,
    val description: String = "",
)

object DominoCycleCatalog {
    val programs: List<DominoCycleSpec> = listOf(
        DominoCycleSpec("idle", "تنفّس حيّ", "life", 2.0f, "تنفس وتوازن لطيف في الجذع والرأس"),
        DominoCycleSpec("walk", "مشي متزن", "move", 6.2f, "تعاكس طبيعي بين الورك والصدر والأطراف"),
        DominoCycleSpec("run", "ركض سينمائي", "move", 10.5f, "اندفاع أمامي مع ارتداد وذراعين متعاكستين"),
        DominoCycleSpec("dash", "اندفاع أنمي", "move", 13.5f, "ميل حاد للأمام وذراعان للخلف كالأنمي"),
        DominoCycleSpec("sneak", "تسلّل", "move", 4.6f, "انخفاض الحوض وخطوات حذرة متأنية"),
        DominoCycleSpec("guard", "حراسة قتالية", "combat", 4.2f, "وقفة قتالية متأهبة وارتداد متزن"),
        DominoCycleSpec("punch", "لكمة متسلسلة", "combat", 7.8f, "دوران الورك والصدر ثم اندفاع اللكمة"),
        DominoCycleSpec("kick", "ركلة عالية", "combat", 5.8f, "توازن الجسم مع رفع الساق وارتداد القماش"),
        DominoCycleSpec("aim", "تصويب", "combat", 1.8f, "تثبيت الذراعين وتضييق النظرة بدقة"),
        DominoCycleSpec("fire", "إطلاق وارتداد", "combat", 11.0f, "ارتداد متسلسل للكتف والصدر والرأس"),
        DominoCycleSpec("dodge", "مراوغة", "combat", 6.5f, "انحراف سريع للجذع وتأخر في الوشاح"),
        DominoCycleSpec("salute", "تحية عسكرية", "express", 2.2f, "استقامة الصدر ورفع اليد للجبين"),
        DominoCycleSpec("wave", "تلويح", "express", 5.2f, "رفع الكتف وتحريك الساعد والكف بتتابع"),
        DominoCycleSpec("point", "إشارة حازمة", "express", 2.4f, "اندفاع الذراع مع التزام الرأس بالهدف"),
        DominoCycleSpec("talk", "حديث", "express", 4.8f, "إيماءات متناسقة باليدين والرأس والفم"),
        DominoCycleSpec("celebrate", "احتفال", "express", 6.8f, "قفزات حماسية ورفع كلتا الذراعين"),
        DominoCycleSpec("jump", "قفز وارتداد", "move", 4.4f, "استباق وانطلاق وهبوط مع تمطط خفيف"),
        DominoCycleSpec("shout", "صرخة طاقة", "express", 6.0f, "اتساع الصدر للخلف وفتح الفم بطاقة"),
        DominoCycleSpec("laugh", "ضحك", "express", 8.2f, "اهتزاز الكتفين وميل الرأس للخلف"),
        DominoCycleSpec("cry", "بكاء", "express", 5.0f, "انحناء الكتفين وتغطية الوجه وارتجاف"),
        DominoCycleSpec("crouch", "انحناء", "life", 1.8f, "خفض مركز الثقل بثبات"),
        DominoCycleSpec("sit", "جلوس", "life", 1.4f, "ثني الركبتين واسترخاء الجذع"),
        DominoCycleSpec("kneel", "جثوّ", "life", 1.6f, "ارتكاز هادئ وخفض الرأس"),
        DominoCycleSpec("fall", "سقوط", "combat", 1.0f, "فقدان توازن واستلقاء"),
    )
}

/**
 * Full 24+ joint hierarchical pose produced by [DominoMotionEngine] for one frame.
 * All angles are in degrees.
 */
data class CharacterRigPose(
    val pelvisY: Float = 0f,
    val pelvisSwayX: Float = 0f,
    val pelvisPitch: Float = 0f,
    val pelvisYaw: Float = 0f,
    val pelvisRoll: Float = 0f,
    val spinePitch: Float = 0f,
    val spineYaw: Float = 0f,
    val spineRoll: Float = 0f,
    val chestPitch: Float = 0f,
    val chestYaw: Float = 0f,
    val chestRoll: Float = 0f,
    val breathScale: Float = 1f,
    val neckPitch: Float = 0f,
    val neckYaw: Float = 0f,
    val headPitch: Float = 0f,
    val headYaw: Float = 0f,
    val headRoll: Float = 0f,
    val lShoulderPitch: Float = 0f,
    val lShoulderRoll: Float = 6f,
    val lElbowPitch: Float = 8f,
    val lHandPitch: Float = 0f,
    val rShoulderPitch: Float = 0f,
    val rShoulderRoll: Float = -6f,
    val rElbowPitch: Float = 8f,
    val rHandPitch: Float = 0f,
    val lHipPitch: Float = 0f,
    val lHipRoll: Float = 0f,
    val lKneePitch: Float = 0f,
    val lAnklePitch: Float = 0f,
    val rHipPitch: Float = 0f,
    val rHipRoll: Float = 0f,
    val rKneePitch: Float = 0f,
    val rAnklePitch: Float = 0f,
    // Secondary physics 3-segment chains (pitch backward deg, lateral sway deg)
    val cloakPitch0: Float = 8f,
    val cloakPitch1: Float = 12f,
    val cloakPitch2: Float = 16f,
    val cloakSway0: Float = 0f,
    val cloakSway1: Float = 0f,
    val cloakSway2: Float = 0f,
    val cloakFlare: Float = 0f,
    val scarfPitch0: Float = 14f,
    val scarfPitch1: Float = 22f,
    val scarfPitch2: Float = 28f,
    val scarfSway0: Float = 0f,
    val scarfSway1: Float = 0f,
    val scarfSway2: Float = 0f,
    val hairLagPitch: Float = 0f,
    val hairLagRoll: Float = 0f,
    val hairTipPitch: Float = 0f,
    val hairTipRoll: Float = 0f,
    val hemPitchL: Float = 0f,
    val hemPitchR: Float = 0f,
    val clothSpeedResponse: Float = 0f,
    val windImpulse: Float = 0f,
    // Living facial animation state
    val blinkAmount: Float = 0f,
    val eyeGazeX: Float = 0f,
    val eyeGazeY: Float = 0f,
    val browTilt: Float = 0f,   // -1 angry .. +1 sad
    val browRaise: Float = 0f,  // -0.6 low .. +1 surprised
    val mouthOpen: Float = 0f,  // 0..1
    val mouthSmile: Float = 0f, // -1 frown .. +1 smile
    val fallen: Boolean = false,
    // Squash & stretch juice for dynamic anime jumps/impacts
    val squashY: Float = 1f,
    val stretchXZ: Float = 1f,
    // Real-time wave cascade telemetry (0..1) for UI visualizer
    val waveSpine: Float = 0.2f,
    val waveArm: Float = 0.2f,
    val waveLeg: Float = 0.2f,
    val waveCloth: Float = 0.2f,
    val waveFace: Float = 0.2f,
)

/**
 * Rakan Domino Motion Engine:
 * Generates fluid, anime-hybrid hierarchical skeletal animation via pre-wired
 * phase-shifted wave cascades, automatic counter-rotation, spring follow-through,
 * and living facial animation without requiring manual per-bone keyframes.
 */
object DominoMotionEngine {

    /**
     * Hybrid anime/realistic wave shaper:
     * - animeSnap = 0.0 -> pure smooth sine wave
     * - animeSnap = 1.0 -> snappy hold at peaks + subtle anticipation/overshoot
     */
    private fun wave(phase: Float, animeSnap: Float): Float {
        val s = sin(phase)
        if (animeSnap <= 0.01f) return s
        val snap = tanh((s * (1.2f + animeSnap * 2.6f)).toDouble()).toFloat()
        val overshoot = sin(phase * 3f) * 0.08f * animeSnap
        return (s * (1f - animeSnap) + (snap + overshoot) * animeSnap).coerceIn(-1.25f, 1.25f)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

    fun evaluate(
        anim: String,
        prevAnim: String?,
        blendFactor: Float,
        emotion: String,
        time: Float,
        actorSeed: Int,
        moveSpeed: Float,
        turnVelocity: Float,
        lookAtDeltaYaw: Float,
        rigCfg: SmartRigConfig?,
        boneOverrideHeadYaw: Float? = null,
        boneOverrideHeadPitch: Float? = null,
        boneOverrideTorsoLean: Float? = null,
        boneOverrideArmRaise: Float? = null,
    ): CharacterRigPose {
        val cfg = rigCfg ?: SmartRigConfig()
        val targetAnim = cfg.activeCycle?.takeIf { anim == "idle" } ?: anim

        val mainPose = computeCyclePose(
            anim = targetAnim,
            emotion = emotion,
            time = time,
            seed = actorSeed,
            moveSpeed = moveSpeed,
            turnVelocity = turnVelocity,
            lookAtDeltaYaw = lookAtDeltaYaw,
            cfg = cfg,
        )

        val blended = if (prevAnim != null && prevAnim != targetAnim && blendFactor < 0.99f) {
            val prevPose = computeCyclePose(
                anim = prevAnim,
                emotion = emotion,
                time = time,
                seed = actorSeed,
                moveSpeed = moveSpeed * 0.5f,
                turnVelocity = turnVelocity,
                lookAtDeltaYaw = lookAtDeltaYaw,
                cfg = cfg,
            )
            val smoothT = blendFactor * blendFactor * (3f - 2f * blendFactor)
            blendPoses(prevPose, mainPose, smoothT)
        } else {
            mainPose
        }

        // Apply optional manual bone overrides cleanly on top of smart cascade
        return blended.copy(
            headYaw = blended.headYaw + (boneOverrideHeadYaw ?: 0f),
            headPitch = blended.headPitch + (boneOverrideHeadPitch ?: 0f),
            spinePitch = blended.spinePitch + (boneOverrideTorsoLean ?: 0f),
            rShoulderPitch = blended.rShoulderPitch + (boneOverrideArmRaise ?: 0f),
        )
    }

    private fun computeCyclePose(
        anim: String,
        emotion: String,
        time: Float,
        seed: Int,
        moveSpeed: Float,
        turnVelocity: Float,
        lookAtDeltaYaw: Float,
        cfg: SmartRigConfig,
    ): CharacterRigPose {
        val energy = cfg.motionEnergy.coerceIn(0.2f, 1.8f)
        val snap = cfg.animeSnap.coerceIn(0f, 1f)
        val lag = cfg.waveDelay.coerceIn(0f, 0.35f) * 8.0f // radians domino cascade offset
        val locW = cfg.locomotionWeight.coerceIn(0f, 1f)
        val actW = cfg.actionWeight.coerceIn(0f, 1f)
        val emoW = cfg.emotionWeight.coerceIn(0f, 1f)
        val secW = cfg.secondaryPhysicsWeight.coerceIn(0f, 1.5f)
        val faceW = cfg.faceWeight.coerceIn(0f, 1f)

        val seedPhase = (seed % 17) * 0.73f
        val breathT = time * 2.1f + seedPhase
        val breath = sin(breathT)

        // Emotion posture offset (applied subtly underneath every animation)
        val (emoSpine, emoShoulderRoll, emoHeadPitch, emoBrowTilt, emoBrowRaise, emoSmile, emoMouthBase) = when (emotion) {
            "angry" -> floatArrayOf(7f, 6f, -5f, -0.95f, -0.4f, -0.7f, 0.14f)
            "sad" -> floatArrayOf(12f, -7f, 14f, 0.85f, 0.1f, -0.8f, 0.05f)
            "happy" -> floatArrayOf(-4f, 4f, -4f, 0.15f, 0.35f, 0.95f, 0.2f)
            "surprised" -> floatArrayOf(-6f, 8f, -6f, 0.0f, 0.95f, 0.0f, 0.65f)
            "fear" -> floatArrayOf(8f, -5f, 6f, 0.75f, 0.7f, -0.5f, 0.32f)
            "focused" -> floatArrayOf(4f, 2f, -2f, -0.45f, -0.25f, 0.0f, 0.0f)
            "tired" -> floatArrayOf(15f, -8f, 12f, 0.45f, -0.35f, -0.4f, 0.22f)
            else -> floatArrayOf(0f, 0f, 0f, 0f, 0f, 0.1f, 0.0f)
        }.let { Float7(it[0], it[1], it[2], it[3], it[4], it[5], it[6]) }

        // Base defaults
        var pelvisY = 0f
        var pelvisSwayX = 0f
        var pelvisPitch = 0f
        var pelvisYaw = 0f
        var pelvisRoll = 0f
        var spinePitch = emoSpine * emoW + breath * 2.2f * emoW
        var spineYaw = 0f
        var spineRoll = 0f
        var chestPitch = breath * 2.5f * emoW
        var chestYaw = 0f
        var chestRoll = 0f
        val breathScale = 1f + breath * 0.024f * emoW
        var neckPitch = 0f
        var neckYaw = 0f
        var headPitch = emoHeadPitch * emoW - breath * 1.4f * emoW
        var headYaw = sin(time * 0.65f + seedPhase) * 6f * emoW
        var headRoll = 0f

        var lShP = 0f; var lShR = 7f + emoShoulderRoll * emoW; var lElP = 12f; var lHandP = 0f
        var rShP = 0f; var rShR = -7f - emoShoulderRoll * emoW; var rElP = 12f; var rHandP = 0f
        var lHipP = 0f; var lHipR = 0f; var lKnP = 0f; var lAnkP = 0f
        var rHipP = 0f; var rHipR = 0f; var rKnP = 0f; var rAnkP = 0f
        var squashY = 1f; var stretchXZ = 1f
        var mouthOpen = emoMouthBase * faceW
        var fallen = false
        var speedBias = moveSpeed

        // --- Pre-Wired Domino Wave Programs ---
        when (anim) {
            "walk" -> {
                val p = time * 6.2f + seedPhase
                val stride = wave(p, snap) * energy
                val stepLiftL = abs(sin(p)).coerceIn(0f, 1f)
                val stepLiftR = abs(sin(p + PI.toFloat())).coerceIn(0f, 1f)
                speedBias = maxOf(speedBias, 2.2f * energy)

                pelvisY = abs(sin(p)) * 0.075f * energy * locW
                pelvisSwayX = sin(p) * 0.045f * energy * locW
                pelvisYaw = -stride * 12f * locW
                pelvisRoll = stride * 5f * locW

                // Domino cascade: Pelvis -> Spine (delayed) -> Chest (counter-rotation!) -> Head (stabilized)
                spineYaw = wave(p - lag * 0.6f, snap) * 9f * energy * actW
                chestYaw = wave(p - lag * 1.1f, snap) * 14f * energy * actW
                spinePitch += 5f * energy * actW
                headYaw = -chestYaw * 0.45f

                // Legs: automatic opposite phase + knee bend on swing!
                lHipP = stride * 34f * locW
                rHipP = -stride * 34f * locW
                lKnP = (if (stride < 0f) -stride else 0f) * 38f * locW + stepLiftL * 10f * locW
                rKnP = (if (stride > 0f) stride else 0f) * 38f * locW + stepLiftR * 10f * locW
                lAnkP = -lKnP * 0.45f
                rAnkP = -rKnP * 0.45f

                // Arms: automatic counter-swing to legs with delayed elbow & wrist follow-through!
                val armW = wave(p - lag * 0.8f, snap) * energy * actW
                val handW = wave(p - lag * 1.5f, snap) * energy * actW
                lShP = -armW * 32f
                rShP = armW * 32f
                lElP = (18f + maxOf(0f, armW) * 26f)
                rElP = (18f + maxOf(0f, -armW) * 26f)
                lHandP = handW * 16f
                rHandP = -handW * 16f
            }

            "run" -> {
                val p = time * 10.5f + seedPhase
                val stride = wave(p, snap) * energy
                speedBias = maxOf(speedBias, 5.2f * energy)

                pelvisY = abs(sin(p)) * 0.16f * energy * locW
                pelvisYaw = -stride * 18f * locW
                pelvisRoll = stride * 7f * locW
                spinePitch += 18f * energy * actW
                chestPitch += 10f * energy * actW
                spineYaw = wave(p - lag * 0.6f, snap) * 14f * energy * actW
                chestYaw = wave(p - lag * 1.2f, snap) * 22f * energy * actW
                headPitch -= 16f * energy
                headYaw = -chestYaw * 0.55f

                lHipP = stride * 56f * locW
                rHipP = -stride * 56f * locW
                lKnP = maxOf(10f, -stride * 76f + 22f) * locW
                rKnP = maxOf(10f, stride * 76f + 22f) * locW
                lAnkP = -lKnP * 0.4f
                rAnkP = -rKnP * 0.4f

                val armW = wave(p - lag * 0.7f, snap) * energy * actW
                lShP = -armW * 58f
                rShP = armW * 58f
                lElP = 76f - armW * 18f
                rElP = 76f + armW * 18f
                lHandP = wave(p - lag * 1.5f, snap) * 22f
                rHandP = -wave(p - lag * 1.5f, snap) * 22f
                mouthOpen = maxOf(mouthOpen, 0.22f * faceW)
            }

            "dash" -> { // Iconic Anime Ninja / Hero Sprint!
                val p = time * 13.5f + seedPhase
                val stride = wave(p, maxOf(snap, 0.65f)) * energy
                speedBias = maxOf(speedBias, 8.5f * energy)

                pelvisY = abs(sin(p)) * 0.14f * energy * locW
                spinePitch += 34f * energy * actW
                chestPitch += 12f * energy * actW
                headPitch -= 32f * energy
                pelvisYaw = -stride * 15f * locW
                chestYaw = wave(p - lag, snap) * 16f * actW

                // Both arms swept dramatically behind the torso!
                lShP = -68f * actW + wave(p - lag, snap) * 8f
                rShP = -68f * actW - wave(p - lag, snap) * 8f
                lShR = 24f; rShR = -24f
                lElP = 16f; rElP = 16f

                lHipP = stride * 64f * locW
                rHipP = -stride * 64f * locW
                lKnP = maxOf(14f, -stride * 82f + 26f) * locW
                rKnP = maxOf(14f, stride * 82f + 26f) * locW
                squashY = 0.96f + abs(sin(p)) * 0.08f * snap
                stretchXZ = 1.0f / squashY
            }

            "sneak" -> {
                val p = time * 4.6f + seedPhase
                val stride = wave(p, snap) * energy
                speedBias = maxOf(speedBias, 1.3f)
                pelvisY = -0.22f * locW + abs(sin(p)) * 0.04f
                spinePitch += 24f * actW
                headPitch -= 18f
                headYaw = sin(time * 1.9f) * 18f * emoW
                lHipP = (stride * 28f + 24f) * locW
                rHipP = (-stride * 28f + 24f) * locW
                lKnP = 42f * locW; rKnP = 42f * locW
                lShP = 28f * actW - stride * 12f
                rShP = 28f * actW + stride * 12f
                lElP = 65f; rElP = 65f
            }

            "guard", "fight" -> {
                val p = time * 4.2f + seedPhase
                val bounce = wave(p, snap) * energy
                pelvisY = -0.10f * locW + abs(bounce) * 0.045f * locW
                pelvisYaw = -26f * actW
                chestYaw = 18f * actW + bounce * 6f
                spinePitch += 14f * actW
                headYaw = 12f
                lHipP = 22f * locW; lKnP = 26f * locW
                rHipP = -18f * locW; rKnP = 22f * locW
                lShP = 74f * actW + bounce * 8f; lElP = 84f; lShR = 16f
                rShP = 58f * actW - bounce * 8f; rElP = 96f; rShR = -16f
            }

            "punch" -> {
                val p = time * 7.8f + seedPhase
                val raw = wave(p, maxOf(snap, 0.72f)) * energy
                val rExt = maxOf(0f, raw)
                val lExt = maxOf(0f, -raw)
                // Anticipation twist through Pelvis -> Spine -> Chest -> Arm -> Fist!
                pelvisYaw = (lExt - rExt) * 26f * actW
                spineYaw = wave(p - lag * 0.4f, snap) * -28f * actW
                chestYaw = wave(p - lag * 0.8f, snap) * -36f * actW
                spinePitch += 14f * actW
                lHipP = 24f * locW; lKnP = 26f * locW
                rHipP = -20f * locW; rKnP = 24f * locW

                rShP = (55f + rExt * 52f) * actW
                rElP = lerp(92f, 6f, rExt)
                lShP = (55f + lExt * 52f) * actW
                lElP = lerp(92f, 6f, lExt)
                rHandP = rExt * 20f
                lHandP = lExt * 20f
                mouthOpen = maxOf(mouthOpen, (rExt + lExt) * 0.35f * faceW)
                speedBias = maxOf(speedBias, 3.8f * energy)
            }

            "kick" -> {
                val p = time * 5.8f + seedPhase
                val k = maxOf(0f, wave(p, maxOf(snap, 0.7f))) * energy
                pelvisY = k * 0.08f * locW
                pelvisRoll = -k * 22f * locW
                spinePitch -= k * 18f * actW
                chestYaw = -k * 30f * actW
                rHipP = k * 96f * locW
                rKnP = lerp(65f, 4f, k) * locW
                lHipP = -k * 10f * locW; lKnP = 14f * locW
                lShP = 42f * actW; lElP = 75f
                rShP = -28f * actW; rElP = 45f
                mouthOpen = maxOf(mouthOpen, k * 0.42f * faceW)
                speedBias = maxOf(speedBias, 4.4f * energy)
            }

            "dodge" -> {
                val p = time * 6.5f + seedPhase
                val d = wave(p, maxOf(snap, 0.6f)) * energy
                pelvisSwayX = d * 0.25f * locW
                pelvisRoll = -d * 18f * locW
                spineRoll = -d * 20f * actW
                spinePitch += 18f * actW
                lHipP = 20f * locW; lKnP = 32f * locW
                rHipP = 20f * locW; rKnP = 32f * locW
                lShP = 34f * actW; rShP = 34f * actW
                lElP = 68f; rElP = 68f
                speedBias = maxOf(speedBias, 5.5f * energy)
            }

            "wave" -> {
                val p = time * 5.2f + seedPhase
                val w = wave(p, snap) * energy
                spineRoll = -4f * actW + w * 4f * actW
                headRoll = 5f * emoW + w * 4f
                rShP = 132f * actW
                rShR = -32f + w * 18f
                rElP = 34f + wave(p - lag * 0.7f, snap) * 28f
                rHandP = wave(p - lag * 1.4f, snap) * 28f
                lShP = 6f; lElP = 16f
            }

            "salute" -> {
                val hold = 1f + sin(time * 2.2f) * 0.03f
                spinePitch -= 4f * actW * hold
                chestPitch -= 4f * actW
                headPitch -= 6f
                rShP = 112f * actW
                rShR = -24f
                rElP = 118f
                rHandP = -18f
                lShP = 0f; lShR = 5f; lElP = 6f
            }

            "point" -> {
                val pulse = wave(time * 3.0f + seedPhase, snap) * 6f
                spineYaw = -12f * actW
                chestYaw = -16f * actW
                headYaw = 18f
                rShP = 94f * actW + pulse
                rElP = 6f
                rHandP = -12f
                lShP = -12f; lElP = 34f
            }

            "aim" -> {
                spineYaw = -18f * actW
                chestYaw = -14f * actW
                headYaw = 28f
                headPitch -= 4f
                rShP = 92f * actW; rElP = 12f
                lShP = 78f * actW; lShR = -22f; lElP = 38f
                lHipP = 14f * locW; lKnP = 16f * locW
                rHipP = -12f * locW; rKnP = 12f * locW
            }

            "fire" -> {
                val recoil = maxOf(0f, wave(time * 11.0f + seedPhase, maxOf(snap, 0.78f))) * energy
                spineYaw = -18f * actW
                chestYaw = -14f * actW
                spinePitch -= recoil * 10f * actW
                chestPitch -= recoil * 14f * actW
                headPitch -= recoil * 8f
                rShP = 92f * actW + recoil * 18f; rElP = 12f + recoil * 20f
                lShP = 78f * actW + recoil * 14f; lShR = -22f; lElP = 38f
                lHipP = 14f * locW; lKnP = 18f * locW
                rHipP = -14f * locW; rKnP = 16f * locW
                mouthOpen = maxOf(mouthOpen, recoil * 0.25f * faceW)
                speedBias = maxOf(speedBias, 2.5f * recoil)
            }

            "talk" -> {
                val p = time * 4.8f + seedPhase
                val g = wave(p, snap) * energy
                val g2 = wave(p * 0.75f + 1.2f, snap) * energy
                spineYaw = g * 7f * actW
                chestYaw = wave(p - lag * 0.7f, snap) * 9f * actW
                headPitch += g2 * 7f
                headRoll = g * 6f
                lShP = (34f + g * 20f) * actW; lElP = 68f + g2 * 18f
                rShP = (38f + g2 * 22f) * actW; rElP = 62f - g * 18f
                mouthOpen = maxOf(mouthOpen, (0.18f + abs(sin(time * 12f)) * 0.58f) * faceW)
            }

            "celebrate" -> {
                val p = time * 6.8f + seedPhase
                val jump = abs(sin(p)) * energy
                pelvisY = jump * 0.34f * locW
                spinePitch -= 10f * actW
                lShP = (146f + sin(p - lag) * 16f) * actW
                rShP = (146f - sin(p - lag) * 16f) * actW
                lShR = 26f; rShR = -26f
                lElP = 14f; rElP = 14f
                lHipP = jump * 20f * locW; rHipP = jump * 20f * locW
                lKnP = jump * 28f * locW; rKnP = jump * 28f * locW
                squashY = 0.94f + jump * 0.14f * snap
                stretchXZ = 1f / squashY
                mouthOpen = maxOf(mouthOpen, 0.55f * faceW)
                speedBias = maxOf(speedBias, 3.6f * energy)
            }

            "jump" -> {
                val p = time * 4.4f + seedPhase
                val s = sin(p)
                val airborne = maxOf(0f, s)
                pelvisY = airborne * 0.92f * energy * locW
                // Anime anticipation crouch before takeoff!
                val crouch = maxOf(0f, -s) * 0.24f * snap
                pelvisY -= crouch * locW
                lHipP = (airborne * 36f + crouch * 140f) * locW
                rHipP = (airborne * 18f + crouch * 140f) * locW
                lKnP = (airborne * 54f + crouch * 200f) * locW
                rKnP = (airborne * 38f + crouch * 200f) * locW
                lShP = (airborne * 112f - crouch * 80f) * actW
                rShP = (airborne * 112f - crouch * 80f) * actW
                squashY = 1f + (airborne * 0.14f - crouch * 0.5f) * (0.4f + snap * 0.6f)
                stretchXZ = 1f / squashY
                speedBias = maxOf(speedBias, 4.8f * energy)
            }

            "shout" -> {
                val p = time * 6.0f + seedPhase
                val vib = sin(p * 3f) * 3f * energy
                spinePitch -= 16f * actW
                chestPitch -= 12f * actW
                headPitch -= 18f + vib
                lShP = 42f * actW; lShR = 32f; lElP = 68f
                rShP = 42f * actW; rShR = -32f; rElP = 68f
                mouthOpen = 0.95f * faceW
                speedBias = maxOf(speedBias, 3.2f * energy)
            }

            "laugh" -> {
                val p = time * 8.2f + seedPhase
                val shake = sin(p) * energy
                spinePitch += -8f + shake * 7f * actW
                chestPitch += shake * 9f * actW
                headPitch += -12f + shake * 10f
                lShP = 18f; rShP = 18f
                lElP = 48f; rElP = 48f
                mouthOpen = (0.45f + abs(shake) * 0.45f) * faceW
            }

            "cry" -> {
                val p = time * 5.0f + seedPhase
                val sob = sin(p) * energy
                spinePitch += 24f * actW + abs(sob) * 5f
                headPitch += 18f + sob * 4f
                lShP = 88f * actW; lShR = -12f; lElP = 112f
                rShP = 88f * actW; rShR = 12f; rElP = 112f
                mouthOpen = 0.25f * faceW
            }

            "crouch" -> {
                pelvisY = -0.34f * locW
                spinePitch += 22f * actW
                headPitch -= 14f
                lHipP = 58f * locW; lKnP = 88f * locW; lAnkP = -30f * locW
                rHipP = 42f * locW; rKnP = 96f * locW; rAnkP = -42f * locW
                lShP = 28f * actW; lElP = 52f
                rShP = 28f * actW; rElP = 52f
            }

            "sit" -> {
                pelvisY = -0.44f * locW
                spinePitch += 6f * actW
                lHipP = 86f * locW; lKnP = 88f * locW
                rHipP = 86f * locW; rKnP = 88f * locW
                lShP = 26f * actW; lElP = 52f
                rShP = 26f * actW; rElP = 52f
            }

            "kneel" -> {
                pelvisY = -0.40f * locW
                spinePitch += 10f * actW
                lHipP = 78f * locW; lKnP = 84f * locW
                rHipP = -12f * locW; rKnP = 104f * locW
                lShP = 22f * actW; rElP = 44f
                rShP = 22f * actW; rElP = 44f
            }

            "fall" -> {
                fallen = true
            }

            else -> { // Alive Idle Breathing Domino Cascade
                val wSpine = sin(breathT - lag * 0.4f) * energy
                val wChest = sin(breathT - lag * 0.8f) * energy
                val wHead = sin(breathT - lag * 1.2f) * energy
                pelvisY = sin(breathT) * 0.022f * energy * locW
                pelvisSwayX = sin(time * 0.9f + seedPhase) * 0.02f * locW
                spinePitch += wSpine * 2.4f * actW
                chestPitch += wChest * 3.0f * actW
                headPitch += wHead * 1.8f
                lShR += wChest * 2.5f
                rShR -= wChest * 2.5f
                lElP = 12f + abs(wChest) * 4f
                rElP = 12f + abs(wChest) * 4f
            }
        }

        // --- Look-At Gaze Tracking (Head + Neck + Eyes smoothly distributed!) ---
        val gazeStrength = cfg.lookAtIntensity.coerceIn(0f, 1f) * faceW
        val clampedLook = lookAtDeltaYaw.coerceIn(-65f, 65f) * gazeStrength
        neckYaw += clampedLook * 0.28f
        headYaw += clampedLook * 0.48f
        val eyeGazeX = (clampedLook / 55f).coerceIn(-1f, 1f)
        val eyeGazeY = (sin(time * 1.3f + seedPhase) * 0.14f).coerceIn(-0.4f, 0.4f)

        // --- Natural Blinking Rhythm (Single + occasional double blink!) ---
        val blinkAmount = if (cfg.autoBlink && faceW > 0.05f) {
            val period = 3.4f + (seed % 5) * 0.42f
            val m = (time + seedPhase) % period
            val b1 = if (m < 0.17f) sin((m / 0.17f) * PI.toFloat()) else 0f
            val b2 = if (seed % 3 == 0 && m > 0.28f && m < 0.44f) sin(((m - 0.28f) / 0.16f) * PI.toFloat()) else 0f
            maxOf(b1, b2) * faceW
        } else 0f

        // --- Secondary Physics Preview Chains (upgraded in real time by ClothPhysicsSolver in GL renderer) ---
        val resp = cfg.clothResponsiveness.coerceIn(0.25f, 2.0f)
        val userWind = cfg.windStrength.coerceIn(0f, 1.5f)
        val windP = time * (2.6f + speedBias * 0.85f + userWind * 1.4f) + seedPhase
        val drag = ((speedBias * 6.8f + abs(spinePitch) * 0.45f) * resp + userWind * 14f).coerceIn(0f, 64f)
        val turnSway = (turnVelocity * 0.38f * resp).coerceIn(-28f, 28f)

        val cloakBase = (5f + drag) * secW
        val cloakP0 = cloakBase * 0.55f + wave(windP - 0.3f, snap) * (5f + speedBias * 1.7f + userWind * 4f) * secW
        val cloakP1 = cloakBase * 0.85f + wave(windP - 1.1f, snap) * (9f + speedBias * 2.4f + userWind * 7f) * secW
        val cloakP2 = cloakBase * 1.12f + wave(windP - 1.9f, snap) * (14f + speedBias * 3.1f + userWind * 10f) * secW
        val cloakS0 = (turnSway * 0.4f + sin(windP * 0.8f - 0.4f) * (4f + speedBias + userWind * 5f)) * secW
        val cloakS1 = (turnSway * 0.7f + sin(windP * 0.8f - 1.1f) * (8f + speedBias * 1.6f + userWind * 8f)) * secW
        val cloakS2 = (turnSway * 1.0f + sin(windP * 0.8f - 1.8f) * (13f + speedBias * 2.2f + userWind * 11f)) * secW
        val cloakFlare = ((speedBias / 8.5f) * 0.6f + userWind * 0.3f).coerceIn(0f, 1f) * secW

        val scarfBase = (10f + drag * 1.25f) * secW
        val scarfP0 = scarfBase * 0.65f + wave(windP * 1.2f - 0.2f, snap) * (8f + speedBias * 2.2f + userWind * 5f) * secW
        val scarfP1 = scarfBase * 0.95f + wave(windP * 1.2f - 1.0f, snap) * (15f + speedBias * 3.0f + userWind * 9f) * secW
        val scarfP2 = scarfBase * 1.20f + wave(windP * 1.2f - 1.8f, snap) * (22f + speedBias * 3.7f + userWind * 13f) * secW
        val scarfS0 = (turnSway * 0.5f + sin(windP * 1.1f - 0.3f) * (7f + speedBias * 1.4f + userWind * 6f)) * secW
        val scarfS1 = (turnSway * 0.9f + sin(windP * 1.1f - 1.0f) * (13f + speedBias * 2.1f + userWind * 10f)) * secW
        val scarfS2 = (turnSway * 1.3f + sin(windP * 1.1f - 1.8f) * (19f + speedBias * 2.8f + userWind * 13f)) * secW

        val hairLagPitch = (speedBias * 2.4f * resp + sin(breathT - lag * 1.5f) * 3.5f + userWind * 6f) * secW
        val hairLagRoll = (turnSway * 0.28f + cos(windP * 0.9f) * (2.5f + userWind * 3.5f)) * secW
        val hairTipPitch = (hairLagPitch * 1.35f + sin(windP * 1.2f - 0.9f) * (3f + speedBias * 0.9f + userWind * 4f)) * secW
        val hairTipRoll = (hairLagRoll * 1.35f + cos(windP * 1.1f - 0.8f) * (2.5f + userWind * 3f)) * secW
        val hemPitchL = (maxOf(0f, lHipP * 0.55f) + speedBias * 2.0f * resp + userWind * 4f) * secW
        val hemPitchR = (maxOf(0f, rHipP * 0.55f) + speedBias * 2.0f * resp + userWind * 4f) * secW
        val clothRespVis = (abs(cloakP2) / 68f * 0.65f + (speedBias / 9f) * 0.35f).coerceIn(0.1f, 1f)
        val windImpVis = (userWind / 1.5f * (0.65f + 0.35f * abs(sin(windP * 0.4f)))).coerceIn(0f, 1f)

        // Live wave cascade telemetry normalized 0..1 for the miniature visualizer bar
        val wSpineVis = (0.25f + abs(spineYaw + spinePitch) / 48f).coerceIn(0.1f, 1f)
        val wArmVis = (0.25f + abs(rShP - lShP) / 140f + abs(rElP) / 160f).coerceIn(0.1f, 1f)
        val wLegVis = (0.20f + abs(rHipP - lHipP) / 110f + abs(rKnP) / 150f).coerceIn(0.1f, 1f)
        val wClothVis = clothRespVis
        val wFaceVis = (0.25f + mouthOpen * 0.7f + blinkAmount * 0.5f).coerceIn(0.1f, 1f)

        return CharacterRigPose(
            pelvisY = pelvisY,
            pelvisSwayX = pelvisSwayX,
            pelvisPitch = pelvisPitch,
            pelvisYaw = pelvisYaw,
            pelvisRoll = pelvisRoll,
            spinePitch = spinePitch,
            spineYaw = spineYaw,
            spineRoll = spineRoll,
            chestPitch = chestPitch,
            chestYaw = chestYaw,
            chestRoll = chestRoll,
            breathScale = breathScale,
            neckPitch = neckPitch,
            neckYaw = neckYaw,
            headPitch = headPitch,
            headYaw = headYaw,
            headRoll = headRoll,
            lShoulderPitch = lShP,
            lShoulderRoll = lShR,
            lElbowPitch = lElP,
            lHandPitch = lHandP,
            rShoulderPitch = rShP,
            rShoulderRoll = rShR,
            rElbowPitch = rElP,
            rHandPitch = rHandP,
            lHipPitch = lHipP,
            lHipRoll = lHipR,
            lKneePitch = lKnP,
            lAnklePitch = lAnkP,
            rHipPitch = rHipP,
            rHipRoll = rHipR,
            rKneePitch = rKnP,
            rAnklePitch = rAnkP,
            cloakPitch0 = cloakP0,
            cloakPitch1 = cloakP1,
            cloakPitch2 = cloakP2,
            cloakSway0 = cloakS0,
            cloakSway1 = cloakS1,
            cloakSway2 = cloakS2,
            cloakFlare = cloakFlare,
            scarfPitch0 = scarfP0,
            scarfPitch1 = scarfP1,
            scarfPitch2 = scarfP2,
            scarfSway0 = scarfS0,
            scarfSway1 = scarfS1,
            scarfSway2 = scarfS2,
            hairLagPitch = hairLagPitch,
            hairLagRoll = hairLagRoll,
            hairTipPitch = hairTipPitch,
            hairTipRoll = hairTipRoll,
            hemPitchL = hemPitchL,
            hemPitchR = hemPitchR,
            clothSpeedResponse = clothRespVis,
            windImpulse = windImpVis,
            blinkAmount = blinkAmount,
            eyeGazeX = eyeGazeX,
            eyeGazeY = eyeGazeY,
            browTilt = emoBrowTilt * faceW,
            browRaise = emoBrowRaise * faceW,
            mouthOpen = mouthOpen,
            mouthSmile = emoSmile * faceW,
            fallen = fallen,
            squashY = squashY,
            stretchXZ = stretchXZ,
            waveSpine = wSpineVis,
            waveArm = wArmVis,
            waveLeg = wLegVis,
            waveCloth = wClothVis,
            waveFace = wFaceVis,
        )
    }

    private fun blendPoses(a: CharacterRigPose, b: CharacterRigPose, t: Float): CharacterRigPose =
        CharacterRigPose(
            pelvisY = lerp(a.pelvisY, b.pelvisY, t),
            pelvisSwayX = lerp(a.pelvisSwayX, b.pelvisSwayX, t),
            pelvisPitch = lerp(a.pelvisPitch, b.pelvisPitch, t),
            pelvisYaw = lerp(a.pelvisYaw, b.pelvisYaw, t),
            pelvisRoll = lerp(a.pelvisRoll, b.pelvisRoll, t),
            spinePitch = lerp(a.spinePitch, b.spinePitch, t),
            spineYaw = lerp(a.spineYaw, b.spineYaw, t),
            spineRoll = lerp(a.spineRoll, b.spineRoll, t),
            chestPitch = lerp(a.chestPitch, b.chestPitch, t),
            chestYaw = lerp(a.chestYaw, b.chestYaw, t),
            chestRoll = lerp(a.chestRoll, b.chestRoll, t),
            breathScale = lerp(a.breathScale, b.breathScale, t),
            neckPitch = lerp(a.neckPitch, b.neckPitch, t),
            neckYaw = lerp(a.neckYaw, b.neckYaw, t),
            headPitch = lerp(a.headPitch, b.headPitch, t),
            headYaw = lerp(a.headYaw, b.headYaw, t),
            headRoll = lerp(a.headRoll, b.headRoll, t),
            lShoulderPitch = lerp(a.lShoulderPitch, b.lShoulderPitch, t),
            lShoulderRoll = lerp(a.lShoulderRoll, b.lShoulderRoll, t),
            lElbowPitch = lerp(a.lElbowPitch, b.lElbowPitch, t),
            lHandPitch = lerp(a.lHandPitch, b.lHandPitch, t),
            rShoulderPitch = lerp(a.rShoulderPitch, b.rShoulderPitch, t),
            rShoulderRoll = lerp(a.rShoulderRoll, b.rShoulderRoll, t),
            rElbowPitch = lerp(a.rElbowPitch, b.rElbowPitch, t),
            rHandPitch = lerp(a.rHandPitch, b.rHandPitch, t),
            lHipPitch = lerp(a.lHipPitch, b.lHipPitch, t),
            lHipRoll = lerp(a.lHipRoll, b.lHipRoll, t),
            lKneePitch = lerp(a.lKneePitch, b.lKneePitch, t),
            lAnklePitch = lerp(a.lAnklePitch, b.lAnklePitch, t),
            rHipPitch = lerp(a.rHipPitch, b.rHipPitch, t),
            rHipRoll = lerp(a.rHipRoll, b.rHipRoll, t),
            rKneePitch = lerp(a.rKneePitch, b.rKneePitch, t),
            rAnklePitch = lerp(a.rAnklePitch, b.rAnklePitch, t),
            cloakPitch0 = lerp(a.cloakPitch0, b.cloakPitch0, t),
            cloakPitch1 = lerp(a.cloakPitch1, b.cloakPitch1, t),
            cloakPitch2 = lerp(a.cloakPitch2, b.cloakPitch2, t),
            cloakSway0 = lerp(a.cloakSway0, b.cloakSway0, t),
            cloakSway1 = lerp(a.cloakSway1, b.cloakSway1, t),
            cloakSway2 = lerp(a.cloakSway2, b.cloakSway2, t),
            cloakFlare = lerp(a.cloakFlare, b.cloakFlare, t),
            scarfPitch0 = lerp(a.scarfPitch0, b.scarfPitch0, t),
            scarfPitch1 = lerp(a.scarfPitch1, b.scarfPitch1, t),
            scarfPitch2 = lerp(a.scarfPitch2, b.scarfPitch2, t),
            scarfSway0 = lerp(a.scarfSway0, b.scarfSway0, t),
            scarfSway1 = lerp(a.scarfSway1, b.scarfSway1, t),
            scarfSway2 = lerp(a.scarfSway2, b.scarfSway2, t),
            hairLagPitch = lerp(a.hairLagPitch, b.hairLagPitch, t),
            hairLagRoll = lerp(a.hairLagRoll, b.hairLagRoll, t),
            hairTipPitch = lerp(a.hairTipPitch, b.hairTipPitch, t),
            hairTipRoll = lerp(a.hairTipRoll, b.hairTipRoll, t),
            hemPitchL = lerp(a.hemPitchL, b.hemPitchL, t),
            hemPitchR = lerp(a.hemPitchR, b.hemPitchR, t),
            clothSpeedResponse = lerp(a.clothSpeedResponse, b.clothSpeedResponse, t),
            windImpulse = lerp(a.windImpulse, b.windImpulse, t),
            blinkAmount = lerp(a.blinkAmount, b.blinkAmount, t),
            eyeGazeX = lerp(a.eyeGazeX, b.eyeGazeX, t),
            eyeGazeY = lerp(a.eyeGazeY, b.eyeGazeY, t),
            browTilt = lerp(a.browTilt, b.browTilt, t),
            browRaise = lerp(a.browRaise, b.browRaise, t),
            mouthOpen = lerp(a.mouthOpen, b.mouthOpen, t),
            mouthSmile = lerp(a.mouthSmile, b.mouthSmile, t),
            fallen = b.fallen,
            squashY = lerp(a.squashY, b.squashY, t),
            stretchXZ = lerp(a.stretchXZ, b.stretchXZ, t),
            waveSpine = lerp(a.waveSpine, b.waveSpine, t),
            waveArm = lerp(a.waveArm, b.waveArm, t),
            waveLeg = lerp(a.waveLeg, b.waveLeg, t),
            waveCloth = lerp(a.waveCloth, b.waveCloth, t),
            waveFace = lerp(a.waveFace, b.waveFace, t),
        )

    fun angleDeltaDeg(targetDeg: Float, currentDeg: Float): Float {
        var d = (targetDeg - currentDeg) % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    fun computeLookDeltaYaw(fromX: Float, fromZ: Float, facingDeg: Float, targetX: Float, targetZ: Float): Float {
        val targetYaw = (atan2(targetX - fromX, targetZ - fromZ) * 180f / PI.toFloat())
        return angleDeltaDeg(targetYaw, facingDeg)
    }

    private data class Float7(
        val a: Float, val b: Float, val c: Float,
        val d: Float, val e: Float, val f: Float, val g: Float,
    )
}
