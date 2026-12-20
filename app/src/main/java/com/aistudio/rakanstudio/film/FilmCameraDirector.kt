package com.aistudio.rakanstudio.film

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Directs all 24 cinematic camera shots across the 5 dramatic acts (0..7199 frames / 05:00 min).
 * Mixes ultra-wide establishing shots, macro 85mm close-ups, dolly tracks, under-bed pushes,
 * overhead tactical reveals, and controlled explosion camera shake.
 */
class FilmCameraDirector {

    val shots: List<FilmCameraShot> = listOf(
        // === ACT 1: DISCOVERY (00:00 – 01:00 | Frames 0–1439) ===
        FilmCameraShot("s01_room_wide", FilmAct.ACT_1_DISCOVERY, "افتتاحية الغرفة العملاقة", 0, 359, 24, "Crane Wide", Triple(148f, 146f, 198f), Triple(-12f, 22f, -18f)),
        FilmCameraShot("s02_rug_descent", FilmAct.ACT_1_DISCOVERY, "نزول نحو السجادة", 360, 671, 35, "Dolly Down", Triple(82f, 68f, 132f), Triple(-16f, 10f, 12f)),
        FilmCameraShot("s03_red_macro", FilmAct.ACT_1_DISCOVERY, "ماكرو الفريق الأحمر", 672, 959, 85, "Macro Track", Triple(-42f, 10.5f, 52f), Triple(-64f, 6.5f, 34f)),
        FilmCameraShot("s04_blue_reveal", FilmAct.ACT_1_DISCOVERY, "كشف الفريق الأزرق", 960, 1223, 50, "Slider Lateral", Triple(118f, 18f, -52f), Triple(82f, 7f, -20f)),
        FilmCameraShot("s05_standoff", FilmAct.ACT_1_DISCOVERY, "التوتر قبل الاشتباك", 1224, 1439, 35, "Low Tension", Triple(-12f, 11f, 88f), Triple(12f, 6f, 8f)),

        // === ACT 2: ENGAGEMENT BEGINS (01:00 – 02:00 | Frames 1440–2879) ===
        FilmCameraShot("s06_red_ots", FilmAct.ACT_2_ENGAGEMENT, "خلف كتف كشاف الأحمر", 1440, 1751, 50, "Over-Shoulder", Triple(-36f, 11f, 16f), Triple(24f, 6f, -6f)),
        FilmCameraShot("s07_blue_counter", FilmAct.ACT_2_ENGAGEMENT, "رد الفعل من الفريق الأزرق", 1752, 2039, 50, "Reverse Angle", Triple(62f, 12f, -26f), Triple(-18f, 6f, 10f)),
        FilmCameraShot("s08_pencil_low", FilmAct.ACT_2_ENGAGEMENT, "زاوية منخفضة خلف القلم", 2040, 2327, 28, "Ultra Low Macro", Triple(4f, 4.2f, 36f), Triple(-14f, 7f, 6f)),
        FilmCameraShot("s09_mug_clash", FilmAct.ACT_2_ENGAGEMENT, "اشتباك بجانب الكوب والكتب", 2328, 2591, 50, "Dolly Push", Triple(-28f, 14f, 62f), Triple(-20f, 6f, 18f)),
        FilmCameraShot("s10_charger_blast", FilmAct.ACT_2_ENGAGEMENT, "انفجار عند الشاحن", 2592, 2879, 35, "Action Track", Triple(6f, 19f, 64f), Triple(26f, 6f, 22f)),

        // === ACT 3: ESCALATION (02:00 – 03:00 | Frames 2880–4319) ===
        FilmCameraShot("s11_under_bed_entry", FilmAct.ACT_3_ESCALATION, "الدخول أسفل السرير العملاق", 2880, 3239, 28, "Tracking Push", Triple(22f, 15f, -4f), Triple(-68f, 8f, -54f)),
        FilmCameraShot("s12_bed_legs", FilmAct.ACT_3_ESCALATION, "قتال بين أرجل السرير", 3240, 3599, 35, "Lateral Glide", Triple(-12f, 12f, -108f), Triple(-62f, 7f, -48f)),
        FilmCameraShot("s13_underbed_blast", FilmAct.ACT_3_ESCALATION, "انفجار وشرارات تحت السرير", 3600, 3863, 40, "Whip Push", Triple(-16f, 14f, -34f), Triple(-84f, 6f, -64f)),
        FilmCameraShot("s14_desk_papers", FilmAct.ACT_3_ESCALATION, "معركة الأوراق والكتب المتطايرة", 3864, 4127, 35, "Crane Low", Triple(18f, 28f, 52f), Triple(-24f, 10f, -10f)),
        FilmCameraShot("s15_shoebox_front", FilmAct.ACT_3_ESCALATION, "مواجهة جدار العلبة الكرتونية", 4128, 4319, 50, "Tracking", Triple(42f, 16f, 64f), Triple(74f, 7f, 26f)),

        // === ACT 4: TURNING POINT (03:00 – 04:00 | Frames 4320–5759) ===
        FilmCameraShot("s16_red_retreat", FilmAct.ACT_4_TURNING_POINT, "إصابة الكشاف وبدء الإخلاء", 4320, 4631, 65, "Macro Follow", Triple(-26f, 11f, 38f), Triple(-22f, 6f, 16f)),
        FilmCameraShot("s17_medic_drag", FilmAct.ACT_4_TURNING_POINT, "إخلاء المصاب خلف الكتب", 4632, 4919, 55, "Side Track", Triple(-48f, 10f, 52f), Triple(-44f, 5f, 24f)),
        FilmCameraShot("s18_overhead_map", FilmAct.ACT_4_TURNING_POINT, "لقطة علوية لتوزيع المعركة", 4920, 5207, 24, "Overhead God-Eye", Triple(0f, 178f, 44f), Triple(0f, 2f, 2f)),
        FilmCameraShot("s19_captain_rally", FilmAct.ACT_4_TURNING_POINT, "إعادة تنظيم القائد الأحمر", 5208, 5447, 70, "Hero Low Angle", Triple(-42f, 8.5f, 32f), Triple(-24f, 8f, 12f)),
        FilmCameraShot("s20_turning_blast", FilmAct.ACT_4_TURNING_POINT, "انفجار التحول الحاسم", 5448, 5759, 35, "Dramatic Push", Triple(44f, 26f, 58f), Triple(6f, 6f, 4f)),

        // === ACT 5: FINAL CLIMAX & ENDING (04:00 – 05:00 | Frames 5760–7199) ===
        FilmCameraShot("s21_duel_intro", FilmAct.ACT_5_CLIMAX, "مواجهة القائدين المباشرة", 5760, 6047, 50, "Hero Two-Shot", Triple(4f, 9.5f, 48f), Triple(5f, 6.5f, 12f)),
        FilmCameraShot("s22_duel_orbit", FilmAct.ACT_5_CLIMAX, "دوران تصاعدي حول المبارزة", 6048, 6455, 50, "360 Orbit", Triple(38f, 16f, 22f), Triple(6f, 6.5f, 13f)),
        FilmCameraShot("s23_climax_blast", FilmAct.ACT_5_CLIMAX, "انفجار الذروة السينمائي", 6456, 6767, 32, "Impact Pullback", Triple(22f, 18f, 68f), Triple(8f, 8f, 12f)),
        FilmCameraShot("s24_finale_wide", FilmAct.ACT_5_CLIMAX, "تراجع كاشف وخاتمة مستقرة", 6768, 7199, 26, "Slow Crane Exit", Triple(118f, 108f, 162f), Triple(4f, 12f, 4f)),
    )

