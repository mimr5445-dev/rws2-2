package com.aistudio.rakanstudio.lastsoldier

import com.aistudio.rakanstudio.film.Faction
import com.aistudio.rakanstudio.film.SoldierPose
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Master constants for THE LAST SOLDIER (آخر جندي) — 90-second cinematic miniature war film.
 * Design unit: CENTIMETERS (1 GL unit = 1 cm).
 */
object LastSoldierSpecs {
    const val TITLE_EN = "THE LAST SOLDIER"
    const val TITLE_AR = "آخر جندي"
    const val ASSET_VERSION = "1.0.0"
    const val TIMELINE_VERSION = "1.0.0"

    const val ROOM_W = 400f
    const val ROOM_D = 500f
    const val ROOM_H = 280f
    const val CHAR_HEIGHT = 10f

    const val FPS = 24
    const val DURATION_SEC = 90
    const val TOTAL_FRAMES = FPS * DURATION_SEC // 2,160 exact frames (0..2159)
    const val EXPORT_WIDTH = 1920
    const val EXPORT_HEIGHT = 1080
    const val AUDIO_SAMPLE_RATE = 48_000
    const val AUDIO_CHANNELS = 2 // Stereo

    // Toy Storage Box location (hidden behind camera sightlines until Shot 09!)
    const val TOY_BOX_X = 132f
    const val TOY_BOX_Z = 128f
    const val TOY_BOX_W = 54f
    const val TOY_BOX_D = 42f
    const val TOY_BOX_H = 20f
    const val TOY_BOX_FLOOR_Y = 2.4f
    const val TOY_BOX_DISPLAY_Y = 8.2f // raised wooden play block platform inside the box

    const val WINDOW_X = 200f
    const val WINDOW_Y = 165f
    const val WINDOW_Z = -40f
}

/**
 * The exact 10 shots summing to 2,160 frames (90.0 seconds @ 24 FPS).
 */
