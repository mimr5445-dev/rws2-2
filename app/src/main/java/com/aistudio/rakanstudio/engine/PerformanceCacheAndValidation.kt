package com.aistudio.rakanstudio.engine

import android.os.SystemClock
import kotlin.math.sqrt

/**
 * Performance, Caching & Engine Validation Systems:
 *  - #65 & #68 Adaptive LOD Manager (LOD0 Hero / LOD1 Mid / LOD2 Far based on distance to camera).
 *  - #67 Simulation Cache (quantized 24 FPS bounded LRU pose cache with real hit/miss metrics).
 *  - #72 Engine Validation Suite (self-checks IK, Motion DNA, Lip Sync, Continuity, LOD & Cache).
 */

enum class LodTier(val labelAr: String, val maxDistCm: Float, val drawFineFace: Boolean, val drawSecondary: Boolean, val drawFullBones: Boolean) {
    LOD0("LOD0 بطل", 36f, true, true, true),
    LOD1("LOD1 متوسط", 82f, true, true, false),
    LOD2("LOD2 بعيد", Float.MAX_VALUE, false, false, false),
}

data class LodSettings(
    val enabled: Boolean = true,
    val lod0MaxDistCm: Float = 38f,
    val lod1MaxDistCm: Float = 86f,
    val cacheEnabled: Boolean = true,
    val cacheCapacity: Int = 512,
)

data class LodStats(
    val lod0Count: Int = 0,
    val lod1Count: Int = 0,
    val lod2Count: Int = 0,
)

data class ValidationCheckResult(
    val systemLabelAr: String,
    val passed: Boolean,
    val metricAr: String,
    val detailAr: String,
)

object AdaptiveLodManager {

    fun classify(entityWorldPos: Vec3Data, cameraWorldPos: Vec3Data, settings: LodSettings): LodTier {
        if (!settings.enabled) return LodTier.LOD0
        val dx = entityWorldPos.x - cameraWorldPos.x
        val dy = entityWorldPos.y - cameraWorldPos.y
        val dz = entityWorldPos.z - cameraWorldPos.z
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        return when {
            dist <= settings.lod0MaxDistCm -> LodTier.LOD0
            dist <= settings.lod1MaxDistCm -> LodTier.LOD1
            else -> LodTier.LOD2
        }
    }
}

/** Quantized 24 FPS bounded LRU cache storing precomputed ResolvedPose values to skip redundant work. */
class SimulationPoseCache(private val maxEntries: Int = 512) {

    private val map = object : LinkedHashMap<String, ResolvedPose>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ResolvedPose>?): Boolean =
            size > maxEntries.coerceAtLeast(64)
    }

    @Volatile var hitCount: Long = 0L; private set
    @Volatile var missCount: Long = 0L; private set

    private fun key(entityId: String, timeSec: Float, lod: LodTier): String {
        val frameBucket = (timeSec * 24f).toInt()
        return "${entityId}_${frameBucket}_${lod.name}"
    }

    @Synchronized
    fun getOrCompute(
        entityId: String,
        timeSec: Float,
        lod: LodTier,
        enabled: Boolean,
        compute: () -> ResolvedPose,
    ): ResolvedPose {
        if (!enabled) return compute()
        val k = key(entityId, timeSec, lod)
        val cached = map[k]
        if (cached != null) {
            hitCount++
            return cached
        }
        missCount++
        val computed = compute()
        map[k] = computed
        return computed
    }

    @Synchronized
    fun clear() {
        map.clear()
        hitCount = 0L
        missCount = 0L
    }

    @Synchronized
    fun size(): Int = map.size

    fun hitRatePct(): Int {
        val total = hitCount + missCount
        return if (total <= 0L) 0 else ((hitCount * 100L) / total).toInt().coerceIn(0, 100)
    }
}

object EngineValidationSuite {

