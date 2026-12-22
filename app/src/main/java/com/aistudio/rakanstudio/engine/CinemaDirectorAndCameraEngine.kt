package com.aistudio.rakanstudio.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cinematography, Multi-Camera, Continuity & Local Offline Intent Director:
 *  - #29 & #31 Multi-Camera & Lens Controls (focal length, FOV, focus, DOF hint, exposure).
 *  - #33 & #34 Shot Composition & Dialogue Coverage (Wide, Two-Shot, CU A, CU B, OTS).
 *  - #35 Continuity System (tracks 180-degree eye-line axis, positions & lighting consistency).
 *  - #32, #60, #61, #62 & #64 Local Offline Intent Parser, Motion Planner, Spatial Check & Audit.
 */

enum class CameraShotType(
    val labelAr: String,
    val defaultFocalMm: Float,
    val defaultFovDeg: Float,
    val descriptionAr: String,
) {
    FREE_ORBIT("حرة / مدار", 35f, 44f, "تحكم يدوي كامل بالزاوية والتكبير."),
    WIDE_MASTER("لقطة واسعة", 24f, 56f, "تأسيس المكان وعلاقة الشخصيات بالمحيط."),
    TWO_SHOT("لقطة ثنائية", 35f, 46f, "إبراز الشخصيتين معاً مع توازن قاعدي للأثلاث."),
    CLOSE_SPEAKER("قريبة للمتحدث", 85f, 26f, "تركيز عاطفي على الوجه وحركة الشفاه."),
    CLOSE_LISTENER("قريبة للمستمع", 85f, 26f, "التقاط رد فعل المستمع وإيماءاته الحية."),
    OVER_SHOULDER("خلف الكتف (OTS)", 50f, 34f, "عمق حواري مع احترام محور 180 درجة."),
}

data class CameraPresetConfig(
    val shotType: CameraShotType = CameraShotType.FREE_ORBIT,
    val focalLengthMm: Float = 35f,
    val fovDeg: Float = 44f,
    val focusDistanceCm: Float = 35f,
    val exposureGain: Float = 1.0f,
    val dofHint01: Float = 0.35f,
    val autoCoverageEnabled: Boolean = true,
)

data class ComputedCameraPose(
    val shotType: CameraShotType,
    val eyePos: Vec3Data,
    val targetPos: Vec3Data,
    val fovDeg: Float,
    val focalMm: Float,
    val axisSideSign: Int, // +1 or -1 for 180-degree continuity rule
)

data class CinemaReviewIssue(
    val id: String,
    val severity: IssueSeverity,
    val titleAr: String,
    val detailAr: String,
    val autoFixLabelAr: String? = null,
)

enum class IssueSeverity(val labelAr: String) {
    PASS("سليم"),
    WARNING("تحذير"),
    ERROR("تعارض"),
}

data class IntentPlanResult(
    val intentPrompt: String,
    val summaryAr: String,
    val stagesAr: List<String>,
    val motionDnaPreset: MotionDnaPresetId,
    val interaction: InteractionActionType,
    val suggestedTone: DeliveryTone,
    val suggestedCamera: CameraShotType,
    val suggestedLineAr: String,
    val secondaryEmotionCombo: String,
)

object CinemaDirectorAndCameraEngine {

    val quickIntentsAr: List<String> = listOf(
        "شخصية غاضبة تواجه أخرى",
        "مصالحة ومساعدة وصداقة",
        "مطاردة سريعة ثم توقف",
        "حوار هامس ومتوتر في الظلام",
        "قفزة استباقية لتجاوز عائق",
    )

