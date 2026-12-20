package com.aistudio.rakanstudio.engine

import com.aistudio.rakanstudio.data.model.MotionScenario
import com.aistudio.rakanstudio.data.model.WeatherPhysicsSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Curated one-tap weather presets using valid catalog weather IDs
 * ("clear", "rain", "snow", "fog", "dust") so scenario validation always passes.
 */
data class WeatherPresetSpec(
    val id: String,
    val weatherId: String,
    val label: String,
    val settings: WeatherPhysicsSettings,
)

object WeatherPresetCatalog {
    val presets: List<WeatherPresetSpec> = listOf(
        WeatherPresetSpec(
            id = "clear",
            weatherId = "clear",
            label = "صحو",
            settings = WeatherPhysicsSettings(
                intensity = 0f, windDirectionDeg = 35f, windSpeed = 0.22f,
                fogDensity = 0.08f, wetnessAmount = 0f, snowAccumulation = 0f,
                physicalInteraction = true, allowOnStage = true,
            ),
        ),
        WeatherPresetSpec(
            id = "drizzle",
            weatherId = "rain",
            label = "رذاذ مطر",
            settings = WeatherPhysicsSettings(
                intensity = 0.45f, windDirectionDeg = 28f, windSpeed = 0.38f,
                fogDensity = 0.28f, wetnessAmount = 0.42f, snowAccumulation = 0f,
                physicalInteraction = true, allowOnStage = true,
            ),
        ),
        WeatherPresetSpec(
            id = "heavy_rain",
            weatherId = "rain",
            label = "مطر غزير",
            settings = WeatherPhysicsSettings(
                intensity = 0.95f, windDirectionDeg = 48f, windSpeed = 0.85f,
                fogDensity = 0.44f, wetnessAmount = 0.85f, snowAccumulation = 0f,
                physicalInteraction = true, allowOnStage = true,
            ),
        ),
        WeatherPresetSpec(
            id = "storm",
            weatherId = "rain",
            label = "عاصفة مطرية",
            settings = WeatherPhysicsSettings(
                intensity = 1.38f, windDirectionDeg = 68f, windSpeed = 1.55f,
                fogDensity = 0.56f, wetnessAmount = 1.0f, snowAccumulation = 0f,
                physicalInteraction = true, allowOnStage = true,
            ),
        ),
        WeatherPresetSpec(
            id = "gentle_snow",
            weatherId = "snow",
            label = "ثلج هادئ",
            settings = WeatherPhysicsSettings(
                intensity = 0.65f, windDirectionDeg = 20f, windSpeed = 0.35f,
                fogDensity = 0.34f, wetnessAmount = 0f, snowAccumulation = 0.58f,
                physicalInteraction = true, allowOnStage = true,
            ),
        ),
        WeatherPresetSpec(
            id = "blizzard",
            weatherId = "snow",
            label = "عاصفة ثلجية",
            settings = WeatherPhysicsSettings(
                intensity = 1.35f, windDirectionDeg = 112f, windSpeed = 1.48f,
                fogDensity = 0.68f, wetnessAmount = 0f, snowAccumulation = 0.95f,
                physicalInteraction = true, allowOnStage = true,
            ),
        ),
        WeatherPresetSpec(
            id = "dense_fog",
            weatherId = "fog",
            label = "ضباب كثيف",
            settings = WeatherPhysicsSettings(
                intensity = 0.92f, windDirectionDeg = 15f, windSpeed = 0.28f,
                fogDensity = 0.88f, wetnessAmount = 0.22f, snowAccumulation = 0f,
                physicalInteraction = true, allowOnStage = true,
            ),
        ),
        WeatherPresetSpec(
            id = "dust_storm",
            weatherId = "dust",
            label = "عاصفة رملية",
            settings = WeatherPhysicsSettings(
                intensity = 1.18f, windDirectionDeg = 135f, windSpeed = 1.42f,
                fogDensity = 0.62f, wetnessAmount = 0f, snowAccumulation = 0f,
                physicalInteraction = true, allowOnStage = true,
            ),
        ),
    )
}

