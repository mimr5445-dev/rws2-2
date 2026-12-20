package com.aistudio.rakanstudio.film

import kotlin.math.exp

/**
 * Realistic cinematic bedroom lighting rig combining:
 *  - Angled natural daylight pouring through the bedroom window (with volumetric god rays)
 *  - Warm practical ceiling lamp key light + bedside lamp fill
 *  - Dynamic smoke haze & progressive battle contrast
 *  - Synchronized explosion flash strobes
 */
class FilmLightingSystem {
    fun evaluate(
        act: FilmAct,
        timeSec: Float,
        explosions: List<ExplosionEvent>,
    ): FilmLightingState {
        // Compute active explosion strobe flash
        var flash = 0f
        var fx = 0f; var fy = 10f; var fz = 0f
        for (ex in explosions) {
            val dt = timeSec - ex.timeSec
            if (dt >= 0f && dt < 0.75f) {
                val f = ex.intensity * exp(-dt * 8.5f)
                if (f > flash) {
                    flash = f
                    fx = ex.x; fy = ex.y + 8f; fz = ex.z
                }
            }
        }

        // Progressive battle atmosphere: warm realistic daylight -> smoky tense contrast -> calm finale
        val smokeProgress = when (act) {
            FilmAct.ACT_1_DISCOVERY -> 0.10f
            FilmAct.ACT_2_ENGAGEMENT -> 0.28f
            FilmAct.ACT_3_ESCALATION -> 0.56f
            FilmAct.ACT_4_TURNING_POINT -> 0.72f
            FilmAct.ACT_5_CLIMAX -> if (timeSec > 278f) 0.48f else 0.78f
        }

        val keyR = FilmRng.lerp(1.00f, 1.00f, smokeProgress) + flash * 0.25f
        val keyG = FilmRng.lerp(0.92f, 0.78f, smokeProgress) + flash * 0.12f
        val keyB = FilmRng.lerp(0.76f, 0.58f, smokeProgress)

        val keyIntensity = (FilmRng.lerp(1.08f, 0.88f, smokeProgress) + flash * 0.95f).coerceIn(0.6f, 2.0f)

        // Window rim light stays cool-daylight to separate characters crisply against warm interior
        val rimIntensity = FilmRng.lerp(0.95f, 0.78f, smokeProgress) + flash * 0.18f

        val fogR = FilmRng.lerp(0.32f, 0.18f, smokeProgress) + flash * 0.16f
        val fogG = FilmRng.lerp(0.30f, 0.16f, smokeProgress) + flash * 0.08f
        val fogB = FilmRng.lerp(0.34f, 0.19f, smokeProgress)

        return FilmLightingState(
            // Main key: practical ceiling lamp slightly tilted toward battlefield
            keyDirX = -0.18f,
            keyDirY = 0.88f,
            keyDirZ = 0.24f,
            keyColorR = keyR.coerceAtMost(1.3f),
            keyColorG = keyG.coerceAtMost(1.2f),
            keyColorB = keyB.coerceAtMost(1.1f),
            keyIntensity = keyIntensity,
            // Rim / Window daylight angled in from right wall (+X window)
            rimDirX = 0.88f,
            rimDirY = 0.42f,
            rimDirZ = -0.22f,
            rimColorR = 0.82f,
            rimColorG = 0.90f,
            rimColorB = 1.00f,
            rimIntensity = rimIntensity,
            ambientR = FilmRng.lerp(0.28f, 0.19f, smokeProgress) + flash * 0.22f,
            ambientG = FilmRng.lerp(0.26f, 0.17f, smokeProgress) + flash * 0.10f,
            ambientB = FilmRng.lerp(0.29f, 0.20f, smokeProgress) + flash * 0.04f,
            fogR = fogR.coerceAtMost(0.6f),
            fogG = fogG.coerceAtMost(0.5f),
            fogB = fogB.coerceAtMost(0.5f),
            fogDensity = FilmRng.lerp(0.0012f, 0.0022f, smokeProgress),
            blastFlashIntensity = flash.coerceIn(0f, 1.4f),
            blastFlashX = fx,
            blastFlashY = fy,
            blastFlashZ = fz,
            exposure = (FilmRng.lerp(1.04f, 0.96f, smokeProgress) + flash * 0.18f).coerceIn(0.8f, 1.35f),
            contrast = FilmRng.lerp(1.08f, 1.18f, smokeProgress),
            saturation = FilmRng.lerp(1.04f, 0.95f, smokeProgress),
            temperature = FilmRng.lerp(0.08f, 0.16f, smokeProgress),
            godRayStrength = FilmRng.lerp(0.45f, 0.65f, smokeProgress),
            glareStrength = FilmRng.lerp(0.26f, 0.36f, smokeProgress),
            dustMoteVisibility = FilmRng.lerp(0.55f, 1.0f, smokeProgress),
        )
    }
}
