package com.aistudio.rakanstudio.lastsoldier

import com.aistudio.rakanstudio.film.Faction
import com.aistudio.rakanstudio.film.FilmRng
import com.aistudio.rakanstudio.film.SoldierPose
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * Fully stateless, deterministic director timeline for THE LAST SOLDIER (0..2159 frames @ 24 FPS = 90.0s exact).
 * Requesting frame 1500 always yields identical transforms, hand articulation, lighting, VFX, and camera state.
 */
class LastSoldierTimeline {

    private val rugY = 0.7f

    // Controlled clash event timestamps inside Shot 03 (15.0s .. 25.0s)
    data class ClashBeat(
        val timeSec: Float,
        val shooterFaction: Faction,
        val sx: Float, val sy: Float, val sz: Float,
        val ex: Float, val ey: Float, val ez: Float,
        val hasImpactBoom: Boolean,
    )

    val clashBeats: List<ClashBeat> = listOf(
        ClashBeat(15.8f, Faction.RED, -36f, 6.4f, 22f, 26f, 6.0f, -6f, false),
        ClashBeat(16.6f, Faction.BLUE, 24f, 6.2f, -4f, -30f, 5.8f, 18f, false),
        ClashBeat(17.5f, Faction.RED, -24f, 6.4f, 16f, 18f, 6.2f, 2f, true),
        ClashBeat(18.7f, Faction.BLUE, 18f, 6.2f, -8f, -18f, 5.5f, 10f, false),
        ClashBeat(19.6f, Faction.RED, -16f, 6.4f, 12f, 16f, 5.8f, 6f, true),
        ClashBeat(21.1f, Faction.BLUE, 14f, 6.1f, 6f, -12f, 5.6f, 14f, false),
        ClashBeat(22.4f, Faction.RED, -12f, 6.2f, 14f, 12f, 5.9f, 10f, true),
    )

    // Giant human footsteps timestamps during Shot 07 & early Shot 08 (50.0s .. 60.5s)
    val footstepTimesSec: FloatArray = floatArrayOf(50.8f, 52.6f, 54.4f, 56.2f, 57.9f, 59.4f)

    fun evaluateFrame(rawFrameIndex: Int): LastSoldierFrameState {
        val f = rawFrameIndex.coerceIn(0, LastSoldierSpecs.TOTAL_FRAMES - 1)
        val t = f.toFloat() / LastSoldierSpecs.FPS.toFloat()
        val shot = LastSoldierShot.forFrame(f)
        val localT = ((f - shot.startFrame).toFloat() / (shot.frameCount - 1).coerceAtLeast(1)).coerceIn(0f, 1f)

        // Subtle deterministic floor vibration from approaching human footsteps
        var vibration = 0f
        for (st in footstepTimesSec) {
            val dt = t - st
            if (dt in 0f..0.85f) {
                vibration += exp(-dt * 6.5f) * sin(dt * 42f) * 0.65f
            }
        }
        for (cb in clashBeats) {
            if (cb.hasImpactBoom) {
                val dt = t - cb.timeSec
                if (dt in 0f..0.6f) vibration += exp(-dt * 9f) * sin(dt * 55f) * 0.35f
            }
        }

        val giantHand = evaluateGiantHand(t, shot, localT)
        val soldiers = evaluateSoldiers(t, shot, localT, giantHand)
        val toyBox = ToyBoxState(
            visible = f >= LastSoldierShot.SHOT_09_REVELATION.startFrame - 8,
            revealGlow01 = smoothRange(t, 65.5f, 71.0f),
        )
        val vfx = evaluateVfx(t, shot, vibration)
        val lighting = evaluateLighting(t, shot, localT, giantHand, vfx)
        val camera = evaluateCamera(t, shot, localT, soldiers, giantHand, vibration)

        // Exact opening fade from darkness & closing fade to black
        val fadeIn = (1f - (t / 1.85f)).coerceIn(0f, 1f)
        val fadeOut = smoothRange(t, 86.2f, 89.8f)
        val fadeBlack = max(fadeIn * fadeIn, fadeOut)

        return LastSoldierFrameState(
            frameIndex = f,
            timeSec = t,
            shot = shot,
            soldiers = soldiers,
            giantHand = giantHand,
            toyBox = toyBox,
            vfx = vfx,
            camera = camera,
            lighting = lighting,
            fadeBlack01 = fadeBlack,
        )
    }