/**
 * Shared frame snapshot computed once per frame so weather particles, fog layers,
 * character shading (wetness/snow caps), and ClothPhysicsSolver all obey one unified physical wind field.
 */
data class WeatherFieldState(
    val weatherId: String = "clear",
    val active: Boolean = false,
    val intensity: Float = 0f,
    val windDirX: Float = 0.57f,
    val windDirZ: Float = 0.82f,
    val windX: Float = 0f,
    val windZ: Float = 0f,
    val windSpeed: Float = 0f,
    val gust: Float = 0f,
    val fogDensityAdd: Float = 0f,
    val fogR: Float = 0.62f,
    val fogG: Float = 0.70f,
    val fogB: Float = 0.78f,
    val ambientDim: Float = 1f,
    val wetness: Float = 0f,
    val snowCover: Float = 0f,
    val lightningFlash: Float = 0f,
    val physicalInteraction: Boolean = true,
)

/**
 * Zero-GC dynamic 3D weather & environmental collision engine:
 * - Slanted rain streaks driven by the unified world-space wind vector.
 * - Real raindrop collisions against character head/shoulders AND exact surface heights
 *   ([StageSurfacePhysics]), spawning expanding ripple rings & rebounding droplets.
 * - Swirling snow crystals deflected around moving characters with frosty accumulation feedback.
 * - Layered drifting ground fog banks that physically part sideways around standing/moving characters.
 * - Gritty amber dust streaks for dust storms.
 */
class DynamicWeatherEngine {

    companion object {
        const val MAX_RAIN = 96
        const val MAX_SNOW = 84
        const val MAX_FOG = 18
        const val MAX_DUST = 64
        const val MAX_SPLASH_RINGS = 32
        const val MAX_DROPLETS = 48
        private const val AREA_HALF = 13.5f
        private const val CEIL_Y = 12.5f
    }

    // Rain particle pool
    val rainX = FloatArray(MAX_RAIN)
    val rainY = FloatArray(MAX_RAIN)
    val rainZ = FloatArray(MAX_RAIN)
    val rainSpeed = FloatArray(MAX_RAIN)
    val rainLen = FloatArray(MAX_RAIN)
    var activeRainCount = 0

    // Snow particle pool
    val snowX = FloatArray(MAX_SNOW)
    val snowY = FloatArray(MAX_SNOW)
    val snowZ = FloatArray(MAX_SNOW)
    val snowPhase = FloatArray(MAX_SNOW)
    val snowSpeed = FloatArray(MAX_SNOW)
    val snowSize = FloatArray(MAX_SNOW)
    var activeSnowCount = 0

    // Fog bank puff pool
    val fogX = FloatArray(MAX_FOG)
    val fogY = FloatArray(MAX_FOG)
    val fogZ = FloatArray(MAX_FOG)
    val fogScaleX = FloatArray(MAX_FOG)
    val fogScaleY = FloatArray(MAX_FOG)
    val fogAlpha = FloatArray(MAX_FOG)
    val fogPartOffsetX = FloatArray(MAX_FOG)
    val fogPartOffsetZ = FloatArray(MAX_FOG)
    var activeFogCount = 0

    // Dust streak pool
    val dustX = FloatArray(MAX_DUST)
    val dustY = FloatArray(MAX_DUST)
    val dustZ = FloatArray(MAX_DUST)
    val dustSpeed = FloatArray(MAX_DUST)
    val dustSize = FloatArray(MAX_DUST)
    var activeDustCount = 0

    // Ground & shoulder rain splash rings
    val ringX = FloatArray(MAX_SPLASH_RINGS)
    val ringY = FloatArray(MAX_SPLASH_RINGS)
    val ringZ = FloatArray(MAX_SPLASH_RINGS)
    val ringAge = FloatArray(MAX_SPLASH_RINGS)
    val ringMaxAge = FloatArray(MAX_SPLASH_RINGS)
    val ringOnActor = BooleanArray(MAX_SPLASH_RINGS)
    private var ringCursor = 0

