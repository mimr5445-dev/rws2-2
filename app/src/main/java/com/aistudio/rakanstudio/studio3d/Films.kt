package com.aistudio.rakanstudio.studio3d

import com.aistudio.rakanstudio.data.model.CastMember
import com.aistudio.rakanstudio.data.model.MotionEvent
import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.data.model.MusicSettings
import com.aistudio.rakanstudio.data.model.ShotCameraSettings
import com.aistudio.rakanstudio.data.model.ShotDefinition

/**
 * أفلام الاستوديو — بيانات سينمائية خالصة تُشغَّل عبر المحرك الأصلي (rakan3d)
 * ونفس خط الإنتاج (SceneEvaluator → ScenarioPresenter) المستخدم في الاستوديو.
 *
 * الأفلام = سيناريوهات: طاقم + أحداث + لقطات. أي إضافة فيلم = إضافة بيانات فقط.
 */
object Films {

    /** معركة الغرفة — الجنود الصغار يدافعون عن الغرفة أمام العملاق. */
    val bedroomBattle: MotionScenario = MotionScenario(
        title = "معركة الغرفة",
        environment = "city_block",
        timeOfDay = "night",
        duration = 42f,
        music = MusicSettings(track = "epic_tension", volume = 0.5f),
        cast = listOf(
            CastMember(id = "blue", asset = "soldier_blue", kind = "character", label = "الجندي الأزرق", x = -2.2f, z = 1.2f, facing = 20f),
            CastMember(id = "red", asset = "soldier_red", kind = "character", label = "الجندي الأحمر", x = 2.4f, z = -1.4f, facing = -140f),
            CastMember(id = "giant", asset = "giant", kind = "character", label = "العملاق", x = 0.2f, z = -6.5f, facing = 0f, scale = 2.1f),
        ),
        events = listOf(
            MotionEvent(t = 0f, type = "action", actor = "blue", anim = "idle", emotion = "alert"),
            MotionEvent(t = 0f, type = "action", actor = "red", anim = "idle", emotion = "alert"),
            MotionEvent(t = 0f, type = "action", actor = "giant", anim = "idle"),
            MotionEvent(t = 3f, type = "move", actor = "giant", toX = 0.2f, toZ = -3.2f, speed = "walk", dur = 6f),
            MotionEvent(t = 5f, type = "action", actor = "blue", anim = "sneak"),
            MotionEvent(t = 5.5f, type = "move", actor = "blue", toX = -1.1f, toZ = 0.2f, speed = "walk", dur = 3f),
            MotionEvent(t = 7f, type = "action", actor = "red", anim = "walk"),
            MotionEvent(t = 7.2f, type = "move", actor = "red", toX = 1.4f, toZ = -0.4f, speed = "walk", dur = 3f),
            MotionEvent(t = 11f, type = "action", actor = "giant", anim = "punch"),
            MotionEvent(t = 11f, type = "action", actor = "blue", anim = "dodge"),
            MotionEvent(t = 13f, type = "action", actor = "red", anim = "run"),
            MotionEvent(t = 13.2f, type = "move", actor = "red", toX = 3.2f, toZ = -3.4f, speed = "run", dur = 2.5f),
            MotionEvent(t = 16f, type = "action", actor = "blue", anim = "run"),
            MotionEvent(t = 16.2f, type = "move", actor = "blue", toX = -3.4f, toZ = -2.2f, speed = "run", dur = 2.5f),
            MotionEvent(t = 20f, type = "action", actor = "giant", anim = "walk"),
            MotionEvent(t = 20.2f, type = "move", actor = "giant", toX = -1.2f, toZ = -2.0f, speed = "walk", dur = 5f),
            MotionEvent(t = 26f, type = "action", actor = "blue", anim = "attack"),
            MotionEvent(t = 26f, type = "action", actor = "red", anim = "attack"),
            MotionEvent(t = 27f, type = "action", actor = "giant", anim = "death", emotion = "pain"),
            MotionEvent(t = 31f, type = "action", actor = "blue", anim = "agree"),
            MotionEvent(t = 31f, type = "action", actor = "red", anim = "wave"),
            MotionEvent(t = 35f, type = "action", actor = "blue", anim = "idle"),
            MotionEvent(t = 35f, type = "action", actor = "red", anim = "idle"),
        ),
        shots = listOf(
            ShotDefinition(id = "s1", title = "تأسيس الغرفة", start = 0f, duration = 6f, camera = ShotCameraSettings(mode = "establishing"), cameraMove = "crane_rise"),
            ShotDefinition(id = "s2", title = "العملاق يقترب", start = 6f, duration = 7f, camera = ShotCameraSettings(mode = "low_angle", target = "giant"), cameraMove = "dolly_in"),
            ShotDefinition(id = "s3", title = "الكمين", start = 13f, duration = 7f, camera = ShotCameraSettings(mode = "medium", target = "blue"), cameraMove = "handheld"),
            ShotDefinition(id = "s4", title = "المواجهة", start = 20f, duration = 7f, camera = ShotCameraSettings(mode = "wide"), cameraMove = "orbit_360"),
            ShotDefinition(id = "s5", title = "الضربة", start = 27f, duration = 6f, camera = ShotCameraSettings(mode = "close_up", target = "giant"), cameraMove = "static"),
            ShotDefinition(id = "s6", title = "النصر", start = 33f, duration = 9f, camera = ShotCameraSettings(mode = "medium"), cameraMove = "crane_rise"),
        ),
    )

