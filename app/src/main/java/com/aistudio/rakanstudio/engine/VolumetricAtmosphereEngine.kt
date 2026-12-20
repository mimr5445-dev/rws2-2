package com.aistudio.rakanstudio.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-GC volumetric atmosphere simulation for:
 *  - Floating dust motes suspended in key/rim light shafts (drift lazily with gentle
 *    turbulence + ambient wind coupling, twinkling as they catch the light).
 *  - Pre-allocated anchor offsets for angled directional volumetric light shafts.
 */
class VolumetricAtmosphereEngine {

    companion object {
        const val MAX_MOTES = 72
        const val SHAFT_COUNT = 5
        private const val AREA_X = 11.5f
        private const val AREA_Z = 9.5f
        private const val MIN_Y = 0.55f
        private const val MAX_Y = 6.8f
    }

    val moteX = FloatArray(MAX_MOTES)
    val moteY = FloatArray(MAX_MOTES)
    val moteZ = FloatArray(MAX_MOTES)
    val motePhase = FloatArray(MAX_MOTES)
    val moteSize = FloatArray(MAX_MOTES)
    val moteTwinkle = FloatArray(MAX_MOTES)
    val moteGlow = FloatArray(MAX_MOTES)
    var activeMoteCount = 0

    // Fixed anchor positions for outdoor/stage angled god-ray shafts
    val shaftAnchorX = floatArrayOf(-6.2f, -2.6f, 0.4f, 3.5f, 6.8f)
    val shaftAnchorZ = floatArrayOf(-3.2f, -1.8f, -4.0f, -1.4f, -3.5f)
    val shaftWidth = floatArrayOf(2.4f, 3.1f, 3.6f, 2.7f, 2.2f)
    val shaftStrength = floatArrayOf(0.75f, 1.0f, 0.92f, 0.85f, 0.68f)

    private var initialized = false
    private var rng = 0x3C6EF372

    private fun nextRand(): Float {
        var x = rng
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rng = x
        return ((x ushr 8) and 0xFFFFFF) / 16777216f
    }

    private fun ensureInit() {
        if (initialized) return
        initialized = true
        for (i in 0 until MAX_MOTES) {
            moteX[i] = (nextRand() * 2f - 1f) * AREA_X
            moteY[i] = MIN_Y + nextRand() * (MAX_Y - MIN_Y)
            moteZ[i] = (nextRand() * 2f - 1f) * AREA_Z
            motePhase[i] = nextRand() * (PI.toFloat() * 2f)
            moteSize[i] = 0.032f + nextRand() * 0.046f
            moteTwinkle[i] = 0.5f
            moteGlow[i] = 0.5f
        }
    }

    /**
     * Advances floating dust motes gently inside the light volume.
     * Coupling slightly with [weatherField] wind makes motes drift organically with scene air currents.
     */
    fun step(
        enabled: Boolean,
        density: Float,
        weatherField: WeatherFieldState,
        keyDirX: Float,
        keyDirY: Float,
        keyDirZ: Float,
        time: Float,
        rawDt: Float,
    ) {
        ensureInit()
        if (!enabled || density <= 0.02f) {
            activeMoteCount = 0
            return
        }
        val dt = rawDt.coerceIn(0.004f, 0.05f)
        // Heavy rain gently suppresses airborne dry dust motes
        val rainSuppress = if (weatherField.active && weatherField.weatherId == "rain") {
            (1f - weatherField.intensity * 0.42f).coerceIn(0.32f, 1f)
        } else 1f
        val d = density.coerceIn(0f, 1.4f) * rainSuppress
        activeMoteCount = (MAX_MOTES * (0.28f + d * 0.55f)).toInt().coerceIn(14, MAX_MOTES)

        val windPushX = weatherField.windX * 0.22f
        val windPushZ = weatherField.windZ * 0.22f

        for (i in 0 until activeMoteCount) {
            val ph = motePhase[i]
            val driftX = sin(time * 0.42f + ph) * 0.26f + windPushX
            val driftY = cos(time * 0.34f + ph * 1.4f) * 0.14f + 0.045f * sin(time * 0.2f + ph)
            val driftZ = sin(time * 0.38f + ph * 0.85f) * 0.22f + windPushZ

            var nx = moteX[i] + driftX * dt
            var ny = moteY[i] + driftY * dt
            var nz = moteZ[i] + driftZ * dt

            if (nx > AREA_X) nx -= AREA_X * 2f else if (nx < -AREA_X) nx += AREA_X * 2f
            if (nz > AREA_Z) nz -= AREA_Z * 2f else if (nz < -AREA_Z) nz += AREA_Z * 2f
            if (ny > MAX_Y) ny = MIN_Y + 0.2f else if (ny < MIN_Y) ny = MAX_Y - 0.2f

            moteX[i] = nx
            moteY[i] = ny
            moteZ[i] = nz

            // Twinkle & directional shaft illumination boost
            val twinkle = 0.45f + 0.55f * (0.5f + 0.5f * sin(time * (1.8f + (i % 5) * 0.35f) + ph * 2.1f))
            moteTwinkle[i] = twinkle

            // Motes glow brighter inside central light volume and upper sun shafts
            val distCenter = sqrt(nx * nx + nz * nz)
            val shaftFactor = (1.15f - distCenter / 12.5f).coerceIn(0.28f, 1.0f)
            val heightBoost = ((ny - MIN_Y) / (MAX_Y - MIN_Y)).coerceIn(0.2f, 1.0f)
            // Subtle directional alignment with the incoming key light
            val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz + 0.5f)
            val sunAlign = abs((nx * keyDirX + ny * keyDirY + nz * keyDirZ) * invLen)
            moteGlow[i] = (twinkle * (0.45f + shaftFactor * 0.45f + heightBoost * 0.2f + sunAlign * 0.32f)).coerceIn(0.2f, 1.0f)
        }
    }
}