    // Rebounding splash micro-droplets
    val dropX = FloatArray(MAX_DROPLETS)
    val dropY = FloatArray(MAX_DROPLETS)
    val dropZ = FloatArray(MAX_DROPLETS)
    val dropVx = FloatArray(MAX_DROPLETS)
    val dropVy = FloatArray(MAX_DROPLETS)
    val dropVz = FloatArray(MAX_DROPLETS)
    val dropAge = FloatArray(MAX_DROPLETS)
    val dropMaxAge = FloatArray(MAX_DROPLETS)
    private var dropCursor = 0

    // Smoothed environmental buildup
    private var currentWetness = 0f
    private var currentSnow = 0f
    private var initialized = false
    private var rngState = 0x5A3B7C9D

    private fun nextRand(): Float {
        // Fast deterministic xorshift32 in [0, 1)
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return ((x ushr 8) and 0xFFFFFF) / 16777216f
    }

    private fun ensureInitialized() {
        if (initialized) return
        initialized = true
        for (i in 0 until MAX_RAIN) {
            rainX[i] = (nextRand() * 2f - 1f) * AREA_HALF
            rainY[i] = nextRand() * CEIL_Y
            rainZ[i] = (nextRand() * 2f - 1f) * AREA_HALF
            rainSpeed[i] = 13.5f + nextRand() * 6.5f
            rainLen[i] = 0.65f + nextRand() * 0.55f
        }
        for (i in 0 until MAX_SNOW) {
            snowX[i] = (nextRand() * 2f - 1f) * AREA_HALF
            snowY[i] = nextRand() * CEIL_Y
            snowZ[i] = (nextRand() * 2f - 1f) * AREA_HALF
            snowPhase[i] = nextRand() * (PI.toFloat() * 2f)
            snowSpeed[i] = 1.25f + nextRand() * 1.45f
            snowSize[i] = 0.09f + nextRand() * 0.09f
        }
        for (i in 0 until MAX_FOG) {
            fogX[i] = (nextRand() * 2f - 1f) * 14f
            fogY[i] = 0.35f + nextRand() * 2.1f
            fogZ[i] = (nextRand() * 2f - 1f) * 11f
            fogScaleX[i] = 4.2f + nextRand() * 4.8f
            fogScaleY[i] = 1.15f + nextRand() * 1.4f
            fogAlpha[i] = 0.055f + nextRand() * 0.06f
        }
        for (i in 0 until MAX_DUST) {
            dustX[i] = (nextRand() * 2f - 1f) * AREA_HALF
            dustY[i] = 0.35f + nextRand() * 5.8f
            dustZ[i] = (nextRand() * 2f - 1f) * AREA_HALF
            dustSpeed[i] = 4.5f + nextRand() * 5.5f
            dustSize[i] = 0.14f + nextRand() * 0.28f
        }
        for (i in 0 until MAX_SPLASH_RINGS) ringAge[i] = 99f
        for (i in 0 until MAX_DROPLETS) dropAge[i] = 99f
    }