    private fun evaluateGiantHand(t: Float, shot: LastSoldierShot, localT: Float): GiantHandState {
        // Room shadow encroaches starting Shot 07 (50s..59s) and stays softly under hand in Shot 08
        val shadowAlpha = when {
            t < 50.0f -> 0f
            t < 59.0f -> smoothRange(t, 50.5f, 58.6f) * 0.72f
            t < 66.0f -> FilmRng.lerp(0.72f, 0.25f, smoothRange(t, 59.0f, 65.5f))
            else -> 0f
        }
        val shadowSweep = smoothRange(t, 50.2f, 58.8f)
        val shadowX = FilmRng.lerp(-58f, 10f, shadowSweep)
        val shadowZ = FilmRng.lerp(-42f, 16f, shadowSweep)
        val shadowR = FilmRng.lerp(24f, 68f, shadowSweep)

        // Hand visible during Shot 08 (59.0..66.0) and lowering into Toy Box in Shot 09 (66.0..74.0)
        if (t < 58.8f || t > 74.2f) {
            return GiantHandState(
                visible = false,
                palmX = 28f, palmY = 72f, palmZ = 28f,
                pitchDeg = 0f, yawDeg = 0f, rollDeg = 0f,
                gripOpen01 = 1f,
                roomShadowVisible = shadowAlpha > 0.01f,
                roomShadowX = shadowX, roomShadowZ = shadowZ,
                roomShadowRadius = shadowR, roomShadowAlpha = shadowAlpha,
            )
        }

        val boxX = LastSoldierSpecs.TOY_BOX_X
        val boxZ = LastSoldierSpecs.TOY_BOX_Z
        val boxTopY = LastSoldierSpecs.TOY_BOX_DISPLAY_Y + 6.5f

        val (px, py, pz, pitch, yaw, roll, grip) = when {
            // Descent into battlefield (58.8 .. 61.8)
            t < 61.8f -> {
                val u = FilmRng.smoothstep((t - 58.8f) / 3.0f)
                FloatArray7(
                    FilmRng.lerp(36f, 2f, u),
                    FilmRng.lerp(66f, 7.6f, u),
                    FilmRng.lerp(40f, 16f, u),
                    FilmRng.lerp(-35f, -12f, u),
                    FilmRng.lerp(48f, 14f, u),
                    FilmRng.lerp(-18f, 4f, u),
                    FilmRng.lerp(0.95f, 0.72f, u),
                )
            }
            // Gently cradles both soldiers (61.8 .. 63.3)
            t < 63.3f -> {
                val u = FilmRng.smoothstep((t - 61.8f) / 1.5f)
                FloatArray7(
                    2f,
                    FilmRng.lerp(7.6f, 6.8f, u),
                    16f,
                    -12f,
                    14f,
                    FilmRng.lerp(4f, 0f, u),
                    FilmRng.lerp(0.72f, 0.14f, u),
                )
            }
            // Lifts both soldiers upward out of battlefield (63.3 .. 66.0)
            t < 66.0f -> {
                val u = FilmRng.smoothstep((t - 63.3f) / 2.7f)
                FloatArray7(
                    FilmRng.lerp(2f, 42f, u),
                    FilmRng.lerp(6.8f, 46f, u),
                    FilmRng.lerp(16f, 54f, u),
                    FilmRng.lerp(-12f, -4f, u),
                    FilmRng.lerp(14f, -18f, u),
                    0f,
                    0.12f,
                )
            }
            // Carries them smoothly over the toy box and sets them down (66.0 .. 70.6)
            t < 70.6f -> {
                val u = FilmRng.smoothstep((t - 66.0f) / 4.6f)
                val arcY = sin(u * PI.toFloat()) * 14f
                FloatArray7(
                    FilmRng.lerp(42f, boxX, u),
                    FilmRng.lerp(46f, boxTopY, u) + arcY,
                    FilmRng.lerp(54f, boxZ, u),
                    FilmRng.lerp(-4f, -10f, u),
                    FilmRng.lerp(-18f, -32f, u),
                    FilmRng.lerp(0f, -6f, u),
                    FilmRng.lerp(0.12f, 0.55f, smoothRange(t, 69.2f, 70.6f)),
                )
            }
            // Opens gently and withdraws out of frame (70.6 .. 74.2)
            else -> {
                val u = FilmRng.smoothstep((t - 70.6f) / 3.6f)
                FloatArray7(
                    FilmRng.lerp(boxX, boxX + 46f, u),
                    FilmRng.lerp(boxTopY, boxTopY + 58f, u),
                    FilmRng.lerp(boxZ, boxZ + 28f, u),
                    FilmRng.lerp(-10f, -34f, u),
                    FilmRng.lerp(-32f, -52f, u),
                    FilmRng.lerp(-6f, -18f, u),
                    FilmRng.lerp(0.55f, 1f, u),
                )
            }
        }

        return GiantHandState(
            visible = true,
            palmX = px, palmY = py, palmZ = pz,
            pitchDeg = pitch, yawDeg = yaw, rollDeg = roll,
            gripOpen01 = grip,
            roomShadowVisible = shadowAlpha > 0.01f,
            roomShadowX = shadowX, roomShadowZ = shadowZ,
            roomShadowRadius = shadowR, roomShadowAlpha = shadowAlpha,
        )
    }