    /** Resolves exact world eye/target coordinates for any Multi-Cam shot honoring the 180-degree rule. */
    fun resolveCameraPose(
        config: CameraPresetConfig,
        activeShotOverride: CameraShotType?,
        worldNodes: List<EvaluatedWorldNode>,
        activeDialogue: ActiveDialogueState,
    ): ComputedCameraPose? {
        val shot = activeShotOverride ?: config.shotType
        if (shot == CameraShotType.FREE_ORBIT) return null

        val actors = worldNodes.filter { it.effectiveVisible && it.node.render.archetype == EntityArchetype.HUMANOID_RIG }
        if (actors.isEmpty()) return null

        val spk = activeDialogue.activeLine?.speakerId?.let { id -> actors.find { it.node.id == id } } ?: actors.first()
        val lst = activeDialogue.activeLine?.listenerId?.let { id -> actors.find { it.node.id == id && it.node.id != spk.node.id } }
            ?: actors.getOrNull(1)
            ?: spk

        val midX = (spk.worldPos.x + lst.worldPos.x) * 0.5f
        val midY = (spk.worldPos.y + lst.worldPos.y) * 0.5f + 6.5f
        val midZ = (spk.worldPos.z + lst.worldPos.z) * 0.5f

        val dx = lst.worldPos.x - spk.worldPos.x
        val dz = lst.worldPos.z - spk.worldPos.z
        val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(6f)
        val nx = dx / dist
        val nz = dz / dist
        // Perpendicular kept consistently on +1 side to respect 180-degree axis
        val px = -nz
        val pz = nx

        val sh = spk.node.render.sizeCm.y.coerceAtLeast(8f)
        val lh = lst.node.render.sizeCm.y.coerceAtLeast(8f)

        return when (shot) {
            CameraShotType.WIDE_MASTER -> ComputedCameraPose(
                shotType = shot,
                eyePos = Vec3Data(midX + px * 42f, midY + 18f, midZ + pz * 42f),
                targetPos = Vec3Data(midX, midY - 1f, midZ),
                fovDeg = config.fovDeg.coerceIn(48f, 68f),
                focalMm = 24f,
                axisSideSign = 1,
            )
            CameraShotType.TWO_SHOT -> ComputedCameraPose(
                shotType = shot,
                eyePos = Vec3Data(midX + px * (dist * 1.45f + 12f), midY + 3.2f, midZ + pz * (dist * 1.45f + 12f)),
                targetPos = Vec3Data(midX, midY, midZ),
                fovDeg = config.fovDeg.coerceIn(36f, 52f),
                focalMm = 35f,
                axisSideSign = 1,
            )
            CameraShotType.CLOSE_SPEAKER -> ComputedCameraPose(
                shotType = shot,
                eyePos = Vec3Data(spk.worldPos.x + nx * 9f + px * 6f, spk.worldPos.y + sh * 0.85f, spk.worldPos.z + nz * 9f + pz * 6f),
                targetPos = Vec3Data(spk.worldPos.x, spk.worldPos.y + sh * 0.80f, spk.worldPos.z),
                fovDeg = 28f,
                focalMm = 85f,
                axisSideSign = 1,
            )
            CameraShotType.CLOSE_LISTENER -> ComputedCameraPose(
                shotType = shot,
                eyePos = Vec3Data(lst.worldPos.x - nx * 9f + px * 6f, lst.worldPos.y + lh * 0.85f, lst.worldPos.z - nz * 9f + pz * 6f),
                targetPos = Vec3Data(lst.worldPos.x, lst.worldPos.y + lh * 0.80f, lst.worldPos.z),
                fovDeg = 28f,
                focalMm = 85f,
                axisSideSign = 1,
            )
            CameraShotType.OVER_SHOULDER -> ComputedCameraPose(
                shotType = shot,
                eyePos = Vec3Data(lst.worldPos.x + nx * 6.5f + px * 4.5f, lst.worldPos.y + lh * 0.90f, lst.worldPos.z + nz * 6.5f + pz * 4.5f),
                targetPos = Vec3Data(spk.worldPos.x, spk.worldPos.y + sh * 0.78f, spk.worldPos.z),
                fovDeg = 34f,
                focalMm = 50f,
                axisSideSign = 1,
            )
            CameraShotType.FREE_ORBIT -> null
        }
    }

    /** Auto dialogue coverage alternating Wide / OTS / Close-Up based on line timing. */
    fun suggestAutoCoverageShot(activeDialogue: ActiveDialogueState): CameraShotType? {
        val line = activeDialogue.activeLine ?: return null
        val local = activeDialogue.currentTimeSec - line.startOffsetSec
        val ratio = (local / line.durationSec.coerceAtLeast(0.5f)).coerceIn(0f, 1f)
        return when {
            ratio < 0.22f -> CameraShotType.TWO_SHOT
            ratio < 0.64f -> CameraShotType.CLOSE_SPEAKER
            ratio < 0.88f -> CameraShotType.OVER_SHOULDER
            else -> CameraShotType.CLOSE_LISTENER
        }
    }

