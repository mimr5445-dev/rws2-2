package com.aistudio.rakanstudio.engine

import com.aistudio.rakanstudio.data.model.WeatherPhysicsSettings
import kotlin.math.PI
import kotlin.math.sin

/**
 * كتالوجات الإنتاج (قوائم البرامج والتحضرّبات والطقس) — كانت جزءاً من المحركات
 * القديمة المحذوفة، ومُنعت هنا كطبقة بيانات خالصة لواجهة الاستوديو.
 *
 * الحركة الفعلية تُنفَّذ في المحرك الأصلي (rakan3d) عبر مقاطع GLB —
 * هذه الكتالوجات تُبقي مفردات الإنتاج (الأسماء والتسميات) متطابقة.
 */

// ------------------------------------------------------------------ حركات
data class DominoCycleSpec(
    val id: String,
    val label: String,
    val category: String,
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

// ------------------------------------------------------------------ وضع العضلات
/**
 * وضعية هيكليّة (24+ مفاصل) + مؤشرات موجات الحركة للشاشات التشخيصية.
 * القيم الزاويّة بالدرجات.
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
    val cloakPitch0: Float = 0f,
    val cloakPitch1: Float = 0f,
    val cloakPitch2: Float = 0f,
    val cloakSway0: Float = 0f,
    val cloakSway1: Float = 0f,
    val cloakSway2: Float = 0f,
    val cloakFlare: Float = 0f,
    val scarfPitch0: Float = 0f,
    val scarfPitch1: Float = 0f,
    val scarfPitch2: Float = 0f,
    val scarfSway0: Float = 0f,
    val scarfSway1: Float = 0f,
    val scarfSway2: Float = 0f,
    val hairLagPitch: Float = 0f,
    val hairLagRoll: Float = 0f,
    val hairTipPitch: Float = 0f,
    val hairTipRoll: Float = 0f,
    val hemPitchL: Float = 0f,
    val hemPitchR: Float = 0f,
    val clothSpeedResponse: Float = 1f,
    val windImpulse: Float = 0f,
    val blinkAmount: Float = 0f,
    val eyeGazeX: Float = 0f,
    val eyeGazeY: Float = 0f,
    val browTilt: Float = 0f,
    val browRaise: Float = 0f,
    val mouthOpen: Float = 0f,
    val mouthSmile: Float = 0f,
    val fallen: Boolean = false,
    val squashY: Float = 1f,
    val stretchXZ: Float = 1f,
    val waveSpine: Float = 0f,
    val waveArm: Float = 0f,
    val waveLeg: Float = 0f,
    val waveCloth: Float = 0f,
    val waveFace: Float = 0f,
)

/**
 * مُقيِّم الحركة الحيّة للشاشات التشخيصية — يحسب مؤشرات موجات الحركة من
 * اسم البرنامج والزمن (الحركة الفعلية ينفّذها المحرك الأصلي على النموذج GLB).
 */
object DominoMotionEngine {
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
        rigCfg: com.aistudio.rakanstudio.data.model.SmartRigConfig?,
        boneOverrideHeadYaw: Float? = null,
        boneOverrideHeadPitch: Float? = null,
        boneOverrideTorsoLean: Float? = null,
        boneOverrideArmRaise: Float? = null,
    ): CharacterRigPose {
        val spec = DominoCycleCatalog.programs.find { it.id == anim }
        val freq = spec?.baseFreq ?: 2f
        val energy = (0.25f + moveSpeed * 0.55f + (spec?.category?.let {
            when (it) {
                "combat" -> 0.55f
                "express" -> 0.4f
                "move" -> 0.35f
                else -> 0.15f
            }
        } ?: 0.2f)) * blendFactor
        val w = { phase: Float ->
            ((sin((time * freq + phase + actorSeed * 0.017f) * PI.toFloat() / 2.2f) * 0.5f + 0.5f) * energy)
                .coerceIn(0f, 1f)
        }
        val breath = sin(time * 1.6f + actorSeed * 0.01f) * 1.2f
        return CharacterRigPose(
            breathScale = 1f + breath * 0.012f,
            spinePitch = boneOverrideTorsoLean ?: (w(0f) * 4f - 2f),
            headYaw = boneOverrideHeadYaw ?: (w(1.3f) * 10f - 5f),
            headPitch = boneOverrideHeadPitch ?: (w(0.7f) * 6f - 3f),
            lShoulderPitch = boneOverrideArmRaise ?: (w(0.2f) * 28f - 14f),
            rShoulderPitch = boneOverrideArmRaise ?: (w(2.4f) * 28f - 14f),
            lHipPitch = w(0.9f) * 22f - 11f,
            rHipPitch = w(3.1f) * 22f - 11f,
            mouthOpen = if (emotion == "talk" || emotion == "shout") w(0.4f) * 0.6f else 0f,
            mouthSmile = if (emotion == "happy" || emotion == "laugh") 0.55f else 0.05f,
            blinkAmount = if (time % 3.4f < 0.12f) 1f else 0f,
            waveSpine = w(0f),
            waveArm = w(1.1f),
            waveLeg = w(2.2f),
            waveCloth = w(0.6f) * (0.5f + (rigCfg?.windStrength ?: 0.35f)),
            waveFace = w(1.8f) * 0.5f,
        )
    }
}