enum class LastSoldierShot(
    val number: Int,
    val code: String,
    val titleEn: String,
    val titleAr: String,
    val startFrame: Int,
    val endFrame: Int,
    val focalMm: Int,
    val emotionalBeat: String,
    val moveLabel: String,
    val moodLabel: String,
    val representativeFrame: Int,
    val accentHex: Long,
) {
    SHOT_01_WORLD(
        number = 1, code = "SH01", titleEn = "THE WORLD", titleAr = "العالم",
        startFrame = 0, endFrame = 167, focalMm = 28,
        emotionalBeat = "ظهور تدريجي من الظلام يكشف ضخامة الغرفة وألياف السجاد كساحة حرب.",
        moveLabel = "دولي أمامي منخفض (ماكرو عريض)",
        moodLabel = "وثائقي مظلم وبارد",
        representativeFrame = 112, accentHex = 0xFF64748B,
    ),
    SHOT_02_SOLDIER(
        number = 2, code = "SH02", titleEn = "THE SOLDIER", titleAr = "الجندي",
        startFrame = 168, endFrame = 359, focalMm = 35,
        emotionalBeat = "تتبّع الجندي الأحمر راكضاً بين ألياف السجاد والكتب والأقلام العملاقة.",
        moveLabel = "تتبع موازٍ محمول باليد",
        moodLabel = "تباين بارد مع غبار مضاء",
        representativeFrame = 258, accentHex = 0xFFEF4444,
    ),
    SHOT_03_CLASH(
        number = 3, code = "SH03", titleEn = "THE CLASH", titleAr = "الصدام",
        startFrame = 360, endFrame = 599, focalMm = 42,
        emotionalBeat = "مواجهة مضبوطة بين الفصيلين الأحمر والأزرق تبرز الجنديين الرئيسيين.",
        moveLabel = "لقطات قتالية متتابعة مضبوطة",
        moodLabel = "ومضات موضعية وغبار معركة",
        representativeFrame = 478, accentHex = 0xFFF97316,
    ),
    SHOT_04_SILENCE(
        number = 4, code = "SH04", titleEn = "SILENCE", titleAr = "الصمت",
        startFrame = 600, endFrame = 791, focalMm = 75,
        emotionalBeat = "هدوء مفاجئ بعد الاشتباك؛ الجندي الأحمر يسير وسط آثار الغبار.",
        moveLabel = "عدسة طويلة وعمق حقل ضحل",
        moodLabel = "صمت رمادي ثقيل",
        representativeFrame = 696, accentHex = 0xFF94A3B8,
    ),
    SHOT_05_ENEMY(
        number = 5, code = "SH05", titleEn = "THE ENEMY", titleAr = "العدو",
        startFrame = 792, endFrame = 1007, focalMm = 85,
        emotionalBeat = "يكتشف الأزرق المصاب؛ يرفع سلاحه متردداً قبل أن يختار التعاطف.",
        moveLabel = "فوق الكتف ثم ماكرو لليد",
        moodLabel = "إضاءة جانبية حادة وموترة",
        representativeFrame = 924, accentHex = 0xFF3B82F6,
    ),
    SHOT_06_HAND(
        number = 6, code = "SH06", titleEn = "THE HAND", titleAr = "اليد",
        startFrame = 1008, endFrame = 1199, focalMm = 90,
        emotionalBeat = "يخفض سلاحه ويمد يده لمساعدة الجندي الأزرق المصاب في لحظة إنسانية صامتة.",
        moveLabel = "انزلاق جانبي حميم مع نقل تركيز",
        moodLabel = "بداية دفء خافت في الظلال",
        representativeFrame = 1108, accentHex = 0xFF22D3EE,
    ),
    SHOT_07_APPROACH(
        number = 7, code = "SH07", titleEn = "THE APPROACH", titleAr = "الاقتراب",
        startFrame = 1200, endFrame = 1415, focalMm = 32,
        emotionalBeat = "اهتزاز عميق وغبار متساقط؛ ينظر الجنديان لأعلى مع زحف ظل عملاق.",
        moveLabel = "زاوية سفلية متوترة",
        moodLabel = "ظل بشري زاحف",
        representativeFrame = 1326, accentHex = 0xFFA855F7,
    ),
    SHOT_08_GIANT(
        number = 8, code = "SH08", titleEn = "THE GIANT", titleAr = "العملاق",
        startFrame = 1416, endFrame = 1583, focalMm = 40,
        emotionalBeat = "يد بشرية واقعية مفصلية (بدون وجه) تلتقط الجنديين برفق وحنان.",
        moveLabel = "متابعة صعود اليد",
        moodLabel = "انتقال من العتمة للضوء",
        representativeFrame = 1510, accentHex = 0xFFF59E0B,
    ),
    SHOT_09_REVELATION(
        number = 9, code = "SH09", titleEn = "THE REVELATION", titleAr = "الكشف",
        startFrame = 1584, endFrame = 1775, focalMm = 38,
        emotionalBeat = "تنكشف حقيقة العالم: صندوق ألعاب طفل ومجسمات أخرى في ضوء نافذة دافئ.",
        moveLabel = "تتبع اليد نحو صندوق الألعاب",
        moodLabel = "ضوء طفولة دافئ وناعم",
        representativeFrame = 1690, accentHex = 0xFF10B981,
    ),
    SHOT_10_LAST_FRAME(
        number = 10, code = "SH10", titleEn = "THE LAST FRAME", titleAr = "الإطار الأخير",
        startFrame = 1776, endFrame = 2159, focalMm = 60,
        emotionalBeat = "ثبات مؤثر على الجنديين جنباً إلى جنب، ثم اقتراب بطيء وتلاشٍ للأسود.",
        moveLabel = "اقتراب بطيء جداً وثبات",
        moodLabel = "دفء حنون ثم تلاشٍ للأسود",
        representativeFrame = 1940, accentHex = 0xFFFFB000,
    );

    val frameCount: Int get() = endFrame - startFrame + 1
    val durationSec: Float get() = frameCount.toFloat() / LastSoldierSpecs.FPS.toFloat()

    companion object {
        fun forFrame(frameIndex: Int): LastSoldierShot {
            val f = frameIndex.coerceIn(0, LastSoldierSpecs.TOTAL_FRAMES - 1)
            return entries.firstOrNull { f in it.startFrame..it.endFrame } ?: SHOT_10_LAST_FRAME
        }
    }
}