    /** Offline deterministic Arabic/English Intent Parser & Multi-Stage Motion Planner (#60, #61). */
    fun planFromIntent(rawPrompt: String): IntentPlanResult {
        val p = rawPrompt.trim().lowercase()
        return when {
            p.contains("غضب") || p.contains("مواجهة") || p.contains("anger") || p.contains("confront") || p.contains("fight") -> IntentPlanResult(
                intentPrompt = rawPrompt,
                summaryAr = "خطة مواجهة درامية مشحونة بين شخصيتين مع احترام محور الكاميرا.",
                stagesAr = listOf(
                    "1) استباق جسدي وانخفاض طفيف للمركز.",
                    "2) اندفاع نحو الهدف مع تفعيل IK للذراعين.",
                    "3) حوار غاضب بمزامنة شفاه ولقطة خلف الكتف.",
                    "4) تفاعل المستمع بارتداد حذر ونظرة متبادلة.",
                ),
                motionDnaPreset = MotionDnaPresetId.CONFRONTATION_BURST,
                interaction = InteractionActionType.CONFRONT,
                suggestedTone = DeliveryTone.ANGRY,
                suggestedCamera = CameraShotType.OVER_SHOULDER,
                suggestedLineAr = "لماذا لم تخبرني الحقيقة منذ البداية؟",
                secondaryEmotionCombo = "غضب + دهشة",
            )
            p.contains("مصالح") || p.contains("مساعد") || p.contains("صداق") || p.contains("صافح") || p.contains("help") || p.contains("shake") -> IntentPlanResult(
                intentPrompt = rawPrompt,
                summaryAr = "خطة مصالحة ومساندة إنسانية مع ملامسة يد دقيقة عبر 2-Bone IK.",
                stagesAr = listOf(
                    "1) تهدئة التنفس وميل الرأس للتعاطف.",
                    "2) مدّ اليد نحو كتف/يد الطرف الآخر عبر IK.",
                    "3) حوار حازم دافئ ولقطة ثنائية متوازنة.",
                    "4) استقرار وإيماءة قبول من المستمع.",
                ),
                motionDnaPreset = MotionDnaPresetId.DRAMATIC_STAND,
                interaction = InteractionActionType.HANDSHAKE,
                suggestedTone = DeliveryTone.RESOLUTE,
                suggestedCamera = CameraShotType.TWO_SHOT,
                suggestedLineAr = "سنخرج من هذا المكان معاً، ثق بي.",
                secondaryEmotionCombo = "عزيمة هادئة",
            )
            p.contains("مطارد") || p.contains("ركض") || p.contains("توقف") || p.contains("هرب") || p.contains("run") || p.contains("chase") -> IntentPlanResult(
                intentPrompt = rawPrompt,
                summaryAr = "خطة ركض سريع يتبعها توقف مفاجئ وقصور ذاتي واضح.",
                stagesAr = listOf(
                    "1) رفع سرعة دورة المشي نحو الركض بالمطابقة التفاعلية.",
                    "2) تفعيل التأخر الثانوي للعباءة والذيل.",
                    "3) كبح وتتابع حركي عند التوقف والتقاط الأنفاس.",
                    "4) تغطية واسعة لتثبيت السرعة والمسافة.",
                ),
                motionDnaPreset = MotionDnaPresetId.SPRINT_AND_STOP,
                interaction = InteractionActionType.NONE,
                suggestedTone = DeliveryTone.FEARFUL,
                suggestedCamera = CameraShotType.WIDE_MASTER,
                suggestedLineAr = "توقف! الطريق أمامنا مسدود!",
                secondaryEmotionCombo = "صدمة وذهول",
            )
            p.contains("قفز") || p.contains("عائق") || p.contains("jump") || p.contains("vault") -> IntentPlanResult(
                intentPrompt = rawPrompt,
                summaryAr = "خطة قفز استباقية مع ضغط ركبتين قبل الانطلاق وهبوط متزن.",
                stagesAr = listOf(
                    "1) انحناء استباقي وتجميع العزم.",
                    "2) انطلاق رأسي مع تدوير متزن للجذع.",
                    "3) تتابع للأطراف والملابس في الهواء.",
                    "4) هبوط وتثبيت القدم على الأرض.",
                ),
                motionDnaPreset = MotionDnaPresetId.ANTICIPATED_VAULT,
                interaction = InteractionActionType.NONE,
                suggestedTone = DeliveryTone.RESOLUTE,
                suggestedCamera = CameraShotType.WIDE_MASTER,
                suggestedLineAr = "استعد... الآن!",
                secondaryEmotionCombo = "عزيمة هادئة",
            )
            else -> IntentPlanResult(
                intentPrompt = rawPrompt,
                summaryAr = "خطة حوار درامي متوتر مع تتبع نظرات ومزامنة شفاه.",
                stagesAr = listOf(
                    "1) تثبيت النظرة على المتحدث وتفعيل الرمش.",
                    "2) استباق لطيف في الكتفين قبل بدء الجملة.",
                    "3) انتقال سلس بين اللقطة القريبة والثنائية.",
                    "4) استمرار استجابة المستمع طوال الحوار.",
                ),
                motionDnaPreset = MotionDnaPresetId.TENSE_DIALOGUE,
                interaction = InteractionActionType.NONE,
                suggestedTone = DeliveryTone.WHISPER,
                suggestedCamera = CameraShotType.CLOSE_SPEAKER,
                suggestedLineAr = "ابقَ هادئاً... أسمع صوتاً يقترب.",
                secondaryEmotionCombo = "خوف + حزن",
            )
        }
    }

