package com.aistudio.rakanstudio.studio3d

/**
 * خريطة الأصول الموحدة: شخصيات الكتالوج والبيئات والمركبات والقوالب → ملفات GLB
 * التي يحمّلها المحرك الأصلي، مع بدائل أسماء المقاطع الحركية.
 *
 * القاعدة: كل العرض ثلاثي الأبعاد يمر عبر المحرك الأصلي (rakan3d) — هذه الخريطة
 * هي الجسر الدلالي بين مفردات الكتالوج (الإنتاج) ومفردات النماذج (GLB).
 */
object NativeAssetMap {

    /** id النموذج في manifest.json studio3d → مسار الملف داخل assets. */
    val glbByModelId: Map<String, String> = mapOf(
        "xbot" to "studio3d/assets/models/characters/Xbot.glb",
        "soldier" to "studio3d/assets/models/characters/Soldier.glb",
        "michelle" to "studio3d/assets/models/characters/Michelle.glb",
        "robot" to "studio3d/assets/models/characters/RobotExpressive.glb",
        "fox" to "studio3d/assets/models/characters/Fox.glb",
        "cesium-man" to "studio3d/assets/models/characters/CesiumMan.glb",
        "brainstem" to "studio3d/assets/models/characters/BrainStem.glb",
        "rigged-figure" to "studio3d/assets/models/characters/RiggedFigure.glb",
        "rigged-simple" to "studio3d/assets/models/characters/RiggedSimple.glb",
        "virtual-city" to "studio3d/assets/models/places/VirtualCity.glb",
        "littlest-tokyo" to "studio3d/assets/models/places/LittlestTokyo.glb",
        "ferrari" to "studio3d/assets/models/vehicles/ferrari.glb",
    )

    /**
     * شخصية الكتالوج (persona id) → { النموذج، لمسة اللون }.
     * الشخصيات غير المذكورة تستخدم النموذج الافتراضي.
     */
    data class Persona(val modelId: String, val tint: FloatArray? = null)

    val personaMap: Map<String, Persona> = mapOf(
        "rashid" to Persona("xbot", floatArrayOf(0.72f, 0.82f, 1.0f)),
        "fares" to Persona("soldier", floatArrayOf(1.0f, 0.92f, 0.8f)),
        "tariq" to Persona("xbot", floatArrayOf(0.85f, 0.78f, 1.0f)),
        "sniper" to Persona("xbot", floatArrayOf(0.7f, 1.0f, 0.72f)),
        "medic" to Persona("michelle", floatArrayOf(1.0f, 0.85f, 0.88f)),
        "pilot" to Persona("michelle", floatArrayOf(0.82f, 0.88f, 1.0f)),
        "robot" to Persona("robot"),
        "robot_buddy" to Persona("robot"),
        "robo" to Persona("robot"),
        "fox" to Persona("fox"),
        "animal" to Persona("fox"),
        "hero" to Persona("xbot"),
        "captain" to Persona("soldier"),
        "soldier_blue" to Persona("soldier", floatArrayOf(0.62f, 0.72f, 1.0f)),
        "soldier_red" to Persona("soldier", floatArrayOf(1.0f, 0.62f, 0.58f)),
        "giant" to Persona("robot", floatArrayOf(1.05f, 0.95f, 0.85f)),
    )

    fun persona(assetId: String): Persona =
        personaMap[assetId.lowercase()] ?: Persona("xbot")

    /** النموذج الافتراضي لأي نوع غير معروف. */
    fun modelFor(assetId: String, kind: String): String = when (kind) {
        "vehicle" -> "ferrari"
        "prop", "place", "environment" -> when {
            assetId.contains("city") -> "virtual-city"
            assetId.contains("tokyo") -> "littlest-tokyo"
            else -> "virtual-city"
        }
        else -> persona(assetId).modelId
    }