    /** آخر جندي — البطل يقاوم وحده حتى النهاية. */
    val lastSoldier: MotionScenario = MotionScenario(
        title = "آخر جندي",
        environment = "city_block",
        timeOfDay = "sunset",
        duration = 48f,
        music = MusicSettings(track = "epic_tension", volume = 0.55f),
        cast = listOf(
            CastMember(id = "hero", asset = "fares", kind = "character", label = "آخر جندي", x = 0f, z = 2.5f, facing = 180f),
            CastMember(id = "drone1", asset = "robot", kind = "character", label = "روبوت 1", x = -4.5f, z = -6f, facing = 0f),
            CastMember(id = "drone2", asset = "robot", kind = "character", label = "روبوت 2", x = 4.5f, z = -6.5f, facing = 0f),
            CastMember(id = "drone3", asset = "robot", kind = "character", label = "روبوت 3", x = 0f, z = -9f, facing = 0f),
        ),
        events = listOf(
            MotionEvent(t = 0f, type = "action", actor = "hero", anim = "idle", emotion = "determined"),
            MotionEvent(t = 2f, type = "move", actor = "drone1", toX = -3.2f, toZ = -3.8f, speed = "walk", dur = 7f),
            MotionEvent(t = 2f, type = "move", actor = "drone2", toX = 3.4f, toZ = -4.2f, speed = "walk", dur = 7f),
            MotionEvent(t = 2.5f, type = "move", actor = "drone3", toX = 0.4f, toZ = -6.2f, speed = "walk", dur = 7f),
            MotionEvent(t = 6f, type = "action", actor = "hero", anim = "crouch", emotion = "alert"),
            MotionEvent(t = 10f, type = "action", actor = "hero", anim = "attack"),
            MotionEvent(t = 11f, type = "action", actor = "drone1", anim = "dodge"),
            MotionEvent(t = 13f, type = "action", actor = "hero", anim = "run"),
            MotionEvent(t = 13.2f, type = "move", actor = "hero", toX = -2.2f, toZ = 0.8f, speed = "run", dur = 2f),
            MotionEvent(t = 16f, type = "action", actor = "hero", anim = "attack"),
            MotionEvent(t = 17f, type = "action", actor = "drone2", anim = "death"),
            MotionEvent(t = 20f, type = "move", actor = "drone3", toX = -0.8f, toZ = -2.6f, speed = "run", dur = 4f),
            MotionEvent(t = 21f, type = "action", actor = "hero", anim = "dodge"),
            MotionEvent(t = 24f, type = "action", actor = "hero", anim = "attack"),
            MotionEvent(t = 25f, type = "action", actor = "drone3", anim = "death"),
            MotionEvent(t = 28f, type = "action", actor = "drone1", anim = "run"),
            MotionEvent(t = 28.2f, type = "move", actor = "drone1", toX = -1.6f, toZ = -1.2f, speed = "run", dur = 3f),
            MotionEvent(t = 32f, type = "action", actor = "hero", anim = "attack"),
            MotionEvent(t = 33f, type = "action", actor = "drone1", anim = "death"),
            MotionEvent(t = 36f, type = "action", actor = "hero", anim = "idle", emotion = "sad"),
            MotionEvent(t = 40f, type = "action", actor = "hero", anim = "agree", emotion = "determined"),
        ),
        shots = listOf(
            ShotDefinition(id = "s1", title = "المدينة المحتلة", start = 0f, duration = 7f, camera = ShotCameraSettings(mode = "establishing"), cameraMove = "drone_top"),
            ShotDefinition(id = "s2", title = "الروبوتات تتقدم", start = 7f, duration = 7f, camera = ShotCameraSettings(mode = "low_angle", target = "drone3"), cameraMove = "dolly_in"),
            ShotDefinition(id = "s3", title = "البطل", start = 14f, duration = 6f, camera = ShotCameraSettings(mode = "close_up", target = "hero"), cameraMove = "handheld"),
            ShotDefinition(id = "s4", title = "المعركة", start = 20f, duration = 8f, camera = ShotCameraSettings(mode = "wide"), cameraMove = "orbit_360"),
            ShotDefinition(id = "s5", title = "المواجهة الأخيرة", start = 28f, duration = 8f, camera = ShotCameraSettings(mode = "medium", target = "hero"), cameraMove = "tracking"),
            ShotDefinition(id = "s6", title = "الغروب", start = 36f, duration = 12f, camera = ShotCameraSettings(mode = "establishing"), cameraMove = "crane_rise"),
        ),
    )
}