    fun step(
        scenario: MotionScenario,
        rawWeatherId: String,
        cfgNullable: WeatherPhysicsSettings?,
        actors: List<EvaluatedActor>,
        time: Float,
        rawDt: Float,
    ): WeatherFieldState {
        ensureInitialized()
        val dt = rawDt.coerceIn(0.004f, 0.05f)
        val cfg = cfgNullable ?: WeatherPhysicsSettings()
        val normalizedId = when (rawWeatherId) {
            "dust_storm" -> "dust"
            else -> rawWeatherId
        }
        val allowHere = cfg.allowOnStage || scenario.environment != "theater_stage"
        val isActive = allowHere && normalizedId != "clear" && cfg.intensity > 0.02f

        val windRad = Math.toRadians(cfg.windDirectionDeg.toDouble()).toFloat()
        val dirX = sin(windRad)
        val dirZ = cos(windRad)

        // Turbulent multi-frequency wind gust shared across particles AND cloth solver
        val gustWave = 0.62f + 0.38f * sin(time * 0.92f) * cos(time * 0.41f + 0.9f) +
            0.16f * sin(time * 2.4f + 0.3f)
        val gust = gustWave.coerceIn(0.18f, 1.35f)
        val baseSpeed = cfg.windSpeed.coerceIn(0f, 1.8f)
        val weatherWindBoost = when (normalizedId) {
            "rain" -> 1.15f
            "dust" -> 1.55f
            "snow" -> 0.85f
            "fog" -> 0.45f
            else -> 0.5f
        }
        val effWindSpeed = if (allowHere) baseSpeed * gust * weatherWindBoost else 0.15f
        val windX = dirX * effWindSpeed * 3.2f
        val windZ = dirZ * effWindSpeed * 3.2f

        val intensity = if (isActive) cfg.intensity.coerceIn(0f, 1.5f) else 0f
        val phys = cfg.physicalInteraction

        // Smooth environmental wetness & snow buildup/evaporation on characters & garments
        val targetWet = if (phys && isActive && normalizedId == "rain") {
            (cfg.wetnessAmount * (0.45f + intensity * 0.55f)).coerceIn(0f, 1f)
        } else if (phys && isActive && normalizedId == "fog") {
            (cfg.wetnessAmount * cfg.fogDensity * 0.28f).coerceIn(0f, 0.35f)
        } else 0f
        val targetSnow = if (phys && isActive && normalizedId == "snow") {
            (cfg.snowAccumulation * (0.42f + intensity * 0.58f)).coerceIn(0f, 1f)
        } else 0f
        currentWetness += (targetWet - currentWetness) * (dt * if (targetWet > currentWetness) 1.8f else 0.9f)
        currentSnow += (targetSnow - currentSnow) * (dt * if (targetSnow > currentSnow) 1.3f else 0.7f)

        // Atmospheric fog density & color tint matched to weather
        val fogSlider = cfg.fogDensity.coerceIn(0f, 1f)
        val (fogAdd, fogR, fogG, fogB, ambDim) = when {
            !isActive -> FogParams(0f, 0.6f, 0.68f, 0.76f, 1f)
            normalizedId == "fog" -> FogParams(
                densityAdd = 0.022f + fogSlider * 0.058f * (0.6f + intensity * 0.4f),
                r = 0.60f, g = 0.66f, b = 0.72f, ambDim = 0.90f,
            )
            normalizedId == "rain" -> FogParams(
                densityAdd = 0.008f + fogSlider * 0.026f * (0.5f + intensity * 0.4f),
                r = 0.16f, g = 0.22f, b = 0.30f, ambDim = (0.94f - intensity * 0.16f).coerceIn(0.68f, 1f),
            )
            normalizedId == "snow" -> FogParams(
                densityAdd = 0.010f + fogSlider * 0.032f * (0.5f + intensity * 0.4f),
                r = 0.72f, g = 0.79f, b = 0.88f, ambDim = 0.96f,
            )
            normalizedId == "dust" -> FogParams(
                densityAdd = 0.016f + fogSlider * 0.042f * (0.5f + intensity * 0.4f),
                r = 0.68f, g = 0.50f, b = 0.30f, ambDim = 0.88f,
            )
            else -> FogParams(0f, 0.6f, 0.68f, 0.76f, 1f)
        }

        // Subtle periodic lightning flash in heavy rainstorms (intensity > 1.1)
        val flash = if (isActive && normalizedId == "rain" && intensity > 1.05f) {
            val cycle = (time * 0.31f) % 1f
            val pulse = if (cycle in 0.72f..0.77f) sin(((cycle - 0.72f) / 0.05f) * PI.toFloat()) else 0f
            val doublePulse = if (cycle in 0.79f..0.82f) sin(((cycle - 0.79f) / 0.03f) * PI.toFloat()) * 0.65f else 0f
            maxOf(pulse, doublePulse).coerceIn(0f, 1f) * ((intensity - 1.0f) * 1.4f).coerceIn(0f, 0.85f)
        } else 0f

        // --- Advance active particle systems & collisions ---
        activeRainCount = if (isActive && normalizedId == "rain") (MAX_RAIN * (0.32f + intensity * 0.58f)).toInt().coerceIn(20, MAX_RAIN) else 0
        activeSnowCount = if (isActive && normalizedId == "snow") (MAX_SNOW * (0.35f + intensity * 0.55f)).toInt().coerceIn(20, MAX_SNOW) else 0
        activeDustCount = if (isActive && normalizedId == "dust") (MAX_DUST * (0.35f + intensity * 0.58f)).toInt().coerceIn(18, MAX_DUST) else 0
        activeFogCount = if (isActive && (normalizedId == "fog" || fogSlider > 0.25f)) {
            val base = if (normalizedId == "fog") MAX_FOG else (MAX_FOG * (fogSlider * 0.65f)).toInt()
            base.coerceIn(if (normalizedId == "fog") 10 else 4, MAX_FOG)
        } else 0

        if (activeRainCount > 0) {
            stepRain(scenario, actors, windX, windZ, phys, dt)
        }
        if (activeSnowCount > 0) {
            stepSnow(scenario, actors, windX, windZ, time, phys, dt)
        }
        if (activeDustCount > 0) {
            stepDust(actors, windX, windZ, time, phys, dt)
        }
        if (activeFogCount > 0) {
            stepFog(actors, windX, windZ, phys, dt)
        }
        stepSplashes(dt)

        return WeatherFieldState(
            weatherId = normalizedId,
            active = isActive,
            intensity = intensity,
            windDirX = dirX,
            windDirZ = dirZ,
            windX = if (isActive) windX else windX * 0.25f,
            windZ = if (isActive) windZ else windZ * 0.25f,
            windSpeed = effWindSpeed,
            gust = gust,
            fogDensityAdd = fogAdd,
            fogR = fogR,
            fogG = fogG,
            fogB = fogB,
            ambientDim = ambDim,
            wetness = currentWetness.coerceIn(0f, 1f),
            snowCover = currentSnow.coerceIn(0f, 1f),
            lightningFlash = flash,
            physicalInteraction = phys,
        )
    }