    private fun evaluateSoldiers(
        t: Float,
        shot: LastSoldierShot,
        localT: Float,
        hand: GiantHandState,
    ): List<HeroSoldierState> {
        val list = ArrayList<HeroSoldierState>(6)

        val breathRed = sin(t * 2.15f) * 1.4f
        val breathBlue = sin(t * 1.85f + 1.1f) * 1.6f

        // === RED SOLDIER (Principal Character A, ~10cm matte weathered dark crimson) ===
        var rx: Float; var ry = rugY; var rz: Float; var rYaw: Float
        var rWeaponVis = true; var rWeaponRaise = 0.35f; var rReach = 0f; var rLookUp = 0f
        var rCarried = 0f; var rStatus = "استطلاع"
        var rPose = SoldierPose()
        var rFire = 0f

        when {
            t < 7.0f -> { // Shot 01: emerges quietly far left-center among carpet fibers
                rx = FilmRng.lerp(-58f, -52f, t / 7f)
                rz = FilmRng.lerp(28f, 24f, t / 7f)
                rYaw = 66f
                rStatus = "انتظار هادئ"
                rPose = crouchAlertPose(breathRed, t)
            }
            t < 15.0f -> { // Shot 02: runs parallel to camera between books & pencils
                val u = (t - 7f) / 8f
                rx = FilmRng.lerp(-52f, -18f, u)
                rz = FilmRng.lerp(24f, 18f, u) + sin(u * PI.toFloat()) * 4f
                rYaw = 78f
                rStatus = "ركض وسط الألياف"
                rPose = runPose(t * 9.2f, breathRed)
                rWeaponRaise = 0.45f
            }
            t < 25.0f -> { // Shot 03: controlled tactical clash
                val u = (t - 15f) / 10f
                rx = FilmRng.lerp(-18f, -10f, FilmRng.smoothstep(u))
                rz = FilmRng.lerp(18f, 14f, u)
                rYaw = 86f
                rStatus = "اشتباك مضبوط"
                rFire = activeFireAt(t, Faction.RED)
                rWeaponRaise = 0.92f
                rPose = aimPose(breathRed, rFire, crouching = u in 0.25f..0.55f)
            }
            t < 33.0f -> { // Shot 04: walks slowly through silent aftermath toward injured Blue
                val u = (t - 25f) / 8f
                rx = FilmRng.lerp(-10f, -2.5f, FilmRng.smoothstep(u))
                rz = FilmRng.lerp(14f, 16.5f, u)
                rYaw = FilmRng.lerp(86f, 94f, u)
                rWeaponRaise = FilmRng.lerp(0.55f, 0.22f, u)
                rStatus = "مسير في الصمت"
                rPose = walkPose(t * 4.2f, breathRed, cautious = true)
            }
            t < 42.0f -> { // Shot 05: discovers injured Blue, raises rifle, hesitates!
                val u = (t - 33f) / 9f
                rx = -2.5f; rz = 16.5f; rYaw = 92f
                val raise = smoothRange(u, 0.14f, 0.42f)
                val hesitateTremble = if (u in 0.42f..0.95f) sin(t * 14f) * 1.6f else 0f
                val beginLower = smoothRange(u, 0.72f, 1.0f)
                rWeaponRaise = (raise * (1f - beginLower * 0.45f)).coerceIn(0f, 1f)
                rStatus = if (u < 0.4f) "رصد الجندي الأزرق" else "تردد إنساني"
                rPose = aimPose(breathRed, 0f, crouching = false).copy(
                    headPitch = 14f * smoothRange(u, 0.2f, 0.6f),
                    headYaw = hesitateTremble,
                    rightShoulderPitch = FilmRng.lerp(-42f, -68f, rWeaponRaise) + hesitateTremble * 0.8f,
                    leftShoulderPitch = FilmRng.lerp(-28f, -52f, rWeaponRaise),
                    torsoPitch = 6f + 4f * beginLower,
                )
            }
            t < 50.0f -> { // Shot 06: lowers weapon, kneels, reaches out to help Blue
                val u = (t - 42f) / 8f
                val kneel = smoothRange(u, 0.08f, 0.45f)
                val reach = smoothRange(u, 0.28f, 0.75f)
                rx = FilmRng.lerp(-2.5f, -0.5f, kneel)
                rz = 16.5f; rYaw = 92f
                rWeaponRaise = (0.5f * (1f - smoothRange(u, 0f, 0.28f))).coerceIn(0f, 1f)
                rReach = reach
                rStatus = "مدّ يد المساعدة"
                rPose = SoldierPose(
                    pelvisY = -1.6f * kneel,
                    torsoPitch = 18f * kneel + 6f * reach,
                    headPitch = 14f * kneel + breathRed * 0.4f,
                    leftShoulderPitch = -18f * (1f - reach) - 72f * reach,
                    leftShoulderRoll = -10f * reach,
                    leftElbowPitch = -14f * reach,
                    rightShoulderPitch = 12f * kneel,
                    rightElbowPitch = -22f,
                    leftHipPitch = -48f * kneel,
                    leftKneePitch = 68f * kneel,
                    rightHipPitch = -26f * kneel,
                    rightKneePitch = 44f * kneel,
                )
            }
            t < 59.0f -> { // Shot 07: vibration hits, both look upward into growing shadow
                val u = (t - 50f) / 9f
                val rise = smoothRange(u, 0.1f, 0.5f)
                val lookUp = smoothRange(u, 0.18f, 0.78f)
                rx = -0.5f; rz = 16.5f; rYaw = FilmRng.lerp(92f, 64f, u * 0.5f)
                rLookUp = lookUp
                rWeaponRaise = 0f
                rReach = (1f - rise * 0.65f).coerceIn(0f, 1f)
                rStatus = "الالتفات للظل العملاق"
                rPose = SoldierPose(
                    pelvisY = FilmRng.lerp(-1.6f, -0.4f, rise),
                    torsoPitch = FilmRng.lerp(16f, -12f, lookUp) + breathRed * 0.5f,
                    headPitch = FilmRng.lerp(12f, -48f, lookUp),
                    headYaw = sin(t * 1.1f) * 8f,
                    leftShoulderPitch = FilmRng.lerp(-70f, -24f, rise),
                    leftElbowPitch = -18f,
                    rightShoulderPitch = 6f - 18f * lookUp,
                    rightElbowPitch = -26f,
                    leftHipPitch = FilmRng.lerp(-42f, -10f, rise),
                    leftKneePitch = FilmRng.lerp(62f, 18f, rise),
                    rightHipPitch = FilmRng.lerp(-22f, -8f, rise),
                    rightKneePitch = FilmRng.lerp(40f, 14f, rise),
                )
            }
            t < 70.6f -> { // Shot 08 & early Shot 09: gently lifted inside giant human hand!
                rCarried = if (t >= 62.6f) 1f else 0f
                if (t < 62.6f) {
                    rx = -0.5f; ry = rugY; rz = 16.5f; rYaw = 64f
                    rLookUp = 1f
                    rStatus = "اقتراب اليد العملاقة"
                    rPose = lookUpStillPose(breathRed)
                } else {
                    rx = hand.palmX - 2.6f
                    ry = hand.palmY - 2.2f
                    rz = hand.palmZ - 1.1f
                    rYaw = hand.yawDeg + 18f
                    rLookUp = 0.5f
                    rWeaponRaise = 0f
                    rStatus = "محمول باليد البشرية"
                    rPose = carriedPose(breathRed * 0.4f)
                }
            }
            else -> { // Late Shot 09 & Shot 10: placed side by side inside Toy Storage Box!
                rx = LastSoldierSpecs.TOY_BOX_X - 3.8f
                ry = LastSoldierSpecs.TOY_BOX_DISPLAY_Y
                rz = LastSoldierSpecs.TOY_BOX_Z + 1.2f
                rYaw = -22f
                rWeaponRaise = 0f
                rWeaponVis = false // final reveal: peaceful side-by-side figure
                rStatus = "الإطار الأخير · معاً"
                rPose = quietStandingPose(0f) // completely still as toys in final shot
            }
        }

        // === BLUE SOLDIER (Principal Character B, ~10cm matte weathered dark navy, injured) ===
        var bx: Float; var by = rugY; var bz: Float; var bYaw: Float
        var bInjured = t >= 22.0f
        var bWeaponVis = t < 24.5f
        var bReach = 0f; var bLookUp = 0f; var bCarried = 0f; var bStatus = "موقف دفاعي"
        var bPose = SoldierPose()
        var bFire = 0f

        when {
            t < 15.0f -> { // Off-center defensive position waiting in shadow behind book
                bx = 16f; bz = 14f; bYaw = -98f
                bStatus = "تربّص دفاعي"
                bPose = crouchAlertPose(breathBlue, t + 1.7f)
            }
            t < 22.0f -> { // Shot 03: active tactical clash
                val u = (t - 15f) / 7f
                bx = FilmRng.lerp(16f, 8.5f, u)
                bz = FilmRng.lerp(14f, 16.2f, u)
                bYaw = -94f
                bFire = activeFireAt(t, Faction.BLUE)
                bStatus = "مواجهة متبادلة"
                bPose = aimPose(breathBlue, bFire, crouching = true)
            }
            t < 25.0f -> { // Takes non-graphic impact and collapses against carpet near book
                val u = FilmRng.smoothstep((t - 22.0f) / 2.2f)
                bx = FilmRng.lerp(8.5f, 6.2f, u)
                bz = 16.2f; bYaw = -94f
                bInjured = true
                bStatus = "إصابة وسقوط"
                bPose = injuredSeatedPose(u, breathBlue)
            }
            t < 42.0f -> { // Shot 04-05: slumped injured on floor, weakly breathing
                bx = 6.2f; bz = 16.2f; bYaw = -94f
                bInjured = true
                bStatus = "مصاب ينتظر مصيره"
                bPose = injuredSeatedPose(1f, breathBlue).copy(
                    headYaw = if (t > 34f) FilmRng.lerp(16f, -12f, smoothRange(t, 34f, 38f)) else 12f,
                    headPitch = if (t > 34f) FilmRng.lerp(22f, -12f, smoothRange(t, 34f, 38f)) else 20f,
                )
            }
            t < 50.0f -> { // Shot 06: slowly accepts Red's hand and lifts arm!
                val u = (t - 42f) / 8f
                val accept = smoothRange(u, 0.35f, 0.85f)
                bx = FilmRng.lerp(6.2f, 4.6f, accept)
                bz = 16.2f; bYaw = -92f
                bInjured = true
                bReach = accept
                bStatus = "قبول المساعدة"
                bPose = injuredSeatedPose(1f - accept * 0.42f, breathBlue).copy(
                    rightShoulderPitch = FilmRng.lerp(-18f, -74f, accept),
                    rightElbowPitch = FilmRng.lerp(-32f, -10f, accept),
                    headPitch = FilmRng.lerp(14f, -8f, accept),
                )
            }
            t < 59.0f -> { // Shot 07: steadied by Red, looking upward at giant shadow
                val lookUp = smoothRange(t, 51.5f, 56.5f)
                bx = 4.6f; bz = 16.2f; bYaw = FilmRng.lerp(-92f, -68f, (t - 50f) / 9f)
                bInjured = true
                bLookUp = lookUp
                bStatus = "النظر نحو السقف"
                bPose = lookUpStillPose(breathBlue).copy(
                    pelvisY = -1.2f,
                    torsoRoll = -8f,
                    leftShoulderPitch = -14f,
                    leftElbowPitch = -36f,
                )
            }
            t < 70.6f -> { // Shot 08 & early Shot 09: cradled right beside Red in giant hand!
                bCarried = if (t >= 62.6f) 1f else 0f
                bInjured = true
                if (t < 62.6f) {
                    bx = 4.6f; by = rugY; bz = 16.2f; bYaw = -68f
                    bLookUp = 1f
                    bStatus = "مع الجندي الأحمر"
                    bPose = lookUpStillPose(breathBlue).copy(pelvisY = -1.2f, torsoRoll = -8f)
                } else {
                    bx = hand.palmX + 2.6f
                    by = hand.palmY - 2.2f
                    bz = hand.palmZ + 1.0f
                    bYaw = hand.yawDeg - 18f
                    bLookUp = 0.5f
                    bStatus = "محمول باليد البشرية"
                    bPose = carriedPose(breathBlue * 0.4f).copy(torsoRoll = -6f)
                }
            }
            else -> { // Late Shot 09 & Shot 10: stands side by side with Red inside Toy Storage Box!
                bx = LastSoldierSpecs.TOY_BOX_X + 3.8f
                by = LastSoldierSpecs.TOY_BOX_DISPLAY_Y
                bz = LastSoldierSpecs.TOY_BOX_Z - 1.2f
                bYaw = 18f
                bInjured = true
                bWeaponVis = false
                bStatus = "الإطار الأخير · معاً"
                bPose = quietStandingPose(1f)
            }
        }

        // Matte, weathered military palette (low plastic shine for documentary realism!)
        list.add(
            HeroSoldierState(
                id = "hero_red",
                labelAr = "الجندي الأحمر",
                faction = Faction.RED,
                isPrincipal = true,
                x = rx, y = ry, z = rz, yawDeg = rYaw, heightCm = 10f,
                uniformRgb = 0x7A2A2D, // weathered dark crimson
                gearRgb = 0x3A2D28,
                skinRgb = 0xC69A7B,
                accentRgb = 0xA83A3E,
                injured = false,
                pose = rPose,
                statusLabelAr = rStatus,
                weaponVisible = rWeaponVis,
                weaponRaise01 = rWeaponRaise,
                reach01 = rReach,
                lookUp01 = rLookUp,
                carriedByHand01 = rCarried,
                shadowAlpha = if (rCarried > 0.5f) 0.12f else 0.55f,
                firingIntensity = rFire,
            ),
        )
        list.add(
            HeroSoldierState(
                id = "hero_blue",
                labelAr = "الجندي الأزرق",
                faction = Faction.BLUE,
                isPrincipal = true,
                x = bx, y = by, z = bz, yawDeg = bYaw, heightCm = 10f,
                uniformRgb = 0x263E59, // weathered dark slate-blue
                gearRgb = 0x252B33,
                skinRgb = 0xBFA085,
                accentRgb = 0x4A7298,
                injured = bInjured,
                pose = bPose,
                statusLabelAr = bStatus,
                weaponVisible = bWeaponVis,
                weaponRaise01 = if (bFire > 0f) 0.85f else 0.25f,
                reach01 = bReach,
                lookUp01 = bLookUp,
                carriedByHand01 = bCarried,
                shadowAlpha = if (bCarried > 0.5f) 0.12f else 0.55f,
                firingIntensity = bFire,
            ),
        )

        // Subtle secondary faction silhouettes visible only during Shots 02–03 (then gone/far in aftermath)
        if (t in 13.0f..25.5f) {
            val u = ((t - 13.0f) / 12.5f).coerceIn(0f, 1f)
            list.add(
                HeroSoldierState(
                    id = "sec_red_1", labelAr = "مقاتل أحمر", faction = Faction.RED, isPrincipal = false,
                    x = FilmRng.lerp(-44f, -34f, u), y = rugY, z = -4f + u * 6f, yawDeg = 82f, heightCm = 9.8f,
                    uniformRgb = 0x6A2528, gearRgb = 0x332824, skinRgb = 0xBC9274, accentRgb = 0x8F3438,
                    injured = false, pose = crouchAlertPose(breathRed, t + 0.6f), statusLabelAr = "تغطية",
                    weaponVisible = true, weaponRaise01 = 0.7f, reach01 = 0f, lookUp01 = 0f, carriedByHand01 = 0f, shadowAlpha = 0.45f,
                ),
            )
            list.add(
                HeroSoldierState(
                    id = "sec_blue_1", labelAr = "مقاتل أزرق", faction = Faction.BLUE, isPrincipal = false,
                    x = FilmRng.lerp(32f, 44f, u), y = rugY, z = -10f - u * 4f, yawDeg = -108f, heightCm = 9.8f,
                    uniformRgb = 0x22364C, gearRgb = 0x1F252C, skinRgb = 0xB8987D, accentRgb = 0x3F6182,
                    injured = false, pose = runPose(t * 7.8f + 1.4f, breathBlue), statusLabelAr = "انسحاب",
                    weaponVisible = true, weaponRaise01 = 0.4f, reach01 = 0f, lookUp01 = 0f, carriedByHand01 = 0f, shadowAlpha = 0.45f,
                ),
            )
        }
        return list
    }