// ------------------------------------------------------------------ أقمشة
data class ClothPhysicsPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val stiffness: Float,
    val damping: Float,
    val responsiveness: Float,
    val windStrength: Float,
)

object ClothPresetCatalog {
    val presets: List<ClothPhysicsPreset> = listOf(
        ClothPhysicsPreset("silk", "حرير خفيف", "تدفق ناعم وارتداد طويل", 0.28f, 0.26f, 1.35f, 0.45f),
        ClothPhysicsPreset("balanced", "متوازن", "استجابة طبيعية متزنة", 0.55f, 0.42f, 1.15f, 0.35f),
        ClothPhysicsPreset("hero_anime", "بطل أنمي", "اندفاع درامي ورفرفة حادة", 0.48f, 0.22f, 1.72f, 0.58f),
        ClothPhysicsPreset("heavy", "ثقيل واقعي", "وزن متين وتوقف متزن", 0.84f, 0.72f, 0.82f, 0.20f),
        ClothPhysicsPreset("storm", "عاصفة", "رياح قوية واضطراب مستمر", 0.36f, 0.30f, 1.60f, 1.25f),
    )
}

// ------------------------------------------------------------------ طقس
data class WeatherPresetSpec(
    val id: String,
    val weatherId: String,
    val label: String,
    val settings: WeatherPhysicsSettings,
)

object WeatherPresetCatalog {
    val presets: List<WeatherPresetSpec> = listOf(
        WeatherPresetSpec("clear", "clear", "صحو", WeatherPhysicsSettings(intensity = 0f, windDirectionDeg = 35f, windSpeed = 0.22f, fogDensity = 0.08f, wetnessAmount = 0f, snowAccumulation = 0f, physicalInteraction = true, allowOnStage = true)),
        WeatherPresetSpec("drizzle", "rain", "رذاذ مطر", WeatherPhysicsSettings(intensity = 0.45f, windDirectionDeg = 28f, windSpeed = 0.38f, fogDensity = 0.28f, wetnessAmount = 0.42f, snowAccumulation = 0f, physicalInteraction = true, allowOnStage = true)),
        WeatherPresetSpec("heavy_rain", "rain", "مطر غزير", WeatherPhysicsSettings(intensity = 0.95f, windDirectionDeg = 48f, windSpeed = 0.85f, fogDensity = 0.44f, wetnessAmount = 0.85f, snowAccumulation = 0f, physicalInteraction = true, allowOnStage = true)),
        WeatherPresetSpec("storm", "rain", "عاصفة مطرية", WeatherPhysicsSettings(intensity = 1.38f, windDirectionDeg = 68f, windSpeed = 1.55f, fogDensity = 0.56f, wetnessAmount = 1.0f, snowAccumulation = 0f, physicalInteraction = true, allowOnStage = true)),
        WeatherPresetSpec("gentle_snow", "snow", "ثلج هادئ", WeatherPhysicsSettings(intensity = 0.65f, windDirectionDeg = 20f, windSpeed = 0.35f, fogDensity = 0.34f, wetnessAmount = 0f, snowAccumulation = 0.58f, physicalInteraction = true, allowOnStage = true)),
        WeatherPresetSpec("blizzard", "snow", "عاصفة ثلجية", WeatherPhysicsSettings(intensity = 1.35f, windDirectionDeg = 112f, windSpeed = 1.48f, fogDensity = 0.68f, wetnessAmount = 0f, snowAccumulation = 0.95f, physicalInteraction = true, allowOnStage = true)),
        WeatherPresetSpec("dense_fog", "fog", "ضباب كثيف", WeatherPhysicsSettings(intensity = 0.92f, windDirectionDeg = 15f, windSpeed = 0.28f, fogDensity = 0.88f, wetnessAmount = 0.22f, snowAccumulation = 0f, physicalInteraction = true, allowOnStage = true)),
        WeatherPresetSpec("dust_storm", "dust", "عاصفة رملية", WeatherPhysicsSettings(intensity = 1.18f, windDirectionDeg = 135f, windSpeed = 1.42f, fogDensity = 0.62f, wetnessAmount = 0f, snowAccumulation = 0f, physicalInteraction = true, allowOnStage = true)),
    )
}