    private fun stepRain(
        scenario: MotionScenario,
        actors: List<EvaluatedActor>,
        windX: Float,
        windZ: Float,
        phys: Boolean,
        dt: Float,
    ) {
        val driftX = windX * 1.45f
        val driftZ = windZ * 1.45f
        for (i in 0 until activeRainCount) {
            val prevY = rainY[i]
            val nx = rainX[i] + driftX * dt
            val ny = rainY[i] - rainSpeed[i] * dt
            val nz = rainZ[i] + driftZ * dt
            rainX[i] = wrapCoord(nx, AREA_HALF)
            rainZ[i] = wrapCoord(nz, AREA_HALF)
            rainY[i] = ny

            // 1. Check collision against character head/shoulders capsule
            var hitActor = false
            if (phys) {
                for (j in actors.indices) {
                    val act = actors[j]
                    if (act.member.visible == false || act.member.kind != "character") continue
                    val s = act.member.scale ?: 1f
                    val topY = act.y + 1.88f * s
                    val shoulderY = act.y + 1.38f * s
                    if (prevY >= shoulderY - 0.15f && ny <= topY) {
                        val d = hypot(rainX[i] - act.x, rainZ[i] - act.z)
                        val rHit = 0.56f * s
                        if (d < rHit) {
                            // Head/shoulder collision splash!
                            val splashY = if (d < 0.28f * s) topY - 0.05f else shoulderY + 0.06f
                            spawnSplash(rainX[i], splashY, rainZ[i], onActor = true)
                            hitActor = true
                            break
                        }
                    }
                }
            }

            if (hitActor) {
                respawnRain(i)
                continue
            }

            // 2. Check collision against exact stage/platform surface height
            val groundY = if (phys) StageSurfacePhysics.sampleSurfaceHeight(scenario, rainX[i], rainZ[i], 0f) else 0f
            if (ny <= groundY) {
                if (phys && abs(rainX[i]) < 11.5f && abs(rainZ[i]) < 10.5f) {
                    spawnSplash(rainX[i], groundY + 0.03f, rainZ[i], onActor = false)
                }
                respawnRain(i)
            }
        }
    }