    fun evaluate(
        frameIndex: Int,
        timeSec: Float,
        soldiers: List<SoldierState>,
        explosions: List<ExplosionEvent>,
    ): FilmCameraState {
        val shot = shots.firstOrNull { frameIndex in it.startFrame..it.endFrame } ?: shots.last()
        val u = ((frameIndex - shot.startFrame).toFloat() / (shot.endFrame - shot.startFrame).coerceAtLeast(1)).coerceIn(0f, 1f)
        val s = FilmRng.smoothstep(u)

        val redCmd = soldiers.firstOrNull { it.spec.id == "red_cmd" }
        val blueCmd = soldiers.firstOrNull { it.spec.id == "blue_cmd" }
        val redScout = soldiers.firstOrNull { it.spec.id == "red_scout" }

        // Dynamic camera choreography per shot
        val (baseCam, baseLook) = when (shot.id) {
            "s01_room_wide" -> Triple(
                FilmRng.lerp(168f, 118f, s),
                FilmRng.lerp(168f, 110f, s),
                FilmRng.lerp(208f, 162f, s),
            ) to Triple(-10f, 22f, -18f)

            "s02_rug_descent" -> Triple(
                FilmRng.lerp(105f, 38f, s),
                FilmRng.lerp(82f, 24f, s),
                FilmRng.lerp(144f, 84f, s),
            ) to Triple(-18f, 8f, 10f)

            "s03_red_macro" -> {
                val tx = redCmd?.x ?: -60f
                val tz = redCmd?.z ?: 34f
                Triple(tx + 18f, 10.2f + sin(s * PI.toFloat()) * 2.5f, tz + 18f) to Triple(tx, 6.2f, tz)
            }

            "s04_blue_reveal" -> {
                val tx = blueCmd?.x ?: 82f
                val tz = blueCmd?.z ?: -20f
                Triple(tx + 34f - s * 16f, 18f, tz - 34f + s * 18f) to Triple(tx, 6.5f, tz)
            }

            "s05_standoff" -> Triple(
                FilmRng.lerp(-24f, 18f, s),
                11.5f,
                FilmRng.lerp(94f, 76f, s),
            ) to Triple(6f, 6.5f, 6f)

            "s06_red_ots" -> {
                val tx = redScout?.x ?: -16f
                val tz = redScout?.z ?: 8f
                Triple(tx - 16f, 11.5f, tz + 12f) to Triple(tx + 44f, 6f, tz - 10f)
            }

            "s07_blue_counter" -> {
                val tx = blueCmd?.x ?: 46f
                val tz = blueCmd?.z ?: -6f
                Triple(tx + 22f, 12.5f, tz - 18f) to Triple(tx - 46f, 6f, tz + 16f)
            }

            "s08_pencil_low" -> Triple(
                FilmRng.lerp(14f, -12f, s),
                4.4f,
                FilmRng.lerp(36f, 28f, s),
            ) to Triple(4f, 7.2f, 2f)

            "s11_under_bed_entry" -> Triple(
                FilmRng.lerp(28f, -16f, s),
                FilmRng.lerp(18f, 12f, s),
                FilmRng.lerp(12f, -34f, s),
            ) to Triple(-76f, 7.5f, -54f)

            "s12_bed_legs" -> Triple(
                FilmRng.lerp(-4f, -36f, s),
                11.5f,
                FilmRng.lerp(-116f, -92f, s),
            ) to Triple(-62f, 7f, -48f)

            "s14_desk_papers" -> Triple(
                FilmRng.lerp(32f, -16f, s),
                FilmRng.lerp(34f, 22f, s),
                FilmRng.lerp(66f, 44f, s),
            ) to Triple(-18f, 10f, -10f)

            "s16_red_retreat" -> {
                val tx = redScout?.x ?: -18f
                val tz = redScout?.z ?: 16f
                Triple(tx + 12f, 10.5f, tz + 26f) to Triple(tx, 5.5f, tz)
            }

            "s17_medic_drag" -> {
                val tx = redScout?.x ?: -38f
                val tz = redScout?.z ?: 24f
                Triple(tx - 6f, 11.5f, tz + 28f) to Triple(tx, 5.5f, tz)
            }

            "s18_overhead_map" -> Triple(
                sin(s * PI.toFloat()) * 22f,
                FilmRng.lerp(188f, 152f, s),
                FilmRng.lerp(56f, 24f, s),
            ) to Triple(0f, 2f, 0f)

            "s19_captain_rally" -> {
                val tx = redCmd?.x ?: -28f
                val tz = redCmd?.z ?: 16f
                Triple(tx - 18f, 8.2f, tz + 18f) to Triple(tx + 6f, 7.8f, tz - 2f)
            }

            "s21_duel_intro" -> {
                val cx = ((redCmd?.x ?: 0f) + (blueCmd?.x ?: 12f)) * 0.5f
                val cz = ((redCmd?.z ?: 12f) + (blueCmd?.z ?: 12f)) * 0.5f
                Triple(cx + FilmRng.lerp(-10f, 12f, s), 9.6f, cz + 38f - s * 8f) to Triple(cx, 6.8f, cz)
            }

            "s22_duel_orbit" -> {
                val cx = ((redCmd?.x ?: 2f) + (blueCmd?.x ?: 12f)) * 0.5f
                val cz = ((redCmd?.z ?: 13f) + (blueCmd?.z ?: 13f)) * 0.5f
                val ang = s * PI.toFloat() * 1.45f + 0.4f
                val rad = FilmRng.lerp(38f, 27f, s)
                Triple(cx + cos(ang) * rad, 14f + sin(s * PI.toFloat()) * 5f, cz + sin(ang) * rad) to Triple(cx, 6.8f, cz)
            }

            "s23_climax_blast" -> Triple(
                FilmRng.lerp(20f, 44f, s),
                FilmRng.lerp(16f, 34f, s),
                FilmRng.lerp(56f, 92f, s),
            ) to Triple(8f, 8f, 12f)

            "s24_finale_wide" -> Triple(
                FilmRng.lerp(46f, 142f, s),
                FilmRng.lerp(34f, 134f, s),
                FilmRng.lerp(88f, 188f, s),
            ) to Triple(FilmRng.lerp(6f, 0f, s), FilmRng.lerp(7f, 16f, s), FilmRng.lerp(12f, -12f, s))

            else -> {
                val k = shot.keyCamPos
                val l = shot.keyLookAt
                Triple(k.first + sin(s * PI.toFloat()) * 8f, k.second, k.third - s * 10f) to l
            }
        }

        // Convert 35mm-equivalent focal length into vertical FOV (degrees)
        val fovDeg = (2.0 * kotlin.math.atan(12.0 / shot.focalMm.toDouble()) * 180.0 / PI).toFloat()
            .coerceIn(22f, 68f)

        // Subtle macro Depth-of-Field blur strength scales with lens telephoto compression
        val dofBlur = when {
            shot.focalMm >= 70 -> 0.58f
            shot.focalMm >= 50 -> 0.34f
            else -> 0.14f
        }

        // Controlled camera shake driven deterministically by explosions
        var shakeMag = 0f
        for (ex in explosions) {
            val dt = timeSec - ex.timeSec
            if (dt >= 0f && dt < 1.35f) {
                shakeMag += ex.intensity * exp(-dt * 4.2f) * 3.8f
            }
        }
        val shakeX = sin(timeSec * 57f + frameIndex * 0.7f) * shakeMag
        val shakeY = cos(timeSec * 63f + frameIndex * 1.1f) * shakeMag * 0.75f

        return FilmCameraState(
            shot = shot,
            posX = baseCam.first + shakeX,
            posY = (baseCam.second + shakeY).coerceAtLeast(2.8f),
            posZ = baseCam.third,
            lookX = baseLook.first,
            lookY = baseLook.second,
            lookZ = baseLook.third,
            fovDeg = fovDeg,
            dofBlur = dofBlur,
            shakeX = shakeX,
            shakeY = shakeY,
            focusWorldX = baseLook.first,
            focusWorldY = baseLook.second,
            focusWorldZ = baseLook.third,
        )
    }
}
