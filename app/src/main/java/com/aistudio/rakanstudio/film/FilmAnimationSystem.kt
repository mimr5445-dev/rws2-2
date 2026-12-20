package com.aistudio.rakanstudio.film

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural skeletal pose solver for miniature soldiers.
 * Supports grounded locomotion, aiming with recoil, cover crouching, rolls, falls,
 * medic evacuation drags, duel clashes, and velocity/blast-driven cloak flutter.
 */
class FilmAnimationSystem {

    fun computePose(
        spec: SoldierSpec,
        action: SoldierAction,
        timeSec: Float,
        speedCmS: Float,
        firingIntensity: Float,
        hitFlash: Float,
        blastBoost: Float,
    ): SoldierPose {
        val phase = timeSec * (if (action == SoldierAction.RUN) 11.5f else 6.8f) + spec.phaseSeed
        val breath = sin(timeSec * 2.2f + spec.phaseSeed)
        val strideAmp = (speedCmS / 26f).coerceIn(0f, 1.25f)
        val cloakBase = (speedCmS * 1.45f).coerceIn(0f, 52f) + blastBoost * 46f
        val cloakWave = sin(timeSec * (8f + blastBoost * 9f) + spec.phaseSeed * 1.4f) * (6f + speedCmS * 0.45f + blastBoost * 18f)
        val recoil = firingIntensity * (0.45f + 0.55f * abs(sin(timeSec * 36f + spec.phaseSeed)))

        return when (action) {
            SoldierAction.IDLE_ALERT -> SoldierPose(
                pelvisY = -0.15f + breath * 0.08f,
                torsoPitch = 6f + breath * 2f,
                torsoYaw = sin(timeSec * 1.1f + spec.phaseSeed) * 8f,
                headYaw = sin(timeSec * 1.7f + spec.phaseSeed * 2f) * 18f,
                headPitch = -2f,
                rightShoulderPitch = -48f,
                rightElbowPitch = -28f,
                leftShoulderPitch = -56f,
                leftElbowPitch = -35f,
                leftHipPitch = -6f,
                leftKneePitch = 12f,
                rightHipPitch = 6f,
                rightKneePitch = 10f,
                cloakPitch = cloakBase + 4f,
                cloakWave = cloakWave * 0.5f,
            )

            SoldierAction.WALK -> {
                val s = sin(phase)
                val c = cos(phase)
                val amp = 26f * strideAmp.coerceAtLeast(0.45f)
                SoldierPose(
                    pelvisY = abs(s) * 0.35f,
                    torsoPitch = 9f,
                    torsoYaw = -s * 8f,
                    headPitch = -5f,
                    headYaw = s * 5f,
                    rightShoulderPitch = -52f + c * 6f,
                    rightElbowPitch = -30f,
                    leftShoulderPitch = -58f - c * 6f,
                    leftElbowPitch = -36f,
                    leftHipPitch = s * amp,
                    leftKneePitch = (-c * 14f + 16f).coerceAtLeast(4f),
                    rightHipPitch = -s * amp,
                    rightKneePitch = (c * 14f + 16f).coerceAtLeast(4f),
                    cloakPitch = cloakBase + 8f,
                    cloakWave = cloakWave,
                )
            }

            SoldierAction.RUN -> {
                val s = sin(phase)
                val c = cos(phase)
                val amp = 44f * strideAmp.coerceAtLeast(0.75f)
                SoldierPose(
                    pelvisY = abs(s) * 0.65f - 0.1f,
                    torsoPitch = 22f,
                    torsoYaw = -s * 14f,
                    headPitch = -14f,
                    headYaw = s * 8f,
                    rightShoulderPitch = -60f + s * 22f,
                    rightElbowPitch = -48f,
                    leftShoulderPitch = -45f - s * 24f,
                    leftElbowPitch = -52f,
                    leftHipPitch = s * amp,
                    leftKneePitch = (-c * 24f + 26f).coerceAtLeast(6f),
                    rightHipPitch = -s * amp,
                    rightKneePitch = (c * 24f + 26f).coerceAtLeast(6f),
                    cloakPitch = cloakBase + 18f,
                    cloakWave = cloakWave * 1.4f,
                )
            }

            SoldierAction.CROUCH_COVER -> SoldierPose(
                pelvisY = -2.6f + breath * 0.06f,
                torsoPitch = 28f,
                torsoYaw = 10f,
                headPitch = -22f,
                headYaw = -12f + sin(timeSec * 2.1f + spec.phaseSeed) * 14f,
                rightShoulderPitch = -68f - recoil * 12f,
                rightElbowPitch = -34f,
                leftShoulderPitch = -74f - recoil * 10f,
                leftElbowPitch = -40f,
                leftHipPitch = -54f,
                leftKneePitch = 82f,
                rightHipPitch = -38f,
                rightKneePitch = 70f,
                cloakPitch = 14f + blastBoost * 34f,
                cloakWave = cloakWave * 0.7f,
                recoilBack = recoil * 0.6f,
            )

            SoldierAction.AIM_FIRE -> SoldierPose(
                pelvisY = -0.8f,
                torsoPitch = 12f - recoil * 6f,
                torsoYaw = -14f,
                headPitch = -8f,
                headYaw = 14f,
                rightShoulderPitch = -84f - recoil * 14f,
                rightElbowPitch = -18f + recoil * 10f,
                leftShoulderPitch = -78f - recoil * 10f,
                leftElbowPitch = -30f,
                leftHipPitch = -16f,
                leftKneePitch = 22f,
                rightHipPitch = 14f,
                rightKneePitch = 14f,
                cloakPitch = cloakBase + 8f + recoil * 12f,
                cloakWave = cloakWave,
                weaponAimPitch = -recoil * 9f,
                recoilBack = recoil * 0.85f,
            )

            SoldierAction.HIT_STAGGER -> SoldierPose(
                pelvisY = -0.9f,
                torsoPitch = -26f - hitFlash * 16f,
                torsoYaw = sin(timeSec * 24f) * 14f,
                torsoRoll = 12f,
                headPitch = -18f,
                rightShoulderPitch = -20f,
                rightElbowPitch = -15f,
                leftShoulderPitch = -30f,
                leftElbowPitch = -45f,
                leftHipPitch = -12f,
                leftKneePitch = 26f,
                rightHipPitch = 16f,
                rightKneePitch = 18f,
                cloakPitch = 36f,
                cloakWave = cloakWave * 1.6f,
                bodyRollZ = 10f * sin(timeSec * 12f + spec.phaseSeed),
            )

            SoldierAction.FALL_DOWN -> SoldierPose(
                pelvisY = -3.8f,
                torsoPitch = -10f,
                headPitch = 12f,
                rightShoulderPitch = -35f,
                leftShoulderPitch = 22f,
                rightElbowPitch = -25f,
                leftElbowPitch = -15f,
                leftHipPitch = -16f,
                leftKneePitch = 28f,
                rightHipPitch = 10f,
                rightKneePitch = 18f,
                cloakPitch = 4f,
                cloakWave = blastBoost * 16f,
                bodyRollX = 82f,
                bodyRollZ = 8f,
            )

            SoldierAction.ROLL_EVADE -> {
                val spin = ((timeSec * 3.8f + spec.phaseSeed) % 1f) * 360f
                SoldierPose(
                    pelvisY = -2.2f + abs(sin(spin * PI.toFloat() / 180f)) * 1.4f,
                    torsoPitch = 35f,
                    leftHipPitch = -68f,
                    leftKneePitch = 95f,
                    rightHipPitch = -62f,
                    rightKneePitch = 90f,
                    leftShoulderPitch = -70f,
                    rightShoulderPitch = -70f,
                    bodyRollX = spin,
                    cloakPitch = 42f,
                    cloakWave = cloakWave * 1.5f,
                )
            }

            SoldierAction.EVAC_DRAG -> {
                val s = sin(phase * 0.85f)
                SoldierPose(
                    pelvisY = -1.6f,
                    torsoPitch = 32f,
                    torsoYaw = -8f,
                    headPitch = -18f,
                    leftShoulderPitch = -92f,
                    leftElbowPitch = -28f,
                    rightShoulderPitch = -64f,
                    rightElbowPitch = -42f,
                    leftHipPitch = -22f + s * 18f,
                    leftKneePitch = 34f,
                    rightHipPitch = -16f - s * 18f,
                    rightKneePitch = 30f,
                    cloakPitch = 24f,
                    cloakWave = cloakWave,
                )
            }

            SoldierAction.DUEL_CLASH -> {
                val swing = sin(timeSec * 9.5f + spec.phaseSeed)
                SoldierPose(
                    pelvisY = -0.7f + abs(swing) * 0.3f,
                    torsoPitch = 16f,
                    torsoYaw = swing * 32f,
                    headYaw = -swing * 18f,
                    rightShoulderPitch = -88f + swing * 52f,
                    rightShoulderRoll = -24f + swing * 18f,
                    rightElbowPitch = -36f,
                    leftShoulderPitch = -58f - swing * 20f,
                    leftElbowPitch = -48f,
                    leftHipPitch = -26f,
                    leftKneePitch = 32f,
                    rightHipPitch = 22f,
                    rightKneePitch = 24f,
                    cloakPitch = 30f + abs(swing) * 20f,
                    cloakWave = cloakWave * 1.6f,
                )
            }

            SoldierAction.FINAL_STAND -> SoldierPose(
                pelvisY = breath * 0.08f,
                torsoPitch = 4f + breath * 1.8f,
                headPitch = -4f,
                headYaw = sin(timeSec * 0.6f + spec.phaseSeed) * 10f,
                rightShoulderPitch = -28f,
                rightElbowPitch = -22f,
                leftShoulderPitch = -18f,
                leftElbowPitch = -18f,
                leftHipPitch = -6f,
                leftKneePitch = 8f,
                rightHipPitch = 6f,
                rightKneePitch = 8f,
                cloakPitch = 10f + sin(timeSec * 1.8f) * 6f,
                cloakWave = sin(timeSec * 2.6f) * 5f,
            )
        }
    }
}