    private fun respawnRain(i: Int) {
        rainX[i] = (nextRand() * 2f - 1f) * AREA_HALF
        rainZ[i] = (nextRand() * 2f - 1f) * AREA_HALF
        rainY[i] = CEIL_Y - nextRand() * 1.8f
    }

    private fun stepSnow(
        scenario: MotionScenario,
        actors: List<EvaluatedActor>,
        windX: Float,
        windZ: Float,
        time: Float,
        phys: Boolean,
        dt: Float,
    ) {
        for (i in 0 until activeSnowCount) {
            val ph = snowPhase[i]
            val swirlX = sin(time * 1.45f + ph) * 0.85f
            val swirlZ = cos(time * 1.18f + ph * 1.3f) * 0.85f
            var nx = snowX[i] + (windX * 0.9f + swirlX) * dt
            var ny = snowY[i] - snowSpeed[i] * dt
            var nz = snowZ[i] + (windZ * 0.9f + swirlZ) * dt

            // Physical air-displacement deflection around moving characters & cloaks
            if (phys) {
                for (j in actors.indices) {
                    val act = actors[j]
                    if (act.member.visible == false || act.member.kind != "character") continue
                    val s = act.member.scale ?: 1f
                    if (ny in (act.y + 0.1f)..(act.y + 2.2f * s)) {
                        val dx = nx - act.x
                        val dz = nz - act.z
                        val dist = sqrt(dx * dx + dz * dz)
                        val repelR = 1.05f * s
                        if (dist in 0.02f..repelR) {
                            val push = ((repelR - dist) / repelR) * 3.8f * dt
                            nx += (dx / dist) * push
                            nz += (dz / dist) * push
                            ny += push * 0.35f
                        }
                    }
                }
            }

            snowX[i] = wrapCoord(nx, AREA_HALF)
            snowZ[i] = wrapCoord(nz, AREA_HALF)
            val groundY = if (phys) StageSurfacePhysics.sampleSurfaceHeight(scenario, snowX[i], snowZ[i], 0f) else 0f
            if (ny <= groundY + 0.04f) {
                snowY[i] = CEIL_Y - nextRand() * 1.4f
                snowX[i] = (nextRand() * 2f - 1f) * AREA_HALF
                snowZ[i] = (nextRand() * 2f - 1f) * AREA_HALF
            } else {
                snowY[i] = ny
            }
        }
    }

    private fun stepDust(
        actors: List<EvaluatedActor>,
        windX: Float,
        windZ: Float,
        time: Float,
        phys: Boolean,
        dt: Float,
    ) {
        for (i in 0 until activeDustCount) {
            val ph = (i % 13) * 0.7f
            var nx = dustX[i] + (windX * 2.2f + sin(time * 2.2f + ph) * 0.8f) * dt
            var ny = dustY[i] + sin(time * 1.6f + ph) * 0.45f * dt
            var nz = dustZ[i] + (windZ * 2.2f + cos(time * 1.9f + ph) * 0.8f) * dt

            if (phys) {
                for (j in actors.indices) {
                    val act = actors[j]
                    if (act.member.visible == false || act.member.kind != "character") continue
                    val dx = nx - act.x
                    val dz = nz - act.z
                    val dist = sqrt(dx * dx + dz * dz)
                    if (dist in 0.02f..1.25f) {
                        val push = ((1.25f - dist) / 1.25f) * 4.2f * dt
                        nx += (dx / dist) * push
                        nz += (dz / dist) * push
                    }
                }
            }
            dustX[i] = wrapCoord(nx, AREA_HALF)
            dustZ[i] = wrapCoord(nz, AREA_HALF)
            dustY[i] = ny.coerceIn(0.2f, 6.2f)
        }
    }

