package com.aistudio.rakanstudio.engine

import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.data.model.SmartRigConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Curated one-tap secondary cloth/hair physics profiles tuning spring stiffness,
 * damping ratio, inertia whip responsiveness, and ambient wind force.
 */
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

/**
 * Persistent per-actor coupled second-order spring-damper physics state.
 * Zero allocations per frame once initialized in the solver map.
 */
class ActorClothState {
    var initialized = false
    var lastX = 0f
    var lastY = 0f
    var lastZ = 0f
    var lastFacing = 0f
    var lastTime = 0f
    var lastPelvisY = 0f
    var lastSpinePitch = 0f
    var lastHeadYaw = 0f
    var lastHeadPitch = 0f

    // Filtered world-space & local-space velocities/accelerations
    var vx = 0f
    var vy = 0f
    var vz = 0f
    var ax = 0f
    var ay = 0f
    var az = 0f
    var smoothForwardSpeed = 0f
    var smoothLateralSpeed = 0f
    var smoothVerticalVel = 0f
    var smoothTurnVel = 0f
    var turnAccel = 0f

    // Coupled 3-segment Cloak spring chain (pitch, sway, flare)
    val cPitch = FloatArray(3)
    val cPitchV = FloatArray(3)
    val cSway = FloatArray(3)
    val cSwayV = FloatArray(3)
    var cFlare = 0f
    var cFlareV = 0f

    // Coupled 3-segment Scarf spring chain (lighter, higher natural frequency)
    val sPitch = FloatArray(3)
    val sPitchV = FloatArray(3)
    val sSway = FloatArray(3)
    val sSwayV = FloatArray(3)

    // 2-segment Hair spring chain (crown lag + trailing tip whip)
    var hPitch0 = 0f; var hPitch0V = 0f
    var hRoll0 = 0f; var hRoll0V = 0f
    var hPitch1 = 0f; var hPitch1V = 0f
    var hRoll1 = 0f; var hRoll1V = 0f

    // Lower coat / jacket hem flaps (left & right thigh-collision responsive)
    var hemL = 0f; var hemLV = 0f
    var hemR = 0f; var hemRV = 0f

    fun snapTo(x: Float, y: Float, z: Float, facing: Float, time: Float, pose: CharacterRigPose) {
        initialized = true
        lastX = x; lastY = y; lastZ = z; lastFacing = facing; lastTime = time
        lastPelvisY = pose.pelvisY; lastSpinePitch = pose.spinePitch
        lastHeadYaw = pose.headYaw; lastHeadPitch = pose.headPitch
        vx = 0f; vy = 0f; vz = 0f
        ax = 0f; ay = 0f; az = 0f
        smoothForwardSpeed = 0f; smoothLateralSpeed = 0f; smoothVerticalVel = 0f
        smoothTurnVel = 0f; turnAccel = 0f
        cPitch[0] = pose.cloakPitch0; cPitch[1] = pose.cloakPitch1; cPitch[2] = pose.cloakPitch2
        cSway[0] = pose.cloakSway0; cSway[1] = pose.cloakSway1; cSway[2] = pose.cloakSway2
        sPitch[0] = pose.scarfPitch0; sPitch[1] = pose.scarfPitch1; sPitch[2] = pose.scarfPitch2
        sSway[0] = pose.scarfSway0; sSway[1] = pose.scarfSway1; sSway[2] = pose.scarfSway2
        cPitchV.fill(0f); cSwayV.fill(0f); sPitchV.fill(0f); sSwayV.fill(0f)
        cFlare = 0f; cFlareV = 0f
        hPitch0 = pose.hairLagPitch; hRoll0 = pose.hairLagRoll
        hPitch1 = pose.hairLagPitch * 1.25f; hRoll1 = pose.hairLagRoll * 1.3f
        hPitch0V = 0f; hRoll0V = 0f; hPitch1V = 0f; hRoll1V = 0f
        hemL = 0f; hemLV = 0f; hemR = 0f; hemRV = 0f
    }
}

