package com.aistudio.rakanstudio.film

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Shared constants and immutable frame-state models for the 5-minute (7,200 frame)
 * Giant Bedroom Miniature War Film. All distances are in CENTIMETERS (1 GL unit = 1 cm).
 */
object FilmSpecs {
    const val ROOM_W = 400f      // X: -200 .. +200 cm
    const val ROOM_D = 500f      // Z: -250 .. +250 cm
    const val ROOM_H = 280f      // Y: 0 .. 280 cm
    const val CHAR_HEIGHT = 10f  // Miniature human soldier height = 10 cm

    const val FPS = 24
    const val DURATION_SEC = 300
    const val TOTAL_FRAMES = FPS * DURATION_SEC // 7,200 exact frames
    const val ACT_DURATION_SEC = 60
    const val ACT_FRAMES = FPS * ACT_DURATION_SEC // 1,440 frames per act
    const val EXPORT_WIDTH = 1920
    const val EXPORT_HEIGHT = 1080
    const val GRAVITY_CM_S2 = 981f

    const val WINDOW_X = 200f
    const val WINDOW_Y = 165f
    const val WINDOW_Z = -40f

    const val CEILING_LAMP_X = 0f
    const val CEILING_LAMP_Y = 262f
    const val CEILING_LAMP_Z = 15f

    const val DESK_LAMP_X = -152f
    const val DESK_LAMP_Y = 108f
    const val DESK_LAMP_Z = 128f
}