    private fun evaluateVfx(t: Float, shot: LastSoldierShot, vibration: Float): LastSoldierVfxState {
        val dust = ArrayList<LastSoldierDustMote>(42)
        val warmth = smoothRange(t, 64.0f, 71.0f)

        // Atmospheric floating dust motes (richer in window light and during Shot 07 falling dust)
        val dustFallBoost = if (t in 50.0f..61.0f) 1f else 0f
        for (i in 0 until 32) {
            val seed = i * 71 + 19
            val baseX = FilmRng.range(seed, -55f, 155f)
            val baseZ = FilmRng.range(seed + 1, -45f, 145f)
            val fallRate = if (dustFallBoost > 0f && i % 2 == 0) 14f else 1.8f
            val y = ((FilmRng.range(seed + 2, 4f, 68f) - t * fallRate) % 66f + 66f) % 66f + 2f
            val sway = sin(t * (0.4f + FilmRng.hash(seed + 3) * 0.6f) + i) * 3.5f
            dust.add(
                LastSoldierDustMote(
                    x = baseX + sway,
                    y = y,
                    z = baseZ + cos(t * 0.35f + i) * 2.5f,
                    radius = FilmRng.range(seed + 4, 0.28f, 0.62f) * (1f + dustFallBoost * 0.35f),
                    alpha = FilmRng.range(seed + 5, 0.14f, 0.36f) * (1f + warmth * 0.45f + dustFallBoost * 0.4f),
                    warm01 = warmth,
                ),
            )
        }

        // Restrained battle tracers, flashes & smoke plumes during Shot 03
        val flashes = ArrayList<LastSoldierFlash>(4)
        val tracers = ArrayList<LastSoldierTracer>(4)
        val smoke = ArrayList<LastSoldierSmoke>(14)

        for ((idx, cb) in clashBeats.withIndex()) {
            val dt = t - cb.timeSec
            if (dt in 0f..0.22f) {
                val a = (1f - dt / 0.22f)
                flashes.add(LastSoldierFlash(cb.sx, cb.sy, cb.sz, a * 0.9f, warm = cb.shooterFaction == Faction.RED))
                tracers.add(LastSoldierTracer(cb.sx, cb.sy, cb.sz, cb.ex, cb.ey, cb.ez, cb.shooterFaction, a))
            }
            if (cb.hasImpactBoom && dt in 0f..0.42f) {
                val a = (1f - dt / 0.42f)
                flashes.add(LastSoldierFlash(cb.ex, cb.ey, cb.ez, a * 1.15f, warm = true))
            }
            if (cb.hasImpactBoom && dt in 0f..6.5f) {
                for (p in 0 until 3) {
                    val u = (dt / 6.5f).coerceIn(0f, 1f)
                    val s = idx * 41 + p * 17
                    smoke.add(
                        LastSoldierSmoke(
                            x = cb.ex + FilmRng.signed(s) * (2f + u * 8f),
                            y = 1.6f + u * (10f + p * 3f),
                            z = cb.ez + FilmRng.signed(s + 1) * (2f + u * 7f),
                            radius = 2.6f + u * (7.5f + p * 2f),
                            alpha = (1f - u) * 0.26f,
                            shade = FilmRng.lerp(0.28f, 0.56f, u),
                        ),
                    )
                }
            }
        }

        // Gentle lingering haze puffs in Shot 04 (aftermath silence)
        if (t in 24f..36f) {
            val fade = (1f - ((t - 24f) / 12f)).coerceIn(0f, 1f)
            for (i in 0 until 3) {
                smoke.add(
                    LastSoldierSmoke(
                        x = -4f + i * 11f + sin(t * 0.2f + i) * 3f,
                        y = 4f + i * 2.2f,
                        z = 12f - i * 4f,
                        radius = 7f + i * 2.4f,
                        alpha = 0.14f * fade,
                        shade = 0.46f,
                    ),
                )
            }
        }

        return LastSoldierVfxState(
            dustParticles = dust,
            flashes = flashes,
            tracers = tracers,
            smoke = smoke,
            floorVibrationCm = vibration,
            curtainWave = sin(t * 0.85f) * 1.2f + vibration * 2.2f,
        )
    }