data class HeroSoldierState(
    val id: String,
    val labelAr: String,
    val faction: Faction,
    val isPrincipal: Boolean,
    val x: Float,
    val y: Float,
    val z: Float,
    val yawDeg: Float,
    val heightCm: Float,
    val uniformRgb: Int,
    val gearRgb: Int,
    val skinRgb: Int,
    val accentRgb: Int,
    val injured: Boolean,
    val pose: SoldierPose,
    val statusLabelAr: String,
    val weaponVisible: Boolean,
    val weaponRaise01: Float,     // 0 = lowered, 1 = aiming
    val reach01: Float,           // 0 = rest, 1 = reaching hand out
    val lookUp01: Float,          // 0 = horizon, 1 = staring straight up at giant
    val carriedByHand01: Float,   // 0 = on ground/box, 1 = cradled inside giant hand
    val shadowAlpha: Float,
    val firingIntensity: Float = 0f,
    val visible: Boolean = true,
)

data class GiantHandState(
    val visible: Boolean,
    val palmX: Float,
    val palmY: Float,
    val palmZ: Float,
    val pitchDeg: Float,
    val yawDeg: Float,
    val rollDeg: Float,
    val gripOpen01: Float, // 1 = open palm, 0 = gently cradling both soldiers
    val roomShadowVisible: Boolean,
    val roomShadowX: Float,
    val roomShadowZ: Float,
    val roomShadowRadius: Float,
    val roomShadowAlpha: Float,
)

data class ToyBoxState(
    val visible: Boolean,
    val revealGlow01: Float,
)

data class LastSoldierDustMote(
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val alpha: Float,
    val warm01: Float,
)

data class LastSoldierFlash(
    val x: Float,
    val y: Float,
    val z: Float,
    val intensity: Float,
    val warm: Boolean,
)

data class LastSoldierTracer(
    val sx: Float, val sy: Float, val sz: Float,
    val ex: Float, val ey: Float, val ez: Float,
    val faction: Faction,
    val alpha: Float,
)

data class LastSoldierSmoke(
    val x: Float, val y: Float, val z: Float,
    val radius: Float,
    val alpha: Float,
    val shade: Float,
)

data class LastSoldierVfxState(
    val dustParticles: List<LastSoldierDustMote>,
    val flashes: List<LastSoldierFlash>,
    val tracers: List<LastSoldierTracer>,
    val smoke: List<LastSoldierSmoke>,
    val floorVibrationCm: Float,
    val curtainWave: Float,
)

data class LastSoldierCameraState(
    val shot: LastSoldierShot,
    val posX: Float,
    val posY: Float,
    val posZ: Float,
    val lookX: Float,
    val lookY: Float,
    val lookZ: Float,
    val fovDeg: Float,
    val focusWorldX: Float,
    val focusWorldY: Float,
    val focusWorldZ: Float,
    val dofBlur: Float,
    val shakeX: Float,
    val shakeY: Float,
)

data class LastSoldierLightingState(
    val keyDirX: Float, val keyDirY: Float, val keyDirZ: Float,
    val keyR: Float, val keyG: Float, val keyB: Float,
    val keyIntensity: Float,
    val rimDirX: Float, val rimDirY: Float, val rimDirZ: Float,
    val rimR: Float, val rimG: Float, val rimB: Float,
    val rimIntensity: Float,
    val ambR: Float, val ambG: Float, val ambB: Float,
    val fogR: Float, val fogG: Float, val fogB: Float,
    val fogDensity: Float,
    val blastPosX: Float, val blastPosY: Float, val blastPosZ: Float,
    val blastIntensity: Float,
    val exposure: Float,
    val contrast: Float,
    val saturation: Float,
    val temperature: Float,
    val godRayStrength: Float,
    val glareStrength: Float,
    val warmth01: Float, // 0 = dark documentary cool, 1 = warm sunlit childhood
)

