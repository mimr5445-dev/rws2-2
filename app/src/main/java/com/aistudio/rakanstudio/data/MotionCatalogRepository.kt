package com.aistudio.rakanstudio.data

import android.content.Context
import com.aistudio.rakanstudio.data.model.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.math.max

class MotionCatalogRepository(context: Context) {
    val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = false
    }

    private val rawBundle: CatalogBundle = context.assets.open("motion/catalog_and_presets.json")
        .bufferedReader(Charsets.UTF_8)
        .use { json.decodeFromString(CatalogBundle.serializer(), it.readText()) }

    val bundle: CatalogBundle = run {
        val extraEnvs = linkedMapOf(
            "city_block" to EnvironmentSpec(
                id = "city_block",
                name = "المدينة السينمائية 3D",
                en = "CINEMA CITY BLOCK",
                desc = "شارع رئيسي وأبراج مضاءة وأرصفة وأعمدة إنارة ونخيل وميدان وسط المدينة.",
                mood = "حضري / ليلي",
                time = "night",
                weather = "clear",
                indoor = false,
                swatch = listOf("#101D33", "#1E242E"),
            ),
            "theater_stage" to EnvironmentSpec(
                id = "theater_stage",
                name = "المسرح السينمائي 3D",
                en = "THEATER STAGE",
                desc = "خشبة مسرح مرتفعة بستائر حمراء وقوس إضاءة علوي وكشافات كهرمانية وسماوية وصفوف جمهور.",
                mood = "درامي / مسرحي",
                time = "night",
                weather = "clear",
                indoor = true,
                swatch = listOf("#131018", "#3B281E"),
            ),
        )
        val mergedEnvs = LinkedHashMap<String, EnvironmentSpec>().apply {
            putAll(extraEnvs)
            putAll(rawBundle.environments)
        }
        val flagshipPresets = buildFlagshipPresets(rawBundle)
        rawBundle.copy(
            environments = mergedEnvs,
            counts = rawBundle.counts.copy(environments = mergedEnvs.size),
            presets = flagshipPresets + rawBundle.presets,
        )
    }

    private fun buildFlagshipPresets(base: CatalogBundle): List<StudioPreset> {
        val heroId = if (base.characters.containsKey("rashid")) "rashid" else base.characters.keys.firstOrNull() ?: "zaid"
        val rivalId = if (base.characters.containsKey("tariq")) "tariq" else base.characters.keys.elementAtOrNull(1) ?: heroId
        val speakerId = if (base.characters.containsKey("layla")) "layla" else heroId
        val vehId = if (base.vehicles.containsKey("jeep")) "jeep" else base.vehicles.keys.firstOrNull() ?: "tank"

        val cityScenario = MotionScenario(
            format = "rakan.motion",
            version = 5,
            title = "ليلة في المدينة — مطاردة بالعرض البطيء",
            environment = "city_block",
            timeOfDay = "night",
            weather = "rain",
            duration = 20f,
            music = MusicSettings(track = "epic_tension", volume = 0.65f),
            cast = listOf(
                CastMember(id = "hero_1", asset = heroId, kind = "character", label = "البطل راشد", x = -5f, y = 0f, z = 2.5f, facing = 90f, emotion = "determined"),
                CastMember(id = "rival_1", asset = rivalId, kind = "character", label = "الخصم طارق", x = 5.5f, y = 0f, z = 1.5f, facing = -90f, emotion = "angry"),
                CastMember(id = "veh_1", asset = vehId, kind = "vehicle", label = "مركبة الاعتراض", x = -8.5f, y = 0f, z = -2.2f, facing = 90f),
            ),
            events = listOf(
                MotionEvent(id = "c1", t = 0f, type = "caption", text = "منتصف الليل — شارع المدينة الممطر", dur = 3.2f),
                MotionEvent(id = "c2", t = 0.4f, type = "move", actor = "hero_1", toX = 0.5f, toZ = 1.5f, speed = "run", dur = 4.2f, emotion = "determined"),
                MotionEvent(id = "c3", t = 1.0f, type = "vehicle_move", actor = "veh_1", toX = -1.5f, toZ = -2.2f, dur = 4.5f),
                MotionEvent(id = "c4", t = 4.8f, type = "action", actor = "hero_1", anim = "jump", dur = 2.2f, lookAt = "rival_1"),
                MotionEvent(id = "c5", t = 5.2f, type = "fire", actor = "hero_1", weapon = "rifle", targetX = 5.5f, targetZ = 1.5f, dur = 1.6f),
                MotionEvent(id = "c6", t = 6.0f, type = "vfx", effect = "explosion", x = 2.5f, z = 0.5f, dur = 3.2f, scale = 1.4f),
                MotionEvent(id = "c7", t = 5.2f, type = "caption", text = "لقطة العرض البطيء — 0.25x", dur = 4.5f),
                MotionEvent(id = "c8", t = 9.5f, type = "action", actor = "rival_1", anim = "fall", dur = 2.5f),
                MotionEvent(id = "c9", t = 12.2f, type = "action", actor = "hero_1", anim = "salute", dur = 3.0f),
                MotionEvent(id = "c10", t = 13.0f, type = "caption", text = "النهاية — تم تأمين القطاع", dur = 4.0f),
            ),
            shots = listOf(
                ShotDefinition(
                    id = "shot_city_1", title = "تأسيسية للشارع", start = 0f, duration = 4.8f,
                    transition = "fade", transitionDur = 0.8f,
                    camera = ShotCameraSettings(mode = "establishing", focalLength = 28f),
                    lighting = defaultLightsPreset("night"),
                    colorGrading = ColorGradeSettings(lut = "cold", temperature = -0.25f),
                    speed = 1f, speedCurve = "constant", aspectMask = "cinema_239", cameraMove = "dolly_in",
                ),
                ShotDefinition(
                    id = "shot_city_2", title = "ذروة العرض البطيء", start = 4.8f, duration = 6.0f,
                    transition = "cut",
                    camera = ShotCameraSettings(mode = "low_angle", target = "hero_1", focalLength = 42f, shake = 0.35f),
                    lighting = defaultLightsPreset("dramatic"),
                    colorGrading = ColorGradeSettings(lut = "cinematic", temperature = 0.15f),
                    speed = 0.25f, speedCurve = "dip_mid", aspectMask = "cinema_239", cameraMove = "orbit_360",
                ),
                ShotDefinition(
                    id = "shot_city_3", title = "ارتفاع كرين للختام", start = 10.8f, duration = 9.2f,
                    transition = "dissolve", transitionDur = 0.7f,
                    camera = ShotCameraSettings(mode = "crane_rise", target = "hero_1", focalLength = 35f),
                    lighting = defaultLightsPreset("night"),
                    colorGrading = ColorGradeSettings(lut = "cinematic"),
                    speed = 0.75f, speedCurve = "slow_in", aspectMask = "cinema_239", cameraMove = "crane_rise",
                ),
            ),
        )

        val stageScenario = MotionScenario(
            format = "rakan.motion",
            version = 5,
            title = "مونولوج المسرح الكبير",
            environment = "theater_stage",
            timeOfDay = "night",
            weather = "clear",
            duration = 18f,
            music = MusicSettings(track = "emotional_piano", volume = 0.55f),
            cast = listOf(
                CastMember(id = "lead_1", asset = speakerId, kind = "character", label = "الراوية ليلى", x = -4f, y = 0.8f, z = 0f, facing = 90f, emotion = "calm"),
                CastMember(id = "watch_1", asset = heroId, kind = "character", label = "الحارس", x = 4.5f, y = 0.8f, z = -1.5f, facing = -90f, emotion = "neutral"),
            ),
            events = listOf(
                MotionEvent(id = "s1", t = 0f, type = "caption", text = "أضواء المسرح — الفصل الأول", dur = 3.5f),
                MotionEvent(id = "s2", t = 0.5f, type = "move", actor = "lead_1", toX = 0f, toZ = 0.6f, speed = "walk", dur = 4.0f),
                MotionEvent(id = "s3", t = 4.8f, type = "action", actor = "lead_1", anim = "wave", dur = 2.6f),
                MotionEvent(id = "s4", t = 5.2f, type = "caption", text = "كل قصة عظيمة تبدأ بلحظة صمت واحدة…", dur = 4.2f),
                MotionEvent(id = "s5", t = 8.0f, type = "action", actor = "lead_1", anim = "point", dur = 3.0f),
                MotionEvent(id = "s6", t = 11.5f, type = "action", actor = "lead_1", anim = "celebrate", dur = 3.0f),
                MotionEvent(id = "s7", t = 12.0f, type = "caption", text = "مسرح راكان ثلاثي الأبعاد", dur = 4.5f),
            ),
            shots = listOf(
                ShotDefinition(
                    id = "shot_stage_1", title = "افتتاحية المسرح", start = 0f, duration = 6.0f,
                    transition = "fade", transitionDur = 1.0f,
                    camera = ShotCameraSettings(mode = "establishing", focalLength = 30f),
                    lighting = defaultLightsPreset("dramatic"),
                    colorGrading = ColorGradeSettings(lut = "warm", temperature = 0.25f),
                    speed = 1f, speedCurve = "constant", aspectMask = "cinema_239", cameraMove = "dolly_in",
                ),
                ShotDefinition(
                    id = "shot_stage_2", title = "قريبة درامية بطيئة", start = 6.0f, duration = 6.0f,
                    transition = "dissolve", transitionDur = 0.6f,
                    camera = ShotCameraSettings(mode = "close_up", target = "lead_1", focalLength = 58f),
                    lighting = defaultLightsPreset("backlight"),
                    colorGrading = ColorGradeSettings(lut = "cinematic"),
                    speed = 0.5f, speedCurve = "slow_in", aspectMask = "cinema_239", cameraMove = "orbit_360",
                ),
                ShotDefinition(
                    id = "shot_stage_3", title = "لقطة الختام العلوية", start = 12.0f, duration = 6.0f,
                    transition = "dissolve", transitionDur = 0.8f,
                    camera = ShotCameraSettings(mode = "crane_rise", focalLength = 35f),
                    lighting = defaultLightsPreset("studio"),
                    colorGrading = ColorGradeSettings(lut = "warm"),
                    speed = 1f, speedCurve = "constant", aspectMask = "cinema_239", cameraMove = "crane_rise",
                ),
            ),
        )

        return listOf(
            StudioPreset(
                id = "city_night_slowmo",
                studio = "cinematic",
                category = "cinematic",
                blurb = "مطاردة ليلية تحت المطر في مدينة 3D متكاملة مع انفجار وتبطيء زمني 0.25x وحركة كاميرا مدارية درامية.",
                scenario = cityScenario,
            ),
            StudioPreset(
                id = "theater_monologue",
                studio = "story",
                category = "cinematic",
                blurb = "عرض مسرحي سينمائي على خشبة مسرح مضاء بكشافات كهرمانية وسماوية وستائر مخملية وحركة كاميرا ناعمة.",
                scenario = stageScenario,
            ),
        )
    }

    private val weapons = setOf("rifle", "cannon", "missile", "rocket_salvo", "autocannon")
    private val moveSpeeds = setOf("walk", "run", "sneak", "crawl")

    fun presetsFor(studioId: String): List<StudioPreset> {
        val all = bundle.presets
        if (studioId == "free" || studioId == "storyboard") return all
        if (studioId == "cinematic") {
            val own = all.filter { it.category == "cinematic" || it.studio == "cinematic" }
            return own + all.filterNot { it in own }
        }
        if (studioId == "creator") {
            val own = all.filter { it.category == "creative" || it.studio == "creator" }
            return own + all.filterNot { it in own }
        }
        if (studioId == "documentary") {
            val own = all.filter { it.category == "documentary" || it.studio == "explainer" }
            return own + all.filterNot { it in own }
        }
        if (studioId == "geopolitical") {
            val own = all.filter { it.category == "military_history" || it.studio == "strategy" || it.studio == "history" }
            return own + all.filterNot { it in own }
        }
        val own = all.filter { it.studio == studioId }
        return own + all.filter { it.studio != studioId }
    }

    fun inferAssetKind(asset: String): String? = when {
        bundle.characters.containsKey(asset) -> "character"
        bundle.vehicles.containsKey(asset) -> "vehicle"
        bundle.props.containsKey(asset) -> "prop"
        else -> null
    }

    fun castName(member: CastMember): String {
        member.label?.takeIf { it.isNotBlank() }?.let { return it }
        return when (member.kind) {
            "character" -> bundle.characters[member.asset]?.name ?: member.asset
            "vehicle" -> bundle.vehicles[member.asset]?.name ?: member.asset
            else -> bundle.props[member.asset]?.name ?: member.asset
        }
    }

    fun defaultLightsPreset(preset: String = "studio"): ShotLightingConfig {
        val baseShadows = ShadowSettings(enabled = true, softShadows = true, resolution = 1024, bias = -0.0008f, intensity = 0.85f)
        val lights = when (preset) {
            "sunset" -> listOf(
                LightSpec("l_amb", "إضاءة محيطة", "ambient", true, "#705046", 4500, 0.5f),
                LightSpec("l_key", "شمس الغروب", "directional", true, "#FFAA5C", 3200, 2.3f, 11f, 7f, 8f, castShadow = true),
                LightSpec("l_rim", "حافة باردة", "directional", true, "#688CD0", 7600, 0.75f, -10f, 8f, -9f),
            )
            "night" -> listOf(
                LightSpec("l_amb", "إضاءة ليلية", "ambient", true, "#1D2B40", 7800, 0.45f),
                LightSpec("l_key", "ضوء القمر", "directional", true, "#90B4FF", 7200, 1.4f, -8f, 14f, 6f, castShadow = true),
                LightSpec("l_fill", "نقطة دافئة", "point", true, "#FFB46A", 3000, 1.6f, 2f, 4.5f, 3f),
            )
            "dramatic" -> listOf(
                LightSpec("l_amb", "أساس داكن", "ambient", true, "#181A24", 5800, 0.28f),
                LightSpec("l_spot", "كاشف رئيسي", "spot", true, "#FFCF8E", 3800, 2.6f, 5f, 9f, 6f, castShadow = true),
                LightSpec("l_rim", "ضوء خلفي أزرق", "spot", true, "#4DA2FF", 8200, 1.8f, -6f, 7f, -7f),
            )
            "backlight" -> listOf(
                LightSpec("l_amb", "محيط ناعم", "ambient", true, "#28303C", 5600, 0.35f),
                LightSpec("l_back", "إضاءة خلفية قوية", "spot", true, "#FFE1AD", 4200, 2.5f, 0f, 8f, -9f, castShadow = true),
                LightSpec("l_fill", "تعبئة أمامية", "point", true, "#90B0D8", 6500, 1.0f, 0f, 3.5f, 6f),
            )
            "rainy" -> listOf(
                LightSpec("l_amb", "سماء غائمة", "ambient", true, "#3D5066", 7600, 0.65f),
                LightSpec("l_key", "ضوء منتشر", "directional", true, "#B0C8DF", 7400, 1.4f, -4f, 12f, 7f, castShadow = true),
                LightSpec("l_neon", "انعكاس دافئ", "point", true, "#FF9A52", 2800, 1.4f, 4f, 4f, -2f),
            )
            "daylight" -> listOf(
                LightSpec("l_amb", "سماء النهار", "ambient", true, "#ADC9E6", 6200, 0.62f),
                LightSpec("l_sun", "الشمس الرئيسية", "directional", true, "#FFF6E5", 5600, 2.4f, 8f, 16f, 7f, castShadow = true),
                LightSpec("l_fill", "تعبئة جانبية", "directional", true, "#FFD8A8", 4800, 0.55f, -8f, 6f, 6f),
            )
            else -> listOf(
                LightSpec("l_amb", "محيط الاستوديو", "ambient", true, "#323846", 5500, 0.45f),
                LightSpec("l_key", "المفتاح (Key)", "directional", true, "#FFF0D6", 4800, 2.0f, 8f, 12f, 8f, castShadow = true),
                LightSpec("l_fill", "التعبئة (Fill)", "point", true, "#8AB8E8", 6800, 1.4f, -7f, 5f, 6f),
                LightSpec("l_rim", "الحافة (Rim)", "spot", true, "#FFBD78", 3600, 1.8f, 0f, 8f, -9f),
            )
        }
        return ShotLightingConfig(preset = preset, lights = lights, shadows = baseShadows)
    }

    fun defaultLayers(): List<LayerSpec> = listOf(
        LayerSpec(id = "lyr_titles", name = "طبقة النصوص والعناوين", kind = "titles", visible = true, order = 6, titleColor = "#F3EFE8"),
        LayerSpec(id = "lyr_post", name = "المؤثرات اللاحقة (Post)", kind = "post", visible = true, order = 5),
        LayerSpec(id = "lyr_adj", name = "طبقة معالجة الألوان", kind = "adjustment", visible = true, order = 4),
        LayerSpec(id = "lyr_vfx", name = "طبقة المؤثرات البصرية (VFX)", kind = "vfx", visible = true, order = 3),
        LayerSpec(id = "lyr_chars", name = "طبقة الشخصيات والآليات", kind = "characters", visible = true, order = 2),
        LayerSpec(id = "lyr_props", name = "طبقة الأجسام والديكور", kind = "props", visible = true, order = 1),
        LayerSpec(id = "lyr_backdrop", name = "الخلفية والإطار السينمائي", kind = "backdrop", visible = false, opacity = 0.45f, order = 0, backdropColorA = "#141A24", backdropColorB = "#07090D"),
    )

    fun createDefaultShot(index: Int, start: Float, duration: Float, camMode: String = "establishing", target: String? = null): ShotDefinition =
        ShotDefinition(
            id = "shot_${index + 1}",
            title = "اللقطة ${index + 1}",
            start = start,
            duration = max(1.5f, duration),
            transition = "cut",
            transitionDur = 0.4f,
            camera = ShotCameraSettings(mode = camMode, target = target, focalLength = 38f, shake = 0f),
            lighting = defaultLightsPreset("studio"),
            colorGrading = ColorGradeSettings(),
            postProcessing = PostProcessSettings(),
            layers = defaultLayers(),
        )

    fun deriveShotsFromScenario(s: MotionScenario): List<ShotDefinition> {
        val existing = s.shots
        if (!existing.isNullOrEmpty()) {
            return existing.map { sh ->
                sh.copy(layers = sh.layers.ifEmpty { defaultLayers() })
            }
        }
        val camEvs = s.events.filter { it.type == "camera" }.sortedBy { it.t }
        if (camEvs.isEmpty()) {
            return listOf(createDefaultShot(0, 0f, s.duration, "establishing", s.cast.firstOrNull()?.id))
        }
        return camEvs.mapIndexed { idx, ev ->
            val nextT = camEvs.getOrNull(idx + 1)?.t ?: s.duration
            createDefaultShot(idx, ev.t, max(1.5f, nextT - ev.t), ev.mode ?: "establishing", ev.target ?: s.cast.firstOrNull()?.id)
        }
    }

    fun normalizeToStudioProject(s: MotionScenario): MotionScenario = s.copy(
        version = 5,
        shots = deriveShotsFromScenario(s),
        cameraKeys = s.cameraKeys ?: emptyList(),
        audioClips = s.audioClips ?: emptyList(),
        settings = s.settings ?: ProjectSettings(loopEnd = s.duration),
    )

    fun validateMotionScenario(raw: String): ValidationResult {
        if (raw.length > 900_000) {
            return ValidationResult.Invalid("حجم ملف السيناريو يتجاوز 900 كيلوبايت.")
        }
        return try {
            val root = json.parseToJsonElement(raw) as? JsonObject
                ?: return ValidationResult.Invalid("الملف ليس كائن JSON صالحًا.")
            val format = root["format"]?.jsonPrimitive?.content
            val version = root["version"]?.jsonPrimitive?.content?.toIntOrNull()
            if (format != "rakan.motion" || (version != 4 && version != 5)) {
                return ValidationResult.Invalid("يجب أن يحتوي الملف على \"format\": \"rakan.motion\" و \"version\": 4 أو 5.")
            }
            val parsed = json.decodeFromString(MotionScenario.serializer(), raw)
            val title = parsed.title.trim()
            if (title.isEmpty() || title.length > 140) {
                return ValidationResult.Invalid("أدخل عنوانًا للمشهد بين حرف و140 حرفًا.")
            }
            if (!bundle.environments.containsKey(parsed.environment)) {
                return ValidationResult.Invalid("البيئة \"${parsed.environment}\" غير موجودة في المكتبة.")
            }
            if (parsed.duration < 2f || parsed.duration > 300f) {
                return ValidationResult.Invalid("المدة duration يجب أن تكون بين 2 و300 ثانية.")
            }
            if (!bundle.musicTracks.containsKey(parsed.music.track)) {
                return ValidationResult.Invalid("المسار الموسيقي \"${parsed.music.track}\" غير معرّف.")
            }
            if (parsed.timeOfDay != null && !bundle.timesOfDay.containsKey(parsed.timeOfDay)) {
                return ValidationResult.Invalid("وقت اليوم \"${parsed.timeOfDay}\" غير معرّف.")
            }
            if (parsed.weather != null && !bundle.weathers.containsKey(parsed.weather)) {
                return ValidationResult.Invalid("الطقس \"${parsed.weather}\" غير معرّف.")
            }
            if (parsed.cast.isEmpty() || parsed.cast.size > 32) {
                return ValidationResult.Invalid("يجب أن يحتوي cast على شخصية أو آلية واحدة على الأقل (حتى 32).")
            }
            val castIds = mutableSetOf<String>()
            val fixedCast = mutableListOf<CastMember>()
            parsed.cast.forEachIndexed { i, member ->
                val id = member.id.trim()
                val kind = inferAssetKind(member.asset)
                if (id.isEmpty() || !castIds.add(id)) {
                    return ValidationResult.Invalid("عنصر الطاقم رقم ${i + 1}: معرّف مفقود أو مكرر.")
                }
                if (kind == null) {
                    return ValidationResult.Invalid("الأصل \"${member.asset}\" غير موجود في المكتبة.")
                }
                if (abs(member.x) > 25f || abs(member.z) > 25f) {
                    return ValidationResult.Invalid("إحداثيات \"$id\" خارج حدود الخشبة (-25 إلى 25).")
                }
                if (member.emotion != null && !bundle.emotions.containsKey(member.emotion)) {
                    return ValidationResult.Invalid("الشعور \"${member.emotion}\" غير معرّف.")
                }
                fixedCast.add(member.copy(id = id, kind = kind))
            }
            if (parsed.events.size > 500) {
                return ValidationResult.Invalid("مصفوفة events تتجاوز 500 حدث.")
            }
            val fixedEvents = mutableListOf<MotionEvent>()
            parsed.events.forEachIndexed { i, ev ->
                val at = "الحدث #${i + 1}"
                if (ev.t < 0f || ev.t > parsed.duration) {
                    return ValidationResult.Invalid("$at: التوقيت t يجب أن يكون بين 0 و${parsed.duration}.")
                }
                when (ev.type) {
                    "move" -> {
                        if (ev.actor == null || ev.actor !in castIds) return ValidationResult.Invalid("$at: الممثل غير موجود في cast.")
                        val spd = ev.speed ?: "walk"
                        if (spd !in moveSpeeds) return ValidationResult.Invalid("$at: السرعة يجب أن تكون walk أو run أو sneak أو crawl.")
                    }
                    "action" -> {
                        if (ev.actor == null || ev.actor !in castIds) return ValidationResult.Invalid("$at: الممثل غير موجود.")
                        if (ev.anim == null || !bundle.animations.containsKey(ev.anim)) return ValidationResult.Invalid("$at: الحركة \"${ev.anim}\" غير موجودة.")
                    }
                    "vehicle_move" -> {
                        if (ev.actor == null || ev.actor !in castIds) return ValidationResult.Invalid("$at: الآلية غير موجودة.")
                    }
                    "fire" -> {
                        if (ev.actor == null || ev.actor !in castIds) return ValidationResult.Invalid("$at: مطلق النار غير موجود.")
                        if (ev.weapon != null && ev.weapon !in weapons) return ValidationResult.Invalid("$at: سلاح غير معرّف.")
                    }
                    "vfx" -> {
                        val eff = ev.effect ?: "explosion"
                        if (!bundle.vfxEffects.containsKey(eff)) return ValidationResult.Invalid("$at: مؤثر غير معرّف \"$eff\".")
                    }
                    "camera" -> {
                        val mode = ev.mode ?: "establishing"
                        if (!bundle.cameras.containsKey(mode)) return ValidationResult.Invalid("$at: وضعية الكاميرا \"$mode\" غير معرّفة.")
                    }
                    "music" -> {
                        val tr = ev.track ?: "silence"
                        if (!bundle.musicTracks.containsKey(tr)) return ValidationResult.Invalid("$at: مسار صوت غير معرّف.")
                    }
                    "caption" -> { /* valid */ }
                    else -> return ValidationResult.Invalid("$at: نوع الحدث \"${ev.type}\" غير معروف.")
                }
                fixedEvents.add(ev.copy(id = ev.id ?: "ev_${i}_${ev.t}"))
            }
            // Check raw events array exists
            if (root["events"] !is JsonArray) {
                return ValidationResult.Invalid("مصفوفة events غير صالحة.")
            }
            val normalized = normalizeToStudioProject(
                parsed.copy(
                    title = title,
                    cast = fixedCast,
                    events = fixedEvents.sortedBy { it.t },
                ),
            )
            ValidationResult.Valid(normalized)
        } catch (_: Exception) {
            ValidationResult.Invalid("صيغة JSON غير صحيحة — راجع الأقواس والفواصل وعلامات الاقتباس.")
        }
    }

    fun encodeScenario(scenario: MotionScenario): String =
        json.encodeToString(MotionScenario.serializer(), scenario)

    fun buildMotionDirectorGuide(sampleJson: String): String {
        val envs = bundle.environments.values.joinToString("\n") {
            "- `${it.id}` — ${it.name} (${it.mood}${if (it.indoor) "، داخلية" else ""}): ${it.desc}"
        }
        val chars = bundle.characters.values.joinToString("\n") {
            "- `${it.id}` — ${it.name}، ${it.role} [${bundle.characterGroups[it.group] ?: it.group}]: ${it.sidecar}"
        }
        val vehicles = bundle.vehicles.values.joinToString("\n") {
            "- `${it.id}` — ${it.name}، ${it.role}${if (it.flying) " (تطير)" else ""}${if (it.armed) " (سلاح: ${it.defaultWeapon})" else ""}: ${it.sidecar}"
        }
        val props = bundle.props.values.joinToString("\n") {
            "- `${it.id}` — ${it.name}${if (it.destructible) " (يتحطم)" else ""}: ${it.sidecar}"
        }
        val anims = bundle.animations.values.joinToString("\n") {
            "- `${it.id}` — ${it.name} [${bundle.animCategories[it.category] ?: it.category}]: ${it.desc}"
        }
        val emotions = bundle.emotions.values.joinToString("\n") { "- `${it.id}` — ${it.name}: ${it.desc}" }
        val cameras = bundle.cameras.values.joinToString("\n") { "- `${it.id}` — ${it.name}: ${it.desc}" }
        val music = bundle.musicTracks.values.joinToString("\n") { "- `${it.id}` — ${it.name}: ${it.sidecar}" }
        val vfx = bundle.vfxEffects.values.joinToString("\n") { "- `${it.id}` — ${it.name}: ${it.desc}" }

        return """
# دليل المخرج الموازي — Rakan Studios v${bundle.version}

## تعليمات للنموذج المخرج
أنت لا تبرمج محركًا ولا ترسم شيئًا. كل الشخصيات والآليات والحركات والكاميرات والأصوات مثبّتة مسبقًا في التطبيق.
مهمتك الوحيدة: تحويل القصة إلى ملف JSON بصيغة `rakan.motion` (version 4 أو 5) بتوقيت متسلسل. يُلصق في تبويب «السيناريو» فيتحرك المشهد كاملًا.

## قواعد لا تُكسر
1. أعد JSON صالحًا فقط. لا تخترع معرّفًا غير موجود في هذا الدليل.
2. الأرض: `x` و `z` بين -14 و14. `facing` بالدرجات (0 = نحو الكاميرا، 90 = يمين الشاشة).
3. لا تضع كل الأحداث عند `t: 0`. رتّبها: دخول ← وصول ← فعل ← ردّ فعل ← صمت.
4. الشخصية لا تنفّذ حركتين في اللحظة نفسها. اترك للحركة مدتها `dur` قبل التالية.
5. الأصوات تُزامَن تلقائيًا. أنت تختار الموسيقى ولحظات الصمت فقط.

## البيئات (`environment`)
$envs

## الشخصيات (`cast`)
$chars

## الآليات والطائرات
$vehicles

## الأجسام
$props

## الحركات (`anim`)
$anims

## المشاعر (`emotion`)
$emotions

## الكاميرات (`mode`)
$cameras

## الموسيقى والأجواء (`track`)
$music

## المؤثرات (`effect`)
$vfx

## أنواع الأحداث في `events`
- مشي/ركض: `{ "t": 0.5, "type": "move", "actor": "rashid_1", "toX": 0, "toZ": 1, "speed": "run", "dur": 3, "emotion": "angry" }`
- حركة: `{ "t": 3.6, "type": "action", "actor": "rashid_1", "anim": "punch", "dur": 1, "emotion": "angry", "lookAt": "tariq_1" }`
- تحريك آلية: `{ "t": 4, "type": "vehicle_move", "actor": "tank_1", "toX": 3.5, "toZ": -1, "dur": 3.5 }`
- إطلاق: `{ "t": 7.5, "type": "fire", "actor": "tank_1", "weapon": "cannon", "targetX": -3, "targetZ": -1.5, "dur": 1.3 }`
- مؤثر: `{ "t": 9, "type": "vfx", "effect": "explosion", "x": -2.5, "z": 0.5 }`
- كاميرا: `{ "t": 0, "type": "camera", "mode": "establishing", "target": "rashid_1", "dur": 4 }`
- موسيقى: `{ "t": 11, "type": "music", "track": "silence", "volume": 0.5, "fade": 1.2 }`
- نص: `{ "t": 1, "type": "caption", "text": "…", "dur": 3 }`

## مثال كامل يعمل
```json
$sampleJson
```
        """.trimIndent()
    }
}