    private fun evaluateLighting(
        t: Float,
        shot: LastSoldierShot,
        localT: Float,
        hand: GiantHandState,
        vfx: LastSoldierVfxState,
    ): LastSoldierLightingState {
        // Confirmed user choice: smooth dramatic transition from dark documentary cool to warm sunlit toy box!
        val warmth = smoothRange(t, 62.5f, 71.0f)
        val shadowDim = if (hand.roomShadowVisible) (1f - hand.roomShadowAlpha * 0.42f) else 1f

        val topFlash = vfx.flashes.maxByOrNull { it.intensity }

        return LastSoldierLightingState(
            keyDirX = FilmRng.lerp(0.62f, 0.78f, warmth),
            keyDirY = FilmRng.lerp(0.76f, 0.62f, warmth),
            keyDirZ = FilmRng.lerp(-0.24f, 0.22f, warmth),
            keyR = FilmRng.lerp(0.78f, 1.0f, warmth),
            keyG = FilmRng.lerp(0.84f, 0.90f, warmth),
            keyB = FilmRng.lerp(0.95f, 0.72f, warmth),
            keyIntensity = FilmRng.lerp(0.62f, 1.08f, warmth) * shadowDim,
            rimDirX = -0.7f, rimDirY = 0.45f, rimDirZ = -0.55f,
            rimR = FilmRng.lerp(0.45f, 0.95f, warmth),
            rimG = FilmRng.lerp(0.62f, 0.82f, warmth),
            rimB = FilmRng.lerp(0.85f, 0.60f, warmth),
            rimIntensity = FilmRng.lerp(0.48f, 0.56f, warmth),
            ambR = FilmRng.lerp(0.11f, 0.29f, warmth) * shadowDim,
            ambG = FilmRng.lerp(0.13f, 0.26f, warmth) * shadowDim,
            ambB = FilmRng.lerp(0.17f, 0.22f, warmth) * shadowDim,
            fogR = FilmRng.lerp(0.05f, 0.18f, warmth),
            fogG = FilmRng.lerp(0.06f, 0.15f, warmth),
            fogB = FilmRng.lerp(0.08f, 0.12f, warmth),
            fogDensity = FilmRng.lerp(0.0046f, 0.0022f, warmth),
            blastPosX = topFlash?.x ?: 0f,
            blastPosY = topFlash?.y ?: 10f,
            blastPosZ = topFlash?.z ?: 12f,
            blastIntensity = topFlash?.intensity ?: 0f,
            exposure = FilmRng.lerp(0.90f, 1.12f, warmth),
            contrast = FilmRng.lerp(1.22f, 1.04f, warmth),
            saturation = FilmRng.lerp(0.76f, 1.06f, warmth),
            temperature = FilmRng.lerp(-0.18f, 0.24f, warmth),
            godRayStrength = FilmRng.lerp(0.32f, 0.52f, warmth),
            glareStrength = FilmRng.lerp(0.16f, 0.34f, warmth),
            warmth01 = warmth,
        )
    }