    /**
     * ترجمة اسم الحركة من الكتالوج إلى مقطع GLB متاح.
     * `available` = أسماء المقاطع الفعلية في النموذج — يُختار الأقرب ثم البديل ثم idle.
     */
    fun clipFor(anim: String, available: List<String>): String {
        if (available.isEmpty()) return anim
        if (available.contains(anim)) return anim
        val a = anim.lowercase()
        val aliases: List<String> = when {
            a.contains("walk") -> listOf("walk", "walking")
            a.contains("run") -> listOf("run", "running")
            a.contains("idle") || a.contains("stand") || a.contains("wait") -> listOf("idle", "standing")
            a.contains("sneak") -> listOf("sneak_pose", "sneak", "crouched", "walk")
            a.contains("crawl") -> listOf("sad_pose", "crouched", "sneak_pose", "walk")
            a.contains("jump") -> listOf("jump", "running", "run")
            a.contains("dodge") -> listOf("agree", "wave", "walk")
            a.contains("crouch") -> listOf("sad_pose", "crouched", "sneak_pose")
            a.contains("punch") || a.contains("attack") || a.contains("combat") -> listOf("punch", "agree", "wave")
            a.contains("wave") || a.contains("greet") -> listOf("wave", "agree")
            a.contains("agree") || a.contains("yes") -> listOf("agree", "nod", "idle")
            a.contains("shake") || a.contains("no") -> listOf("headShake", "idle")
            a.contains("dance") -> listOf("dance", "wave", "agree")
            a.contains("sit") -> listOf("sitting", "idle")
            a.contains("death") || a.contains("die") -> listOf("death", "sad_pose", "idle")
            a.contains("talk") || a.contains("speak") -> listOf("talk", "agree", "idle")
            a.contains("turn") -> listOf("walk", "idle")
            else -> listOf("idle")
        }
        for (name in aliases) {
            available.firstOrNull { it.lowercase() == name }?.let { return it }
        }
        available.firstOrNull { it.lowercase().contains(aliases.first()) }?.let { return it }
        return available.firstOrNull { it.contains("idle", true) } ?: available.first()
    }

    /** بيئات الكتالوج → (نموذج المكان، مقياس، إزاحة). */
    data class Environment(
        val modelId: String?,
        val scale: Float = 1f,
        val lighting: Int = 0,
        val background: String? = null,
    )

    fun environmentFor(envId: String): Environment = when {
        envId.contains("city") || envId == "city_plaza" -> Environment("virtual-city", 1f, 1, "[0.35,0.42,0.52]")
        envId.contains("tokyo") -> Environment("littlest-tokyo", 1f, 3, "[0.12,0.15,0.22]")
        envId.contains("desert") -> Environment(null, 1f, 2, "[0.72,0.6,0.38]")
        envId.contains("beach") || envId.contains("coast") || envId.contains("harbor") -> Environment(null, 1f, 1, "[0.32,0.62,0.72]")
        envId.contains("forest") || envId.contains("green") -> Environment(null, 1f, 1, "[0.24,0.42,0.26]")
        envId.contains("mountain") -> Environment(null, 1f, 1, "[0.5,0.62,0.75]")
        envId.contains("night") || envId.contains("war") || envId.contains("command") -> Environment(null, 1f, 3, "[0.05,0.065,0.09]")
        envId.contains("palace") -> Environment(null, 1f, 0, "[0.4,0.36,0.3]")
        envId.contains("studio") || envId.contains("stage") || envId.contains("theater") -> Environment(null, 1f, 0, "[0.05,0.065,0.09]")
        envId.contains("lab") || envId.contains("tech") -> Environment(null, 1f, 0, "[0.06,0.12,0.16]")
        envId.contains("industrial") || envId.contains("airbase") || envId.contains("airport") -> Environment(null, 1f, 1, "[0.3,0.34,0.4]")
        envId.contains("aleppo") || envId.contains("street") -> Environment(null, 1f, 2, "[0.45,0.36,0.28]")
        else -> Environment(null, 1f, 0, "[0.05,0.065,0.09]") // شبكة أرضية فقط
    }
}