/** Deterministic stateless hash / PRNG so every frame index always reproduces the exact same visuals. */
object FilmRng {
    fun hash(seed: Int): Float {
        var x = seed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        return ((x and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat())
    }

    fun signed(seed: Int): Float = hash(seed) * 2f - 1f

    fun range(seed: Int, minV: Float, maxV: Float): Float =
        minV + hash(seed) * (maxV - minV)

    fun smoothstep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun lerpAngle(a: Float, b: Float, t: Float): Float {
        var diff = (b - a) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return a + diff * t
    }
}

enum class FilmAct(
    val index: Int,
    val title: String,
    val shortTitle: String,
    val startFrame: Int,
    val endFrame: Int,
    val colorHex: Long,
) {
    ACT_1_DISCOVERY(1, "اكتشاف ساحة المعركة", "الاكتشاف", 0, 1439, 0xFFF59E0B),
    ACT_2_ENGAGEMENT(2, "بداية الاشتباك", "الاشتباك", 1440, 2879, 0xFFEF4444),
    ACT_3_ESCALATION(3, "انتشار الحرب داخل الغرفة", "الانتشار", 2880, 4319, 0xFFF97316),
    ACT_4_TURNING_POINT(4, "تحول موازين المعركة", "التحول", 4320, 5759, 0xFF22D3EE),
    ACT_5_CLIMAX(5, "المواجهة النهائية والنهاية", "الذروة", 5760, 7199, 0xFFA855F7);

    companion object {
        fun forFrame(frame: Int): FilmAct = when {
            frame < 1440 -> ACT_1_DISCOVERY
            frame < 2880 -> ACT_2_ENGAGEMENT
            frame < 4320 -> ACT_3_ESCALATION
            frame < 5760 -> ACT_4_TURNING_POINT
            else -> ACT_5_CLIMAX
        }
    }
}

enum class Faction { RED, BLUE }

enum class SoldierRole(val label: String) {
    CAPTAIN("قائد"),
    SCOUT("كشاف"),
    HEAVY("مدفعي"),
    RIFLEMAN("رامي"),
    MEDIC("مسعف"),
    SNIPER("قناص"),
    SUPPORT("دعم"),
    BREACHER("مقتحم"),
}

enum class SoldierAction {
    IDLE_ALERT,
    WALK,
    RUN,
    CROUCH_COVER,
    AIM_FIRE,
    HIT_STAGGER,
    FALL_DOWN,
    ROLL_EVADE,
    EVAC_DRAG,
    DUEL_CLASH,
    FINAL_STAND,
}

data class SoldierSpec(
    val id: String,
    val name: String,
    val faction: Faction,
    val role: SoldierRole,
    val heightCm: Float,
    val buildScale: Float,
    val uniformHex: Int,
    val armorHex: Int,
    val accentHex: Int,
    val skinHex: Int,
    val hasCloak: Boolean,
    val phaseSeed: Float,
)

data class SoldierPose(
    val pelvisY: Float = 0f,
    val torsoPitch: Float = 0f,
    val torsoYaw: Float = 0f,
    val torsoRoll: Float = 0f,
    val headPitch: Float = 0f,
    val headYaw: Float = 0f,
    val leftShoulderPitch: Float = 0f,
    val leftShoulderRoll: Float = 0f,
    val leftElbowPitch: Float = 0f,
    val rightShoulderPitch: Float = 0f,
    val rightShoulderRoll: Float = 0f,
    val rightElbowPitch: Float = 0f,
    val leftHipPitch: Float = 0f,
    val leftKneePitch: Float = 0f,
    val rightHipPitch: Float = 0f,
    val rightKneePitch: Float = 0f,
    val cloakPitch: Float = 0f,
    val cloakWave: Float = 0f,
    val weaponAimPitch: Float = 0f,
    val recoilBack: Float = 0f,
    val bodyRollX: Float = 0f,
    val bodyRollZ: Float = 0f,
)

data class SoldierState(
    val spec: SoldierSpec,
    val x: Float,
    val y: Float,
    val z: Float,
    val yawDeg: Float,
    val speedCmS: Float,
    val action: SoldierAction,
    val firingIntensity: Float,
    val hitFlash: Float,
    val wounded: Boolean,
    val pose: SoldierPose,
    val surfaceLabel: String = "الأرضية",
    val coverPropId: String? = null,
    val coverPropLabel: String? = null,
    val coverDistCm: Float = 99f,
    val coverNormalX: Float = 0f,
    val coverNormalZ: Float = 0f,
    val footLeftY: Float = 0f,
    val footRightY: Float = 0f,
    val blastImpulse: Float = 0f,
    val alive: Boolean = true,
) {
    val inCover: Boolean get() = coverPropId != null && coverDistCm <= 12f
}

enum class FactionFilter(val label: String) {
    ALL("الكل (10)"),
    RED("الأحمر (5)"),
    BLUE("الأزرق (5)"),
}

enum class SoldierActionOverride(val label: String, val action: SoldierAction?) {
    FILM("حركة الفيلم", null),
    WALK("مشي", SoldierAction.WALK),
    RUN("ركض", SoldierAction.RUN),
    COVER("ساتر", SoldierAction.CROUCH_COVER),
    FIRE("تصويب", SoldierAction.AIM_FIRE),
    ROLL("تدحرج", SoldierAction.ROLL_EVADE),
    DUEL("مبارزة", SoldierAction.DUEL_CLASH),
    FALL("سقوط", SoldierAction.FALL_DOWN),
}

fun SoldierAction.arabicLabel(): String = when (this) {
    SoldierAction.IDLE_ALERT -> "استعداد"
    SoldierAction.WALK -> "مشي"
    SoldierAction.RUN -> "ركض سريع"
    SoldierAction.CROUCH_COVER -> "اتخاذ ساتر"
    SoldierAction.AIM_FIRE -> "تصويب وإطلاق"
    SoldierAction.HIT_STAGGER -> "تأثر بضربة"
    SoldierAction.FALL_DOWN -> "سقوط / إصابة"
    SoldierAction.ROLL_EVADE -> "تدحرج ومراوغة"
    SoldierAction.EVAC_DRAG -> "إخلاء مصاب"
    SoldierAction.DUEL_CLASH -> "مبارزة قريبة"
    SoldierAction.FINAL_STAND -> "وقفة ختامية"
}

data class FilmRigVisualOptions(
    val showSkeletonOverlay: Boolean = false,
    val showCoverAndPhysics: Boolean = false,
    val showFactionRings: Boolean = true,
    val factionFilter: FactionFilter = FactionFilter.ALL,
    val selectedSoldierId: String? = null,
    val actionOverride: SoldierActionOverride = SoldierActionOverride.FILM,
)

data class AabbObstacle(
    val id: String,
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
    val topY: Float,
    val solidForSoldiers: Boolean = true,
) {
    fun containsXZ(x: Float, z: Float, margin: Float = 0f): Boolean =
        x >= minX - margin && x <= maxX + margin && z >= minZ - margin && z <= maxZ + margin
}

data class EnvBox(
    val id: String,
    val cx: Float,
    val bottomY: Float,
    val cz: Float,
    val w: Float,
    val h: Float,
    val d: Float,
    val colorRgb: Int,
    val rotYDeg: Float = 0f,
    val spec: Float = 0.14f,
    val emissive: Float = 0f,
    val shakeFactor: Float = 0f, // reacts to nearby blasts
    val isBook: Boolean = false,
)

data class TracerEvent(
    val startTime: Float,
    val endTime: Float,
    val shooterId: String,
    val faction: Faction,
    val startX: Float,
    val startY: Float,
    val startZ: Float,
    val endX: Float,
    val endY: Float,
    val endZ: Float,
    val impactNormalY: Float = 0.5f,
)

data class ExplosionEvent(
    val id: String,
    val timeSec: Float,
    val x: Float,
    val y: Float,
    val z: Float,
    val radiusCm: Float,     // blast radius in cm (e.g., 16..38 cm = huge relative to 10cm soldiers)
    val durationSec: Float,
    val intensity: Float,    // 0.5..1.3
    val leavesScorch: Boolean = true,
)

data class PaperScrapState(
    val x: Float,
    val y: Float,
    val z: Float,
    val rotX: Float,
    val rotY: Float,
    val rotZ: Float,
    val w: Float,
    val d: Float,
    val colorRgb: Int,
)

data class SmokePuffState(
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val alpha: Float,
    val shade: Float, // 0 dark soot .. 1 light dust
)

data class SparkState(
    val x: Float,
    val y: Float,
    val z: Float,
    val vx: Float,
    val vy: Float,
    val vz: Float,
    val life01: Float,
    val warm: Boolean,
)

data class ScorchDecalState(
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val alpha: Float,
)

data class FilmCameraShot(
    val id: String,
    val act: FilmAct,
    val title: String,
    val startFrame: Int,
    val endFrame: Int,
    val focalMm: Int,
    val moveType: String,
    val keyCamPos: Triple<Float, Float, Float>,
    val keyLookAt: Triple<Float, Float, Float>,
)

data class FilmCameraState(
    val shot: FilmCameraShot,
    val posX: Float,
    val posY: Float,
    val posZ: Float,
    val lookX: Float,
    val lookY: Float,
    val lookZ: Float,
    val fovDeg: Float,
    val dofBlur: Float,
    val shakeX: Float,
    val shakeY: Float,
    val focusWorldX: Float,
    val focusWorldY: Float,
    val focusWorldZ: Float,
)

data class FilmLightingState(
    val keyDirX: Float,
    val keyDirY: Float,
    val keyDirZ: Float,
    val keyColorR: Float,
    val keyColorG: Float,
    val keyColorB: Float,
    val keyIntensity: Float,
    val rimDirX: Float,
    val rimDirY: Float,
    val rimDirZ: Float,
    val rimColorR: Float,
    val rimColorG: Float,
    val rimColorB: Float,
    val rimIntensity: Float,
    val ambientR: Float,
    val ambientG: Float,
    val ambientB: Float,
    val fogR: Float,
    val fogG: Float,
    val fogB: Float,
    val fogDensity: Float,
    val blastFlashIntensity: Float,
    val blastFlashX: Float,
    val blastFlashY: Float,
    val blastFlashZ: Float,
    val exposure: Float,
    val contrast: Float,
    val saturation: Float,
    val temperature: Float,
    val godRayStrength: Float,
    val glareStrength: Float,
    val dustMoteVisibility: Float,
)

data class FilmFrameState(
    val frameIndex: Int,
    val timeSec: Float,
    val act: FilmAct,
    val soldiers: List<SoldierState>,
    val activeTracers: List<TracerEvent>,
    val activeExplosions: List<ExplosionEvent>,
    val smokePuffs: List<SmokePuffState>,
    val sparks: List<SparkState>,
    val flyingPapers: List<PaperScrapState>,
    val scorchMarks: List<ScorchDecalState>,
    val propShakeOffset: Float,
    val curtainWave: Float,
    val curtainBlastBoost: Float,
    val camera: FilmCameraState,
    val lighting: FilmLightingState,
)