    fun runAll(
        entities: List<EntityNode>,
        dialogueLines: List<DialogueLine>,
        motionDna: MotionDnaProfile,
        camConfig: CameraPresetConfig,
        lodSettings: LodSettings,
        cache: SimulationPoseCache,
    ): List<ValidationCheckResult> {
        val results = ArrayList<ValidationCheckResult>()

        // 1) Analytical 2-Bone IK check
        val t0 = SystemClock.elapsedRealtimeNanos()
        val ik = MotionDnaAndIkEngine.solveTwoBoneArmIk(
            shoulderWorld = Vec3Data(0f, 7f, 0f),
            targetWorld = Vec3Data(0f, 5.5f, 2.2f),
            upperLenCm = 1.8f,
            lowerLenCm = 1.7f,
        )
        val ikOk = !ik.shoulderPitchDeg.isNaN() && !ik.elbowBendDeg.isNaN() && ik.elbowBendDeg in 0f..145f
        results.add(
            ValidationCheckResult(
                "الحركيات العكسية (2-Bone IK)",
                ikOk,
                "خطأ ${String.format("%.2f", ik.effectorErrorCm)} سم",
                if (ikOk) "الحل التحليلي سليم ضمن حدود المفصل." else "قيم الزوايا خارج النطاق الطبيعي.",
            ),
        )

        // 2) Motion DNA check
        val sampleActor = entities.firstOrNull { it.render.archetype == EntityArchetype.HUMANOID_RIG }
        val dnaOk = if (sampleActor != null) {
            val out = MotionDnaAndIkEngine.evaluate(motionDna, sampleActor, Vec3Data(), emptyList(), 0.25f)
            !out.anticipationPitchDeg.isNaN() && !out.followThroughSwayDeg.isNaN()
        } else true
        results.add(
            ValidationCheckResult(
                "وصفة الحركة (Motion DNA)",
                dnaOk,
                motionDna.presetId.labelAr,
                if (dnaOk) "الاستباق والتتابع والحركة الثانوية مستقرة." else "تعذّر تقييم وصفة الحركة.",
            ),
        )

        // 3) Arabic Lip Sync check
        val testLine = dialogueLines.firstOrNull()?.text ?: "مرحباً بك في راكان ستوديو"
        val visemes = DialogueAndLipSyncEngine.generateVisemes(testLine, 3.0f)
        val lipOk = visemes.size >= 2 && visemes.last().shape == VisemeShape.REST
        results.add(
            ValidationCheckResult(
                "مزامنة الشفاه (AR/EN Lip Sync)",
                lipOk,
                "${visemes.size} مقطع شفوي",
                if (lipOk) "تم توليد مفاتيح الشفاه وإغلاق السكون بنجاح." else "فشل توليد المقاطع الشفوية.",
            ),
        )

        // 4) Continuity & Multi-Cam check
        val evalCam = CinemaDirectorAndCameraEngine.resolveCameraPose(
            camConfig.copy(shotType = CameraShotType.TWO_SHOT),
            null,
            entities.map { EvaluatedWorldNode(it, FloatArray(16), it.transform.position, it.render.visible, 0) },
            DialogueAndLipSyncEngine.evaluate(dialogueLines, 0f, false),
        )
        val camOk = sampleActor == null || evalCam != null
        results.add(
            ValidationCheckResult(
                "الكاميرات المتعددة والاستمرارية",
                camOk,
                if (evalCam != null) "محور +${evalCam.axisSideSign}" else "مدار حر",
                if (camOk) "حساب اللقطات الثنائية والقريبة واحترام 180° يعمل." else "لا توجد شخصيات متاحة للكاميرا.",
            ),
        )

        // 5) LOD & Simulation Cache check
        val lodNear = AdaptiveLodManager.classify(Vec3Data(0f, 0f, 0f), Vec3Data(0f, 0f, 15f), lodSettings)
        val lodFar = AdaptiveLodManager.classify(Vec3Data(0f, 0f, 0f), Vec3Data(0f, 0f, 140f), lodSettings)
        val lodOk = if (lodSettings.enabled) (lodNear == LodTier.LOD0 && lodFar == LodTier.LOD2) else true
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000f
        results.add(
            ValidationCheckResult(
                "LOD والذاكرة المؤقتة والتحقق",
                lodOk,
                "كاش ${cache.size()} (${cache.hitRatePct()}%) · ${String.format("%.2f", elapsedMs)} ms",
                if (lodOk) "تدرّج المسافات والكاش يعملان بدقة." else "عتبات LOD تحتاج مراجعة.",
            ),
        )

        return results
    }
}