/**
 * Real-time second-order spring-damper & coupled whip solver for character clothing:
 *  - Reacts to true world-space acceleration, sudden braking, vertical jump/landing impulse,
 *    and centrifugal turning torque.
 *  - Fuses kinematic cycle velocity so even in-place loops (`run`, `dash`, `kick`, `dodge`, `jump`)
 *    drive vivid fabric lag and traveling ripples.
 *  - Reads ambient scene weather & environment to generate turbulent wind gusts.
 *  - Applies thigh-collision clearance on lower coat hems and forward fold limits on cloaks.
 *  - Fixed sub-stepping guarantees silky stability on mobile frame-rate variations.
 */
class ClothPhysicsSolver {

    private val states = mutableMapOf<String, ActorClothState>()

    fun clear() {
        states.clear()
    }

    fun solve(
        actorId: String,
        scenario: MotionScenario,
        act: EvaluatedActor,
        basePose: CharacterRigPose,
        rigCfg: SmartRigConfig?,
        frameTime: Float,
        frameDt: Float,
        weatherField: WeatherFieldState? = null,
    ): CharacterRigPose {
        val cfg = rigCfg ?: SmartRigConfig()
        val secW = cfg.secondaryPhysicsWeight.coerceIn(0f, 1.5f)
        if (basePose.fallen || secW <= 0.01f) {
            return basePose.copy(
                cloakFlare = 0f,
                hemPitchL = 0f,
                hemPitchR = 0f,
                hairTipPitch = 0f,
                hairTipRoll = 0f,
                clothSpeedResponse = 0f,
                windImpulse = 0f,
            )
        }

        val st = states.getOrPut(actorId) { ActorClothState() }
        val dtTotal = frameDt.coerceIn(0.001f, 0.055f)
        val jumpDist = hypot(act.x - st.lastX, act.z - st.lastZ)
        val timelineJump = abs(frameTime - st.lastTime) > 0.65f
        if (!st.initialized || jumpDist > 3.5f || timelineJump) {
            st.snapTo(act.x, act.y, act.z, act.facing, frameTime, basePose)
            return basePose
        }

        val seed = (actorId.hashCode() and 0x7FFF)
        val seedPhase = (seed % 19) * 0.67f
        val stiff = cfg.clothStiffness.coerceIn(0.15f, 1.0f)
        val damp = cfg.clothDamping.coerceIn(0.08f, 0.92f)
        val resp = cfg.clothResponsiveness.coerceIn(0.25f, 2.0f)
        val userWind = cfg.windStrength.coerceIn(0f, 1.5f)

        // 1. Measure real world-space & local-space velocity + acceleration impulse
        val timelineDt = frameTime - st.lastTime
        val motionDt = if (abs(timelineDt) > 0.0005f) abs(timelineDt).coerceIn(0.008f, 0.1f) else dtTotal
        val rawVx = (act.x - st.lastX) / motionDt
        val rawVy = (act.y - st.lastY) / motionDt
        val rawVz = (act.z - st.lastZ) / motionDt

        val rawAx = (rawVx - st.vx) / motionDt
        val rawAy = (rawVy - st.vy) / motionDt
        val rawAz = (rawVz - st.vz) / motionDt

        val fRad = Math.toRadians(act.facing.toDouble()).toFloat()
        val fwdX = sin(fRad)
        val fwdZ = cos(fRad)
        val rightX = cos(fRad)
        val rightZ = -sin(fRad)

        // Fuse real displacement velocity with evaluated event velocity & cycle inertia
        val kinSpeed = act.moveSpeed.coerceIn(0f, 14f)
        val cycleSpeed = impliedCycleSpeed(act.member.smartRig?.activeCycle?.takeIf { act.anim == "idle" } ?: act.anim, cfg.motionEnergy)
        val worldFwdSpeed = rawVx * fwdX + rawVz * fwdZ
        val worldLatSpeed = rawVx * rightX + rawVz * rightZ
        val targetFwdSpeed = if (abs(worldFwdSpeed) > 0.18f) worldFwdSpeed else maxOf(kinSpeed, cycleSpeed)
        val targetLatSpeed = worldLatSpeed

        // Instantaneous linear acceleration projected onto facing frame (gives braking whip!)
        val accelFwd = (rawAx * fwdX + rawAz * fwdZ).coerceIn(-45f, 45f)
        val accelLat = (rawAx * rightX + rawAz * rightZ).coerceIn(-45f, 45f)

        // Include internal pose vertical velocity (jumps, run bounce, crouch drops, recoil)
        val posePelvisVy = ((basePose.pelvisY - st.lastPelvisY) / dtTotal).coerceIn(-8f, 8f)
        val poseSpinePitchVel = ((basePose.spinePitch - st.lastSpinePitch) / dtTotal).coerceIn(-240f, 240f)
        val poseHeadYawVel = ((basePose.headYaw - st.lastHeadYaw) / dtTotal).coerceIn(-300f, 300f)
        val poseHeadPitchVel = ((basePose.headPitch - st.lastHeadPitch) / dtTotal).coerceIn(-240f, 240f)

        val turnDelta = DominoMotionEngine.angleDeltaDeg(act.facing, st.lastFacing)
        val rawTurnVel = if (abs(turnDelta) > 0.02f) (turnDelta / motionDt).coerceIn(-260f, 260f) else act.turnVelocity
        val rawTurnAccel = ((rawTurnVel - st.smoothTurnVel) / motionDt).coerceIn(-900f, 900f)

        val velAlpha = (dtTotal * 12f).coerceIn(0.08f, 0.85f)
        st.vx += (rawVx - st.vx) * velAlpha
        st.vy += (rawVy - st.vy) * velAlpha
        st.vz += (rawVz - st.vz) * velAlpha
        st.ax += (rawAx - st.ax) * (velAlpha * 0.7f)
        st.ay += (rawAy - st.ay) * (velAlpha * 0.7f)
        st.az += (rawAz - st.az) * (velAlpha * 0.7f)
        st.smoothForwardSpeed += (targetFwdSpeed - st.smoothForwardSpeed) * velAlpha
        st.smoothLateralSpeed += (targetLatSpeed - st.smoothLateralSpeed) * velAlpha
        st.smoothVerticalVel += ((rawVy + posePelvisVy) - st.smoothVerticalVel) * velAlpha
        st.smoothTurnVel += (rawTurnVel - st.smoothTurnVel) * velAlpha
        st.turnAccel += (rawTurnAccel - st.turnAccel) * (velAlpha * 0.65f)

        // 2. Unified World Wind Field (shared with rain/snow/fog particles so everything blows together!)
        val envBaseWind = when (scenario.environment) {
            "theater_stage" -> 0.35f
            "mountain_fort" -> 1.15f
            "airport_terminal" -> 0.95f
            "desert_highway" -> 0.85f
            else -> 0.55f
        }
        val weatherId = weatherField?.weatherId ?: scenario.weather
        val weatherWind = when (weatherId) {
            "dust", "dust_storm" -> 2.15f
            "rain" -> 1.45f
            "snow" -> 1.12f
            "fog" -> 0.48f
            else -> 0.72f
        }
        val wetness = (weatherField?.wetness ?: 0f).coerceIn(0f, 1f)
        val snowLoad = (weatherField?.snowCover ?: 0f).coerceIn(0f, 1f)
        val useUnifiedWind = weatherField != null && weatherField.physicalInteraction && weatherField.active

        val windScale: Float
        val gustEnvelope: Float
        val windPitchForce: Float
        val windSwayForce: Float
        val windTime: Float

        if (useUnifiedWind) {
            val wf = weatherField!!
            // Project world wind (wx, wz) onto character's local frame (fwd, right)
            val localWindFwd = wf.windX * fwdX + wf.windZ * fwdZ
            val localWindLat = wf.windX * rightX + wf.windZ * rightZ
            windScale = (hypot(wf.windX, wf.windZ) * 0.55f * (0.45f + userWind * 0.85f)).coerceIn(0f, 3.2f)
            gustEnvelope = wf.gust.coerceIn(0.2f, 1.4f)
            windTime = frameTime * (2.2f + windScale * 1.1f) + seedPhase
            // Headwind (negative localWindFwd) blows cloak & scarf straight BACK (+pitch)!
            // Tailwind (positive localWindFwd) slightly lifts/tucks fabric FORWARD (-pitch)
            val basePitchPush = (-localWindFwd * 8.6f + wf.windSpeed * 5.2f) * (0.42f + userWind * 0.72f)
            val rainFlutter = if (wetness > 0.1f) sin(windTime * 4.8f + seedPhase) * wetness * 4.2f else 0f
            windPitchForce = basePitchPush + sin(windTime * 2.3f) * windScale * 4.8f + rainFlutter
            // Crosswind pushes cloak, scarf & hair sideways in the EXACT same direction as particles!
            windSwayForce = (localWindLat * 9.8f) * (0.42f + userWind * 0.72f) +
                (sin(windTime * 1.65f) * 5.5f + cos(windTime * 3.1f) * 2.4f) * windScale * 0.65f
        } else {
            windScale = envBaseWind * weatherWind * userWind
            windTime = frameTime * (1.7f + windScale * 0.9f) + seedPhase
            gustEnvelope = 0.55f + 0.45f * sin(windTime * 0.62f) * cos(windTime * 0.29f + 1.1f)
            windPitchForce = windScale * gustEnvelope * (14f + sin(windTime * 2.1f) * 6f)
            windSwayForce = windScale * (0.6f + 0.4f * gustEnvelope) * (sin(windTime * 1.45f) * 14f + cos(windTime * 2.9f) * 5f)
        }

        // 3. Speed-driven aerodynamic vortex shedding (traveling wave ripple down each chain)
        val absSpeed = abs(st.smoothForwardSpeed) + abs(st.smoothLateralSpeed) * 0.65f
        val speedNorm = (absSpeed / 8.5f).coerceIn(0f, 1.4f)
        val rippleFreq = 3.2f + absSpeed * 1.45f + windScale * 2.4f
        val ripplePhase = frameTime * rippleFreq + seedPhase
        val snap = cfg.animeSnap.coerceIn(0f, 1f)

        // Acceleration/braking kick: positive forward accel whips cloak BACK; sudden brake whips cloak FORWARD!
        val inertiaPitchKick = (accelFwd * 0.52f + poseSpinePitchVel * 0.08f) * resp
        val verticalBillow = (-st.smoothVerticalVel * 9.5f).coerceIn(-24f, 38f) * resp // falling lifts cloak UP, rising pulls DOWN
        val turnCentrifugalSway = (-st.smoothTurnVel * 0.22f - st.turnAccel * 0.025f - accelLat * 0.65f) * resp

        // 4. Leg clearance push-back (prevents rear cloak & lower hems clipping during runs/kicks!)
        val maxBackKickLeg = maxOf(0f, -basePose.lHipPitch, -basePose.rHipPitch)
        val cloakMinLegClearance = (maxBackKickLeg * 0.48f).coerceIn(0f, 34f)

        // Sub-stepped integration for rock-solid spring stability even under GC pauses
        val subSteps = if (dtTotal > 0.024f) 3 else 2
        val dt = dtTotal / subSteps

        // Spring constants derived from user's Stiffness (weight) & Damping (bounciness),
        // modulated slightly by physical rain wetness (heavier damp cloth) & snow load
        val wetWeight = 1f + wetness * 0.24f + snowLoad * 0.16f
        val cloakKBase = (48f + stiff * 115f) / (1f + wetness * 0.12f)
        val cloakDBase = (2.6f + damp * 11.5f) * wetWeight
        val scarfKBase = (68f + stiff * 130f) / (1f + wetness * 0.10f)
        val scarfDBase = (2.0f + damp * 9.0f) * wetWeight
        val hairKBase = 88f + stiff * 140f
        val hairDBase = (3.0f + damp * 10.5f) * (1f + wetness * 0.18f)

        for (step in 0 until subSteps) {
            // --- Cloak 3-Segment Coupled Chain ---
            for (i in 0..2) {
                val segMul = when (i) { 0 -> 0.58f; 1 -> 0.96f; else -> 1.32f }
                val lagRad = i * (0.72f + cfg.waveDelay.coerceIn(0f, 0.35f) * 2.2f)
                val ripple = shapeRipple(ripplePhase - lagRad, snap) * (3.8f + absSpeed * 2.6f + windScale * 7.5f) * segMul
                val parentPullP = if (i > 0) (st.cPitch[i - 1] - st.cPitch[i]) * 0.32f else 0f
                val parentPullS = if (i > 0) (st.cSway[i - 1] - st.cSway[i]) * 0.38f else 0f

                val dragBack = (st.smoothForwardSpeed * 6.4f + abs(basePose.spinePitch) * 0.34f).coerceIn(-16f, 54f) * resp
                val targetP = ((4.5f + dragBack + inertiaPitchKick * 0.35f + verticalBillow * 0.45f + windPitchForce) * segMul + ripple) * secW + parentPullP
                val clampedTargetP = maxOf(targetP, cloakMinLegClearance * segMul * 0.65f).coerceIn(-24f, 88f)

                val swayRipple = sin(ripplePhase * 0.85f - lagRad * 1.15f) * (3.2f + absSpeed * 1.8f + windScale * 6.0f) * segMul
                val targetS = ((turnCentrifugalSway * 0.82f + windSwayForce) * segMul + swayRipple - st.smoothLateralSpeed * 3.8f * segMul) * secW + parentPullS

                val k = cloakKBase * (1f - i * 0.20f)
                val d = cloakDBase * (1f - i * 0.14f)
                st.cPitchV[i] += ((clampedTargetP - st.cPitch[i]) * k - st.cPitchV[i] * d) * dt
                st.cPitch[i] = (st.cPitch[i] + st.cPitchV[i] * dt).coerceIn(-26f, 92f)

                st.cSwayV[i] += ((targetS - st.cSway[i]) * k - st.cSwayV[i] * d) * dt
                st.cSway[i] = (st.cSway[i] + st.cSwayV[i] * dt).coerceIn(-48f, 48f)
            }

            // Cloak outward billowing flare (width expansion on sprints, turns, and falling/jumps)
            val targetFlare = (
                speedNorm * 0.55f +
                    abs(st.smoothTurnVel) / 180f * 0.35f +
                    abs(st.smoothVerticalVel) / 6.5f * 0.40f +
                    windScale * gustEnvelope * 0.25f
                ).coerceIn(0f, 1.0f) * secW * resp.coerceIn(0.6f, 1.5f)
            st.cFlareV += ((targetFlare - st.cFlare) * 44f - st.cFlareV * 6.8f) * dt
            st.cFlare = (st.cFlare + st.cFlareV * dt).coerceIn(0f, 1.0f)

            // --- Scarf 3-Segment Coupled Chain (lighter, faster flutter) ---
            for (i in 0..2) {
                val segMul = when (i) { 0 -> 0.72f; 1 -> 1.12f; else -> 1.52f }
                val lagRad = i * (0.64f + cfg.waveDelay.coerceIn(0f, 0.35f) * 2.0f)
                val flutter = shapeRipple(ripplePhase * 1.28f - lagRad, snap) * (5.2f + absSpeed * 3.5f + windScale * 9.5f) * segMul
                val parentPullP = if (i > 0) (st.sPitch[i - 1] - st.sPitch[i]) * 0.34f else 0f
                val parentPullS = if (i > 0) (st.sSway[i - 1] - st.sSway[i]) * 0.42f else 0f

                val dragBack = (st.smoothForwardSpeed * 8.2f + abs(basePose.spinePitch) * 0.42f).coerceIn(-18f, 64f) * resp
                val targetP = (((8f + dragBack + inertiaPitchKick * 0.52f + verticalBillow * 0.62f + windPitchForce * 1.28f) * segMul + flutter) * secW + parentPullP)
                    .coerceIn(-28f, 96f)
                val swayFlutter = sin(ripplePhase * 1.18f - lagRad * 1.25f) * (5.0f + absSpeed * 2.8f + windScale * 8.5f) * segMul
                val targetS = ((turnCentrifugalSway * 1.08f + windSwayForce * 1.32f) * segMul + swayFlutter - st.smoothLateralSpeed * 4.8f * segMul) * secW + parentPullS

                val k = scarfKBase * (1f - i * 0.18f)
                val d = scarfDBase * (1f - i * 0.15f)
                st.sPitchV[i] += ((targetP - st.sPitch[i]) * k - st.sPitchV[i] * d) * dt
                st.sPitch[i] = (st.sPitch[i] + st.sPitchV[i] * dt).coerceIn(-34f, 102f)

                st.sSwayV[i] += ((targetS - st.sSway[i]) * k - st.sSwayV[i] * d) * dt
                st.sSway[i] = (st.sSway[i] + st.sSwayV[i] * dt).coerceIn(-56f, 56f)
            }

            // --- Hair 2-Segment Spring Chain (crown lag + trailing tip whip) ---
            val hairTargetP0 = (
                st.smoothForwardSpeed * 2.6f * resp +
                    poseHeadPitchVel * 0.055f +
                    verticalBillow * 0.25f +
                    windPitchForce * 0.35f +
                    sin(ripplePhase * 1.05f) * (1.8f + speedNorm * 4.2f)
                ).coerceIn(-22f, 38f) * secW
            val hairTargetR0 = (
                poseHeadYawVel * 0.05f +
                    turnCentrifugalSway * 0.34f +
                    windSwayForce * 0.32f +
                    cos(ripplePhase * 0.95f) * (1.6f + speedNorm * 3.0f)
                ).coerceIn(-26f, 26f) * secW

            st.hPitch0V += ((hairTargetP0 - st.hPitch0) * hairKBase - st.hPitch0V * hairDBase) * dt
            st.hPitch0 = (st.hPitch0 + st.hPitch0V * dt).coerceIn(-24f, 40f)
            st.hRoll0V += ((hairTargetR0 - st.hRoll0) * hairKBase - st.hRoll0V * hairDBase) * dt
            st.hRoll0 = (st.hRoll0 + st.hRoll0V * dt).coerceIn(-28f, 28f)

            val hairTargetP1 = (st.hPitch0 * 1.38f + sin(ripplePhase * 1.35f - 0.8f) * (2.6f + speedNorm * 6.8f) + windPitchForce * 0.48f).coerceIn(-30f, 58f)
            val hairTargetR1 = (st.hRoll0 * 1.42f + cos(ripplePhase * 1.25f - 0.7f) * (2.4f + speedNorm * 5.2f) + windSwayForce * 0.42f).coerceIn(-36f, 36f)
            st.hPitch1V += ((hairTargetP1 - st.hPitch1) * (hairKBase * 0.72f) - st.hPitch1V * (hairDBase * 0.78f)) * dt
            st.hPitch1 = (st.hPitch1 + st.hPitch1V * dt).coerceIn(-32f, 62f)
            st.hRoll1V += ((hairTargetR1 - st.hRoll1) * (hairKBase * 0.72f) - st.hRoll1V * (hairDBase * 0.78f)) * dt
            st.hRoll1 = (st.hRoll1 + st.hRoll1V * dt).coerceIn(-38f, 38f)

            // --- Lower Coat / Jacket Hem Flaps (thigh-clearance push + inertia swing) ---
            val targetHemL = (
                maxOf(0f, basePose.lHipPitch * 0.62f) * 0.9f +
                    maxOf(0f, -basePose.lHipPitch * 0.35f) +
                    st.smoothForwardSpeed * 2.2f * resp +
                    windPitchForce * 0.4f +
                    sin(ripplePhase - 0.4f) * (2.0f + speedNorm * 4.5f)
                ).coerceIn(-18f, 58f) * secW
            val targetHemR = (
                maxOf(0f, basePose.rHipPitch * 0.62f) * 0.9f +
                    maxOf(0f, -basePose.rHipPitch * 0.35f) +
                    st.smoothForwardSpeed * 2.2f * resp +
                    windPitchForce * 0.4f +
                    sin(ripplePhase - 0.9f) * (2.0f + speedNorm * 4.5f)
                ).coerceIn(-18f, 58f) * secW

            val hemK = 74f + stiff * 95f
            val hemD = 3.2f + damp * 8.5f
            st.hemLV += ((targetHemL - st.hemL) * hemK - st.hemLV * hemD) * dt
            st.hemL = (st.hemL + st.hemLV * dt).coerceIn(-20f, 62f)
            st.hemRV += ((targetHemR - st.hemR) * hemK - st.hemRV * hemD) * dt
            st.hemR = (st.hemR + st.hemRV * dt).coerceIn(-20f, 62f)
        }

        // Persist state for next frame's derivatives
        st.lastX = act.x; st.lastY = act.y; st.lastZ = act.z
        st.lastFacing = act.facing; st.lastTime = frameTime
        st.lastPelvisY = basePose.pelvisY; st.lastSpinePitch = basePose.spinePitch
        st.lastHeadYaw = basePose.headYaw; st.lastHeadPitch = basePose.headPitch

        val clothResponseTelemetry = (
            abs(st.cPitch[2]) / 68f * 0.5f +
                speedNorm * 0.35f +
                abs(st.cSway[2]) / 45f * 0.25f
            ).coerceIn(0.08f, 1f)
        val windTelemetry = (windScale * gustEnvelope / 1.8f).coerceIn(0f, 1f)

        return basePose.copy(
            cloakPitch0 = st.cPitch[0],
            cloakPitch1 = st.cPitch[1],
            cloakPitch2 = st.cPitch[2],
            cloakSway0 = st.cSway[0],
            cloakSway1 = st.cSway[1],
            cloakSway2 = st.cSway[2],
            cloakFlare = st.cFlare,
            scarfPitch0 = st.sPitch[0],
            scarfPitch1 = st.sPitch[1],
            scarfPitch2 = st.sPitch[2],
            scarfSway0 = st.sSway[0],
            scarfSway1 = st.sSway[1],
            scarfSway2 = st.sSway[2],
            hairLagPitch = st.hPitch0,
            hairLagRoll = st.hRoll0,
            hairTipPitch = st.hPitch1,
            hairTipRoll = st.hRoll1,
            hemPitchL = st.hemL,
            hemPitchR = st.hemR,
            clothSpeedResponse = clothResponseTelemetry,
            windImpulse = windTelemetry,
            waveCloth = maxOf(basePose.waveCloth * 0.3f, clothResponseTelemetry),
        )
    }

    private fun shapeRipple(phase: Float, animeSnap: Float): Float {
        val s = sin(phase)
        if (animeSnap <= 0.05f) return s
        val snapped = tanh((s * (1.25f + animeSnap * 2.2f)).toDouble()).toFloat()
        val harmonic = sin(phase * 2.0f + 0.6f) * 0.16f * animeSnap
        return (s * (1f - animeSnap * 0.6f) + (snapped + harmonic) * (animeSnap * 0.6f)).coerceIn(-1.25f, 1.25f)
    }

    private fun impliedCycleSpeed(anim: String, energy: Float): Float {
        val e = energy.coerceIn(0.4f, 1.8f)
        return when (anim) {
            "dash" -> 8.2f * e
            "run" -> 5.4f * e
            "dodge" -> 4.8f * e
            "kick" -> 3.6f * e
            "jump" -> 4.0f * e
            "punch" -> 3.2f * e
            "celebrate" -> 2.8f * e
            "shout" -> 3.5f * e
            "walk" -> 2.2f * e
            "sneak" -> 1.1f * e
            "fire" -> 2.4f * e
            else -> 0.0f
        }
    }
}