    private fun evaluateCamera(
        t: Float,
        shot: LastSoldierShot,
        localT: Float,
        soldiers: List<HeroSoldierState>,
        hand: GiantHandState,
        vibration: Float,
    ): LastSoldierCameraState {
        val red = soldiers[0]
        val blue = soldiers[1]
        val u = FilmRng.smoothstep(localT)
        val hhX = sin(t * 2.8f) * 0.18f
        val hhY = cos(t * 3.6f) * 0.14f

        val c = when (shot) {
            LastSoldierShot.SHOT_01_WORLD -> CamSpec(
                px = FilmRng.lerp(-105f, -72f, u), py = FilmRng.lerp(14f, 6.2f, u), pz = FilmRng.lerp(82f, 46f, u),
                lx = FilmRng.lerp(-12f, -38f, u), ly = FilmRng.lerp(10f, 5.2f, u), lz = FilmRng.lerp(4f, 20f, u),
                fov = 48f, fx = red.x, fy = 5.5f, fz = red.z, dof = 0.25f, sx = 0f, sy = 0f,
            )
            LastSoldierShot.SHOT_02_SOLDIER -> CamSpec(
                px = red.x - 4f, py = 6.2f, pz = red.z + 24f,
                lx = red.x + 2.5f, ly = 5.8f, lz = red.z,
                fov = 40f, fx = red.x, fy = 5.8f, fz = red.z, dof = 0.55f, sx = hhX * 1.4f, sy = hhY * 1.4f,
            )
            LastSoldierShot.SHOT_03_CLASH -> CamSpec(
                px = FilmRng.lerp(-18f, 6f, u), py = FilmRng.lerp(9.5f, 7.2f, u), pz = FilmRng.lerp(56f, 44f, u),
                lx = 0f, ly = 5.5f, lz = 14f,
                fov = 38f, fx = 0f, fy = 5.5f, fz = 14f, dof = 0.48f,
                sx = hhX + vibration * 0.9f, sy = hhY + vibration * 0.9f,
            )
            LastSoldierShot.SHOT_04_SILENCE -> CamSpec(
                px = red.x - 24f, py = 7.4f, pz = red.z + 10f,
                lx = red.x + 12f, ly = 5.6f, lz = red.z - 0.5f,
                fov = 26f, fx = red.x, fy = 5.8f, fz = red.z, dof = 0.78f, sx = 0f, sy = 0f,
            )
            LastSoldierShot.SHOT_05_ENEMY -> {
                if (localT < 0.45f) {
                    // Over-the-shoulder Red discovering injured Blue
                    CamSpec(
                        px = red.x - 10f, py = 8.4f, pz = red.z + 9f,
                        lx = blue.x, ly = 4.2f, lz = blue.z,
                        fov = 28f, fx = blue.x, fy = 4.5f, fz = blue.z, dof = 0.82f, sx = hhX * 0.6f, sy = hhY * 0.6f,
                    )
                } else {
                    // Macro close-up on Red's hesitant hand & weapon
                    CamSpec(
                        px = red.x + 8.5f, py = 6.9f, pz = red.z + 14.5f,
                        lx = red.x + 2.2f, ly = 6.2f, lz = red.z,
                        fov = 22f, fx = red.x + 1.8f, fy = 6.0f, fz = red.z, dof = 0.88f, sx = hhX * 0.5f, sy = hhY * 0.5f,
                    )
                }
            }
            LastSoldierShot.SHOT_06_HAND -> CamSpec(
                px = FilmRng.lerp(-2f, 5f, u), py = 5.8f, pz = FilmRng.lerp(36f, 32f, u),
                lx = 2.0f, ly = 4.8f, lz = 16.3f,
                fov = 24f, fx = FilmRng.lerp(red.x, blue.x, u), fy = 5.0f, fz = 16.3f, dof = 0.84f, sx = 0f, sy = 0f,
            )
            LastSoldierShot.SHOT_07_APPROACH -> CamSpec(
                px = 2f, py = FilmRng.lerp(3.6f, 4.2f, u), pz = FilmRng.lerp(39f, 47f, u),
                lx = 2f, ly = FilmRng.lerp(6.8f, 16f, u), lz = 15f,
                fov = 44f, fx = 2f, fy = 6f, fz = 16f, dof = 0.36f,
                sx = vibration * 1.4f, sy = vibration * 1.8f,
            )
            LastSoldierShot.SHOT_08_GIANT -> CamSpec(
                px = FilmRng.lerp(24f, 48f, u), py = FilmRng.lerp(18f, 36f, u), pz = FilmRng.lerp(56f, 84f, u),
                lx = hand.palmX, ly = hand.palmY - 1.5f, lz = hand.palmZ,
                fov = 40f, fx = hand.palmX, fy = hand.palmY - 1f, fz = hand.palmZ, dof = 0.34f, sx = 0f, sy = 0f,
            )
            LastSoldierShot.SHOT_09_REVELATION -> CamSpec(
                px = FilmRng.lerp(56f, LastSoldierSpecs.TOY_BOX_X - 38f, u),
                py = FilmRng.lerp(42f, 38f, u),
                pz = FilmRng.lerp(88f, LastSoldierSpecs.TOY_BOX_Z + 56f, u),
                lx = FilmRng.lerp(hand.palmX, LastSoldierSpecs.TOY_BOX_X, u),
                ly = FilmRng.lerp(hand.palmY - 2f, LastSoldierSpecs.TOY_BOX_DISPLAY_Y + 4f, u),
                lz = FilmRng.lerp(hand.palmZ, LastSoldierSpecs.TOY_BOX_Z, u),
                fov = 42f, fx = LastSoldierSpecs.TOY_BOX_X, fy = LastSoldierSpecs.TOY_BOX_DISPLAY_Y + 5f, fz = LastSoldierSpecs.TOY_BOX_Z,
                dof = 0.28f, sx = 0f, sy = 0f,
            )
            LastSoldierShot.SHOT_10_LAST_FRAME -> CamSpec(
                px = FilmRng.lerp(LastSoldierSpecs.TOY_BOX_X - 24f, LastSoldierSpecs.TOY_BOX_X - 11f, u),
                py = FilmRng.lerp(LastSoldierSpecs.TOY_BOX_DISPLAY_Y + 14f, LastSoldierSpecs.TOY_BOX_DISPLAY_Y + 8.5f, u),
                pz = FilmRng.lerp(LastSoldierSpecs.TOY_BOX_Z + 44f, LastSoldierSpecs.TOY_BOX_Z + 27f, u),
                lx = LastSoldierSpecs.TOY_BOX_X,
                ly = LastSoldierSpecs.TOY_BOX_DISPLAY_Y + 5.6f,
                lz = LastSoldierSpecs.TOY_BOX_Z,
                fov = 34f, fx = LastSoldierSpecs.TOY_BOX_X, fy = LastSoldierSpecs.TOY_BOX_DISPLAY_Y + 5.6f, fz = LastSoldierSpecs.TOY_BOX_Z,
                dof = 0.42f, sx = 0f, sy = 0f,
            )
        }

        return LastSoldierCameraState(
            shot = shot,
            posX = c.px + c.sx, posY = c.py + c.sy, posZ = c.pz,
            lookX = c.lx, lookY = c.ly, lookZ = c.lz,
            fovDeg = c.fov,
            focusWorldX = c.fx, focusWorldY = c.fy, focusWorldZ = c.fz,
            dofBlur = c.dof, shakeX = c.sx, shakeY = c.sy,
        )
    }