    private fun stepFog(
        actors: List<EvaluatedActor>,
        windX: Float,
        windZ: Float,
        phys: Boolean,
        dt: Float,
    ) {
        val driftX = windX * 0.48f
        val driftZ = windZ * 0.48f
        for (i in 0 until activeFogCount) {
            fogX[i] = wrapCoord(fogX[i] + driftX * dt, 15f)
            fogZ[i] = wrapCoord(fogZ[i] + driftZ * dt, 12f)

            // Smooth physical wake parting around characters standing/walking through fog
            var targetOffX = 0f
            var targetOffZ = 0f
            if (phys) {
                for (j in actors.indices) {
                    val act = actors[j]
                    if (act.member.visible == false || act.member.kind != "character") continue
                    val dx = fogX[i] - act.x
                    val dz = fogZ[i] - act.z
                    val dist = sqrt(dx * dx + dz * dz)
                    val wakeR = 3.2f
                    if (dist in 0.05f..wakeR) {
                        val strength = ((wakeR - dist) / wakeR) * (1.25f + act.moveSpeed.coerceIn(0f, 5f) * 0.25f)
                        targetOffX += (dx / dist) * strength
                        targetOffZ += (dz / dist) * strength
                    }
                }
            }
            val lerp = (dt * 3.8f).coerceIn(0.05f, 0.45f)
            fogPartOffsetX[i] += (targetOffX.coerceIn(-2.8f, 2.8f) - fogPartOffsetX[i]) * lerp
            fogPartOffsetZ[i] += (targetOffZ.coerceIn(-2.8f, 2.8f) - fogPartOffsetZ[i]) * lerp
        }
    }

    private fun spawnSplash(x: Float, y: Float, z: Float, onActor: Boolean) {
        val rIdx = ringCursor
        ringCursor = (ringCursor + 1) % MAX_SPLASH_RINGS
        ringX[rIdx] = x
        ringY[rIdx] = y
        ringZ[rIdx] = z
        ringAge[rIdx] = 0f
        ringMaxAge[rIdx] = if (onActor) 0.26f else 0.42f
        ringOnActor[rIdx] = onActor

        // Spawn 1-2 rebounding micro-droplets bouncing upward/outward
        val burstCount = if (onActor) 2 else 1
        for (k in 0 until burstCount) {
            val dIdx = dropCursor
            dropCursor = (dropCursor + 1) % MAX_DROPLETS
            val ang = nextRand() * PI.toFloat() * 2f
            val hSpd = if (onActor) 0.85f + nextRand() * 1.15f else 0.55f + nextRand() * 0.85f
            dropX[dIdx] = x
            dropY[dIdx] = y + 0.04f
            dropZ[dIdx] = z
            dropVx[dIdx] = cos(ang) * hSpd
            dropVy[dIdx] = if (onActor) 1.8f + nextRand() * 1.1f else 1.4f + nextRand() * 0.9f
            dropVz[dIdx] = sin(ang) * hSpd
            dropAge[dIdx] = 0f
            dropMaxAge[dIdx] = 0.28f + nextRand() * 0.14f
        }
    }

    private fun stepSplashes(dt: Float) {
        for (i in 0 until MAX_SPLASH_RINGS) {
            if (ringAge[i] < ringMaxAge[i]) ringAge[i] += dt
        }
        for (i in 0 until MAX_DROPLETS) {
            if (dropAge[i] < dropMaxAge[i]) {
                dropAge[i] += dt
                dropX[i] += dropVx[i] * dt
                dropY[i] += dropVy[i] * dt
                dropZ[i] += dropVz[i] * dt
                dropVy[i] -= 9.8f * dt
            }
        }
    }

    private fun wrapCoord(v: Float, half: Float): Float {
        var r = v
        val span = half * 2f
        if (r > half) r -= span
        else if (r < -half) r += span
        return r
    }

    private data class FogParams(
        val densityAdd: Float,
        val r: Float,
        val g: Float,
        val b: Float,
        val ambDim: Float,
    )
}