data class LastSoldierFrameState(
    val frameIndex: Int,
    val timeSec: Float,
    val shot: LastSoldierShot,
    val soldiers: List<HeroSoldierState>,
    val giantHand: GiantHandState,
    val toyBox: ToyBoxState,
    val vfx: LastSoldierVfxState,
    val camera: LastSoldierCameraState,
    val lighting: LastSoldierLightingState,
    val fadeBlack01: Float, // 1 = full black, 0 = fully visible
)

enum class BatchStatus(val labelAr: String) {
    PENDING("معلّقة"),
    RUNNING("قيد التصيير"),
    DONE("مكتملة"),
    FAILED("فشلت"),
}

data class RenderBatchState(
    val shot: LastSoldierShot,
    val status: BatchStatus,
    val renderedFrames: Int = 0,
    val fileSizeBytes: Long = 0L,
    val errorMessage: String? = null,
    val segmentPath: String? = null,
)

data class RenderManifest(
    val width: Int = LastSoldierSpecs.EXPORT_WIDTH,
    val height: Int = LastSoldierSpecs.EXPORT_HEIGHT,
    val fps: Int = LastSoldierSpecs.FPS,
    val totalFrames: Int = LastSoldierSpecs.TOTAL_FRAMES,
    val audioSampleRate: Int = LastSoldierSpecs.AUDIO_SAMPLE_RATE,
    val audioChannels: Int = LastSoldierSpecs.AUDIO_CHANNELS,
    val assetVersion: String = LastSoldierSpecs.ASSET_VERSION,
    val timelineVersion: String = LastSoldierSpecs.TIMELINE_VERSION,
    val clampedWarning: String? = null,
    val finalOutputUri: String? = null,
    val finalOutputName: String? = null,
    val finalSizeBytes: Long = 0L,
    val updatedAtMs: Long = 0L,
    val batches: List<RenderBatchState> = LastSoldierShot.entries.map { RenderBatchState(it, BatchStatus.PENDING) },
) {
    val completedFrames: Int get() = batches.sumOf { if (it.status == BatchStatus.DONE) it.shot.frameCount else it.renderedFrames }
    val completedBatches: Int get() = batches.count { it.status == BatchStatus.DONE }
    val allBatchesDone: Boolean get() = batches.all { it.status == BatchStatus.DONE }
}

data class AcceptanceCheckItem(
    val labelAr: String,
    val detailAr: String,
    val passed: Boolean,
)

data class VerificationReport(
    val verifiedAtMs: Long = 0L,
    val videoExists: Boolean = false,
    val fileName: String = "",
    val uriString: String = "",
    val actualWidth: Int = 0,
    val actualHeight: Int = 0,
    val actualDurationSec: Float = 0f,
    val trackCount: Int = 0,
    val hasStereoAudio: Boolean = false,
    val audioSampleRate: Int = 0,
    val audioChannels: Int = 0,
    val fileSizeBytes: Long = 0L,
    val stillsCapturedCount: Int = 0,
    val checks: List<AcceptanceCheckItem> = emptyList(),
)

/** Shared observable progress state for the active batch export run. */
data class PipelineUiState(
    val isRunning: Boolean = false,
    val statusText: String = "جاهز لبدء التصيير بالدفعات",
    val activeShotNumber: Int = 0,
    val activeBatchFrame: Int = 0,
    val activeBatchTotal: Int = 0,
    val etaSeconds: Int = 0,
    val manifest: RenderManifest = RenderManifest(),
    val report: VerificationReport? = null,
    val errorBanner: String? = null,
)