    private fun activeFireAt(t: Float, faction: Faction): Float {
        var best = 0f
        for (cb in clashBeats) {
            if (cb.shooterFaction == faction) {
                val dt = t - cb.timeSec
                if (dt in 0f..0.22f) best = max(best, 1f - dt / 0.22f)
            }
        }
        return best
    }

    private fun smoothRange(x: Float, a: Float, b: Float): Float =
        FilmRng.smoothstep((x - a) / (b - a).coerceAtLeast(0.001f))

    private fun crouchAlertPose(breath: Float, t: Float) = SoldierPose(
        pelvisY = -1.35f,
        torsoPitch = 16f + breath * 0.6f,
        headPitch = -8f,
        headYaw = sin(t * 0.9f) * 9f,
        leftShoulderPitch = -36f, leftElbowPitch = -42f,
        rightShoulderPitch = -34f, rightElbowPitch = -46f,
        leftHipPitch = -44f, leftKneePitch = 62f,
        rightHipPitch = -28f, rightKneePitch = 44f,
    )

    private fun runPose(phase: Float, breath: Float): SoldierPose {
        val s = sin(phase)
        return SoldierPose(
            pelvisY = -0.35f + kotlin.math.abs(s) * 0.65f,
            torsoPitch = 20f + breath * 0.5f,
            torsoYaw = -s * 12f,
            headPitch = -14f,
            leftShoulderPitch = s * 36f - 18f, leftElbowPitch = -58f,
            rightShoulderPitch = -s * 36f - 22f, rightElbowPitch = -64f,
            leftHipPitch = -s * 42f, leftKneePitch = max(0f, s) * 62f + 12f,
            rightHipPitch = s * 42f, rightKneePitch = max(0f, -s) * 62f + 12f,
        )
    }

    private fun walkPose(phase: Float, breath: Float, cautious: Boolean) = SoldierPose(
        pelvisY = -0.15f + kotlin.math.abs(sin(phase)) * 0.3f,
        torsoPitch = (if (cautious) 11f else 4f) + breath * 0.6f,
        headPitch = if (cautious) 8f else 0f,
        leftShoulderPitch = sin(phase) * 18f - 10f, leftElbowPitch = -28f,
        rightShoulderPitch = -sin(phase) * 18f - 12f, rightElbowPitch = -32f,
        leftHipPitch = -sin(phase) * 22f, leftKneePitch = max(0f, sin(phase)) * 28f + 6f,
        rightHipPitch = sin(phase) * 22f, rightKneePitch = max(0f, -sin(phase)) * 28f + 6f,
    )