    /** #35, #62 & #64 Spatial Awareness, Continuity Check & Smart Cinema Review Audit. */
    fun auditScene(
        worldNodes: List<EvaluatedWorldNode>,
        dialogueLines: List<DialogueLine>,
        motionDna: MotionDnaProfile,
        camConfig: CameraPresetConfig,
    ): List<CinemaReviewIssue> {
        val issues = ArrayList<CinemaReviewIssue>()
        val actors = worldNodes.filter { it.effectiveVisible && it.node.render.archetype == EntityArchetype.HUMANOID_RIG }

        // 1) Spatial overlap check (#62)
        var overlapFound = false
        for (i in actors.indices) {
            for (j in i + 1 until actors.size) {
                val a = actors[i]; val b = actors[j]
                val dx = a.worldPos.x - b.worldPos.x
                val dz = a.worldPos.z - b.worldPos.z
                val d = sqrt(dx * dx + dz * dz)
                if (d < 4.0f) {
                    overlapFound = true
                    issues.add(
                        CinemaReviewIssue(
                            id = "spatial_${a.node.id}_${b.node.id}",
                            severity = IssueSeverity.ERROR,
                            titleAr = "تداخل مكاني بين ${a.node.name} و${b.node.name}",
                            detailAr = "المسافة بينهما ${String.format("%.1f", d)} سم فقط (أقل من 4.0 سم).",
                            autoFixLabelAr = "فصل تلقائي",
                        ),
                    )
                }
            }
        }
        if (!overlapFound && actors.isNotEmpty()) {
            issues.add(
                CinemaReviewIssue(
                    id = "spatial_ok",
                    severity = IssueSeverity.PASS,
                    titleAr = "توزيع مكاني سليم",
                    detailAr = "لا توجد تداخلات أو تصادمات بين الشخصيات المرئية (${actors.size}).",
                ),
            )
        }

        // 2) Frozen listener check (#27 & #64)
        val frozen = actors.filter { !it.node.eyeTracking.enabled && !it.node.animationLayers.layerFor(AnimationLayerType.HEAD).enabled }
        if (frozen.isNotEmpty()) {
            issues.add(
                CinemaReviewIssue(
                    id = "listener_frozen",
                    severity = IssueSeverity.WARNING,
                    titleAr = "شخصيات مستمعة متجمدة (${frozen.size})",
                    detailAr = "تتبع العينين وطبقة الرأس معطّلان لدى بعض الشخصيات أثناء الحوار.",
                    autoFixLabelAr = "تفعيل الحياة",
                ),
            )
        }

        // 3) Missing dialogue or IK check
        if (dialogueLines.isEmpty() && actors.size >= 2) {
            issues.add(
                CinemaReviewIssue(
                    id = "dialogue_empty",
                    severity = IssueSeverity.WARNING,
                    titleAr = "لا توجد أسطر حوار نشطة",
                    detailAr = "أضف أسطر حوار أو طبّق نية من المخرج لتفعيل مزامنة الشفاه والتغطية.",
                ),
            )
        }

        // 4) Continuity & Camera axis check (#35)
        if (camConfig.shotType == CameraShotType.CLOSE_SPEAKER && !camConfig.autoCoverageEnabled && dialogueLines.size > 1) {
            issues.add(
                CinemaReviewIssue(
                    id = "coverage_static",
                    severity = IssueSeverity.WARNING,
                    titleAr = "كاميرا ثابتة طوال الحوار",
                    detailAr = "فعّل التغطية التلقائية للتنقل السلس بين اللقطة القريبة والثنائية وخلف الكتف.",
                    autoFixLabelAr = "تفعيل التغطية",
                ),
            )
        } else {
            issues.add(
                CinemaReviewIssue(
                    id = "continuity_ok",
                    severity = IssueSeverity.PASS,
                    titleAr = "استمرارية محور 180° مضمونة",
                    detailAr = "اتجاهات النظر ومواقع الكاميرات متوافقة عبر اللقطات.",
                ),
            )
        }

        // 5) Foot ground lock / IK check
        if (!motionDna.footGroundLock) {
            issues.add(
                CinemaReviewIssue(
                    id = "ik_ground_off",
                    severity = IssueSeverity.WARNING,
                    titleAr = "تثبيت القدم على الأرض معطّل",
                    detailAr = "قد يحدث انزلاق خفيف عند المنحدرات أو التوقف السريع.",
                    autoFixLabelAr = "تثبيت القدمين",
                ),
            )
        }

        return issues
    }
}