    private fun aimPose(breath: Float, fire: Float, crouching: Boolean) = SoldierPose(
        pelvisY = if (crouching) -1.25f else 0f,
        torsoPitch = (if (crouching) 14f else 6f) + breath * 0.5f,
        headPitch = -4f,
        leftShoulderPitch = -58f, leftElbowPitch = -38f,
        rightShoulderPitch = -68f - fire * 6f, rightElbowPitch = -28f,
        leftHipPitch = if (crouching) -40f else -8f, leftKneePitch = if (crouching) 58f else 10f,
        rightHipPitch = if (crouching) -22f else 6f, rightKneePitch = if (crouching) 36f else 8f,
        recoilBack = fire * 0.65f,
    )

    private fun injuredSeatedPose(collapse01: Float, breath: Float) = SoldierPose(
        pelvisY = -2.8f * collapse01,
        torsoPitch = -14f * collapse01 + breath * 1.1f,
        torsoRoll = 12f * collapse01,
        headPitch = 18f * collapse01 + breath * 0.8f,
        leftShoulderPitch = -18f * collapse01, leftElbowPitch = -46f * collapse01,
        rightShoulderPitch = -10f * collapse01, rightElbowPitch = -32f * collapse01,
        leftHipPitch = -68f * collapse01, leftKneePitch = 48f * collapse01,
        rightHipPitch = -54f * collapse01, rightKneePitch = 28f * collapse01,
    )

    private fun lookUpStillPose(breath: Float) = SoldierPose(
        pelvisY = -0.3f,
        torsoPitch = -12f + breath * 0.6f,
        headPitch = -46f,
        leftShoulderPitch = -14f, leftElbowPitch = -22f,
        rightShoulderPitch = -10f, rightElbowPitch = -20f,
        leftHipPitch = -8f, leftKneePitch = 14f,
        rightHipPitch = -6f, rightKneePitch = 12f,
    )

    private fun carriedPose(breath: Float) = SoldierPose(
        pelvisY = 0f,
        torsoPitch = 6f + breath * 0.5f,
        headPitch = -10f,
        leftShoulderPitch = -12f, leftElbowPitch = -24f,
        rightShoulderPitch = -12f, rightElbowPitch = -24f,
        leftHipPitch = -22f, leftKneePitch = 34f,
        rightHipPitch = -18f, rightKneePitch = 28f,
    )

    private fun quietStandingPose(seed: Float) = SoldierPose(
        pelvisY = 0f,
        torsoPitch = 0f,
        headPitch = 0f,
        headYaw = if (seed < 0.5f) 8f else -8f,
        leftShoulderPitch = -4f, leftElbowPitch = -10f,
        rightShoulderPitch = -4f, rightElbowPitch = -10f,
        leftHipPitch = 0f, leftKneePitch = 2f,
        rightHipPitch = 0f, rightKneePitch = 2f,
    )

    private data class FloatArray7(
        val a: Float, val b: Float, val c: Float, val d: Float,
        val e: Float, val f: Float, val g: Float,
    )

    private data class CamSpec(
        val px: Float, val py: Float, val pz: Float,
        val lx: Float, val ly: Float, val lz: Float,
        val fov: Float, val fx: Float, val fy: Float, val fz: Float,
        val dof: Float, val sx: Float, val sy: Float,
    )

    fun buildShotManifestJson(): String {
        val root = JSONObject()
        root.put("titleEn", LastSoldierSpecs.TITLE_EN)
        root.put("titleAr", LastSoldierSpecs.TITLE_AR)
        root.put("durationSec", LastSoldierSpecs.DURATION_SEC)
        root.put("fps", LastSoldierSpecs.FPS)
        root.put("totalFrames", LastSoldierSpecs.TOTAL_FRAMES)
        root.put("resolution", "${LastSoldierSpecs.EXPORT_WIDTH}x${LastSoldierSpecs.EXPORT_HEIGHT}")
        root.put("audio", "Stereo ${LastSoldierSpecs.AUDIO_SAMPLE_RATE} Hz AAC")
        root.put("timelineVersion", LastSoldierSpecs.TIMELINE_VERSION)
        val arr = JSONArray()
        for (s in LastSoldierShot.entries) {
            arr.put(
                JSONObject()
                    .put("number", s.number)
                    .put("code", s.code)
                    .put("titleEn", s.titleEn)
                    .put("titleAr", s.titleAr)
                    .put("startFrame", s.startFrame)
                    .put("endFrame", s.endFrame)
                    .put("frameCount", s.frameCount)
                    .put("durationSec", s.durationSec)
                    .put("focalMm", s.focalMm)
                    .put("cameraMove", s.moveLabel)
                    .put("lightingMood", s.moodLabel)
                    .put("emotionalBeat", s.emotionalBeat),
            )
        }
        root.put("shots", arr)
        return root.toString(2)
    }

    fun buildAudioSyncManifestJson(): String {
        val root = JSONObject()
        root.put("sampleRate", LastSoldierSpecs.AUDIO_SAMPLE_RATE)
        root.put("channels", LastSoldierSpecs.AUDIO_CHANNELS)
        root.put("format", "AAC-LC Stereo")
        root.put("durationSec", LastSoldierSpecs.DURATION_SEC)
        val clashes = JSONArray()
        for (cb in clashBeats) {
            clashes.put(
                JSONObject()
                    .put("timeSec", cb.timeSec)
                    .put("frame", (cb.timeSec * LastSoldierSpecs.FPS).toInt())
                    .put("faction", cb.shooterFaction.name)
                    .put("impactBoom", cb.hasImpactBoom),
            )
        }
        root.put("clashEvents", clashes)
        val steps = JSONArray()
        for (st in footstepTimesSec) {
            steps.put(
                JSONObject()
                    .put("timeSec", st)
                    .put("frame", (st * LastSoldierSpecs.FPS).toInt()),
            )
        }
        root.put("giantFootsteps", steps)
        return root.toString(2)
    }
}
